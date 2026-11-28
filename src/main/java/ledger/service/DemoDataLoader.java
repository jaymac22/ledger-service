package ledger.service;

import ledger.domain.Account;
import ledger.domain.TransferCommand;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Random;

/** Seeds a few accounts and a realistic transfer history. Enabled with SPRING_PROFILES_ACTIVE=demo. */
@Component
@Profile("demo")
public class DemoDataLoader implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoDataLoader.class);

    private final AccountService accounts;
    private final TransferService transfers;

    public DemoDataLoader(AccountService accounts, TransferService transfers) {
        this.accounts = accounts;
        this.transfers = transfers;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!accounts.customerAccounts().isEmpty()) {
            return;
        }
        List<Account> people = List.of(
                accounts.open("Ava Martinez", "USD"),
                accounts.open("Noah Chen", "USD"),
                accounts.open("Maya Okafor", "USD"),
                accounts.open("Liam Patel", "USD"),
                accounts.open("Sofia Rossi", "EUR"));

        Random random = new Random(42);
        for (Account account : people) {
            accounts.deposit(account.getId(), 50_000 + random.nextInt(250_000), "seed-deposit-" + account.getId());
        }
        List<Account> usd = people.stream().filter(a -> a.getCurrency().equals("USD")).toList();
        for (int i = 0; i < 60; i++) {
            Account from = usd.get(random.nextInt(usd.size()));
            Account to = usd.get(random.nextInt(usd.size()));
            if (from.equals(to)) continue;
            long amount = 500 + random.nextInt(i % 9 == 0 ? 400_000 : 40_000); // some will bounce
            transfers.transfer("seed-transfer-" + i,
                    new TransferCommand(from.getId(), to.getId(), amount, "USD", "Demo payment #" + i));
        }
        log.info("Demo data loaded: {} accounts", people.size());
    }
}
