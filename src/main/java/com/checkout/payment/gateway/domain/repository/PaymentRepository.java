package com.checkout.payment.gateway.domain.repository;

import com.checkout.payment.gateway.domain.aggregate.Payment;
import com.checkout.payment.gateway.domain.exception.StalePaymentException;
import com.checkout.payment.gateway.domain.valueobject.PaymentId;
import java.util.Optional;

public interface PaymentRepository {

  /**
   * Saves the payment only if nobody saved it since it was read. The check and the write are one
   * step, so of two competing saves exactly one wins.
   *
   * @return the payment as stored, with its new version. Continue with this one: the payment passed
   *     in is now out of date and can't be saved again.
   * @throws StalePaymentException if the stored version isn't the one this payment was read at
   */
  Payment save(Payment payment);

  Optional<Payment> findById(PaymentId id);
}
