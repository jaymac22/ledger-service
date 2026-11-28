package ledger.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "account")
public class Account extends AbstractEntity {

    @Column(nullable = false, length = 120)
    private String ownerName;

    @Column(nullable = false, length = 3)
    private String currency;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private AccountType type;

    @Column(nullable = false)
    private long balance;

    @Version
    private long version;

    @Column(nullable = false)
    private Instant createdAt;

    protected Account() {
    }

    private Account(UUID id, String ownerName, String currency, AccountType type, Instant createdAt) {
        super(id);
        this.ownerName = ownerName;
        this.currency = currency;
        this.type = type;
        this.createdAt = createdAt;
    }

    public static Account openCustomerAccount(String ownerName, String currency, Instant now) {
        return new Account(UUID.randomUUID(), ownerName, currency, AccountType.CUSTOMER, now);
    }

    /** System accounts represent money entering/leaving the ledger and may carry a negative balance. */
    public boolean mayGoNegative() {
        return type == AccountType.SYSTEM;
    }

    public boolean canCover(long amount) {
        return mayGoNegative() || balance >= amount;
    }

    /** @return balance after the debit */
    public long debit(long amount) {
        requirePositive(amount);
        if (!canCover(amount)) {
            throw new IllegalStateException("Account " + getId() + " cannot cover " + amount);
        }
        balance = Math.subtractExact(balance, amount);
        return balance;
    }

    /** @return balance after the credit */
    public long credit(long amount) {
        requirePositive(amount);
        balance = Math.addExact(balance, amount);
        return balance;
    }

    private static void requirePositive(long amount) {
        if (amount <= 0) {
            throw new IllegalArgumentException("Amount must be positive: " + amount);
        }
    }

    public String getOwnerName() { return ownerName; }
    public String getCurrency() { return currency; }
    public AccountType getType() { return type; }
    public long getBalance() { return balance; }
    public Instant getCreatedAt() { return createdAt; }
}
