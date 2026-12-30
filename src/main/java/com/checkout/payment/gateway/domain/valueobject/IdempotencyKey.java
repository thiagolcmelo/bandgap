package com.checkout.payment.gateway.domain.valueobject;

import com.checkout.payment.gateway.domain.exception.InvalidPaymentException;
import java.util.regex.Pattern;

/** The merchant's own name for one payment, so that sending it again can't charge twice. */
public record IdempotencyKey(String value) {

  /** Space to tilde are the printable ASCII characters. */
  private static final Pattern FORMAT = Pattern.compile("[ -~]{1,255}");

  public IdempotencyKey {
    if (value == null || value.isBlank() || !FORMAT.matcher(value).matches()) {
      throw new InvalidPaymentException(
          "Idempotency key must be 1 to 255 printable ASCII characters");
    }
  }
}
