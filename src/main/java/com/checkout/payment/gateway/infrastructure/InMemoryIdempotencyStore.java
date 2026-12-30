package com.checkout.payment.gateway.infrastructure;

import com.checkout.payment.gateway.application.port.ClaimOutcome;
import com.checkout.payment.gateway.application.port.IdempotencyClaim;
import com.checkout.payment.gateway.application.port.IdempotencyStore;
import com.checkout.payment.gateway.application.port.RequestFingerprint;
import com.checkout.payment.gateway.domain.valueobject.IdempotencyKey;
import com.checkout.payment.gateway.domain.valueobject.PaymentId;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Behaves as a table with a unique key would: {@code putIfAbsent} is {@code INSERT ... ON CONFLICT
 * DO NOTHING}. Keys never expire, and a restart forgets them together with the payments.
 */
public class InMemoryIdempotencyStore implements IdempotencyStore {

  private final Map<IdempotencyKey, Entry> entries = new ConcurrentHashMap<>();

  @Override
  public IdempotencyClaim claim(
      IdempotencyKey key, RequestFingerprint fingerprint, PaymentId paymentId) {
    Entry existing = entries.putIfAbsent(key, new Entry(fingerprint, paymentId));
    if (existing == null) {
      return new IdempotencyClaim(ClaimOutcome.CLAIMED, paymentId);
    }
    ClaimOutcome outcome =
        existing.fingerprint().equals(fingerprint)
            ? ClaimOutcome.TAKEN_BY_SAME_REQUEST
            : ClaimOutcome.TAKEN_BY_DIFFERENT_REQUEST;
    return new IdempotencyClaim(outcome, existing.paymentId());
  }

  @Override
  public void release(IdempotencyKey key, PaymentId paymentId) {
    entries.computeIfPresent(key, (k, entry) -> entry.paymentId().equals(paymentId) ? null : entry);
  }

  private record Entry(RequestFingerprint fingerprint, PaymentId paymentId) {}
}
