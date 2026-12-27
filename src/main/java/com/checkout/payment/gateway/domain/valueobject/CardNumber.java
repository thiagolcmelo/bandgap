package com.checkout.payment.gateway.domain.valueobject;

import com.checkout.payment.gateway.domain.exception.InvalidPaymentException;
import java.util.regex.Pattern;

/** The full card number. It is never stored and never printed. */
public record CardNumber(String value) {

  private static final Pattern FORMAT = Pattern.compile("[0-9]{14,19}");

  public CardNumber {
    if (value == null || !FORMAT.matcher(value).matches()) {
      throw new InvalidPaymentException("Card number must be 14 to 19 digits");
    }
  }

  public String lastFour() {
    return value.substring(value.length() - 4);
  }

  @Override
  public String toString() {
    return "CardNumber[redacted]";
  }
}
