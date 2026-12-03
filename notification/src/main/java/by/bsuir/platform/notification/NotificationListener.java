package by.bsuir.platform.notification;

import by.bsuir.platform.contracts.BusEvent;
import by.bsuir.platform.contracts.Topics;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/** Слушает события брони и помощника и сохраняет уведомление в своей базе. */
@Component
class NotificationListener {

    private static final Logger log = LoggerFactory.getLogger(NotificationListener.class);
    private final NotificationService notifications;

    NotificationListener(NotificationService notifications) {
        this.notifications = notifications;
    }

    @KafkaListener(topics = {
            Topics.BOOKING_CREATED,
            Topics.BOOKING_PAID,
            Topics.BOOKING_CANCELLED,
            Topics.PAYMENT_FAILED,
            Topics.ASSISTANT_ESCALATED
    })
    public void onEvent(String payload) {
        try {
            BusEvent event = BusEvent.parse(payload);
            log.info("Notification получил {} {}", event.type(), event.eventId());
            notifications.accept(event);
        } catch (IllegalArgumentException ex) {
            log.warn("Сообщение Kafka пропущено: {}", ex.toString());
        }
    }
}
