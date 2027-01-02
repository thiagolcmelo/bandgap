package com.checkout.payment.gateway.infrastructure;

import static com.checkout.payment.gateway.fixtures.TestCards.AUTHORIZED_NUMBER;
import static com.checkout.payment.gateway.fixtures.TestCards.CVV;
import static com.checkout.payment.gateway.fixtures.TestCards.UNANSWERED_NUMBER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.checkout.payment.gateway.application.port.PaymentDetailsFingerprint;
import com.checkout.payment.gateway.domain.valueobject.CardDetails;
import com.checkout.payment.gateway.domain.valueobject.CardNumber;
import com.checkout.payment.gateway.domain.valueobject.Currency;
import com.checkout.payment.gateway.domain.valueobject.Cvv;
import com.checkout.payment.gateway.domain.valueobject.ExpiryDate;
import com.checkout.payment.gateway.domain.valueobject.Money;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class HmacPaymentDetailsFingerprinterTest {

  private static final String OTHER_CVV = "123";
  private static final String SECRET = "dGhpcyBpcyBub3QgYSBzZWNyZXQsIG9ubHkgYSB0ZXN0";

  private final HmacPaymentDetailsFingerprinter fingerprinter =
      HmacPaymentDetailsFingerprinter.withRandomSecret();

  @ParameterizedTest
  @CsvSource({CVV, OTHER_CVV})
  void fingerprintIgnoresTheCvv(String cvv) {
    assertThat(fingerprint(AUTHORIZED_NUMBER, 1, 2030, cvv, 100, Currency.GBP))
        .isEqualTo(original());
  }

  @ParameterizedTest
  @CsvSource({
    UNANSWERED_NUMBER + ", 1, 2030, 100, GBP",
    AUTHORIZED_NUMBER + ", 2, 2030, 100, GBP",
    AUTHORIZED_NUMBER + ", 1, 2031, 100, GBP",
    AUTHORIZED_NUMBER + ", 1, 2030, 101, GBP",
    AUTHORIZED_NUMBER + ", 1, 2030, 100, USD",
  })
  void anyOtherFieldChangesTheFingerprint(
      String number, int month, int year, long amount, Currency currency) {
    assertThat(fingerprint(number, month, year, CVV, amount, currency)).isNotEqualTo(original());
  }

  /** Without a separator, month 1 of 12030 and month 11 of 2030 would both read "112030". */
  @Test
  void digitsMovedBetweenFieldsChangeTheFingerprint() {
    assertThat(fingerprint(AUTHORIZED_NUMBER, 1, 12030, CVV, 100, Currency.GBP))
        .isNotEqualTo(fingerprint(AUTHORIZED_NUMBER, 11, 2030, CVV, 100, Currency.GBP));
  }

  @Test
  void anotherSecretChangesTheFingerprint() {
    CardDetails card = card(AUTHORIZED_NUMBER, 1, 2030, CVV);
    Money money = new Money(100, Currency.GBP);

    assertThat(HmacPaymentDetailsFingerprinter.withRandomSecret().fingerprint(card, money))
        .isNotEqualTo(fingerprinter.fingerprint(card, money));
  }

  /** As after a restart: another instance, with the secret from the configuration. */
  @Test
  void sameSecretGivesTheSameFingerprint() {
    CardDetails card = card(AUTHORIZED_NUMBER, 1, 2030, CVV);
    Money money = new Money(100, Currency.GBP);

    PaymentDetailsFingerprint before =
        HmacPaymentDetailsFingerprinter.withSecret(SECRET).fingerprint(card, money);
    PaymentDetailsFingerprint after =
        HmacPaymentDetailsFingerprinter.withSecret(SECRET).fingerprint(card, money);

    assertThat(after).isEqualTo(before);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {"", "dG9vIHNob3J0", "not in Base64, although it is long enough to be one"})
  void weakOrUnreadableSecretIsRefusedWithoutQuotingIt(String secret) {
    assertThatThrownBy(() -> HmacPaymentDetailsFingerprinter.withSecret(secret))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("The fingerprint secret must be at least 32 bytes in Base64");
  }

  @Test
  void fingerprintIsNeverPrinted() {
    assertThat(original().toString()).doesNotContain(original().value());
  }

  private PaymentDetailsFingerprint original() {
    return fingerprint(AUTHORIZED_NUMBER, 1, 2030, CVV, 100, Currency.GBP);
  }

  private PaymentDetailsFingerprint fingerprint(
      String number, int month, int year, String cvv, long amount, Currency currency) {
    return fingerprinter.fingerprint(card(number, month, year, cvv), new Money(amount, currency));
  }

  private static CardDetails card(String number, int month, int year, String cvv) {
    return new CardDetails(new CardNumber(number), new ExpiryDate(month, year), new Cvv(cvv));
  }
}
