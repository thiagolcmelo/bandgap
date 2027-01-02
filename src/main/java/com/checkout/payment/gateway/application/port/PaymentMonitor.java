package com.checkout.payment.gateway.application.port;

import com.checkout.payment.gateway.domain.aggregate.PaymentState;
import com.checkout.payment.gateway.domain.valueobject.PaymentId;

/** What happens to payments, for whoever watches the gateway. It must never throw. */
public interface PaymentMonitor {

  /** The payment is saved as Pending, and the bank is asked next. */
  void started(PaymentId id);

  /** The outcome is saved. */
  void finished(PaymentId id, PaymentState state);

  /** The bank answered, but the outcome could not be saved. Somebody has to look at it. */
  void outcomeNotSaved(PaymentId id, BankOutcome outcome);

  /** A request came with a key that already belongs to this payment. The bank is not asked. */
  void repeated(PaymentId id, RepeatAnswer answer);

  /**
   * The payment was Pending for too long, so it is saved as Unknown. Somebody has to ask the bank.
   */
  void gaveUpOn(PaymentId id);
}
