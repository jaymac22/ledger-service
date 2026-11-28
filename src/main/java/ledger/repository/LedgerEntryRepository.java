package ledger.repository;

import ledger.domain.LedgerEntry;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.UUID;

public interface LedgerEntryRepository extends JpaRepository<LedgerEntry, UUID> {

    Page<LedgerEntry> findByAccountIdOrderByCreatedAtDesc(UUID accountId, Pageable pageable);

    List<LedgerEntry> findByTransferId(UUID transferId);

    /**
     * Number of accounts whose stored balance disagrees with the sum of their ledger entries.
     * Should always be zero; exposed via the reconciliation endpoint.
     */
    @Query(value = """
            select count(*) from account a
            left join (
                select account_id,
                       sum(case when direction = 'CREDIT' then amount else -amount end) as net
                from ledger_entry
                group by account_id
            ) e on e.account_id = a.id
            where a.balance <> coalesce(e.net, 0)
            """, nativeQuery = true)
    long countAccountsWithBalanceDrift();
}
