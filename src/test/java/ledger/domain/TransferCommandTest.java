package ledger.domain;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TransferCommandTest {

    private final UUID a = UUID.randomUUID();
    private final UUID b = UUID.randomUUID();

    @Test
    void fingerprintIsStableForIdenticalRequests() {
        assertThat(new TransferCommand(a, b, 500, "USD", "rent").fingerprint())
                .isEqualTo(new TransferCommand(a, b, 500, "USD", "rent").fingerprint())
                .hasSize(64);
    }

    @Test
    void fingerprintChangesWhenAnyFieldChanges() {
        String base = new TransferCommand(a, b, 500, "USD", "rent").fingerprint();
        assertThat(new TransferCommand(a, b, 501, "USD", "rent").fingerprint()).isNotEqualTo(base);
        assertThat(new TransferCommand(b, a, 500, "USD", "rent").fingerprint()).isNotEqualTo(base);
        assertThat(new TransferCommand(a, b, 500, "EUR", "rent").fingerprint()).isNotEqualTo(base);
        assertThat(new TransferCommand(a, b, 500, "USD", null).fingerprint()).isNotEqualTo(base);
    }

    @Test
    void rejectsSelfTransfersAndNonPositiveAmounts() {
        assertThatThrownBy(() -> new TransferCommand(a, a, 1, "USD", null))
                .isInstanceOf(InvalidTransferException.class);
        assertThatThrownBy(() -> new TransferCommand(a, b, 0, "USD", null))
                .isInstanceOf(InvalidTransferException.class);
    }
}
