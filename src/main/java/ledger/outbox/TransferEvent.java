package ledger.outbox;

import java.time.Instant;
import java.util.UUID;

/** Payload published to Kafka for every transfer outcome. */
public record TransferEvent(
        UUID eventId,
        String eventType,
        UUID transferId,
        UUID sourceAccountId,
        UUID destinationAccountId,
        long amount,
        String currency,
        String status,
        String failureReason,
        Instant occurredAt) {

    public static final String COMPLETED = "TransferCompleted";
    public static final String REJECTED = "TransferRejected";
}
