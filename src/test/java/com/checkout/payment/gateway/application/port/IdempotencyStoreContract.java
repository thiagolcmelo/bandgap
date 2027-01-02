package com.checkout.payment.gateway.application.port;

import static org.assertj.core.api.Assertions.assertThat;

import com.checkout.payment.gateway.domain.valueobject.IdempotencyKey;
import com.checkout.payment.gateway.domain.valueobject.PaymentId;
import com.checkout.payment.gateway.fixtures.Concurrently;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;

/** What every idempotency store must do. Each adapter's test extends this and says which it is. */
public abstract class IdempotencyStoreContract {

  private static final int COMPETING_THREADS = 32;
  private static final int REPETITIONS = 20;
  private static final PaymentDetailsFingerprint REQUEST = new PaymentDetailsFingerprint("request");
  private static final PaymentDetailsFingerprint OTHER_REQUEST =
      new PaymentDetailsFingerprint("other request");

  private final IdempotencyKey key = new IdempotencyKey(UUID.randomUUID().toString());
  private final PaymentId owner = newPaymentId();

  protected abstract IdempotencyStore store();

  @Test
  void firstClaimGetsTheKey() {
    assertThat(store().claim(key, REQUEST, owner))
        .isEqualTo(new IdempotencyClaim(ClaimOutcome.CLAIMED, owner));
  }

  @Test
  void repeatGetsTheFirstPaymentsId() {
    store().claim(key, REQUEST, owner);

    assertThat(store().claim(key, REQUEST, newPaymentId()))
        .isEqualTo(new IdempotencyClaim(ClaimOutcome.TAKEN_WITH_SAME_DETAILS, owner));
  }

  @Test
  void takenKeyIsReportedToADifferentPayment() {
    store().claim(key, REQUEST, owner);

    assertThat(store().claim(key, OTHER_REQUEST, newPaymentId()).outcome())
        .isEqualTo(ClaimOutcome.TAKEN_WITH_DIFFERENT_DETAILS);
  }

  @Test
  void keysAreIndependent() {
    store().claim(key, REQUEST, owner);
    IdempotencyKey anotherKey = new IdempotencyKey(UUID.randomUUID().toString());

    assertThat(store().claim(anotherKey, REQUEST, newPaymentId()).outcome())
        .isEqualTo(ClaimOutcome.CLAIMED);
  }

  @Test
  void releasedKeyCanBeClaimedAgain() {
    store().claim(key, REQUEST, owner);

    store().release(key, owner);

    assertThat(store().claim(key, OTHER_REQUEST, newPaymentId()).outcome())
        .isEqualTo(ClaimOutcome.CLAIMED);
  }

  @Test
  void onlyTheOwnerCanReleaseAKey() {
    store().claim(key, REQUEST, owner);

    store().release(key, newPaymentId());

    assertThat(store().claim(key, REQUEST, newPaymentId()))
        .isEqualTo(new IdempotencyClaim(ClaimOutcome.TAKEN_WITH_SAME_DETAILS, owner));
  }

  @RepeatedTest(REPETITIONS)
  void onlyOneOfManyThreadsGetsTheKey() throws Exception {
    List<IdempotencyClaim> claims =
        Concurrently.run(COMPETING_THREADS, i -> store().claim(key, REQUEST, newPaymentId()));

    assertThat(claims).filteredOn(claim -> claim.outcome() == ClaimOutcome.CLAIMED).hasSize(1);
    assertThat(claims)
        .extracting(IdempotencyClaim::paymentId)
        .containsOnly(claims.get(0).paymentId());
  }

  /** A claim can find the key taken, and then gone when it looks for the owner. */
  @RepeatedTest(REPETITIONS)
  void keyCanBeClaimedWhileOthersReleaseIt() throws Exception {
    List<IdempotencyClaim> claims =
        Concurrently.run(
            COMPETING_THREADS,
            i -> {
              PaymentId paymentId = newPaymentId();
              IdempotencyClaim claim = store().claim(key, REQUEST, paymentId);
              store().release(key, paymentId);
              return claim;
            });

    assertThat(claims).extracting(IdempotencyClaim::outcome).contains(ClaimOutcome.CLAIMED);
    assertThat(store().claim(key, REQUEST, owner).outcome()).isEqualTo(ClaimOutcome.CLAIMED);
  }

  private static PaymentId newPaymentId() {
    return new PaymentId(UUID.randomUUID());
  }
}
