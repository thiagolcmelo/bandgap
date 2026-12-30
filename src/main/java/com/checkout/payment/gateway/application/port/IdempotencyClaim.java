package com.checkout.payment.gateway.application.port;

import com.checkout.payment.gateway.domain.valueobject.PaymentId;
import java.util.Objects;

/** The result of a claim, and the payment that the key stands for. */
public record IdempotencyClaim(ClaimOutcome outcome, PaymentId paymentId) {

  public IdempotencyClaim {
    Objects.requireNonNull(outcome, "outcome");
    Objects.requireNonNull(paymentId, "paymentId");
  }
}
