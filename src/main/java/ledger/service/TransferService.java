package ledger.service;

import ledger.domain.Account;
import ledger.domain.AccountNotFoundException;
import ledger.domain.IdempotencyKeyReuseException;
import ledger.domain.InvalidTransferException;
import ledger.domain.LedgerEntry;
import ledger.domain.Transfer;
import ledger.domain.TransferCommand;
import ledger.domain.TransferNotFoundException;
import ledger.domain.TransferStatus;
import ledger.outbox.OutboxWriter;
import ledger.repository.AccountRepository;
import ledger.repository.LedgerEntryRepository;
import ledger.repository.TransferRepository;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Moves money between accounts with three guarantees:
 * <ol>
 *   <li><b>Atomicity</b>: balances, ledger entries, the transfer row and its outbox event commit together.</li>
 *   <li><b>Idempotency</b>: a retried request with the same key returns the original result and never moves money twice.</li>
 *   <li><b>No deadlocks</b>: both account rows are locked in ascending-id order.</li>
 * </ol>
 */
@Service
public class TransferService {

    private final AccountRepository accounts;
    private final TransferRepository transfers;
    private final LedgerEntryRepository entries;
    private final OutboxWriter outbox;
    private final TransactionTemplate tx;
    private final Clock clock;
    private final MeterRegistry meters;

    public TransferService(AccountRepository accounts, TransferRepository transfers,
                           LedgerEntryRepository entries, OutboxWriter outbox,
                           TransactionTemplate tx, Clock clock, MeterRegistry meters) {
        this.accounts = accounts;
        this.transfers = transfers;
        this.entries = entries;
        this.outbox = outbox;
        this.tx = tx;
        this.clock = clock;
        this.meters = meters;
    }

    public record TransferResult(Transfer transfer, boolean replayed) {
    }

    public TransferResult transfer(String idempotencyKey, TransferCommand command) {
        if (idempotencyKey == null || idempotencyKey.isBlank() || idempotencyKey.length() > 100) {
            throw new InvalidTransferException("Idempotency-Key must be 1-100 characters");
        }
        try {
            return tx.execute(status -> execute(idempotencyKey, command));
        } catch (DataIntegrityViolationException concurrentDuplicate) {
            // Another request with the same key committed between our lookup and our insert.
            // The unique constraint is the source of truth: return the winner's result.
            return tx.execute(status -> replay(idempotencyKey, command)
                    .orElseThrow(() -> concurrentDuplicate));
        }
    }

    private TransferResult execute(String key, TransferCommand command) {
        Optional<TransferResult> previous = replay(key, command);
        if (previous.isPresent()) {
            return previous.get();
        }

        LockedPair pair = lockInOrder(command.sourceAccountId(), command.destinationAccountId());
        Account source = pair.source();
        Account destination = pair.destination();

        if (!source.getCurrency().equals(command.currency())
                || !destination.getCurrency().equals(command.currency())) {
            throw new InvalidTransferException("Both accounts must be denominated in " + command.currency());
        }

        Instant now = clock.instant();
        if (!source.canCover(command.amount())) {
            Transfer rejected = transfers.saveAndFlush(Transfer.rejected(key, command, "INSUFFICIENT_FUNDS", now));
            outbox.recordTransferOutcome(rejected);
            meters.counter("ledger.transfers", "status", "rejected").increment();
            return new TransferResult(rejected, false);
        }

        // Flush the transfer row first so a duplicate key fails fast, before any balance changes.
        Transfer transfer = transfers.saveAndFlush(Transfer.completed(key, command, now));
        long sourceBalance = source.debit(command.amount());
        long destinationBalance = destination.credit(command.amount());
        entries.save(LedgerEntry.debit(transfer.getId(), source.getId(), command.amount(), sourceBalance, now));
        entries.save(LedgerEntry.credit(transfer.getId(), destination.getId(), command.amount(), destinationBalance, now));
        outbox.recordTransferOutcome(transfer);

        meters.counter("ledger.transfers", "status", "completed").increment();
        meters.summary("ledger.transfers.amount", "currency", command.currency()).record(command.amount());
        return new TransferResult(transfer, false);
    }

    private Optional<TransferResult> replay(String key, TransferCommand command) {
        return transfers.findByIdempotencyKey(key).map(existing -> {
            if (!existing.getRequestHash().equals(command.fingerprint())) {
                throw new IdempotencyKeyReuseException(
                        "Idempotency-Key '" + key + "' was already used with a different request");
            }
            return new TransferResult(existing, true);
        });
    }

    private record LockedPair(Account source, Account destination) {
    }

    private LockedPair lockInOrder(UUID sourceId, UUID destinationId) {
        boolean sourceFirst = sourceId.compareTo(destinationId) < 0;
        Account first = lock(sourceFirst ? sourceId : destinationId);
        Account second = lock(sourceFirst ? destinationId : sourceId);
        return sourceFirst ? new LockedPair(first, second) : new LockedPair(second, first);
    }

    private Account lock(UUID id) {
        return accounts.findByIdForUpdate(id).orElseThrow(() -> new AccountNotFoundException(id));
    }

    public TransferDetails get(UUID id) {
        return tx.execute(status -> {
            Transfer transfer = transfers.findById(id).orElseThrow(() -> new TransferNotFoundException(id));
            return new TransferDetails(transfer, entries.findByTransferId(id));
        });
    }

    public List<Transfer> recent(UUID accountId, int limit) {
        PageRequest page = PageRequest.of(0, Math.min(Math.max(limit, 1), 200));
        return accountId == null
                ? transfers.findAllByOrderByCreatedAtDesc(page)
                : transfers.findByAccount(accountId, page);
    }

    public record TransferDetails(Transfer transfer, List<LedgerEntry> entries) {
        public boolean completed() {
            return transfer.getStatus() == TransferStatus.COMPLETED;
        }
    }
}
