package com.checkout.payment.gateway.infrastructure;

import com.checkout.payment.gateway.application.port.BankOutcome;
import com.checkout.payment.gateway.application.port.PaymentMonitor;
import com.checkout.payment.gateway.application.port.RepeatAnswer;
import com.checkout.payment.gateway.domain.aggregate.PaymentState;
import com.checkout.payment.gateway.domain.valueobject.PaymentId;
import java.util.List;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Tells several monitors. One that fails is logged and can't stop a payment, or the others. */
public class PaymentMonitors implements PaymentMonitor {

  private static final Logger LOG = LoggerFactory.getLogger(PaymentMonitors.class);

  private final List<PaymentMonitor> monitors;

  public PaymentMonitors(PaymentMonitor... monitors) {
    this.monitors = List.of(monitors);
  }

  @Override
  public void started(PaymentId id) {
    tell(monitor -> monitor.started(id));
  }

  @Override
  public void finished(PaymentId id, PaymentState state) {
    tell(monitor -> monitor.finished(id, state));
  }

  @Override
  public void outcomeNotSaved(PaymentId id, BankOutcome outcome) {
    tell(monitor -> monitor.outcomeNotSaved(id, outcome));
  }

  @Override
  public void repeated(PaymentId id, RepeatAnswer answer) {
    tell(monitor -> monitor.repeated(id, answer));
  }

  @Override
  public void gaveUpOn(PaymentId id) {
    tell(monitor -> monitor.gaveUpOn(id));
  }

  private void tell(Consumer<PaymentMonitor> event) {
    for (PaymentMonitor monitor : monitors) {
      try {
        event.accept(monitor);
      } catch (RuntimeException e) {
        LOG.warn("{} failed", monitor.getClass().getSimpleName(), e);
      }
    }
  }
}
