package com.checkout.payment.gateway.domain.aggregate;

import java.util.Objects;

/** One change of state, kept in the payment's history. */
public record StateTransition(
    PaymentState from, PaymentState to, TransitionReason reason, TransitionActor actor) {

  public StateTransition {
    Objects.requireNonNull(from, "from");
    Objects.requireNonNull(to, "to");
    Objects.requireNonNull(reason, "reason");
    Objects.requireNonNull(actor, "actor");
  }
}
