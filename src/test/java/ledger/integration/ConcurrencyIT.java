package ledger.integration;

import ledger.domain.Account;
import ledger.domain.TransferCommand;
import ledger.domain.TransferStatus;
import ledger.service.AccountService;
import ledger.service.ReconciliationService;
import ledger.service.TransferService;
import ledger.service.TransferService.TransferResult;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/** Hammers the ledger from many threads and checks that no money is created or lost. */
class ConcurrencyIT extends AbstractIntegrationTest {

    @Autowired
    AccountService accounts;
    @Autowired
    TransferService transfers;
    @Autowired
    ReconciliationService reconciliation;

    @Test
    void opposingConcurrentTransfersConserveMoneyAndNeverDeadlock() throws Exception {
        List<Account> ring = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            Account account = accounts.open("Ring " + i, "USD");
            accounts.deposit(account.getId(), 10_000, UUID.randomUUID().toString());
            ring.add(account);
        }

        Random random = new Random(7);
        List<Callable<TransferResult>> work = new ArrayList<>();
        for (int i = 0; i < 400; i++) {
            Account from = ring.get(random.nextInt(ring.size()));
            Account to = ring.get((ring.indexOf(from) + 1 + random.nextInt(ring.size() - 1)) % ring.size());
            long amount = 1 + random.nextInt(3_000);
            work.add(() -> transfers.transfer(UUID.randomUUID().toString(),
                    new TransferCommand(from.getId(), to.getId(), amount, "USD", null)));
        }

        try (ExecutorService pool = Executors.newFixedThreadPool(32)) {
            for (Future<TransferResult> f : pool.invokeAll(work)) {
                f.get(); // surfaces any deadlock or unexpected exception
            }
        }

        long total = ring.stream().mapToLong(a -> accounts.get(a.getId()).getBalance()).sum();
        assertThat(total).isEqualTo(40_000);
        ring.forEach(a -> assertThat(accounts.get(a.getId()).getBalance()).isNotNegative());

        ReconciliationService.Report report = reconciliation.run();
        assertThat(report.accountsWithDrift()).isZero();
        assertThat(report.balanced()).isTrue();
    }

    @Test
    void concurrentRequestsWithTheSameKeyProduceExactlyOneTransfer() throws Exception {
        Account from = accounts.open("Sender", "USD");
        Account to = accounts.open("Receiver", "USD");
        accounts.deposit(from.getId(), 5_000, UUID.randomUUID().toString());

        String key = UUID.randomUUID().toString();
        TransferCommand command = new TransferCommand(from.getId(), to.getId(), 1_000, "USD", "once");
        List<Callable<TransferResult>> work = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            work.add(() -> transfers.transfer(key, command));
        }

        List<TransferResult> results = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(20)) {
            for (Future<TransferResult> f : pool.invokeAll(work)) {
                results.add(f.get());
            }
        }

        Set<UUID> ids = results.stream().map(r -> r.transfer().getId()).collect(Collectors.toSet());
        assertThat(ids).hasSize(1);
        assertThat(results).allMatch(r -> r.transfer().getStatus() == TransferStatus.COMPLETED);
        assertThat(results.stream().filter(r -> !r.replayed()).count()).isEqualTo(1);
        assertThat(accounts.get(from.getId()).getBalance()).isEqualTo(4_000);
        assertThat(accounts.get(to.getId()).getBalance()).isEqualTo(1_000);
    }
}
