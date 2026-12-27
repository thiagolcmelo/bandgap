package com.checkout.payment.gateway.domain.valueobject;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.checkout.payment.gateway.domain.exception.InvalidPaymentException;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class CardNumberTest {

  @ParameterizedTest
  @ValueSource(strings = {"22224053432488", "2222405343248877", "2222405343248877123"})
  void given14To19Digits_whenCreated_thenItIsAcceptedAndNeverPrinted(String digits) {
    CardNumber number = new CardNumber(digits);

    assertThat(number.value()).isEqualTo(digits);
    assertThat(number.toString()).doesNotContain(digits);
  }

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(
      strings = {
        "2222405343248", // 13 digits
        "22224053432488771234", // 20 digits
        "2222 4053 4324 8877",
        "222240534324887a"
      })
  void givenAnythingElse_whenCreated_thenItIsRefused(String value) {
    assertThatThrownBy(() -> new CardNumber(value)).isInstanceOf(InvalidPaymentException.class);
  }
}
