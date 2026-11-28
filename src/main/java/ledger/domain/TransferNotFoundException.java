package ledger.domain;

import java.util.UUID;

public class TransferNotFoundException extends NotFoundException {

    public TransferNotFoundException(UUID id) {
        super("Transfer " + id + " not found");
    }
}
