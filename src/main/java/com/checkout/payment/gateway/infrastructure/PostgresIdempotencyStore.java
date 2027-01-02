package com.checkout.payment.gateway.infrastructure;

import static com.checkout.payment.gateway.infrastructure.jooq.Tables.IDEMPOTENCY_KEYS;

import com.checkout.payment.gateway.application.port.ClaimOutcome;
import com.checkout.payment.gateway.application.port.IdempotencyClaim;
import com.checkout.payment.gateway.application.port.IdempotencyStore;
import com.checkout.payment.gateway.application.port.PaymentDetailsFingerprint;
import com.checkout.payment.gateway.domain.valueobject.IdempotencyKey;
import com.checkout.payment.gateway.domain.valueobject.PaymentId;
import com.checkout.payment.gateway.infrastructure.jooq.tables.records.IdempotencyKeysRecord;
import org.jooq.DSLContext;

/** Keeps idempotency keys in Postgres. They never expire. */
public class PostgresIdempotencyStore implements IdempotencyStore {

  private final DSLContext database;

  public PostgresIdempotencyStore(DSLContext database) {
    this.database = database;
  }

  /**
   * The primary key lets only one request insert a key. The others read whose it is. If it was
   * released in between, there is nothing to read, and the key is free to claim again.
   */
  @Override
  public IdempotencyClaim claim(
      IdempotencyKey key, PaymentDetailsFingerprint fingerprint, PaymentId paymentId) {
    if (insert(key, fingerprint, paymentId)) {
      return new IdempotencyClaim(ClaimOutcome.CLAIMED, paymentId);
    }
    return database
        .selectFrom(IDEMPOTENCY_KEYS)
        .where(IDEMPOTENCY_KEYS.IDEMPOTENCY_KEY.eq(key.value()))
        .fetchOptional(taken -> toClaim(taken, fingerprint))
        .orElseGet(() -> claim(key, fingerprint, paymentId));
  }

  @Override
  public void release(IdempotencyKey key, PaymentId paymentId) {
    database
        .deleteFrom(IDEMPOTENCY_KEYS)
        .where(IDEMPOTENCY_KEYS.IDEMPOTENCY_KEY.eq(key.value()))
        .and(IDEMPOTENCY_KEYS.PAYMENT_ID.eq(paymentId.value()))
        .execute();
  }

  /** False if the key is already taken. */
  private boolean insert(
      IdempotencyKey key, PaymentDetailsFingerprint fingerprint, PaymentId paymentId) {
    return database
            .insertInto(IDEMPOTENCY_KEYS)
            .set(IDEMPOTENCY_KEYS.IDEMPOTENCY_KEY, key.value())
            .set(IDEMPOTENCY_KEYS.FINGERPRINT, fingerprint.value())
            .set(IDEMPOTENCY_KEYS.PAYMENT_ID, paymentId.value())
            .onConflictDoNothing()
            .execute()
        == 1;
  }

  private static IdempotencyClaim toClaim(
      IdempotencyKeysRecord taken, PaymentDetailsFingerprint fingerprint) {
    ClaimOutcome outcome =
        taken.getFingerprint().equals(fingerprint.value())
            ? ClaimOutcome.TAKEN_WITH_SAME_DETAILS
            : ClaimOutcome.TAKEN_WITH_DIFFERENT_DETAILS;
    return new IdempotencyClaim(outcome, new PaymentId(taken.getPaymentId()));
  }
}
