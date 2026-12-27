package com.checkout.payment.gateway.application.service;

import com.checkout.payment.gateway.application.port.AcquiringBank;
import com.checkout.payment.gateway.application.port.PaymentIdGenerator;
import com.checkout.payment.gateway.domain.aggregate.Payment;
import com.checkout.payment.gateway.domain.aggregate.PaymentState;
import com.checkout.payment.gateway.domain.exception.InvalidPaymentException;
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
    if (card.expiry().isExpiredAt(YearMonth.now(clock))) {
      throw new InvalidPaymentException("Card has expired");
    }
    PaymentState state =
        switch (bank.authorize(card, money)) {
          case AUTHORIZED -> PaymentState.AUTHORIZED;
          case DECLINED -> PaymentState.DECLINED;
        };
    Payment payment = new Payment(ids.next(), state, card.summary(), money);
    payments.save(payment);
    return payment;
  }
}
