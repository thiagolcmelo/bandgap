package com.checkout.payment.gateway.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.checkout.payment.gateway.domain.aggregate.Payment;
import com.checkout.payment.gateway.domain.aggregate.PaymentState;
import com.checkout.payment.gateway.domain.aggregate.TransitionActor;
import com.checkout.payment.gateway.domain.aggregate.TransitionReason;
import com.checkout.payment.gateway.domain.repository.PaymentRepository;
import com.checkout.payment.gateway.domain.repository.PaymentRepositoryContract;
import com.checkout.payment.gateway.fixtures.TestPayments;
import com.checkout.payment.gateway.fixtures.TestPostgres;
import java.util.List;
import org.jooq.SQLDialect;
import org.jooq.exception.IntegrityConstraintViolationException;
import org.jooq.impl.DSL;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers(disabledWithoutDocker = true)
class PostgresPaymentRepositoryTest extends PaymentRepositoryContract {

  private final PostgresPaymentRepository payments =
      new PostgresPaymentRepository(DSL.using(TestPostgres.dataSource(), SQLDialect.POSTGRES));

  @Override
  protected PaymentRepository payments() {
    return payments;
  }

  /** It was read without its history, as a bug could do. Saving it must not lose anything. */
  @Test
  void saveIsUndoneIfItsHistoryDoesNotFollowTheStoredOne() {
    Payment payment = TestPayments.inState(PaymentState.PENDING);
    payment.transitionTo(
        PaymentState.UNKNOWN,
        TransitionReason.BANK_OUTCOME_UNKNOWN,
        TransitionActor.PAYMENT_PROCESSING);
    Payment stored = payments.save(payment);
    Payment withoutHistory =
        Payment.restore(
            stored.id(),
            stored.state(),
            stored.card(),
            stored.money(),
            List.of(),
            stored.version());
    withoutHistory.transitionTo(
        PaymentState.AUTHORIZED,
        TransitionReason.BANK_AUTHORIZED,
        TransitionActor.PAYMENT_PROCESSING);

    assertThatThrownBy(() -> payments.save(withoutHistory))
        .isInstanceOf(IntegrityConstraintViolationException.class);

    Payment afterwards = payments.findById(stored.id()).orElseThrow();
    assertThat(afterwards.state()).isEqualTo(PaymentState.UNKNOWN);
    assertThat(afterwards.version()).isEqualTo(stored.version());
    assertThat(afterwards.transitions()).isEqualTo(stored.transitions());
  }
}
