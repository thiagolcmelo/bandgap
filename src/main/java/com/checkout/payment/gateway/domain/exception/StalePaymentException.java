package com.checkout.payment.gateway.domain.exception;

import com.checkout.payment.gateway.domain.valueobject.PaymentId;

/** Someone else saved this payment first, so saving it now would undo their change. */
public class StalePaymentException extends RuntimeException {

  public StalePaymentException(PaymentId id, long savedVersion, long storedVersion) {
    super(
        "Payment %s was saved from version %d, but version %d is stored"
            .formatted(id.value(), savedVersion, storedVersion));
  }
}
