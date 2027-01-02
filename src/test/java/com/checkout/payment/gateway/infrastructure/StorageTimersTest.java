package com.checkout.payment.gateway.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.checkout.payment.gateway.application.port.ClaimOutcome;
import com.checkout.payment.gateway.application.port.IdempotencyStore;
import com.checkout.payment.gateway.domain.aggregate.Payment;
import com.checkout.payment.gateway.domain.aggregate.PaymentState;
import com.checkout.payment.gateway.domain.exception.StalePaymentException;
import com.checkout.payment.gateway.domain.repository.PaymentRepository;
import com.checkout.payment.gateway.domain.valueobject.IdempotencyKey;
import com.checkout.payment.gateway.fixtures.TestPayments;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

class StorageTimersTest {

  private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
  private final StorageTimers timers = new StorageTimers(registry);

  @Test
  void paymentOperationsAreTimedAndStillWork() {
    PaymentRepository payments = timers.around(new InMemoryPaymentRepository());

    Payment saved = payments.save(TestPayments.inState(PaymentState.PENDING));

    assertThat(payments.findById(saved.id())).contains(saved);
    assertThat(timesMeasured("save payment")).isEqualTo(1);
    assertThat(timesMeasured("find payment")).isEqualTo(1);
  }

  @Test
  void keyOperationsAreTimedAndStillWork() {
    IdempotencyStore store = timers.around(new InMemoryIdempotencyStore());
    IdempotencyKey key = new IdempotencyKey("order-1");
    Payment payment = TestPayments.inState(PaymentState.PENDING);
    var fingerprint =
        HmacPaymentDetailsFingerprinter.withRandomSecret()
            .fingerprint(TestPayments.CARD, TestPayments.MONEY);

    store.claim(key, fingerprint, payment.id());
    store.release(key, payment.id());

    assertThat(store.claim(key, fingerprint, payment.id()).outcome())
        .isEqualTo(ClaimOutcome.CLAIMED);
    assertThat(timesMeasured("claim key")).isEqualTo(2);
    assertThat(timesMeasured("release key")).isEqualTo(1);
  }

  @Test
  void failedOperationIsTimedAndStillFails() {
    PaymentRepository payments = timers.around(new InMemoryPaymentRepository());
    Payment payment = TestPayments.inState(PaymentState.PENDING);
    payments.save(payment);

    assertThatThrownBy(() -> payments.save(payment)).isInstanceOf(StalePaymentException.class);

    assertThat(timesMeasured("save payment")).isEqualTo(2);
  }

  private long timesMeasured(String operation) {
    return registry.get("payments.storage").tag("operation", operation).timer().count();
  }
}
