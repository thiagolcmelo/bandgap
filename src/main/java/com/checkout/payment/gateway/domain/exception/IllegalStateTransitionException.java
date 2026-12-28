package com.checkout.payment.gateway.domain.exception;

import com.checkout.payment.gateway.domain.aggregate.PaymentState;

/** A bug in our code, not in the request: a payment was asked to make a move it can't make. */
public class IllegalStateTransitionException extends RuntimeException {

  public IllegalStateTransitionException(PaymentState from, PaymentState to) {
    super("A payment can't move from %s to %s".formatted(from, to));
  }
}
