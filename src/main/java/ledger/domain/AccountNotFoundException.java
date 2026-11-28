package ledger.domain;

import java.util.UUID;

public class AccountNotFoundException extends NotFoundException {

    public AccountNotFoundException(UUID id) {
        super("Account " + id + " not found");
    }
}
