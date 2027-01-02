package com.checkout.payment.gateway.application.exception;

import com.checkout.payment.gateway.domain.valueobject.PaymentId;

/** A repeat arrived while the first request with this key has no stored outcome yet. */
public class PaymentInProgressException extends RuntimeException {

  private final transient PaymentId paymentId;

  public PaymentInProgressException(PaymentId paymentId) {
    super("A payment with this Idempotency-Key is still in progress, try again shortly");
    this.paymentId = paymentId;
  }

  public PaymentId paymentId() {
    return paymentId;
  }
}
