package com.checkout.payment.gateway.infrastructure;

import static com.checkout.payment.gateway.infrastructure.jooq.Tables.PAYMENTS;
import static com.checkout.payment.gateway.infrastructure.jooq.Tables.PAYMENT_TRANSITIONS;
import static org.jooq.impl.DSL.multiset;
import static org.jooq.impl.DSL.selectFrom;

import com.checkout.payment.gateway.domain.aggregate.Payment;
import com.checkout.payment.gateway.domain.aggregate.PaymentState;
import com.checkout.payment.gateway.domain.aggregate.StateTransition;
import com.checkout.payment.gateway.domain.aggregate.TransitionActor;
import com.checkout.payment.gateway.domain.aggregate.TransitionReason;
import com.checkout.payment.gateway.domain.exception.StalePaymentException;
import com.checkout.payment.gateway.domain.repository.PaymentRepository;
import com.checkout.payment.gateway.domain.valueobject.CardSummary;
import com.checkout.payment.gateway.domain.valueobject.Currency;
import com.checkout.payment.gateway.domain.valueobject.ExpiryDate;
import com.checkout.payment.gateway.domain.valueobject.Money;
import com.checkout.payment.gateway.domain.valueobject.PaymentId;
import com.checkout.payment.gateway.infrastructure.jooq.tables.records.PaymentTransitionsRecord;
import com.checkout.payment.gateway.infrastructure.jooq.tables.records.PaymentsRecord;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jooq.DSLContext;

/** Keeps payments and their history in Postgres. */
public class PostgresPaymentRepository implements PaymentRepository {

  private final DSLContext database;

  public PostgresPaymentRepository(DSLContext database) {
    this.database = database;
  }

  /** The payment and its history are saved together or not at all. */
  @Override
  public Payment save(Payment payment) {
    return database.transactionResult(
        transaction -> {
          DSLContext tx = transaction.dsl();
          boolean saved =
              payment.version() == Payment.NEVER_SAVED ? insert(tx, payment) : update(tx, payment);
          if (!saved) {
            throw new StalePaymentException(
                payment.id(), payment.version(), storedVersion(tx, payment.id()));
          }
          saveNewTransitions(tx, payment);
          return Payment.restore(
              payment.id(),
              payment.state(),
              payment.card(),
              payment.money(),
              payment.transitions(),
              payment.version() + 1);
        });
  }

  /** One query, so the payment and its history come from the same moment. */
  @Override
  public Optional<Payment> findById(PaymentId id) {
    var history =
        multiset(
                selectFrom(PAYMENT_TRANSITIONS)
                    .where(PAYMENT_TRANSITIONS.PAYMENT_ID.eq(PAYMENTS.ID))
                    .orderBy(PAYMENT_TRANSITIONS.POSITION))
            .convertFrom(rows -> rows.map(PostgresPaymentRepository::toTransition));
    return database
        .select(PAYMENTS, history)
        .from(PAYMENTS)
        .where(PAYMENTS.ID.eq(id.value()))
        .fetchOptional(row -> toPayment(row.value1(), row.value2()));
  }

  /** False if the id is already taken. */
  private static boolean insert(DSLContext tx, Payment payment) {
    return tx.insertInto(PAYMENTS)
            .set(PAYMENTS.ID, payment.id().value())
            .set(PAYMENTS.STATE, payment.state().name())
            .set(PAYMENTS.LAST_FOUR, payment.card().lastFour())
            .set(PAYMENTS.EXPIRY_MONTH, payment.card().expiry().month())
            .set(PAYMENTS.EXPIRY_YEAR, payment.card().expiry().year())
            .set(PAYMENTS.CURRENCY, payment.money().currency().name())
            .set(PAYMENTS.AMOUNT, payment.money().amount())
            .set(PAYMENTS.VERSION, payment.version() + 1)
            .onConflictDoNothing()
            .execute()
        == 1;
  }

  /** False if someone saved the payment since it was read. Only its state can change. */
  private static boolean update(DSLContext tx, Payment payment) {
    return tx.update(PAYMENTS)
            .set(PAYMENTS.STATE, payment.state().name())
            .set(PAYMENTS.VERSION, payment.version() + 1)
            .where(PAYMENTS.ID.eq(payment.id().value()))
            .and(PAYMENTS.VERSION.eq(payment.version()))
            .execute()
        == 1;
  }

  /**
   * The stored rows are the start of the history, so only the rest is new. Nobody can add to it
   * meanwhile, because the payment's row stays locked until the transaction ends.
   */
  private static void saveNewTransitions(DSLContext tx, Payment payment) {
    UUID id = payment.id().value();
    List<StateTransition> transitions = payment.transitions();
    int stored = tx.fetchCount(PAYMENT_TRANSITIONS, PAYMENT_TRANSITIONS.PAYMENT_ID.eq(id));
    for (int position = stored; position < transitions.size(); position++) {
      StateTransition transition = transitions.get(position);
      tx.insertInto(PAYMENT_TRANSITIONS)
          .set(PAYMENT_TRANSITIONS.PAYMENT_ID, id)
          .set(PAYMENT_TRANSITIONS.POSITION, position)
          .set(PAYMENT_TRANSITIONS.FROM_STATE, transition.from().name())
          .set(PAYMENT_TRANSITIONS.TO_STATE, transition.to().name())
          .set(PAYMENT_TRANSITIONS.REASON, transition.reason().name())
          .set(PAYMENT_TRANSITIONS.ACTOR, transition.actor().name())
          .execute();
    }
  }

  private static long storedVersion(DSLContext tx, PaymentId id) {
    return tx.select(PAYMENTS.VERSION)
        .from(PAYMENTS)
        .where(PAYMENTS.ID.eq(id.value()))
        .fetchOptional(PAYMENTS.VERSION)
        .orElse(Payment.NEVER_SAVED);
  }

  private static Payment toPayment(PaymentsRecord row, List<StateTransition> transitions) {
    return Payment.restore(
        new PaymentId(row.getId()),
        PaymentState.valueOf(row.getState()),
        new CardSummary(
            row.getLastFour(), new ExpiryDate(row.getExpiryMonth(), row.getExpiryYear())),
        new Money(row.getAmount(), Currency.valueOf(row.getCurrency())),
        transitions,
        row.getVersion());
  }

  private static StateTransition toTransition(PaymentTransitionsRecord row) {
    return new StateTransition(
        PaymentState.valueOf(row.getFromState()),
        PaymentState.valueOf(row.getToState()),
        TransitionReason.valueOf(row.getReason()),
        TransitionActor.valueOf(row.getActor()));
  }
}
