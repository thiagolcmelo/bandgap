package com.checkout.payment.gateway.domain.valueobject;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.checkout.payment.gateway.domain.exception.InvalidPaymentException;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class CvvTest {

  @ParameterizedTest
  @ValueSource(strings = {"012", "1234"})
  void given3Or4Digits_whenCreated_thenItIsAcceptedAndNeverPrinted(String digits) {
    Cvv cvv = new Cvv(digits);

    assertThat(cvv.value()).isEqualTo(digits);
    assertThat(cvv.toString()).doesNotContain(digits);
  }

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(strings = {"12", "12345", "12a", " 123"})
  void givenAnythingElse_whenCreated_thenItIsRefused(String value) {
    assertThatThrownBy(() -> new Cvv(value)).isInstanceOf(InvalidPaymentException.class);
  }
}
