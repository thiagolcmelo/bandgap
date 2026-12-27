package com.checkout.payment.gateway.domain.valueobject;

import com.checkout.payment.gateway.domain.exception.InvalidPaymentException;
import java.util.Objects;
import java.util.regex.Pattern;

/** The full card, needed only to ask the bank. It is never stored and never printed. */
public record CardDetails(String number, ExpiryDate expiry, String cvv) {

  private static final Pattern NUMBER = Pattern.compile("[0-9]{14,19}");
  private static final Pattern CVV = Pattern.compile("[0-9]{3,4}");

  public CardDetails {
    Objects.requireNonNull(expiry, "expiry");
    if (number == null || !NUMBER.matcher(number).matches()) {
      throw new InvalidPaymentException("Card number must be 14 to 19 digits");
    }
    if (cvv == null || !CVV.matcher(cvv).matches()) {
      throw new InvalidPaymentException("CVV must be 3 or 4 digits");
    }
  }

  public CardSummary summary() {
    return new CardSummary(number.substring(number.length() - 4), expiry);
  }

  @Override
  public String toString() {
    return "CardDetails[redacted]";
  }
}
