package com.checkout.payment.gateway.model;

import com.checkout.payment.gateway.enums.PaymentStatus;
import java.util.List;

/** The answer when no payment could be created, so there is no id and nothing is stored. */
public record RejectedPaymentResponse(
    PaymentStatus status, String message, List<FieldViolation> errors) {

  public static RejectedPaymentResponse of(String message, List<FieldViolation> errors) {
    return new RejectedPaymentResponse(PaymentStatus.REJECTED, message, errors);
  }
}
