package com.checkout.payment.gateway.application.exception;

import com.checkout.payment.gateway.application.port.BankOutcome;
import com.checkout.payment.gateway.domain.valueobject.PaymentId;

/** The bank answered, but we could not store its answer. The payment stays as it was stored. */
public class OutcomeNotSavedException extends RuntimeException {

  private final transient PaymentId paymentId;
  private final BankOutcome outcome;

  public OutcomeNotSavedException(PaymentId paymentId, BankOutcome outcome, Throwable cause) {
    super("Payment %s was not saved as %s".formatted(paymentId.value(), outcome), cause);
    this.paymentId = paymentId;
    this.outcome = outcome;
  }

  public PaymentId paymentId() {
    return paymentId;
  }

  public BankOutcome outcome() {
    return outcome;
  }
}
