package com.checkout.payment.gateway.domain.valueobject;

import static com.checkout.payment.gateway.fixtures.TestCards.CVV;
import static com.checkout.payment.gateway.fixtures.TestCards.LEADING_ZEROS_NUMBER;
import static com.checkout.payment.gateway.fixtures.TestCards.VALID_EXPIRY;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class CardDetailsTest {

  private final CardDetails card =
      new CardDetails(
          new CardNumber(LEADING_ZEROS_NUMBER),
          new ExpiryDate(VALID_EXPIRY.getMonthValue(), VALID_EXPIRY.getYear()),
          new Cvv(CVV));

  @Test
  void givenACard_whenPrinted_thenNeitherNumberNorCvvAppears() {
    assertThat(card.toString()).doesNotContain(LEADING_ZEROS_NUMBER, CVV);
  }

  @Test
  void givenACardEndingIn0012_whenSummarised_thenTheLeadingZerosAreKept() {
    assertThat(card.summary().lastFour()).isEqualTo("0012");
  }
}
