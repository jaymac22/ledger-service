package ledger.domain;

import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AccountTest {

    private final Account account = Account.openCustomerAccount("Test", "USD", Instant.EPOCH);

    @Test
    void creditAndDebitReturnTheRunningBalance() {
        assertThat(account.credit(1_000)).isEqualTo(1_000);
        assertThat(account.debit(400)).isEqualTo(600);
        assertThat(account.getBalance()).isEqualTo(600);
    }

    @Test
    void customerAccountsCannotBeOverdrawn() {
        account.credit(100);
        assertThat(account.canCover(101)).isFalse();
        assertThatThrownBy(() -> account.debit(101)).isInstanceOf(IllegalStateException.class);
        assertThat(account.getBalance()).isEqualTo(100);
    }

    @Test
    void amountsMustBePositive() {
        assertThatThrownBy(() -> account.credit(0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> account.debit(-5)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void overflowIsDetectedRatherThanWrappingAround() {
        account.credit(Long.MAX_VALUE);
        assertThatThrownBy(() -> account.credit(1)).isInstanceOf(ArithmeticException.class);
    }
}
