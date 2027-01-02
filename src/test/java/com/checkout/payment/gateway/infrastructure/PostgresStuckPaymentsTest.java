package com.checkout.payment.gateway.infrastructure;

import static com.checkout.payment.gateway.infrastructure.jooq.Tables.PAYMENTS;
import static org.assertj.core.api.Assertions.assertThat;

import com.checkout.payment.gateway.domain.aggregate.PaymentState;
import com.checkout.payment.gateway.domain.valueobject.PaymentId;
import com.checkout.payment.gateway.fixtures.TestPayments;
import com.checkout.payment.gateway.fixtures.TestPostgres;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import org.jooq.DSLContext;
import org.jooq.SQLDialect;
import org.jooq.impl.DSL;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Uses days, not minutes, so that payments left by other tests never count as stuck. */
@Testcontainers(disabledWithoutDocker = true)
class PostgresStuckPaymentsTest {

  private final DSLContext database = DSL.using(TestPostgres.dataSource(), SQLDialect.POSTGRES);
  private final PostgresStuckPayments stuckPayments =
      new PostgresStuckPayments(database, Duration.ofDays(1));
  private final List<PaymentId> saved = new ArrayList<>();

  @AfterEach
  void deletePayments() {
    database
        .deleteFrom(PAYMENTS)
        .where(PAYMENTS.ID.in(saved.stream().map(PaymentId::value).toList()))
        .execute();
  }

  @Test
  void onlyOldPendingPaymentsAreFoundOldestFirst() {
    PaymentId twoDaysOld = save(PaymentState.PENDING, Duration.ofDays(2));
    PaymentId threeDaysOld = save(PaymentState.PENDING, Duration.ofDays(3));
    save(PaymentState.PENDING, Duration.ofHours(23));
    save(PaymentState.UNKNOWN, Duration.ofDays(5));

    assertThat(stuckPayments.find(10)).containsExactly(threeDaysOld, twoDaysOld);
    assertThat(stuckPayments.find(1)).containsExactly(threeDaysOld);
  }

  private PaymentId save(PaymentState state, Duration age) {
    PaymentId id = new PostgresPaymentRepository(database).save(TestPayments.inState(state)).id();
    saved.add(id);
    database
        .update(PAYMENTS)
        .set(PAYMENTS.CREATED_AT, OffsetDateTime.now().minus(age))
        .where(PAYMENTS.ID.eq(id.value()))
        .execute();
    return id;
  }
}
