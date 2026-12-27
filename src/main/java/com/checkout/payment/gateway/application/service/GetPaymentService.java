package com.checkout.payment.gateway.application.service;

import com.checkout.payment.gateway.domain.aggregate.Payment;
import com.checkout.payment.gateway.domain.repository.PaymentRepository;
import com.checkout.payment.gateway.domain.valueobject.PaymentId;
import java.util.Optional;

public class GetPaymentService {

  private final PaymentRepository payments;

  public GetPaymentService(PaymentRepository payments) {
    this.payments = payments;
  }

  public Optional<Payment> handle(PaymentId id) {
    return payments.findById(id);
  }
}
