package com.checkout.payment.gateway.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import com.checkout.payment.gateway.application.port.BankOutcome;
import com.checkout.payment.gateway.application.port.RepeatAnswer;
import com.checkout.payment.gateway.domain.aggregate.PaymentState;
import com.checkout.payment.gateway.domain.valueobject.PaymentId;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class MicrometerPaymentMonitorTest {

  private static final PaymentId ID = new PaymentId(UUID.randomUUID());

  private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
  private final MicrometerPaymentMonitor monitor = new MicrometerPaymentMonitor(registry);

  @ParameterizedTest
  @EnumSource(value = PaymentState.class, names = "PENDING", mode = EnumSource.Mode.EXCLUDE)
  void finishedPaymentIsCountedByItsState(PaymentState state) {
    assertThat(count("payments.finished", "state", state.name())).isZero();

    monitor.finished(ID, state);

    assertThat(count("payments.finished", "state", state.name())).isEqualTo(1);
  }

  @ParameterizedTest
  @EnumSource
  void repeatIsCountedByItsAnswer(RepeatAnswer answer) {
    assertThat(count("payments.repeated", "answer", answer.name())).isZero();

    monitor.repeated(ID, answer);

    assertThat(count("payments.repeated", "answer", answer.name())).isEqualTo(1);
  }

  @Test
  void startedPaymentIsAtTheBankUntilItsOutcomeIsKnown() {
    monitor.started(ID);
    monitor.started(ID);
    monitor.started(ID);
    assertThat(atTheBank()).isEqualTo(3);

    monitor.finished(ID, PaymentState.AUTHORIZED);
    monitor.outcomeNotSaved(ID, BankOutcome.AUTHORIZED);

    assertThat(atTheBank()).isEqualTo(1);
    assertThat(registry.get("payments.started").counter().count()).isEqualTo(3);
    assertThat(registry.get("payments.outcome.not.saved").counter().count()).isEqualTo(1);
  }

  @Test
  void stuckPaymentIsCountedButIsNotAtTheBank() {
    monitor.gaveUpOn(ID);

    assertThat(registry.get("payments.given.up").counter().count()).isEqualTo(1);
    assertThat(atTheBank()).isZero();
  }

  private double count(String name, String tag, String value) {
    return registry.get(name).tag(tag, value).counter().count();
  }

  private double atTheBank() {
    return registry.get("payments.at.the.bank").gauge().value();
  }
}
