package com.checkout.payment.gateway.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import com.checkout.payment.gateway.domain.aggregate.Payment;
import com.checkout.payment.gateway.domain.aggregate.PaymentState;
import com.checkout.payment.gateway.domain.aggregate.TransitionActor;
import com.checkout.payment.gateway.domain.aggregate.TransitionReason;
import com.checkout.payment.gateway.fixtures.TestPayments;
import org.junit.jupiter.api.Test;

class InMemoryPaymentRepositoryTest {

  private final InMemoryPaymentRepository payments = new InMemoryPaymentRepository();

  @Test
  void givenASavedPayment_whenItChanges_thenTheChangeIsStoredOnlyOnceSaved() {
    Payment payment = TestPayments.inState(PaymentState.PENDING);
    payments.save(payment);

    payment.transitionTo(
        PaymentState.AUTHORIZED,
        TransitionReason.BANK_AUTHORIZED,
        TransitionActor.PAYMENT_PROCESSING);
    assertThat(payments.findById(payment.id())).map(Payment::state).contains(PaymentState.PENDING);

    payments.save(payment);
    assertThat(payments.findById(payment.id()))
        .hasValueSatisfying(
            stored -> {
              assertThat(stored.state()).isEqualTo(PaymentState.AUTHORIZED);
              assertThat(stored.transitions()).isEqualTo(payment.transitions());
            });
  }
}
