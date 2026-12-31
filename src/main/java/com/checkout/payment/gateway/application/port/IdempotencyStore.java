package com.checkout.payment.gateway.application.port;

import com.checkout.payment.gateway.domain.valueobject.IdempotencyKey;
import com.checkout.payment.gateway.domain.valueobject.PaymentId;

/** Remembers which payment each idempotency key stands for. */
public interface IdempotencyStore {

  /**
   * Takes the key if it is free. The check and the write are one step, so of many requests with the
   * same key exactly one gets {@link ClaimOutcome#CLAIMED}. The others get the owner's payment id.
   */
  IdempotencyClaim claim(
      IdempotencyKey key, PaymentDetailsFingerprint fingerprint, PaymentId paymentId);

  /** Frees the key, but only if it still stands for this payment. */
  void release(IdempotencyKey key, PaymentId paymentId);
}
