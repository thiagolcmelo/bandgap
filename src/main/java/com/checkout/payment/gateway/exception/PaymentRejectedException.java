package com.checkout.payment.gateway.exception;

import com.checkout.payment.gateway.model.FieldViolation;
import java.util.List;

public class PaymentRejectedException extends RuntimeException {

  private final transient List<FieldViolation> violations;

  public PaymentRejectedException(List<FieldViolation> violations) {
    super("The payment request is invalid");
    this.violations = List.copyOf(violations);
  }

  public List<FieldViolation> violations() {
    return violations;
  }
}
