package ledger.service;

import ledger.domain.Account;
import ledger.domain.AccountNotFoundException;
import ledger.domain.AccountType;
import ledger.domain.InvalidTransferException;
import ledger.domain.LedgerEntry;
import ledger.domain.TransferCommand;
import ledger.repository.AccountRepository;
import ledger.repository.LedgerEntryRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Service
public class AccountService {

    public static final Set<String> SUPPORTED_CURRENCIES = Set.of("USD", "EUR", "GBP");

    private final AccountRepository accounts;
    private final LedgerEntryRepository entries;
    private final TransferService transfers;
    private final Clock clock;

    public AccountService(AccountRepository accounts, LedgerEntryRepository entries,
                          TransferService transfers, Clock clock) {
        this.accounts = accounts;
        this.entries = entries;
        this.transfers = transfers;
        this.clock = clock;
    }

    @Transactional
    public Account open(String ownerName, String currency) {
        if (!SUPPORTED_CURRENCIES.contains(currency)) {
            throw new InvalidTransferException("Unsupported currency " + currency);
        }
        return accounts.save(Account.openCustomerAccount(ownerName.strip(), currency, clock.instant()));
    }

    @Transactional(readOnly = true)
    public Account get(UUID id) {
        return accounts.findById(id).orElseThrow(() -> new AccountNotFoundException(id));
    }

    @Transactional(readOnly = true)
    public List<Account> customerAccounts() {
        return accounts.findByTypeOrderByCreatedAtAsc(AccountType.CUSTOMER);
    }

    @Transactional(readOnly = true)
    public Page<LedgerEntry> statement(UUID accountId, int page, int size) {
        get(accountId);
        return entries.findByAccountIdOrderByCreatedAtDesc(accountId,
                PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100)));
    }

    /** A deposit is a transfer out of the currency's external funding account. */
    public TransferService.TransferResult deposit(UUID accountId, long amount, String idempotencyKey) {
        Account account = get(accountId);
        Account funding = accounts.findFirstByTypeAndCurrency(AccountType.SYSTEM, account.getCurrency())
                .orElseThrow(() -> new IllegalStateException("No funding account for " + account.getCurrency()));
        return transfers.transfer(idempotencyKey,
                new TransferCommand(funding.getId(), accountId, amount, account.getCurrency(), "Deposit"));
    }
}
