package com.checkout.payment.gateway.repository;

import com.checkout.payment.gateway.domain.repository.PaymentRepository;
import com.checkout.payment.gateway.domain.valueobject.PaymentId;
import com.checkout.payment.gateway.model.PaymentMapper;
import com.checkout.payment.gateway.model.PostPaymentResponse;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Repository;

/**
 * The template's repository, now a translation layer over the domain's {@link PaymentRepository}.
 */
@Repository
public class PaymentsRepository {

  private final PaymentRepository payments;

  public PaymentsRepository(PaymentRepository payments) {
    this.payments = payments;
  }

  public void add(PostPaymentResponse payment) {
    payments.save(PaymentMapper.toDomain(payment));
  }

  public Optional<PostPaymentResponse> get(UUID id) {
    return payments.findById(new PaymentId(id)).flatMap(PaymentMapper::toResponse);
  }
}
