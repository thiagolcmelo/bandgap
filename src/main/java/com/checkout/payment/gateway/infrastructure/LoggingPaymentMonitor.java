package com.checkout.payment.gateway.infrastructure;

import com.checkout.payment.gateway.application.port.BankOutcome;
import com.checkout.payment.gateway.application.port.PaymentMonitor;
import com.checkout.payment.gateway.application.port.RepeatAnswer;
import com.checkout.payment.gateway.domain.aggregate.PaymentState;
import com.checkout.payment.gateway.domain.valueobject.PaymentId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;

/**
 * Tells each payment's story in the log. From its first event on, every line written by the same
 * request carries the payment's id, also those of classes that don't know it, such as the bank
 * client. {@link PaymentLogContextFilter} ends that with the request.
 */
public class LoggingPaymentMonitor implements PaymentMonitor {

  static final String PAYMENT_ID = "paymentId";

  private static final Logger LOG = LoggerFactory.getLogger(LoggingPaymentMonitor.class);

  @Override
  public void started(PaymentId id) {
    MDC.put(PAYMENT_ID, id.value().toString());
    LOG.info("Payment {} started", id.value());
  }

  @Override
  public void finished(PaymentId id, PaymentState state) {
    LOG.atInfo().addKeyValue("state", state).log("Payment {} is {}", id.value(), state);
  }

  /** The exception that follows is logged as an error, with its cause. */
  @Override
  public void outcomeNotSaved(PaymentId id, BankOutcome outcome) {
    LOG.warn("Payment {} has the bank outcome {}, which is not saved", id.value(), outcome);
  }

  @Override
  public void repeated(PaymentId id, RepeatAnswer answer) {
    MDC.put(PAYMENT_ID, id.value().toString());
    LOG.atInfo().addKeyValue("answer", answer).log("Payment {} repeated: {}", id.value(), answer);
  }

  /** The job has no request whose end would clear the id, so this line carries it alone. */
  @Override
  public void gaveUpOn(PaymentId id) {
    LOG.atWarn()
        .addKeyValue(PAYMENT_ID, id.value())
        .addKeyValue("state", PaymentState.UNKNOWN)
        .log("Payment {} was stuck and is now UNKNOWN", id.value());
  }
}
