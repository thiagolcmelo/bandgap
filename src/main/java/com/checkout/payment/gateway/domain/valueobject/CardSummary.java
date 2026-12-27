package com.checkout.payment.gateway.domain.valueobject;

import com.checkout.payment.gateway.domain.exception.InvalidPaymentException;
import java.util.Objects;

/** What may be kept about a card. The last four digits are text, so "0012" stays "0012". */
public record CardSummary(String lastFour, ExpiryDate expiry) {

  public CardSummary {
    Objects.requireNonNull(expiry, "expiry");
    if (lastFour == null || !lastFour.matches("[0-9]{4}")) {
      throw new InvalidPaymentException("Last four must be 4 digits");
    }
  }
}
