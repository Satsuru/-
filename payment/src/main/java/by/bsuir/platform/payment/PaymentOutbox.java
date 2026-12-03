package by.bsuir.platform.payment;

import by.bsuir.platform.contracts.BusEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.concurrent.TimeUnit;

/** Повторно отправляет события оплаты, которые не удалось опубликовать сразу. */
@Component
class PaymentOutbox {

    private static final Logger log = LoggerFactory.getLogger(PaymentOutbox.class);
    private final JdbcTemplate jdbc;
    private final ObjectProvider<KafkaTemplate<String, String>> kafka;

    PaymentOutbox(@Qualifier("paymentJdbc") JdbcTemplate jdbc, ObjectProvider<KafkaTemplate<String, String>> kafka) {
        this.jdbc = jdbc;
        this.kafka = kafka;
    }

    void enqueue(String topic, BusEvent event) {
        Long id = jdbc.queryForObject("select coalesce(max(id), 0) + 1 from payment.outbox", Long.class);
        jdbc.update("insert into payment.outbox (id, event_id, topic, payload, sent) values (?, ?, ?, ?, false)",
                id, event.eventId(), topic, event.json());
    }

    @Scheduled(fixedDelay = 2000)
    void flush() {
        KafkaTemplate<String, String> template = kafka.getIfAvailable();
        if (template == null) {
            return;
        }
        List<Row> rows = jdbc.query(
                "select id, event_id, topic, payload from payment.outbox where sent = false order by id",
                (rs, n) -> new Row(rs.getLong("id"), rs.getString("event_id"), rs.getString("topic"), rs.getString("payload"))
        );
        for (Row row : rows) {
            try {
                template.send(row.topic, row.eventId, row.payload).get(2, TimeUnit.SECONDS);
                jdbc.update("update payment.outbox set sent = true where id = ?", row.id);
                log.info("Событие {} отправлено в {}", row.eventId, row.topic);
            } catch (Exception ex) {
                log.warn("Событие {} не ушло в Kafka: {}", row.eventId, ex.toString());
                break;
            }
        }
    }

    private record Row(long id, String eventId, String topic, String payload) {
    }
}
