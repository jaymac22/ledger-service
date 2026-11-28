package ledger.domain;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Objects;
import java.util.UUID;

/** A request to move {@code amount} minor units from one account to another. */
public record TransferCommand(
        UUID sourceAccountId,
        UUID destinationAccountId,
        long amount,
        String currency,
        String description) {

    public TransferCommand {
        Objects.requireNonNull(sourceAccountId, "sourceAccountId");
        Objects.requireNonNull(destinationAccountId, "destinationAccountId");
        Objects.requireNonNull(currency, "currency");
        if (amount <= 0) {
            throw new InvalidTransferException("Amount must be greater than zero");
        }
        if (sourceAccountId.equals(destinationAccountId)) {
            throw new InvalidTransferException("Source and destination accounts must differ");
        }
    }

    /**
     * Stable SHA-256 fingerprint of the request body. Used to detect an idempotency key
     * being reused with a different payload.
     */
    public String fingerprint() {
        String canonical = String.join("|",
                sourceAccountId.toString(),
                destinationAccountId.toString(),
                Long.toString(amount),
                currency,
                description == null ? "" : description);
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(canonical.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
