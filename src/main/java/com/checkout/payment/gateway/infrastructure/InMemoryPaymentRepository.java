package com.checkout.payment.gateway.infrastructure;

import com.checkout.payment.gateway.domain.aggregate.Payment;
import com.checkout.payment.gateway.domain.repository.PaymentRepository;
import com.checkout.payment.gateway.domain.valueobject.PaymentId;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

public class InMemoryPaymentRepository implements PaymentRepository {

  private final Map<PaymentId, Payment> payments = new ConcurrentHashMap<>();

  @Override
  public void save(Payment payment) {
    payments.put(payment.id(), payment);
  }

  @Override
  public Optional<Payment> findById(PaymentId id) {
    return Optional.ofNullable(payments.get(id));
  }
}
