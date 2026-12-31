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
  void givenAFreeKey_whenClaimed_thenTheClaimantOwnsIt() {
    assertThat(store().claim(key, REQUEST, owner))
        .isEqualTo(new IdempotencyClaim(ClaimOutcome.CLAIMED, owner));
  }

  @Test
  void givenATakenKey_whenTheSameRequestClaimsIt_thenItGetsTheOwnersPayment() {
    store().claim(key, REQUEST, owner);

    assertThat(store().claim(key, REQUEST, newPaymentId()))
        .isEqualTo(new IdempotencyClaim(ClaimOutcome.TAKEN_WITH_SAME_DETAILS, owner));
  }

  @Test
  void givenATakenKey_whenADifferentRequestClaimsIt_thenItIsToldSo() {
    store().claim(key, REQUEST, owner);

    assertThat(store().claim(key, OTHER_REQUEST, newPaymentId()).outcome())
        .isEqualTo(ClaimOutcome.TAKEN_WITH_DIFFERENT_DETAILS);
  }

  @Test
  void givenATakenKey_whenAnotherKeyIsClaimed_thenTheyAreIndependent() {
    store().claim(key, REQUEST, owner);
    IdempotencyKey anotherKey = new IdempotencyKey(UUID.randomUUID().toString());

    assertThat(store().claim(anotherKey, REQUEST, newPaymentId()).outcome())
        .isEqualTo(ClaimOutcome.CLAIMED);
  }

  @Test
  void givenATakenKey_whenItsOwnerReleasesIt_thenAnyRequestCanClaimIt() {
    store().claim(key, REQUEST, owner);

    store().release(key, owner);

    assertThat(store().claim(key, OTHER_REQUEST, newPaymentId()).outcome())
        .isEqualTo(ClaimOutcome.CLAIMED);
  }

  @Test
  void givenATakenKey_whenSomeoneElseReleasesIt_thenTheOwnerKeepsIt() {
    store().claim(key, REQUEST, owner);

    store().release(key, newPaymentId());

    assertThat(store().claim(key, REQUEST, newPaymentId()))
        .isEqualTo(new IdempotencyClaim(ClaimOutcome.TAKEN_WITH_SAME_DETAILS, owner));
  }

  @RepeatedTest(REPETITIONS)
  void givenManyThreadsWithTheSameKey_whenAllClaimIt_thenOneOwnsItAndTheRestLearnItsPayment()
      throws Exception {
    List<IdempotencyClaim> claims =
        Concurrently.run(COMPETING_THREADS, i -> store().claim(key, REQUEST, newPaymentId()));

    assertThat(claims).filteredOn(claim -> claim.outcome() == ClaimOutcome.CLAIMED).hasSize(1);
    assertThat(claims)
        .extracting(IdempotencyClaim::paymentId)
        .containsOnly(claims.get(0).paymentId());
  }

  private static PaymentId newPaymentId() {
    return new PaymentId(UUID.randomUUID());
  }
}
