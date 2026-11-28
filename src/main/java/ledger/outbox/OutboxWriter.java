package ledger.outbox;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import ledger.domain.OutboxEvent;
import ledger.domain.Transfer;
import ledger.domain.TransferStatus;
import ledger.repository.OutboxRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/** Records domain events in the outbox table as part of the caller's transaction. */
@Component
public class OutboxWriter {

    private final OutboxRepository outbox;
    private final ObjectMapper objectMapper;

    public OutboxWriter(OutboxRepository outbox, ObjectMapper objectMapper) {
        this.outbox = outbox;
        this.objectMapper = objectMapper;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void recordTransferOutcome(Transfer transfer) {
        String type = transfer.getStatus() == TransferStatus.COMPLETED
                ? TransferEvent.COMPLETED
                : TransferEvent.REJECTED;
        UUID eventId = UUID.randomUUID();
        TransferEvent event = new TransferEvent(
                eventId, type, transfer.getId(),
                transfer.getSourceAccountId(), transfer.getDestinationAccountId(),
                transfer.getAmount(), transfer.getCurrency(),
                transfer.getStatus().name(), transfer.getFailureReason(),
                transfer.getCreatedAt());
        outbox.save(new OutboxEvent(eventId, "Transfer", transfer.getId(), type,
                toJson(event), transfer.getCreatedAt()));
    }

    private String toJson(TransferEvent event) {
        try {
            return objectMapper.writeValueAsString(event);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not serialise " + event, e);
        }
    }
}
