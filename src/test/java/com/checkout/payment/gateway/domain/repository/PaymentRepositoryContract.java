package com.checkout.payment.gateway.domain.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.checkout.payment.gateway.domain.aggregate.Payment;
import com.checkout.payment.gateway.domain.aggregate.PaymentState;
import com.checkout.payment.gateway.domain.aggregate.StateTransition;
import com.checkout.payment.gateway.domain.aggregate.TransitionActor;
import com.checkout.payment.gateway.domain.aggregate.TransitionReason;
import com.checkout.payment.gateway.domain.exception.StalePaymentException;
import com.checkout.payment.gateway.fixtures.Concurrently;
import com.checkout.payment.gateway.fixtures.TestPayments;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;

/** What every payment repository must do. Each adapter's test extends this and says which it is. */
public abstract class PaymentRepositoryContract {

  private static final int COMPETING_THREADS = 32;
  private static final int REPETITIONS = 20;

  protected abstract PaymentRepository payments();

  @Test
  void givenNoSuchPayment_whenSearched_thenNothingIsFound() {
    assertThat(payments().findById(newPayment().id())).isEmpty();
  }

  @Test
  void givenANewPayment_whenSaved_thenEverythingAboutItCanBeRead() {
    Payment payment = newPayment();
    authorize(payment);

    payments().save(payment);

    Payment stored = stored(payment);
    assertThat(stored.id()).isEqualTo(payment.id());
    assertThat(stored.state()).isEqualTo(payment.state());
    assertThat(stored.card()).isEqualTo(payment.card());
    assertThat(stored.money()).isEqualTo(payment.money());
    assertThat(stored.transitions()).isEqualTo(payment.transitions());
  }

  @Test
  void givenASavedPayment_whenItChanges_thenTheChangeIsStoredOnlyOnceSaved() {
    Payment payment = payments().save(newPayment());

    authorize(payment);
    assertThat(stored(payment).state()).isEqualTo(PaymentState.PENDING);

    payments().save(payment);
    assertThat(stored(payment).state()).isEqualTo(PaymentState.AUTHORIZED);
  }

  @Test
  void givenTheReturnedPayment_whenSavedAgainAndAgain_thenEachSaveIsAccepted() {
    Payment first = payments().save(newPayment());
    Payment second = payments().save(first);
    Payment third = payments().save(second);

    assertThat(List.of(first.version(), second.version(), third.version()))
        .containsExactly(1L, 2L, 3L);
    assertThat(stored(first).version()).isEqualTo(third.version());
  }

  @Test
  void givenAnIdAlreadyStored_whenSavedAsNew_thenItIsRefused() {
    Payment payment = newPayment();
    payments().save(payment);

    assertThatThrownBy(() -> payments().save(payment)).isInstanceOf(StalePaymentException.class);
  }

  @Test
  void givenTwoReadersOfOnePayment_whenBothSave_thenTheSecondIsRefusedAndTheFirstIsKept() {
    Payment saved = payments().save(newPayment());
    Payment first = stored(saved);
    Payment second = stored(saved);
    authorize(first);
    second.transitionTo(
        PaymentState.UNKNOWN,
        TransitionReason.BANK_OUTCOME_UNKNOWN,
        TransitionActor.PAYMENT_PROCESSING);

    payments().save(first);

    assertThatThrownBy(() -> payments().save(second)).isInstanceOf(StalePaymentException.class);
    assertThat(stored(saved).transitions()).isEqualTo(first.transitions());
  }

  @RepeatedTest(REPETITIONS)
  void givenManyThreadsWithTheSameVersion_whenAllSave_thenExactlyOneWinsAndHistoryIsIntact()
      throws Exception {
    Payment saved = payments().save(newPayment());

    List<Payment> copies = Stream.generate(() -> stored(saved)).limit(COMPETING_THREADS).toList();
    copies.forEach(PaymentRepositoryContract::authorize);

    List<Optional<Payment>> winners =
        Concurrently.run(COMPETING_THREADS, i -> trySave(copies.get(i)));

    assertThat(winners).filteredOn(Optional::isPresent).hasSize(1);
    assertThat(stored(saved).version()).isEqualTo(saved.version() + 1);
    assertThat(stored(saved).transitions())
        .containsExactly(
            new StateTransition(
                PaymentState.PENDING,
                PaymentState.AUTHORIZED,
                TransitionReason.BANK_AUTHORIZED,
                TransitionActor.PAYMENT_PROCESSING));
  }

  @RepeatedTest(REPETITIONS)
  void givenManyThreadsWithTheSameNewId_whenAllSave_thenExactlyOneWins() throws Exception {
    Payment payment = newPayment();

    List<Optional<Payment>> winners = Concurrently.run(COMPETING_THREADS, i -> trySave(payment));

    assertThat(winners).filteredOn(Optional::isPresent).hasSize(1);
  }

  private Optional<Payment> trySave(Payment payment) {
    try {
      return Optional.of(payments().save(payment));
    } catch (StalePaymentException e) {
      return Optional.empty();
    }
  }

  private Payment stored(Payment payment) {
    return payments().findById(payment.id()).orElseThrow();
  }

  private static Payment newPayment() {
    return TestPayments.inState(PaymentState.PENDING);
  }

  private static void authorize(Payment payment) {
    payment.transitionTo(
        PaymentState.AUTHORIZED,
        TransitionReason.BANK_AUTHORIZED,
        TransitionActor.PAYMENT_PROCESSING);
  }
}
