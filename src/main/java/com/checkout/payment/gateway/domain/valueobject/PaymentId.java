package com.checkout.payment.gateway.domain.valueobject;

import java.util.Objects;
import java.util.UUID;

public record PaymentId(UUID value) {

  public PaymentId {
    Objects.requireNonNull(value, "value");
  }
}
