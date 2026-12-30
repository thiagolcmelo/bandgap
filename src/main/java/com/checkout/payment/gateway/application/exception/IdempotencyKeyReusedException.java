package com.checkout.payment.gateway.application.exception;

/** The key already stands for a different payment, so this request can't be a repeat of it. */
public class IdempotencyKeyReusedException extends RuntimeException {

  public IdempotencyKeyReusedException() {
    super("This Idempotency-Key was already used for a different payment");
  }
}
