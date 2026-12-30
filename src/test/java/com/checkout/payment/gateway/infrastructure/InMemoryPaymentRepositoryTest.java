package com.checkout.payment.gateway.infrastructure;

import com.checkout.payment.gateway.domain.repository.PaymentRepository;
import com.checkout.payment.gateway.domain.repository.PaymentRepositoryContract;

class InMemoryPaymentRepositoryTest extends PaymentRepositoryContract {

  private final InMemoryPaymentRepository payments = new InMemoryPaymentRepository();

  @Override
  protected PaymentRepository payments() {
    return payments;
  }
}
