package com.checkout.payment.gateway.domain.valueobject;

import com.checkout.payment.gateway.domain.exception.InvalidPaymentException;
import java.util.regex.Pattern;

/** The card's security code. It is never stored and never printed. */
public record Cvv(String value) {

  private static final Pattern FORMAT = Pattern.compile("[0-9]{3,4}");

  public Cvv {
    if (value == null || !FORMAT.matcher(value).matches()) {
      throw new InvalidPaymentException("CVV must be 3 or 4 digits");
    }
  }

  @Override
  public String toString() {
    return "Cvv[redacted]";
  }
}
