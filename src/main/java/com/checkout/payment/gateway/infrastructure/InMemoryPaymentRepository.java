package com.checkout.payment.gateway.infrastructure;

import com.checkout.payment.gateway.domain.aggregate.Payment;
import com.checkout.payment.gateway.domain.exception.StalePaymentException;
import com.checkout.payment.gateway.domain.repository.PaymentRepository;
import com.checkout.payment.gateway.domain.valueobject.PaymentId;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Behaves as a database table would. It keeps copies, so a change is stored only when it is saved,
 * and it refuses a save based on an old version, as {@code UPDATE ... WHERE id = ? AND version = ?}
 * does when it matches no row.
 */
public class InMemoryPaymentRepository implements PaymentRepository {

  private final Map<PaymentId, Payment> payments = new ConcurrentHashMap<>();

  /** {@code compute} locks the entry for this id, so no other save can slip in between. */
  @Override
  public Payment save(Payment payment) {
    Payment saved =
        payments.compute(
            payment.id(),
            (id, stored) -> {
              long storedVersion = stored == null ? Payment.NEVER_SAVED : stored.version();
              if (payment.version() != storedVersion) {
                throw new StalePaymentException(id, payment.version(), storedVersion);
              }
              return copyOf(payment, storedVersion + 1);
            });
    return copyOf(saved, saved.version());
  }

  @Override
  public Optional<Payment> findById(PaymentId id) {
    return Optional.ofNullable(payments.get(id)).map(stored -> copyOf(stored, stored.version()));
  }

  private static Payment copyOf(Payment payment, long version) {
    return Payment.restore(
        payment.id(),
        payment.state(),
        payment.card(),
        payment.money(),
        payment.transitions(),
        version);
  }
}
