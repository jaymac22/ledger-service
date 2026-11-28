package ledger.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "transfer")
public class Transfer extends AbstractEntity {

    @Column(nullable = false, length = 100)
    private String idempotencyKey;

    @Column(nullable = false, length = 64)
    private String requestHash;

    @Column(nullable = false)
    private UUID sourceAccountId;

    @Column(nullable = false)
    private UUID destinationAccountId;

    @Column(nullable = false)
    private long amount;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(length = 140)
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private TransferStatus status;

    @Column(length = 200)
    private String failureReason;

    @Column(nullable = false)
    private Instant createdAt;

    protected Transfer() {
    }

    private Transfer(String idempotencyKey, String requestHash, TransferCommand command,
                     TransferStatus status, String failureReason, Instant createdAt) {
        super(UUID.randomUUID());
        this.idempotencyKey = idempotencyKey;
        this.requestHash = requestHash;
        this.sourceAccountId = command.sourceAccountId();
        this.destinationAccountId = command.destinationAccountId();
        this.amount = command.amount();
        this.currency = command.currency();
        this.description = command.description();
        this.status = status;
        this.failureReason = failureReason;
        this.createdAt = createdAt;
    }

    public static Transfer completed(String key, TransferCommand command, Instant now) {
        return new Transfer(key, command.fingerprint(), command, TransferStatus.COMPLETED, null, now);
    }

    public static Transfer rejected(String key, TransferCommand command, String reason, Instant now) {
        return new Transfer(key, command.fingerprint(), command, TransferStatus.REJECTED, reason, now);
    }

    public String getIdempotencyKey() { return idempotencyKey; }
    public String getRequestHash() { return requestHash; }
    public UUID getSourceAccountId() { return sourceAccountId; }
    public UUID getDestinationAccountId() { return destinationAccountId; }
    public long getAmount() { return amount; }
    public String getCurrency() { return currency; }
    public String getDescription() { return description; }
    public TransferStatus getStatus() { return status; }
    public String getFailureReason() { return failureReason; }
    public Instant getCreatedAt() { return createdAt; }
}
