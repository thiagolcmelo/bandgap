package com.checkout.payment.gateway.infrastructure;

import com.checkout.payment.gateway.application.port.BankOutcome;
import com.checkout.payment.gateway.application.port.PaymentMonitor;
import com.checkout.payment.gateway.application.port.RepeatAnswer;
import com.checkout.payment.gateway.domain.aggregate.PaymentState;
import com.checkout.payment.gateway.domain.valueobject.PaymentId;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Counts what happens. Payment ids stay out of it: each one would be a new series in Prometheus.
 * The counters exist from the start, so what nobody has seen yet shows 0.
 */
public class MicrometerPaymentMonitor implements PaymentMonitor {

  private static final String STATE = "state";
  private static final String ANSWER = "answer";

  private final AtomicInteger atTheBank = new AtomicInteger();
  private final Counter started;
  private final Counter outcomeNotSaved;
  private final Counter gaveUp;
  private final Map<PaymentState, Counter> finished = new EnumMap<>(PaymentState.class);
  private final Map<RepeatAnswer, Counter> repeated = new EnumMap<>(RepeatAnswer.class);

  public MicrometerPaymentMonitor(MeterRegistry registry) {
    started =
        Counter.builder("payments.started")
            .description("Payments saved before asking the bank")
            .register(registry);
    outcomeNotSaved =
        Counter.builder("payments.outcome.not.saved")
            .description("Payments whose bank outcome could not be saved")
            .register(registry);
    gaveUp =
        Counter.builder("payments.given.up")
            .description("Stuck payments that were moved to Unknown")
            .register(registry);
    Gauge.builder("payments.at.the.bank", atTheBank, AtomicInteger::get)
        .description("Payments waiting for the bank right now")
        .register(registry);
    for (PaymentState state : PaymentState.values()) {
      if (state != PaymentState.PENDING) {
        finished.put(
            state,
            Counter.builder("payments.finished")
                .description("Payments by how they ended")
                .tag(STATE, state.name())
                .register(registry));
      }
    }
    for (RepeatAnswer answer : RepeatAnswer.values()) {
      repeated.put(
          answer,
          Counter.builder("payments.repeated")
              .description("Requests with a key that was used before, by what they got")
              .tag(ANSWER, answer.name())
              .register(registry));
    }
  }

  @Override
  public void started(PaymentId id) {
    started.increment();
    atTheBank.incrementAndGet();
  }

  @Override
  public void finished(PaymentId id, PaymentState state) {
    atTheBank.decrementAndGet();
    finished.get(state).increment();
  }

  @Override
  public void outcomeNotSaved(PaymentId id, BankOutcome outcome) {
    atTheBank.decrementAndGet();
    outcomeNotSaved.increment();
  }

  @Override
  public void repeated(PaymentId id, RepeatAnswer answer) {
    repeated.get(answer).increment();
  }

  /** It is not at the bank: the request that asked is long gone. */
  @Override
  public void gaveUpOn(PaymentId id) {
    gaveUp.increment();
  }
}
