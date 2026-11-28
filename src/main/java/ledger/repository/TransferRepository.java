package ledger.repository;

import ledger.domain.Transfer;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TransferRepository extends JpaRepository<Transfer, UUID> {

    Optional<Transfer> findByIdempotencyKey(String idempotencyKey);

    List<Transfer> findAllByOrderByCreatedAtDesc(Pageable pageable);

    @Query("""
            select t from Transfer t
            where t.sourceAccountId = :accountId or t.destinationAccountId = :accountId
            order by t.createdAt desc
            """)
    List<Transfer> findByAccount(@Param("accountId") UUID accountId, Pageable pageable);
}
