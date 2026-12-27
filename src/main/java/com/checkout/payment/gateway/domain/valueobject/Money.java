package com.checkout.payment.gateway.domain.valueobject;

import com.checkout.payment.gateway.domain.exception.InvalidPaymentException;
import java.util.Objects;

/** An amount in the currency's minor unit, e.g. 1050 is 10.50 USD. */
public record Money(long amount, Currency currency) {

  public Money {
    Objects.requireNonNull(currency, "currency");
    if (amount <= 0) {
      throw new InvalidPaymentException("Amount must be positive");
    }
  }
}
