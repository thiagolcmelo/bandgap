package com.checkout.payment.gateway.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import com.checkout.payment.gateway.domain.aggregate.PaymentState;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

public class MicrometerPaymentMonitorTest {
  private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
  private final MicrometerPaymentMonitor monitor = new MicrometerPaymentMonitor(registry);

  private double count(PaymentState state) {
    return registry.get("payments.finished").tag("state", state.name()).counter().count();
  }

  @ParameterizedTest
  @EnumSource(value = PaymentState.class, names = "PENDING", mode = EnumSource.Mode.EXCLUDE)
  void givenAPaymentMonitor_whenCalled_thenCounterIsIncremented(PaymentState state) {
    assertThat(count(state)).isEqualTo(0);
    monitor.finished(state);
    assertThat(count(state)).isEqualTo(1);
  }
}
