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

  private final PaymentId id;
  private final CardSummary card;
  private final Money money;
  private final List<StateTransition> transitions;
  private PaymentState state;

  private Payment(
      PaymentId id,
      PaymentState state,
      CardSummary card,
      Money money,
      List<StateTransition> transitions) {
    this.id = Objects.requireNonNull(id, "id");
    this.state = Objects.requireNonNull(state, "state");
    this.card = Objects.requireNonNull(card, "card");
    this.money = Objects.requireNonNull(money, "money");
    this.transitions = new ArrayList<>(transitions);
  }

  /** A new payment, which the bank has not been asked about yet. */
  public static Payment pending(PaymentId id, CardSummary card, Money money) {
    return new Payment(id, PaymentState.PENDING, card, money, List.of());
  }

  /** Rebuilds a payment that was stored. For repositories, not for changing state. */
  public static Payment restore(
      PaymentId id,
      PaymentState state,
      CardSummary card,
      Money money,
      List<StateTransition> transitions) {
    return new Payment(id, state, card, money, transitions);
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

  /** Every change of state so far, oldest first. */
  public List<StateTransition> transitions() {
    return List.copyOf(transitions);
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
