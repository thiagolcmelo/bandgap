package com.checkout.payment.gateway.infrastructure;

import static com.checkout.payment.gateway.infrastructure.jooq.Tables.PAYMENTS;
import static org.jooq.impl.DSL.condition;
import static org.jooq.impl.DSL.count;
import static org.jooq.impl.DSL.field;
import static org.jooq.impl.DSL.inline;
import static org.jooq.impl.DSL.min;

import com.checkout.payment.gateway.domain.aggregate.PaymentState;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import org.jooq.DSLContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Shows payments that are still Pending long after the bank must have answered, for example because
 * the gateway crashed meanwhile. The numbers come from the database, because a crash would reset a
 * counter in memory, and on a timer, so that a slow database can't hold up Prometheus.
 */
public class StuckPaymentsGauge {

  private static final Logger LOG = LoggerFactory.getLogger(StuckPaymentsGauge.class);

  private final DSLContext database;
  private final Duration stuckAfter;
  private volatile Stuck stuck = Stuck.NOT_KNOWN;

  public StuckPaymentsGauge(DSLContext database, MeterRegistry registry, Duration stuckAfter) {
    this.database = database;
    this.stuckAfter = stuckAfter;
    Gauge.builder("payments.stuck", () -> stuck.payments())
        .description("Payments that have been Pending for too long")
        .register(registry);
    Gauge.builder("payments.stuck.oldest.age", () -> stuck.oldestAgeInSeconds())
        .description("How long the oldest of them has been Pending")
        .baseUnit("seconds")
        .register(registry);
  }

  /** While the database can't be read the gauges have no value: an old number would mislead. */
  @Scheduled(fixedDelayString = "${payments.stuck.check-every}")
  public void refresh() {
    try {
      stuck = read();
    } catch (RuntimeException e) {
      stuck = Stuck.NOT_KNOWN;
      LOG.warn("Stuck payments could not be counted: {}", e.getClass().getSimpleName());
    }
  }

  /** The state is part of the query's text, or Postgres might not use the index on PENDING. */
  private Stuck read() {
    var oldestAge =
        field(
            "coalesce(extract(epoch from now() - {0}), 0)", Double.class, min(PAYMENTS.CREATED_AT));
    return database
        .select(count(), oldestAge)
        .from(PAYMENTS)
        .where(PAYMENTS.STATE.eq(inline(PaymentState.PENDING.name())))
        .and(
            condition(
                "{0} < now() - make_interval(secs => {1})",
                PAYMENTS.CREATED_AT, stuckAfter.toSeconds()))
        .fetchSingle(row -> new Stuck(row.value1(), row.value2()));
  }

  private record Stuck(double payments, double oldestAgeInSeconds) {
    private static final Stuck NOT_KNOWN = new Stuck(Double.NaN, Double.NaN);
  }
}
