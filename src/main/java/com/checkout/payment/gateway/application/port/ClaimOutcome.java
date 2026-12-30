package com.checkout.payment.gateway.application.port;

/** What happened when a request tried to claim an idempotency key. */
public enum ClaimOutcome {
  /** The key was free. This request owns it now and must make the payment. */
  CLAIMED,
  /** The same request already has the key, so this one is a repeat. */
  TAKEN_BY_SAME_REQUEST,
  /** The key already belongs to a request for a different payment. */
  TAKEN_BY_DIFFERENT_REQUEST
}
