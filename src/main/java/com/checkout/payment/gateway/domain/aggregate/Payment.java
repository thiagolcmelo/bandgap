package com.checkout.payment.gateway.domain.aggregate;

import com.checkout.payment.gateway.domain.exception.IllegalStateTransitionException;
import com.checkout.payment.gateway.domain.valueobject.CardSummary;
import com.checkout.payment.gateway.domain.valueobject.Money;
import com.checkout.payment.gateway.domain.valueobject.PaymentId;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * The aggregate root. Its state changes only through {@link #transitionTo}, which refuses illegal
 * moves and records the legal ones. Two payments are equal if they have the same id, whatever their
 * state, which is why this is a class and not a record.
 */
public final class Payment {

  /** The version of a payment that isn't stored yet. Its first save makes it 1. */
  public static final long NEVER_SAVED = 0;

  private final PaymentId id;
  private final CardSummary card;
  private final Money money;
  private final List<StateTransition> transitions;
  private final int transitionsWhenRead;
  private final long version;
  private PaymentState state;

  private Payment(
      PaymentId id,
      PaymentState state,
      CardSummary card,
      Money money,
      List<StateTransition> transitions,
      long version) {
    this.id = Objects.requireNonNull(id, "id");
    this.state = Objects.requireNonNull(state, "state");
    this.card = Objects.requireNonNull(card, "card");
    this.money = Objects.requireNonNull(money, "money");
    this.transitions = new ArrayList<>(transitions);
    this.transitionsWhenRead = transitions.size();
    this.version = version;
  }

  /** A new payment, which the bank has not been asked about yet. */
  public static Payment pending(PaymentId id, CardSummary card, Money money) {
    return new Payment(id, PaymentState.PENDING, card, money, List.of(), NEVER_SAVED);
  }

  /** Rebuilds a payment that was stored. For repositories, not for changing state. */
  public static Payment restore(
      PaymentId id,
      PaymentState state,
      CardSummary card,
      Money money,
      List<StateTransition> transitions,
      long version) {
    return new Payment(id, state, card, money, transitions, version);
  }

  public void transitionTo(PaymentState next, TransitionReason reason, TransitionActor actor) {
    if (!state.canMoveTo(next)) {
      throw new IllegalStateTransitionException(state, next);
    }
    transitions.add(new StateTransition(state, next, reason, actor));
    state = next;
  }

  public PaymentId id() {
    return id;
  }

  public PaymentState state() {
    return state;
  }

  public CardSummary card() {
    return card;
  }

  public Money money() {
    return money;
  }

  /** How many times it had been saved when it was read. A save is refused if that has changed. */
  public long version() {
    return version;
  }

  /** Every change of state so far, oldest first. */
  public List<StateTransition> transitions() {
    return List.copyOf(transitions);
  }

  /** The changes of state since it was created or read, oldest first. These are not stored yet. */
  public List<StateTransition> newTransitions() {
    return List.copyOf(transitions.subList(transitionsWhenRead, transitions.size()));
  }

  @Override
  public boolean equals(Object other) {
    return other instanceof Payment payment && id.equals(payment.id);
  }

  @Override
  public int hashCode() {
    return id.hashCode();
  }

  @Override
  public String toString() {
    return "Payment[id=%s, state=%s]".formatted(id.value(), state);
  }
}
