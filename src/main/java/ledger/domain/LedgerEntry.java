package ledger.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** One side of a double-entry posting. Every completed transfer produces exactly one DEBIT and one CREDIT. */
@Entity
@Table(name = "ledger_entry")
public class LedgerEntry extends AbstractEntity {

    public enum Direction { DEBIT, CREDIT }

    @Column(nullable = false)
    private UUID transferId;

    @Column(nullable = false)
    private UUID accountId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 6)
    private Direction direction;

    @Column(nullable = false)
    private long amount;

    @Column(nullable = false)
    private long balanceAfter;

    @Column(nullable = false)
    private Instant createdAt;

    protected LedgerEntry() {
    }

    private LedgerEntry(UUID transferId, UUID accountId, Direction direction, long amount,
                        long balanceAfter, Instant createdAt) {
        super(UUID.randomUUID());
        this.transferId = transferId;
        this.accountId = accountId;
        this.direction = direction;
        this.amount = amount;
        this.balanceAfter = balanceAfter;
        this.createdAt = createdAt;
    }

    public static LedgerEntry debit(UUID transferId, UUID accountId, long amount, long balanceAfter, Instant now) {
        return new LedgerEntry(transferId, accountId, Direction.DEBIT, amount, balanceAfter, now);
    }

    public static LedgerEntry credit(UUID transferId, UUID accountId, long amount, long balanceAfter, Instant now) {
        return new LedgerEntry(transferId, accountId, Direction.CREDIT, amount, balanceAfter, now);
    }

    public UUID getTransferId() { return transferId; }
    public UUID getAccountId() { return accountId; }
    public Direction getDirection() { return direction; }
    public long getAmount() { return amount; }
    public long getBalanceAfter() { return balanceAfter; }
    public Instant getCreatedAt() { return createdAt; }
}
