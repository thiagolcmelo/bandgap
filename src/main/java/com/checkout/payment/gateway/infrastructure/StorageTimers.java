package com.checkout.payment.gateway.infrastructure;

import com.checkout.payment.gateway.application.port.IdempotencyClaim;
import com.checkout.payment.gateway.application.port.IdempotencyStore;
import com.checkout.payment.gateway.application.port.PaymentDetailsFingerprint;
import com.checkout.payment.gateway.domain.aggregate.Payment;
import com.checkout.payment.gateway.domain.repository.PaymentRepository;
import com.checkout.payment.gateway.domain.valueobject.IdempotencyKey;
import com.checkout.payment.gateway.domain.valueobject.PaymentId;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.util.Optional;

/**
 * Measures how long each storage operation takes, including the wait for a connection. It wraps the
 * ports, so neither the services nor the adapters know about it.
 */
public class StorageTimers {

  private final MeterRegistry registry;

  public StorageTimers(MeterRegistry registry) {
    this.registry = registry;
  }

  public PaymentRepository around(PaymentRepository payments) {
    Timer save = timer("save payment");
    Timer find = timer("find payment");
    return new PaymentRepository() {
      @Override
      public Payment save(Payment payment) {
        return save.record(() -> payments.save(payment));
      }

      @Override
      public Optional<Payment> findById(PaymentId id) {
        return find.record(() -> payments.findById(id));
      }
    };
  }

  public IdempotencyStore around(IdempotencyStore store) {
    Timer claim = timer("claim key");
    Timer release = timer("release key");
    return new IdempotencyStore() {
      @Override
      public IdempotencyClaim claim(
          IdempotencyKey key, PaymentDetailsFingerprint fingerprint, PaymentId paymentId) {
        return claim.record(() -> store.claim(key, fingerprint, paymentId));
      }

      @Override
      public void release(IdempotencyKey key, PaymentId paymentId) {
        release.record(() -> store.release(key, paymentId));
      }
    };
  }

  /** An operation that fails is measured too. The slowest ones are often those. */
  private Timer timer(String operation) {
    return Timer.builder("payments.storage")
        .description("How long each storage operation takes")
        .tag("operation", operation)
        .publishPercentileHistogram()
        .register(registry);
  }
}
