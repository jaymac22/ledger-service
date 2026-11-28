package ledger.domain;

/** The request is well-formed but violates a business rule (same account, currency mismatch, ...). */
public class InvalidTransferException extends RuntimeException {

    public InvalidTransferException(String message) {
        super(message);
    }
}
