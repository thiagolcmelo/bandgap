package com.checkout.payment.gateway.application.service;

import com.checkout.payment.gateway.application.exception.AcquiringBankAuthorizeException;
import com.checkout.payment.gateway.application.exception.OutcomeNotSavedException;
import com.checkout.payment.gateway.application.port.AcquiringBank;
import com.checkout.payment.gateway.application.port.BankOutcome;
import com.checkout.payment.gateway.application.port.PaymentIdGenerator;
import com.checkout.payment.gateway.application.port.PaymentMonitor;
import com.checkout.payment.gateway.domain.aggregate.Payment;
import com.checkout.payment.gateway.domain.aggregate.PaymentState;
import com.checkout.payment.gateway.domain.aggregate.TransitionActor;
import com.checkout.payment.gateway.domain.aggregate.TransitionReason;
import com.checkout.payment.gateway.domain.repository.PaymentRepository;
import com.checkout.payment.gateway.domain.valueobject.CardDetails;
import com.checkout.payment.gateway.domain.valueobject.Money;
import com.checkout.payment.gateway.domain.valueobject.PaymentId;
import java.time.Clock;
import java.time.YearMonth;

public class ProcessPaymentService {

  private final AcquiringBank bank;
  private final PaymentRepository payments;
  private final PaymentIdGenerator ids;
  private final PaymentMonitor monitor;
  private final Clock clock;

  public ProcessPaymentService(
      AcquiringBank bank,
      PaymentRepository payments,
      PaymentIdGenerator ids,
      PaymentMonitor monitor,
      Clock clock) {
    this.bank = bank;
    this.payments = payments;
    this.ids = ids;
    this.monitor = monitor;
    this.clock = clock;
  }

  /**
   * @throws OutcomeNotSavedException if the bank answered but its answer could not be stored
   */
  public Payment handle(CardDetails card, Money money) {
    return askBank(open(ids.next(), card, money), card, money);
  }

  /**
   * Saved before the bank is asked, so a crash or a timeout can't leave an unrecorded charge. If
   * this fails, nobody was charged.
   */
  Payment open(PaymentId id, CardDetails card, Money money) {
    card.expiry().requireNotExpiredAt(YearMonth.now(clock));
    return payments.save(Payment.pending(id, card.summary(), money));
  }

  /** From here on the shopper may be charged, whatever happens. */
  Payment askBank(Payment payment, CardDetails card, Money money) {
    monitor.started(payment.id());
    BankOutcome outcome;
    try {
      outcome = bank.authorize(card, money);
    } catch (RuntimeException e) {
      recordOutcome(payment, BankOutcome.UNKNOWN);
      throw new AcquiringBankAuthorizeException(payment.id(), e);
    }
    return recordOutcome(payment, outcome);
  }

  /**
   * Whatever stops the save, the bank has already acted, so this can't pass as an ordinary error.
   */
  private Payment saveOutcome(Payment payment, BankOutcome outcome) {
    try {
      return payments.save(payment);
    } catch (RuntimeException e) {
      monitor.outcomeNotSaved(payment.id(), outcome);
      throw new OutcomeNotSavedException(payment.id(), outcome, e);
    }
  }

  private static PaymentState stateAfter(BankOutcome outcome) {
    return switch (outcome) {
      case AUTHORIZED -> PaymentState.AUTHORIZED;
      case DECLINED -> PaymentState.DECLINED;
      case NOT_PROCESSED -> PaymentState.FAILED;
      case UNKNOWN -> PaymentState.UNKNOWN;
    };
  }

  private static TransitionReason reasonFor(BankOutcome outcome) {
    return switch (outcome) {
      case AUTHORIZED -> TransitionReason.BANK_AUTHORIZED;
      case DECLINED -> TransitionReason.BANK_DECLINED;
      case NOT_PROCESSED -> TransitionReason.BANK_DID_NOT_PROCESS;
      case UNKNOWN -> TransitionReason.BANK_OUTCOME_UNKNOWN;
    };
  }

  private Payment recordOutcome(Payment payment, BankOutcome outcome) {
    payment.transitionTo(
        stateAfter(outcome), reasonFor(outcome), TransitionActor.PAYMENT_PROCESSING);
    Payment saved = saveOutcome(payment, outcome);
    monitor.finished(saved.id(), saved.state());
    return saved;
  }
}
