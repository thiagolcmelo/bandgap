package com.checkout.payment.gateway.application.service;

import com.checkout.payment.gateway.application.port.PaymentMonitor;
import com.checkout.payment.gateway.application.port.StuckPayments;
import com.checkout.payment.gateway.domain.aggregate.Payment;
import com.checkout.payment.gateway.domain.aggregate.PaymentState;
import com.checkout.payment.gateway.domain.aggregate.TransitionActor;
import com.checkout.payment.gateway.domain.aggregate.TransitionReason;
import com.checkout.payment.gateway.domain.exception.StalePaymentException;
import com.checkout.payment.gateway.domain.repository.PaymentRepository;
import com.checkout.payment.gateway.domain.valueobject.PaymentId;

/**
 * Moves stuck payments to Unknown, which is the truth: the bank may have charged the shopper, and
 * we don't know. It never asks the bank again, because that could charge twice.
 */
public class SettleStuckPaymentsService {

  private static final int AT_MOST = 100;

  private final StuckPayments stuckPayments;
  private final PaymentRepository payments;
  private final PaymentMonitor monitor;

  public SettleStuckPaymentsService(
      StuckPayments stuckPayments, PaymentRepository payments, PaymentMonitor monitor) {
    this.stuckPayments = stuckPayments;
    this.payments = payments;
    this.monitor = monitor;
  }

  /** What is left over, or could not be saved, is found again the next time. */
  public void settle() {
    RuntimeException failure = null;
    for (PaymentId id : stuckPayments.find(AT_MOST)) {
      try {
        payments.findById(id).ifPresent(this::giveUpOn);
      } catch (StalePaymentException e) {
        // Its own request, or the job of another gateway, was faster. Theirs counts.
      } catch (RuntimeException e) {
        failure = e;
      }
    }
    if (failure != null) {
      throw failure;
    }
  }

  private void giveUpOn(Payment payment) {
    if (payment.state() != PaymentState.PENDING) {
      return;
    }
    payment.transitionTo(
        PaymentState.UNKNOWN,
        TransitionReason.NO_OUTCOME_IN_TIME,
        TransitionActor.STUCK_PAYMENTS_JOB);
    payments.save(payment);
    monitor.gaveUpOn(payment.id());
  }
}
