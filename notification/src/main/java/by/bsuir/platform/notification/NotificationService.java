package by.bsuir.platform.notification;

import by.bsuir.platform.contracts.Api;
import by.bsuir.platform.contracts.BusEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class NotificationService implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(NotificationService.class);
    private final JdbcTemplate jdbc;

    public NotificationService(@Qualifier("notificationJdbc") JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Api.NotificationView> listMine(long userId) {
        return jdbc.query(
                "select id, kind, body, status, created_at from notification.notifications where user_id = ? order by id",
                (rs, n) -> new Api.NotificationView(rs.getLong("id"), rs.getString("kind"), rs.getString("body"),
                        rs.getString("status"), rs.getTimestamp("created_at").toInstant().toString()),
                userId
        );
    }

    @Transactional
    public void accept(BusEvent event) {
        if (event.eventId() != null && !claim(event.eventId())) {
            log.info("Уведомление {} уже записано", event.eventId());
            return;
        }
        if (event.userId() == null) {
            return;
        }
        switch (event.type()) {
            case BusEvent.BOOKING_CREATED -> add(event.userId(), "BOOKING_CREATED",
                    "Бронь " + event.bookingId() + " создана, номер удерживается до оплаты");
            case BusEvent.BOOKING_PAID, BusEvent.PAYMENT_COMPLETED -> add(event.userId(), "PAYMENT_COMPLETED",
                    "Бронь " + event.bookingId() + " оплачена");
            case BusEvent.PAYMENT_FAILED -> add(event.userId(), "PAYMENT_FAILED",
                    "Оплата брони " + event.bookingId() + " не прошла");
            case BusEvent.BOOKING_CANCELLED -> add(event.userId(), "BOOKING_CANCELLED",
                    "Бронь " + event.bookingId() + " отменена, номер снова свободен");
            case BusEvent.ASSISTANT_ESCALATED -> add(event.userId(), "ASSISTANT_ESCALATED",
                    "Гость ждёт сотрудника, диалог " + event.dialogId());
            default -> log.warn("Неизвестное событие {}", event.type());
        }
    }

    private boolean claim(String eventId) {
        Integer exists = jdbc.queryForObject(
                "select count(*) from notification.processed_events where event_id = ?",
                Integer.class, eventId
        );
        if (exists != null && exists > 0) {
            return false;
        }
        jdbc.update("insert into notification.processed_events (event_id) values (?)", eventId);
        return true;
    }

    public void add(long userId, String kind, String body) {
        Long id = jdbc.queryForObject("select coalesce(max(id), 0) + 1 from notification.notifications", Long.class);
        jdbc.update("""
                insert into notification.notifications (id, user_id, kind, body, status, created_at)
                values (?, ?, ?, ?, 'NEW', current_timestamp)
                """, id, userId, kind, body);
    }

    @Override
    public void run(ApplicationArguments args) {
        Integer count = jdbc.queryForObject("select count(*) from notification.notifications", Integer.class);
        log.info("Notification: своя схема notification, писем {}", count);
    }
}
