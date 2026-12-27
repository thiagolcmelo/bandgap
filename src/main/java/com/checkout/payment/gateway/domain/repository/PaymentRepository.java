package com.checkout.payment.gateway.domain.repository;

import com.checkout.payment.gateway.domain.aggregate.Payment;
import com.checkout.payment.gateway.domain.valueobject.PaymentId;
import java.util.Optional;

public interface PaymentRepository {

  void save(Payment payment);

  Optional<Payment> findById(PaymentId id);
}
