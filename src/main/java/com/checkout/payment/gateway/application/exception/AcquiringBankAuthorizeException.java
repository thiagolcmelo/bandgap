package com.checkout.payment.gateway.application.exception;

import com.checkout.payment.gateway.domain.valueobject.PaymentId;

/** The bank client failed during authorization. The payment state is moved to unknown. */
public class AcquiringBankAuthorizeException extends RuntimeException {

  private final transient PaymentId paymentId;

  public AcquiringBankAuthorizeException(PaymentId paymentId, Throwable cause) {
    super("Payment %s saved with unknown state".formatted(paymentId.value()), cause);
    this.paymentId = paymentId;
  }

  public PaymentId paymentId() {
    return paymentId;
  }
}
