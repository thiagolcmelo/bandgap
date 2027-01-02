package com.checkout.payment.gateway.fixtures;

import com.checkout.payment.gateway.application.port.BankOutcome;
import com.checkout.payment.gateway.application.port.PaymentMonitor;
import com.checkout.payment.gateway.application.port.RepeatAnswer;
import com.checkout.payment.gateway.domain.aggregate.PaymentState;
import com.checkout.payment.gateway.domain.valueobject.PaymentId;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** Remembers the events in order, each as it would be said aloud. */
public final class RecordingPaymentMonitor implements PaymentMonitor {

  private final List<String> events = new CopyOnWriteArrayList<>();

  public List<String> events() {
    return events;
  }

  @Override
  public void started(PaymentId id) {
    events.add("started");
  }

  @Override
  public void finished(PaymentId id, PaymentState state) {
    events.add("finished " + state);
  }

  @Override
  public void outcomeNotSaved(PaymentId id, BankOutcome outcome) {
    events.add("not saved " + outcome);
  }

  @Override
  public void repeated(PaymentId id, RepeatAnswer answer) {
    events.add("repeated " + answer);
  }

  @Override
  public void gaveUpOn(PaymentId id) {
    events.add("gave up");
  }
}
