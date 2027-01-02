package com.checkout.payment.gateway.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.checkout.payment.gateway.application.port.BankOutcome;
import com.checkout.payment.gateway.application.port.PaymentMonitor;
import com.checkout.payment.gateway.application.port.RepeatAnswer;
import com.checkout.payment.gateway.domain.aggregate.PaymentState;
import com.checkout.payment.gateway.domain.valueobject.PaymentId;
import com.checkout.payment.gateway.fixtures.RecordingPaymentMonitor;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PaymentMonitorsTest {

  private static final PaymentId ID = new PaymentId(UUID.randomUUID());

  @Test
  void brokenMonitorStopsNeitherThePaymentNorTheOtherMonitors() {
    PaymentMonitor broken =
        mock(
            PaymentMonitor.class,
            call -> {
              throw new IllegalStateException("a bug in a monitor");
            });
    RecordingPaymentMonitor working = new RecordingPaymentMonitor();
    PaymentMonitors monitors = new PaymentMonitors(broken, working);

    monitors.started(ID);
    monitors.repeated(ID, RepeatAnswer.STILL_IN_PROGRESS);
    monitors.outcomeNotSaved(ID, BankOutcome.AUTHORIZED);
    monitors.finished(ID, PaymentState.AUTHORIZED);
    monitors.gaveUpOn(ID);

    assertThat(working.events())
        .containsExactly(
            "started",
            "repeated STILL_IN_PROGRESS",
            "not saved AUTHORIZED",
            "finished AUTHORIZED",
            "gave up");
  }
}
