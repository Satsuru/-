package by.bsuir.platform.analytics;

import by.bsuir.platform.contracts.BusEvent;
import by.bsuir.platform.contracts.Topics;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/** После событий брони дописывает факты продаж и занятых ночей. */
@Component
class AnalyticsListener {

    private static final Logger log = LoggerFactory.getLogger(AnalyticsListener.class);
    private final AnalyticsService analytics;

    AnalyticsListener(AnalyticsService analytics) {
        this.analytics = analytics;
    }

    @KafkaListener(topics = {
            Topics.BOOKING_CREATED,
            Topics.BOOKING_PAID,
            Topics.BOOKING_CANCELLED,
            Topics.PAYMENT_FAILED
    })
    public void onEvent(String payload) {
        try {
            BusEvent event = BusEvent.parse(payload);
            log.info("Analytics получил {} {}", event.type(), event.eventId());
            analytics.accept(event);
        } catch (IllegalArgumentException ex) {
            log.warn("Сообщение Kafka пропущено: {}", ex.toString());
        }
    }
}
