package com.checkout.payment.gateway.infrastructure;

import static com.checkout.payment.gateway.infrastructure.jooq.Tables.PAYMENTS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.checkout.payment.gateway.domain.aggregate.Payment;
import com.checkout.payment.gateway.domain.aggregate.PaymentState;
import com.checkout.payment.gateway.fixtures.TestPayments;
import com.checkout.payment.gateway.fixtures.TestPostgres;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.jooq.DSLContext;
import org.jooq.SQLDialect;
import org.jooq.impl.DSL;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Uses days, not minutes, so that payments left by other tests never count as stuck. */
@Testcontainers(disabledWithoutDocker = true)
class StuckPaymentsGaugeTest {

  private static final Duration STUCK_AFTER = Duration.ofDays(1);

  private final DSLContext database = DSL.using(TestPostgres.dataSource(), SQLDialect.POSTGRES);
  private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
  private final List<UUID> saved = new ArrayList<>();

  @AfterEach
  void deletePayments() {
    database.deleteFrom(PAYMENTS).where(PAYMENTS.ID.in(saved)).execute();
  }

  @Test
  void onlyOldPendingPaymentsAreStuck() {
    save(PaymentState.PENDING, Duration.ofDays(3));
    save(PaymentState.PENDING, Duration.ofDays(2));
    save(PaymentState.PENDING, Duration.ofHours(23));
    save(PaymentState.UNKNOWN, Duration.ofDays(5));

    new StuckPaymentsGauge(database, registry, STUCK_AFTER).refresh();

    assertThat(gauge("payments.stuck")).isEqualTo(2);
    assertThat(gauge("payments.stuck.oldest.age"))
        .isCloseTo(Duration.ofDays(3).toSeconds(), within(60.0));
  }

  @Test
  void nothingStuckIsZero() {
    new StuckPaymentsGauge(database, registry, STUCK_AFTER).refresh();

    assertThat(gauge("payments.stuck")).isZero();
    assertThat(gauge("payments.stuck.oldest.age")).isZero();
  }

  @Test
  void databaseThatCannotBeReadLeavesNoNumber() {
    DSLContext nobodyThere =
        DSL.using(
            new DriverManagerDataSource("jdbc:postgresql://localhost:1/none"), SQLDialect.POSTGRES);

    new StuckPaymentsGauge(nobodyThere, registry, STUCK_AFTER).refresh();

    assertThat(gauge("payments.stuck")).isNaN();
    assertThat(gauge("payments.stuck.oldest.age")).isNaN();
  }

  private void save(PaymentState state, Duration age) {
    Payment payment = new PostgresPaymentRepository(database).save(TestPayments.inState(state));
    saved.add(payment.id().value());
    database
        .update(PAYMENTS)
        .set(PAYMENTS.CREATED_AT, OffsetDateTime.now().minus(age))
        .where(PAYMENTS.ID.eq(payment.id().value()))
        .execute();
  }

  private double gauge(String name) {
    return registry.get(name).gauge().value();
  }
}
