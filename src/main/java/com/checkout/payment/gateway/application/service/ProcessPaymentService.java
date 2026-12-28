package com.checkout.payment.gateway.application.service;

import com.checkout.payment.gateway.application.port.AcquiringBank;
import com.checkout.payment.gateway.application.port.BankDecision;
import com.checkout.payment.gateway.application.port.PaymentIdGenerator;
import com.checkout.payment.gateway.domain.aggregate.Payment;
import com.checkout.payment.gateway.domain.aggregate.PaymentState;
import com.checkout.payment.gateway.domain.aggregate.TransitionActor;
import com.checkout.payment.gateway.domain.aggregate.TransitionReason;
import com.checkout.payment.gateway.domain.repository.PaymentRepository;
import com.checkout.payment.gateway.domain.valueobject.CardDetails;
import com.checkout.payment.gateway.domain.valueobject.Money;
import java.time.Clock;
import java.time.YearMonth;

public class ProcessPaymentService {

  private final AcquiringBank bank;
  private final PaymentRepository payments;
  private final PaymentIdGenerator ids;
  private final Clock clock;

  public ProcessPaymentService(
      AcquiringBank bank, PaymentRepository payments, PaymentIdGenerator ids, Clock clock) {
    this.bank = bank;
    this.payments = payments;
    this.ids = ids;
    this.clock = clock;
  }

  /** Nothing is saved if the bank is unavailable. The bank-failure step changes that. */
  public Payment handle(CardDetails card, Money money) {
    card.expiry().requireNotExpiredAt(YearMonth.now(clock));
    Payment payment = Payment.pending(ids.next(), card.summary(), money);
    BankDecision decision = bank.authorize(card, money);
    payment.transitionTo(
        stateAfter(decision), reasonFor(decision), TransitionActor.PAYMENT_PROCESSING);
    payments.save(payment);
    return payment;
  }

  private static PaymentState stateAfter(BankDecision decision) {
    return switch (decision) {
      case AUTHORIZED -> PaymentState.AUTHORIZED;
      case DECLINED -> PaymentState.DECLINED;
    };
  }

  private static TransitionReason reasonFor(BankDecision decision) {
    return switch (decision) {
      case AUTHORIZED -> TransitionReason.BANK_AUTHORIZED;
      case DECLINED -> TransitionReason.BANK_DECLINED;
    };
  }
}
