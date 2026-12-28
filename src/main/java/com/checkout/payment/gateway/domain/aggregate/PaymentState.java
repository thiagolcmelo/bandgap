package com.checkout.payment.gateway.domain.aggregate;

import java.util.EnumSet;
import java.util.Set;

/** Where a payment is in its life, and where it may go next. */
public enum PaymentState {
  /** Saved, but the bank has not answered yet. */
  PENDING,
  AUTHORIZED,
  DECLINED,
  /** The bank did not process it, so the shopper was not charged. */
  FAILED,
  /** The bank may have processed it, so the shopper may have been charged. */
  UNKNOWN;

  public boolean canMoveTo(PaymentState next) {
    return allowedNext().contains(next);
  }

  private Set<PaymentState> allowedNext() {
    return switch (this) {
      case PENDING -> EnumSet.of(AUTHORIZED, DECLINED, FAILED, UNKNOWN);
      case UNKNOWN -> EnumSet.of(AUTHORIZED, DECLINED, FAILED);
      case AUTHORIZED, DECLINED, FAILED -> EnumSet.noneOf(PaymentState.class);
    };
  }
}
