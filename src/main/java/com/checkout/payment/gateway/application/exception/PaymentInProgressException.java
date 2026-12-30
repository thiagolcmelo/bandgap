package com.checkout.payment.gateway.application.exception;

/** A repeat arrived while the first request with this key has no stored outcome yet. */
public class PaymentInProgressException extends RuntimeException {

  public PaymentInProgressException() {
    super("A payment with this Idempotency-Key is still in progress, try again shortly");
  }
}
