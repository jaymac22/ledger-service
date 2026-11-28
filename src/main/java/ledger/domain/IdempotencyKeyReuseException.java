package ledger.domain;

/** An Idempotency-Key was reused with a different request body. */
public class IdempotencyKeyReuseException extends RuntimeException {

    public IdempotencyKeyReuseException(String message) {
        super(message);
    }
}
