package com.checkout.payment.gateway.infrastructure;

import com.checkout.payment.gateway.application.port.PaymentMonitor;
import com.checkout.payment.gateway.domain.aggregate.PaymentState;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.EnumMap;
import java.util.Map;

public class MicrometerPaymentMonitor implements PaymentMonitor {

  private static final String FINISHED = "payments.finished";
  private static final String STATE = "state";

  private final Map<PaymentState, Counter> finished = new EnumMap<>(PaymentState.class);

  /** Every counter exists from the start, so a state nobody has seen yet shows 0. */
  public MicrometerPaymentMonitor(MeterRegistry registry) {
    for (PaymentState state : PaymentState.values()) {
      if (state != PaymentState.PENDING) {
        finished.put(
            state,
            Counter.builder(FINISHED)
                .description("Payments by how they ended")
                .tag(STATE, state.name())
                .register(registry));
      }
    }
  }

  @Override
  public void finished(PaymentState state) {
    finished.get(state).increment();
  }
}
