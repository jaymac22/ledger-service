package ledger.integration;

import ledger.web.Dtos.AccountResponse;
import ledger.web.Dtos.DepositRequest;
import ledger.web.Dtos.OpenAccountRequest;
import ledger.web.Dtos.TransferRequest;
import ledger.web.Dtos.TransferResponse;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class TransferApiIT extends AbstractIntegrationTest {

    @Autowired
    TestRestTemplate http;

    @Test
    void transferMovesMoneyAndWritesBalancedEntries() {
        AccountResponse alice = openFunded("Alice", 10_000);
        AccountResponse bob = openFunded("Bob", 0);

        ResponseEntity<TransferResponse> response = transfer(UUID.randomUUID().toString(),
                new TransferRequest(alice.id(), bob.id(), 2_500, "USD", "dinner"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        TransferResponse body = response.getBody();
        assertThat(body.status()).isEqualTo("COMPLETED");
        assertThat(body.entries()).hasSize(2);
        assertThat(body.entries()).extracting("direction").containsExactlyInAnyOrder("DEBIT", "CREDIT");
        assertThat(balance(alice)).isEqualTo(7_500);
        assertThat(balance(bob)).isEqualTo(2_500);
    }

    @Test
    void retryWithSameKeyReturnsOriginalResultWithoutMovingMoneyTwice() {
        AccountResponse alice = openFunded("Alice", 10_000);
        AccountResponse bob = openFunded("Bob", 0);
        String key = UUID.randomUUID().toString();
        TransferRequest request = new TransferRequest(alice.id(), bob.id(), 1_000, "USD", null);

        ResponseEntity<TransferResponse> first = transfer(key, request);
        ResponseEntity<TransferResponse> retry = transfer(key, request);

        assertThat(first.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(retry.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(retry.getHeaders().getFirst("Idempotent-Replayed")).isEqualTo("true");
        assertThat(retry.getBody().id()).isEqualTo(first.getBody().id());
        assertThat(balance(alice)).isEqualTo(9_000);
    }

    @Test
    void reusingAKeyWithADifferentBodyIsAConflict() {
        AccountResponse alice = openFunded("Alice", 10_000);
        AccountResponse bob = openFunded("Bob", 0);
        String key = UUID.randomUUID().toString();

        transfer(key, new TransferRequest(alice.id(), bob.id(), 1_000, "USD", null));
        ResponseEntity<String> conflict = http.postForEntity("/api/transfers",
                withKey(key, new TransferRequest(alice.id(), bob.id(), 9_999, "USD", null)), String.class);

        assertThat(conflict.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(balance(alice)).isEqualTo(9_000);
    }

    @Test
    void insufficientFundsIsRejectedRecordedAndLeavesBalancesUntouched() {
        AccountResponse alice = openFunded("Alice", 500);
        AccountResponse bob = openFunded("Bob", 0);

        ResponseEntity<TransferResponse> response = transfer(UUID.randomUUID().toString(),
                new TransferRequest(alice.id(), bob.id(), 501, "USD", null));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
        assertThat(response.getBody().status()).isEqualTo("REJECTED");
        assertThat(response.getBody().failureReason()).isEqualTo("INSUFFICIENT_FUNDS");
        assertThat(response.getBody().entries()).isEmpty();
        assertThat(balance(alice)).isEqualTo(500);
        assertThat(balance(bob)).isZero();
    }

    @Test
    void crossCurrencyTransfersAreRefused() {
        AccountResponse usd = openFunded("Alice", 1_000);
        AccountResponse eur = http.postForEntity("/api/accounts",
                new OpenAccountRequest("Élise", "EUR"), AccountResponse.class).getBody();

        ResponseEntity<String> response = http.postForEntity("/api/transfers",
                withKey(UUID.randomUUID().toString(), new TransferRequest(usd.id(), eur.id(), 100, "USD", null)),
                String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void missingIdempotencyKeyIsABadRequest() {
        AccountResponse alice = openFunded("Alice", 1_000);
        AccountResponse bob = openFunded("Bob", 0);
        ResponseEntity<String> response = http.postForEntity("/api/transfers",
                new TransferRequest(alice.id(), bob.id(), 100, "USD", null), String.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    private AccountResponse openFunded(String name, long amount) {
        AccountResponse account = http.postForEntity("/api/accounts",
                new OpenAccountRequest(name, "USD"), AccountResponse.class).getBody();
        if (amount > 0) {
            ResponseEntity<TransferResponse> deposit = http.postForEntity(
                    "/api/accounts/" + account.id() + "/deposits",
                    withKey(UUID.randomUUID().toString(), new DepositRequest(amount)), TransferResponse.class);
            assertThat(deposit.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        }
        return account;
    }

    private long balance(AccountResponse account) {
        return http.getForObject("/api/accounts/" + account.id(), AccountResponse.class).balance();
    }

    private ResponseEntity<TransferResponse> transfer(String key, TransferRequest request) {
        return http.postForEntity("/api/transfers", withKey(key, request), TransferResponse.class);
    }

    private static <T> HttpEntity<T> withKey(String key, T body) {
        HttpHeaders headers = new HttpHeaders();
        headers.set("Idempotency-Key", key);
        return new HttpEntity<>(body, headers);
    }
}
