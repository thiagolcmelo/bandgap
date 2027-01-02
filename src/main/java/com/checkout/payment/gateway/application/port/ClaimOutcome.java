package com.checkout.payment.gateway.application.port;

/** What happened when a request tried to claim an idempotency key. */
public enum ClaimOutcome {
  /** The key was free. This request owns it now and must make the payment. */
  CLAIMED,
  /** The key already has a payment with the same details, so this request is a repeat. */
  TAKEN_WITH_SAME_DETAILS,
  /** The key already has a payment with different details. */
  TAKEN_WITH_DIFFERENT_DETAILS
}
