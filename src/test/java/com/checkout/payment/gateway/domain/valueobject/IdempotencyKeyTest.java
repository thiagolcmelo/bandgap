package com.checkout.payment.gateway.domain.valueobject;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.checkout.payment.gateway.domain.exception.InvalidPaymentException;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;

class IdempotencyKeyTest {

  private static final int LONGEST = 255;

  @ParameterizedTest
  @MethodSource("validKeys")
  void givenPrintableAscii_whenCreated_thenItIsKeptAsSent(String value) {
    assertThat(new IdempotencyKey(value).value()).isEqualTo(value);
  }

  static Stream<String> validKeys() {
    return Stream.of("1", "order-1001", "order 1001", "!~", "a".repeat(LONGEST));
  }

  @ParameterizedTest
  @NullAndEmptySource
  @MethodSource("invalidKeys")
  void givenAnythingElse_whenCreated_thenItIsRefused(String value) {
    assertThatThrownBy(() -> new IdempotencyKey(value)).isInstanceOf(InvalidPaymentException.class);
  }

  static Stream<String> invalidKeys() {
    return Stream.of(
        " ", "   ", "a".repeat(LONGEST + 1), "tab\there", "line\nbreak", "café", "\u007f");
  }
}
