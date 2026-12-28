package com.checkout.payment.gateway.infrastructure;

import com.checkout.payment.gateway.domain.aggregate.Payment;
import com.checkout.payment.gateway.domain.repository.PaymentRepository;
import com.checkout.payment.gateway.domain.valueobject.PaymentId;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/** Keeps copies, as a database would: a change to a payment is stored only when it is saved. */
public class InMemoryPaymentRepository implements PaymentRepository {

  private final Map<PaymentId, Payment> payments = new ConcurrentHashMap<>();

  @Override
  public void save(Payment payment) {
    payments.put(payment.id(), copyOf(payment));
  }

  @Override
  public Optional<Payment> findById(PaymentId id) {
    return Optional.ofNullable(payments.get(id)).map(InMemoryPaymentRepository::copyOf);
  }

  private static Payment copyOf(Payment payment) {
    return Payment.restore(
        payment.id(), payment.state(), payment.card(), payment.money(), payment.transitions());
  }
}
