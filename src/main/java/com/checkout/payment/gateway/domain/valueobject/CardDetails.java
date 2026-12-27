package com.checkout.payment.gateway.domain.valueobject;

import java.util.Objects;

/** The full card, needed only to ask the bank. It is never stored and never printed. */
public record CardDetails(CardNumber number, ExpiryDate expiry, Cvv cvv) {

  public CardDetails {
    Objects.requireNonNull(number, "number");
    Objects.requireNonNull(expiry, "expiry");
    Objects.requireNonNull(cvv, "cvv");
  }

  public CardSummary summary() {
    return new CardSummary(number.lastFour(), expiry);
  }

  @Override
  public String toString() {
    return "CardDetails[redacted]";
  }
}
