package ledger.repository;

import ledger.domain.Account;
import ledger.domain.AccountType;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AccountRepository extends JpaRepository<Account, UUID> {

    /** SELECT ... FOR UPDATE. Callers must lock accounts in a consistent order to avoid deadlocks. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Account a where a.id = :id")
    Optional<Account> findByIdForUpdate(@Param("id") UUID id);

    Optional<Account> findFirstByTypeAndCurrency(AccountType type, String currency);

    List<Account> findByTypeOrderByCreatedAtAsc(AccountType type);

    @Query("select a.currency as currency, sum(a.balance) as total from Account a group by a.currency order by a.currency")
    List<CurrencyTotal> sumBalancesByCurrency();

    interface CurrencyTotal {
        String getCurrency();
        Long getTotal();
    }
}
