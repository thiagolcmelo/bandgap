package com.checkout.payment.gateway.domain.aggregate;

import static com.checkout.payment.gateway.fixtures.TestPayments.CARD;
import static com.checkout.payment.gateway.fixtures.TestPayments.MONEY;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.params.provider.Arguments.arguments;

import com.checkout.payment.gateway.domain.exception.IllegalStateTransitionException;
import com.checkout.payment.gateway.domain.valueobject.PaymentId;
import com.checkout.payment.gateway.fixtures.TestPayments;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

class PaymentTest {

  private static final TransitionReason REASON = TransitionReason.BANK_OUTCOME_UNKNOWN;
  private static final TransitionActor ACTOR = TransitionActor.PAYMENT_PROCESSING;

  @Test
  void newPaymentIsPendingWithNoHistory() {
    Payment payment = Payment.pending(new PaymentId(UUID.randomUUID()), CARD.summary(), MONEY);

    assertThat(payment.state()).isEqualTo(PaymentState.PENDING);
    assertThat(payment.transitions()).isEmpty();
  }

  // Each row is a state, then the states it may move to. Everything else must be refused.
  @ParameterizedTest
  @CsvSource({
    "PENDING, AUTHORIZED DECLINED FAILED UNKNOWN",
    "UNKNOWN, AUTHORIZED DECLINED FAILED",
    "AUTHORIZED, ''",
    "DECLINED, ''",
    "FAILED, ''",
  })
  void eachStateAllowsOnlyItsListedMoves(PaymentState from, String allowed) {
    assertThat(PaymentState.values())
        .filteredOn(from::canMoveTo)
        .extracting(PaymentState::name)
        .containsExactlyInAnyOrder(
            Arrays.stream(allowed.split(" ")).filter(s -> !s.isEmpty()).toArray(String[]::new));
  }

  @ParameterizedTest
  @MethodSource("everyMove")
  void moveIsEitherRecordedOrRefusedWithoutATrace(PaymentState from, PaymentState to) {
    Payment payment = TestPayments.inState(from);

    if (from.canMoveTo(to)) {
      payment.transitionTo(to, REASON, ACTOR);

      assertThat(payment.state()).isEqualTo(to);
      assertThat(payment.transitions())
          .containsExactly(new StateTransition(from, to, REASON, ACTOR));
    } else {
      assertThatThrownBy(() -> payment.transitionTo(to, REASON, ACTOR))
          .isInstanceOf(IllegalStateTransitionException.class);
      assertThat(payment.state()).isEqualTo(from);
      assertThat(payment.transitions()).isEmpty();
    }
  }

  static Stream<Arguments> everyMove() {
    return Arrays.stream(PaymentState.values())
        .flatMap(from -> Arrays.stream(PaymentState.values()).map(to -> arguments(from, to)));
  }

  @Test
  void historyIsKeptInOrder() {
    Payment payment = TestPayments.inState(PaymentState.PENDING);

    payment.transitionTo(PaymentState.UNKNOWN, TransitionReason.BANK_OUTCOME_UNKNOWN, ACTOR);
    payment.transitionTo(PaymentState.AUTHORIZED, TransitionReason.BANK_AUTHORIZED, ACTOR);

    assertThat(payment.transitions())
        .containsExactly(
            new StateTransition(
                PaymentState.PENDING,
                PaymentState.UNKNOWN,
                TransitionReason.BANK_OUTCOME_UNKNOWN,
                ACTOR),
            new StateTransition(
                PaymentState.UNKNOWN,
                PaymentState.AUTHORIZED,
                TransitionReason.BANK_AUTHORIZED,
                ACTOR));
  }

  @Test
  void onlyTransitionsMadeSinceItWasReadAreNew() {
    StateTransition stored =
        new StateTransition(
            PaymentState.PENDING,
            PaymentState.UNKNOWN,
            TransitionReason.BANK_OUTCOME_UNKNOWN,
            ACTOR);
    Payment payment =
        Payment.restore(
            new PaymentId(UUID.randomUUID()),
            PaymentState.UNKNOWN,
            CARD.summary(),
            MONEY,
            List.of(stored),
            1);
    assertThat(payment.newTransitions()).isEmpty();

    payment.transitionTo(PaymentState.AUTHORIZED, TransitionReason.BANK_AUTHORIZED, ACTOR);

    assertThat(payment.newTransitions())
        .containsExactly(
            new StateTransition(
                PaymentState.UNKNOWN,
                PaymentState.AUTHORIZED,
                TransitionReason.BANK_AUTHORIZED,
                ACTOR));
  }

  @Test
  void paymentsWithTheSameIdAreEqual() {
    PaymentId id = new PaymentId(UUID.randomUUID());
    Payment pending = Payment.pending(id, CARD.summary(), MONEY);
    Payment settled = Payment.pending(id, CARD.summary(), MONEY);
    settled.transitionTo(PaymentState.AUTHORIZED, TransitionReason.BANK_AUTHORIZED, ACTOR);

    assertThat(settled).isEqualTo(pending).hasSameHashCodeAs(pending);
    assertThat(settled).isNotEqualTo(TestPayments.inState(PaymentState.AUTHORIZED));
  }
}
