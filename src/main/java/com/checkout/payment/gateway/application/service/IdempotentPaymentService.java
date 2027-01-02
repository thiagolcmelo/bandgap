package com.checkout.payment.gateway.application.service;

import com.checkout.payment.gateway.application.exception.IdempotencyKeyReusedException;
import com.checkout.payment.gateway.application.exception.PaymentInProgressException;
import com.checkout.payment.gateway.application.port.IdempotencyClaim;
import com.checkout.payment.gateway.application.port.IdempotencyStore;
import com.checkout.payment.gateway.application.port.PaymentDetailsFingerprinter;
import com.checkout.payment.gateway.application.port.PaymentIdGenerator;
import com.checkout.payment.gateway.application.port.PaymentMonitor;
import com.checkout.payment.gateway.application.port.RepeatAnswer;
import com.checkout.payment.gateway.domain.aggregate.Payment;
import com.checkout.payment.gateway.domain.aggregate.PaymentState;
import com.checkout.payment.gateway.domain.repository.PaymentRepository;
import com.checkout.payment.gateway.domain.valueobject.CardDetails;
import com.checkout.payment.gateway.domain.valueobject.IdempotencyKey;
import com.checkout.payment.gateway.domain.valueobject.Money;
import com.checkout.payment.gateway.domain.valueobject.PaymentId;
import java.util.Optional;

/** One key means one payment, and the bank is asked at most once for it. */
public class IdempotentPaymentService {

  private final ProcessPaymentService processPayment;
  private final IdempotencyStore store;
  private final PaymentDetailsFingerprinter fingerprinter;
  private final PaymentRepository payments;
  private final PaymentIdGenerator ids;
  private final PaymentMonitor monitor;

  public IdempotentPaymentService(
      ProcessPaymentService processPayment,
      IdempotencyStore store,
      PaymentDetailsFingerprinter fingerprinter,
      PaymentRepository payments,
      PaymentIdGenerator ids,
      PaymentMonitor monitor) {
    this.processPayment = processPayment;
    this.store = store;
    this.fingerprinter = fingerprinter;
    this.payments = payments;
    this.ids = ids;
    this.monitor = monitor;
  }

  /**
   * @throws PaymentInProgressException if the first request with this key has no outcome yet
   * @throws IdempotencyKeyReusedException if the key was used for a different payment
   */
  public Payment handle(IdempotencyKey key, CardDetails card, Money money) {
    IdempotencyClaim claim = store.claim(key, fingerprinter.fingerprint(card, money), ids.next());
    return switch (claim.outcome()) {
      case CLAIMED ->
          processPayment.askBank(openOrRelease(key, claim.paymentId(), card, money), card, money);
      case TAKEN_WITH_SAME_DETAILS -> outcomeOf(claim.paymentId());
      case TAKEN_WITH_DIFFERENT_DETAILS -> {
        monitor.repeated(claim.paymentId(), RepeatAnswer.DIFFERENT_DETAILS);
        throw new IdempotencyKeyReusedException();
      }
    };
  }

  /**
   * The only place that gives a key back: the bank was not asked yet, so trying again is safe. Once
   * it may have been asked, the key is kept whatever happens.
   */
  private Payment openOrRelease(
      IdempotencyKey key, PaymentId paymentId, CardDetails card, Money money) {
    try {
      return processPayment.open(paymentId, card, money);
    } catch (RuntimeException | Error e) {
      store.release(key, paymentId);
      throw e;
    }
  }

  /** Read from the payment itself, so there is no second copy of the result to keep in step. */
  private Payment outcomeOf(PaymentId id) {
    Optional<Payment> finished =
        payments.findById(id).filter(payment -> payment.state() != PaymentState.PENDING);
    monitor.repeated(
        id, finished.isPresent() ? RepeatAnswer.SAME_OUTCOME : RepeatAnswer.STILL_IN_PROGRESS);
    return finished.orElseThrow(() -> new PaymentInProgressException(id));
  }
}
