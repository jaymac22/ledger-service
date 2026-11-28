package ledger.outbox;

import ledger.config.LedgerProperties;
import ledger.domain.OutboxEvent;
import ledger.repository.OutboxRepository;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Relays outbox rows to Kafka. Delivery is at-least-once: if the broker ack or the DB commit
 * fails, the batch is retried on the next poll. Consumers de-duplicate on {@code eventId}.
 */
@Component
public class OutboxPublisher {

    private static final Logger log = LoggerFactory.getLogger(OutboxPublisher.class);

    private final OutboxRepository outbox;
    private final KafkaTemplate<String, String> kafka;
    private final TransactionTemplate tx;
    private final LedgerProperties.Outbox config;
    private final Clock clock;

    public OutboxPublisher(OutboxRepository outbox, KafkaTemplate<String, String> kafka,
                           TransactionTemplate tx, LedgerProperties props, Clock clock,
                           MeterRegistry meters) {
        this.outbox = outbox;
        this.kafka = kafka;
        this.tx = tx;
        this.config = props.outbox();
        this.clock = clock;
        Gauge.builder("ledger.outbox.backlog", outbox, OutboxRepository::countByPublishedAtIsNull)
                .description("Outbox events not yet published to Kafka")
                .register(meters);
    }

    @Scheduled(fixedDelayString = "${ledger.outbox.poll-interval-ms}")
    public void publishPending() {
        try {
            Integer published;
            do {
                published = tx.execute(status -> publishBatch());
            } while (published != null && published == config.batchSize());
        } catch (RuntimeException e) {
            log.warn("Outbox relay failed, will retry on next poll: {}", e.getMessage());
        }
    }

    private int publishBatch() {
        List<OutboxEvent> batch = outbox.lockNextBatch(config.batchSize());
        for (OutboxEvent event : batch) {
            ProducerRecord<String, String> record = new ProducerRecord<>(
                    config.topic(), event.getAggregateId().toString(), event.getPayload());
            record.headers().add("event-type", event.getEventType().getBytes(StandardCharsets.UTF_8));
            record.headers().add("event-id", event.getId().toString().getBytes(StandardCharsets.UTF_8));
            await(kafka.send(record));
            event.markPublished(clock.instant());
        }
        return batch.size();
    }

    private static void await(java.util.concurrent.Future<?> future) {
        try {
            future.get(10, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while publishing", e);
        } catch (ExecutionException | TimeoutException e) {
            throw new IllegalStateException("Kafka publish failed", e);
        }
    }
}
