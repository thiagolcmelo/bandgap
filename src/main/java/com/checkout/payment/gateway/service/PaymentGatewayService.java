package com.checkout.payment.gateway.service;

import com.checkout.payment.gateway.application.service.GetPaymentService;
import com.checkout.payment.gateway.application.service.IdempotentPaymentService;
import com.checkout.payment.gateway.application.service.ProcessPaymentService;
import com.checkout.payment.gateway.domain.aggregate.Payment;
import com.checkout.payment.gateway.domain.valueobject.CardDetails;
import com.checkout.payment.gateway.domain.valueobject.IdempotencyKey;
import com.checkout.payment.gateway.domain.valueobject.Money;
import com.checkout.payment.gateway.domain.valueobject.PaymentId;
import com.checkout.payment.gateway.exception.BankUnavailableException;
import com.checkout.payment.gateway.exception.EventProcessingException;
import com.checkout.payment.gateway.exception.PaymentOutcomeUnknownException;
import com.checkout.payment.gateway.model.PaymentMapper;
import com.checkout.payment.gateway.model.PostPaymentRequest;
import com.checkout.payment.gateway.model.PostPaymentResponse;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/** The HTTP-facing layer over the application services: it translates to and from the domain. */
@Service
public class PaymentGatewayService {

  private static final Logger LOG = LoggerFactory.getLogger(PaymentGatewayService.class);

  private final ProcessPaymentService processPaymentService;
  private final IdempotentPaymentService idempotentPaymentService;
  private final GetPaymentService getPaymentService;

  private final PaymentRequestValidator validator;

  public PaymentGatewayService(
      ProcessPaymentService processPaymentService,
      IdempotentPaymentService idempotentPaymentService,
      GetPaymentService getPaymentService,
      PaymentRequestValidator validator) {
    this.processPaymentService = processPaymentService;
    this.idempotentPaymentService = idempotentPaymentService;
    this.getPaymentService = getPaymentService;
    this.validator = validator;
  }

  public PostPaymentResponse getPaymentById(UUID id) {
    LOG.debug("Requesting access to to payment with ID {}", id);
    return getPaymentService
        .handle(new PaymentId(id))
        .flatMap(PaymentMapper::toResponse)
        .orElseThrow(() -> new EventProcessingException("Invalid ID " + id));
  }

  /**
   * @param idempotencyKey null if the merchant sent none, and then every request is a new payment
   */
  public PostPaymentResponse processPayment(
      PostPaymentRequest paymentRequest, String idempotencyKey) {
    validator.validate(paymentRequest, idempotencyKey);
    CardDetails card = PaymentMapper.toCard(paymentRequest);
    Money money = PaymentMapper.toMoney(paymentRequest);
    Payment payment =
        idempotencyKey == null
            ? processPaymentService.handle(card, money)
            : idempotentPaymentService.handle(new IdempotencyKey(idempotencyKey), card, money);
    LOG.atInfo()
        .addKeyValue("paymentId", payment.id().value())
        .addKeyValue("state", payment.state())
        .log("Payment {} is {}", payment.id().value(), payment.state());
    return switch (payment.state()) {
      case AUTHORIZED, DECLINED -> PaymentMapper.toResponse(payment).orElseThrow();
      case FAILED -> throw new BankUnavailableException();
      case UNKNOWN -> throw new PaymentOutcomeUnknownException(payment.id().value());
      case PENDING -> throw new IllegalStateException("A processed payment can't be pending");
    };
  }
}
