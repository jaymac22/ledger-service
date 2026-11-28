package ledger.web;

import ledger.domain.Account;
import ledger.domain.LedgerEntry;
import ledger.domain.Transfer;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** API request/response records. All amounts are integers in minor units (e.g. cents). */
public final class Dtos {

    private Dtos() {
    }

    public record OpenAccountRequest(
            @NotBlank @Size(max = 120) String ownerName,
            @NotNull @Pattern(regexp = "[A-Z]{3}") String currency) {
    }

    public record DepositRequest(@Positive long amount) {
    }

    public record TransferRequest(
            @NotNull UUID sourceAccountId,
            @NotNull UUID destinationAccountId,
            @Positive long amount,
            @NotNull @Pattern(regexp = "[A-Z]{3}") String currency,
            @Size(max = 140) String description) {
    }

    public record AccountResponse(UUID id, String ownerName, String currency, String type,
                                  long balance, Instant createdAt) {
        static AccountResponse of(Account a) {
            return new AccountResponse(a.getId(), a.getOwnerName(), a.getCurrency(), a.getType().name(),
                    a.getBalance(), a.getCreatedAt());
        }
    }

    public record EntryResponse(UUID id, UUID transferId, UUID accountId, String direction,
                                long amount, long balanceAfter, Instant createdAt) {
        static EntryResponse of(LedgerEntry e) {
            return new EntryResponse(e.getId(), e.getTransferId(), e.getAccountId(), e.getDirection().name(),
                    e.getAmount(), e.getBalanceAfter(), e.getCreatedAt());
        }
    }

    public record TransferResponse(UUID id, UUID sourceAccountId, UUID destinationAccountId, long amount,
                                   String currency, String description, String status, String failureReason,
                                   Instant createdAt, List<EntryResponse> entries) {
        static TransferResponse of(Transfer t, List<LedgerEntry> entries) {
            return new TransferResponse(t.getId(), t.getSourceAccountId(), t.getDestinationAccountId(),
                    t.getAmount(), t.getCurrency(), t.getDescription(), t.getStatus().name(),
                    t.getFailureReason(), t.getCreatedAt(),
                    entries.stream().map(EntryResponse::of).toList());
        }
    }

    public record PageResponse<T>(List<T> content, int page, int size, long totalElements) {
    }
}
