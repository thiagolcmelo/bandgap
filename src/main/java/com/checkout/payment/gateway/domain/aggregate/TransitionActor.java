package com.checkout.payment.gateway.domain.aggregate;

/** Which part of the system changed a payment's state. */
public enum TransitionActor {
  PAYMENT_PROCESSING,
  STUCK_PAYMENTS_JOB
}
