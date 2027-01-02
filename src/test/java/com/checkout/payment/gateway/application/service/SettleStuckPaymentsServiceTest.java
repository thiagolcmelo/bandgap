package com.checkout.payment.gateway.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.checkout.payment.gateway.application.port.StuckPayments;
import com.checkout.payment.gateway.domain.aggregate.Payment;
import com.checkout.payment.gateway.domain.aggregate.PaymentState;
import com.checkout.payment.gateway.domain.aggregate.StateTransition;
import com.checkout.payment.gateway.domain.aggregate.TransitionActor;
import com.checkout.payment.gateway.domain.aggregate.TransitionReason;
import com.checkout.payment.gateway.domain.repository.PaymentRepository;
import com.checkout.payment.gateway.domain.valueobject.PaymentId;
import com.checkout.payment.gateway.fixtures.Concurrently;
import com.checkout.payment.gateway.fixtures.RecordingPaymentMonitor;
import com.checkout.payment.gateway.fixtures.TestPayments;
import com.checkout.payment.gateway.infrastructure.InMemoryPaymentRepository;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;

class SettleStuckPaymentsServiceTest {

  private static final int GATEWAYS = 8;

  private final InMemoryPaymentRepository payments = new InMemoryPaymentRepository();
  private final RecordingPaymentMonitor monitor = new RecordingPaymentMonitor();

  @Test
  void stuckPaymentBecomesUnknownAndItsHistorySaysWhy() {
    Payment stuck = payments.save(TestPayments.inState(PaymentState.PENDING));

    settling(payments, stuck).settle();

    assertThat(stored(stuck).state()).isEqualTo(PaymentState.UNKNOWN);
    assertThat(stored(stuck).transitions())
        .containsExactly(
            new StateTransition(
                PaymentState.PENDING,
                PaymentState.UNKNOWN,
                TransitionReason.NO_OUTCOME_IN_TIME,
                TransitionActor.STUCK_PAYMENTS_JOB));
    assertThat(monitor.events()).containsExactly("gave up");
  }

  @Test
  void paymentThatFinishedBeforeItWasReadKeepsItsOutcome() {
    Payment finished = payments.save(TestPayments.inState(PaymentState.AUTHORIZED));

    settling(payments, finished).settle();

    assertThat(stored(finished).state()).isEqualTo(PaymentState.AUTHORIZED);
    assertThat(monitor.events()).isEmpty();
  }

  @Test
  void paymentThatFinishesAfterItWasReadKeepsItsOutcome() {
    Payment stuck = payments.save(TestPayments.inState(PaymentState.PENDING));
    PaymentRepository finishesMeanwhile =
        new Overridden(payments) {
          @Override
          public Payment save(Payment payment) {
            authorize(stuck);
            return super.save(payment);
          }
        };

    settling(finishesMeanwhile, stuck).settle();

    assertThat(stored(stuck).state()).isEqualTo(PaymentState.AUTHORIZED);
    assertThat(monitor.events()).isEmpty();
  }

  @RepeatedTest(20)
  void severalGatewaysSettleAPaymentOnce() throws Exception {
    Payment stuck = payments.save(TestPayments.inState(PaymentState.PENDING));

    Concurrently.run(
        GATEWAYS,
        gateway -> {
          settling(payments, stuck).settle();
          return gateway;
        });

    assertThat(stored(stuck).transitions()).hasSize(1);
    assertThat(monitor.events()).containsExactly("gave up");
  }

  @Test
  void paymentThatCannotBeSavedDoesNotStopTheOthers() {
    Payment broken = payments.save(TestPayments.inState(PaymentState.PENDING));
    Payment stuck = payments.save(TestPayments.inState(PaymentState.PENDING));
    IllegalStateException failure = new IllegalStateException("the database refused");
    PaymentRepository refusesOne =
        new Overridden(payments) {
          @Override
          public Payment save(Payment payment) {
            if (payment.equals(broken)) {
              throw failure;
            }
            return super.save(payment);
          }
        };

    assertThatThrownBy(() -> settling(refusesOne, broken, stuck).settle()).isSameAs(failure);

    assertThat(stored(broken).state()).isEqualTo(PaymentState.PENDING);
    assertThat(stored(stuck).state()).isEqualTo(PaymentState.UNKNOWN);
  }

  private SettleStuckPaymentsService settling(PaymentRepository repository, Payment... found) {
    List<PaymentId> ids = List.of(found).stream().map(Payment::id).toList();
    StuckPayments stuckPayments = limit -> ids;
    return new SettleStuckPaymentsService(stuckPayments, repository, monitor);
  }

  private void authorize(Payment payment) {
    Payment current = stored(payment);
    current.transitionTo(
        PaymentState.AUTHORIZED,
        TransitionReason.BANK_AUTHORIZED,
        TransitionActor.PAYMENT_PROCESSING);
    payments.save(current);
  }

  private Payment stored(Payment payment) {
    return payments.findById(payment.id()).orElseThrow();
  }

  /** A repository whose tests change one method. */
  private static class Overridden implements PaymentRepository {

    private final PaymentRepository real;

    Overridden(PaymentRepository real) {
      this.real = real;
    }

    @Override
    public Payment save(Payment payment) {
      return real.save(payment);
    }

    @Override
    public Optional<Payment> findById(PaymentId id) {
      return real.findById(id);
    }
  }
}
