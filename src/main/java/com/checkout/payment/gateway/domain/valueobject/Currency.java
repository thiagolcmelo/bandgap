package com.checkout.payment.gateway.domain.valueobject;

import com.checkout.payment.gateway.domain.exception.InvalidPaymentException;
import java.util.Arrays;

/** The currencies the gateway accepts. */
public enum Currency {
  GBP,
  USD,
  EUR;

  public static Currency fromCode(String code) {
    return Arrays.stream(values())
        .filter(currency -> currency.name().equals(code))
        .findFirst()
        .orElseThrow(() -> new InvalidPaymentException("Unsupported currency"));
  }
}
