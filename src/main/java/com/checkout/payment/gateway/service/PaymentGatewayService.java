package com.checkout.payment.gateway.service;

import com.checkout.payment.gateway.application.service.GetPaymentService;
import com.checkout.payment.gateway.application.service.ProcessPaymentService;
import com.checkout.payment.gateway.domain.aggregate.Payment;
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
  private final GetPaymentService getPaymentService;

  private final PaymentRequestValidator validator;

  public PaymentGatewayService(
      ProcessPaymentService processPaymentService,
      GetPaymentService getPaymentService,
      PaymentRequestValidator validator) {
    this.processPaymentService = processPaymentService;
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

  public PostPaymentResponse processPayment(PostPaymentRequest paymentRequest) {
    validator.validate(paymentRequest);
    Payment payment =
        processPaymentService.handle(
            PaymentMapper.toCard(paymentRequest), PaymentMapper.toMoney(paymentRequest));
    LOG.info("Payment {} is {}", payment.id().value(), payment.state());
    return switch (payment.state()) {
      case AUTHORIZED, DECLINED -> PaymentMapper.toResponse(payment).orElseThrow();
      case FAILED -> throw new BankUnavailableException();
      case UNKNOWN -> throw new PaymentOutcomeUnknownException(payment.id().value());
      case PENDING -> throw new IllegalStateException("A processed payment can't be pending");
    };
  }
}
