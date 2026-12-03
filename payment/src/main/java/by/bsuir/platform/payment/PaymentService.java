package by.bsuir.platform.payment;

import by.bsuir.platform.contracts.BusEvent;
import by.bsuir.platform.contracts.Topics;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

@Service
public class PaymentService implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(PaymentService.class);
    private final JdbcTemplate jdbc;
    private final PaymentOutbox outbox;

    public PaymentService(@Qualifier("paymentJdbc") JdbcTemplate jdbc, PaymentOutbox outbox) {
        this.jdbc = jdbc;
        this.outbox = outbox;
    }

    public record Outcome(long paymentId, String status, String eventId) {
    }

    @Transactional
    public Outcome complete(long bookingId, long userId, BigDecimal amount, String method,
                            long hotelId, String checkIn, String checkOut, int totalRooms) {
        Stored existing = find(bookingId);
        if (existing != null && "COMPLETED".equals(existing.status)) {
            log.info("Платёж брони {} уже проведён", bookingId);
            return new Outcome(existing.id, existing.status, existing.eventId);
        }
        boolean accepted = "CARD".equalsIgnoreCase(method) || "CASH".equalsIgnoreCase(method);
        String status = accepted ? "COMPLETED" : "FAILED";
        String type = accepted ? BusEvent.PAYMENT_COMPLETED : BusEvent.PAYMENT_FAILED;
        String topic = accepted ? Topics.BOOKING_PAID : Topics.PAYMENT_FAILED;
        BusEvent event = BusEvent.of(type, bookingId, userId, hotelId, amount.toPlainString(),
                checkIn, checkOut, totalRooms, null);
        long id = existing == null ? nextId() : existing.id;
        if (existing == null) {
            jdbc.update("""
                    insert into payment.payments
                    (id, booking_id, user_id, amount, method, status, provider_ref, event_id)
                    values (?, ?, ?, ?, ?, ?, ?, ?)
                    """, id, bookingId, userId, amount, method, status, "pay-" + id, event.eventId());
        } else {
            jdbc.update("""
                    update payment.payments set method = ?, status = ?, event_id = ? where id = ?
                    """, method, status, event.eventId(), id);
        }
        outbox.enqueue(topic, event);
        log.info("Платёж брони {} записан со статусом {}", bookingId, status);
        return new Outcome(id, status, event.eventId());
    }

    public void publish() {
        outbox.flush();
    }

    private Stored find(long bookingId) {
        List<Stored> rows = jdbc.query(
                "select id, status, event_id from payment.payments where booking_id = ?",
                (rs, n) -> new Stored(rs.getLong("id"), rs.getString("status"), rs.getString("event_id")),
                bookingId
        );
        return rows.isEmpty() ? null : rows.get(0);
    }

    private long nextId() {
        Long id = jdbc.queryForObject("select coalesce(max(id), 0) + 1 from payment.payments", Long.class);
        return id == null ? 1 : id;
    }

    @Override
    public void run(ApplicationArguments args) {
        Integer count = jdbc.queryForObject("select count(*) from payment.payments", Integer.class);
        log.info("Payment: своя схема payment, платежей {}", count);
    }

    private record Stored(long id, String status, String eventId) {
    }
}
