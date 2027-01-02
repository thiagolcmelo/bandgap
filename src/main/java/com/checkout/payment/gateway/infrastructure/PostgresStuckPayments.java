package com.checkout.payment.gateway.infrastructure;

import static com.checkout.payment.gateway.infrastructure.jooq.Tables.PAYMENTS;
import static org.jooq.impl.DSL.condition;
import static org.jooq.impl.DSL.inline;

import com.checkout.payment.gateway.application.port.StuckPayments;
import com.checkout.payment.gateway.domain.aggregate.PaymentState;
import com.checkout.payment.gateway.domain.valueobject.PaymentId;
import java.time.Duration;
import java.util.List;
import org.jooq.Condition;
import org.jooq.DSLContext;

/** Uses the database's clock, so that several gateways agree on what is old. */
public class PostgresStuckPayments implements StuckPayments {

  private final DSLContext database;
  private final Duration stuckAfter;

  public PostgresStuckPayments(DSLContext database, Duration stuckAfter) {
    this.database = database;
    this.stuckAfter = stuckAfter;
  }

  @Override
  public List<PaymentId> find(int limit) {
    return database
        .select(PAYMENTS.ID)
        .from(PAYMENTS)
        .where(stuckFor(stuckAfter))
        .orderBy(PAYMENTS.CREATED_AT)
        .limit(limit)
        .fetch(row -> new PaymentId(row.value1()));
  }

  /** The state is part of the query's text, or Postgres might not use the index on PENDING. */
  static Condition stuckFor(Duration age) {
    return PAYMENTS
        .STATE
        .eq(inline(PaymentState.PENDING.name()))
        .and(
            condition(
                "{0} < now() - make_interval(secs => {1})", PAYMENTS.CREATED_AT, age.toSeconds()));
  }
}
