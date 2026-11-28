package ledger.service;

import ledger.repository.AccountRepository;
import ledger.repository.LedgerEntryRepository;
import ledger.repository.OutboxRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/** Verifies the two ledger invariants on demand. */
@Service
public class ReconciliationService {

    private final AccountRepository accounts;
    private final LedgerEntryRepository entries;
    private final OutboxRepository outbox;

    public ReconciliationService(AccountRepository accounts, LedgerEntryRepository entries, OutboxRepository outbox) {
        this.accounts = accounts;
        this.entries = entries;
        this.outbox = outbox;
    }

    public record CurrencyTotal(String currency, long total) {
    }

    public record Report(boolean balanced, List<CurrencyTotal> totals, long accountsWithDrift, long outboxBacklog) {
    }

    @Transactional(readOnly = true)
    public Report run() {
        // Invariant 1: money is only moved, never created, so every currency sums to zero.
        List<CurrencyTotal> totals = accounts.sumBalancesByCurrency().stream()
                .map(t -> new CurrencyTotal(t.getCurrency(), t.getTotal() == null ? 0 : t.getTotal()))
                .toList();
        // Invariant 2: each stored balance equals the net of its ledger entries.
        long drift = entries.countAccountsWithBalanceDrift();
        boolean balanced = drift == 0 && totals.stream().allMatch(t -> t.total() == 0);
        return new Report(balanced, totals, drift, outbox.countByPublishedAtIsNull());
    }
}
