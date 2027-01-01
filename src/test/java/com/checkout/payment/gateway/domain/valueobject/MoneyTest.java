package com.checkout.payment.gateway.domain.valueobject;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.checkout.payment.gateway.domain.exception.InvalidPaymentException;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class MoneyTest {

  @ParameterizedTest
  @ValueSource(longs = {1, 1050, Long.MAX_VALUE})
  void positiveAmountIsAccepted(long amount) {
    assertThat(new Money(amount, Currency.GBP).amount()).isEqualTo(amount);
  }

  @ParameterizedTest
  @ValueSource(longs = {0, -1, Long.MIN_VALUE})
  void zeroOrNegativeAmountIsRefused(long amount) {
    assertThatThrownBy(() -> new Money(amount, Currency.GBP))
        .isInstanceOf(InvalidPaymentException.class);
  }
}
