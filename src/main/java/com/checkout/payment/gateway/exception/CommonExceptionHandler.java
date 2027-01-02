package com.checkout.payment.gateway.exception;

import com.checkout.payment.gateway.application.exception.AcquiringBankAuthorizeException;
import com.checkout.payment.gateway.application.exception.IdempotencyKeyReusedException;
import com.checkout.payment.gateway.application.exception.OutcomeNotSavedException;
import com.checkout.payment.gateway.application.exception.PaymentInProgressException;
import com.checkout.payment.gateway.application.port.BankOutcome;
import com.checkout.payment.gateway.domain.exception.InvalidPaymentException;
import com.checkout.payment.gateway.model.ErrorResponse;
import com.checkout.payment.gateway.model.FieldViolation;
import com.checkout.payment.gateway.model.PaymentInProgressResponse;
import com.checkout.payment.gateway.model.RejectedPaymentResponse;
import com.checkout.payment.gateway.model.UnknownOutcomeResponse;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Turns every exception into a JSON answer with a message. The base class knows Spring's own
 * exceptions, such as a wrong method or media type, and which status each one gets.
 */
@ControllerAdvice
public class CommonExceptionHandler extends ResponseEntityExceptionHandler {

  private static final Logger LOG = LoggerFactory.getLogger(CommonExceptionHandler.class);

  private static final String REJECTED = "payments.rejected";
  private static final String FIELD = "field";
  private static final String WHOLE_REQUEST = "request";

  private final MeterRegistry registry;

  public CommonExceptionHandler(MeterRegistry registry) {
    this.registry = registry;
  }

  /** An unknown id is the caller's mistake, not ours, so it isn't an error in our log. */
  @ExceptionHandler(EventProcessingException.class)
  public ResponseEntity<ErrorResponse> handleException(EventProcessingException ex) {
    LOG.info("Payment not found: {}", ex.getMessage());
    return new ResponseEntity<>(new ErrorResponse("Page not found"), HttpStatus.NOT_FOUND);
  }

  @ExceptionHandler(InvalidPaymentException.class)
  public ResponseEntity<Object> handleInvalidPayment(InvalidPaymentException ex) {
    return rejected(ex.getMessage(), List.of());
  }

  @ExceptionHandler(PaymentRejectedException.class)
  public ResponseEntity<Object> handleRejected(PaymentRejectedException ex) {
    return rejected(ex.getMessage(), ex.violations());
  }

  /** The parser's own message is neither returned nor logged: it can quote the request. */
  @Override
  protected ResponseEntity<Object> handleHttpMessageNotReadable(
      HttpMessageNotReadableException ex,
      HttpHeaders headers,
      HttpStatusCode status,
      WebRequest request) {
    return rejected("The request body could not be read", List.of());
  }

  /** Spring's own exceptions keep their status and headers. Only the body is ours. */
  @Override
  protected ResponseEntity<Object> handleExceptionInternal(
      Exception ex, Object body, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
    String reason = HttpStatus.valueOf(status.value()).getReasonPhrase();
    return super.handleExceptionInternal(ex, new ErrorResponse(reason), headers, status, request);
  }

  @ExceptionHandler(PaymentInProgressException.class)
  public ResponseEntity<PaymentInProgressResponse> handleInProgress(PaymentInProgressException ex) {
    return new ResponseEntity<>(
        new PaymentInProgressResponse(ex.paymentId().value(), ex.getMessage()),
        HttpStatus.CONFLICT);
  }

  @ExceptionHandler(IdempotencyKeyReusedException.class)
  public ResponseEntity<ErrorResponse> handleKeyReused(IdempotencyKeyReusedException ex) {
    return new ResponseEntity<>(
        new ErrorResponse(ex.getMessage()), HttpStatus.UNPROCESSABLE_CONTENT);
  }

  /** Everything nobody foresaw. The merchant learns nothing about our internals. */
  @ExceptionHandler(Exception.class)
  public ResponseEntity<ErrorResponse> handleUnexpected(Exception ex) {
    LOG.error("Unexpected error", RedactedException.of(ex));
    return new ResponseEntity<>(
        new ErrorResponse("Something went wrong"), HttpStatus.INTERNAL_SERVER_ERROR);
  }

  private ResponseEntity<Object> rejected(String message, List<FieldViolation> violations) {
    countRejection(violations);
    LOG.info(
        "Payment rejected, fields {}", violations.stream().map(FieldViolation::field).toList());
    return new ResponseEntity<>(
        RejectedPaymentResponse.of(message, violations), HttpStatus.BAD_REQUEST);
  }

  /** A request we could not read at all has no field to blame. */
  private void countRejection(List<FieldViolation> violations) {
    if (violations.isEmpty()) {
      registry.counter(REJECTED, FIELD, WHOLE_REQUEST).increment();
    }
    violations.forEach(
        violation -> registry.counter(REJECTED, FIELD, violation.field()).increment());
  }

  @ExceptionHandler(BankUnavailableException.class)
  public ResponseEntity<ErrorResponse> handleBankUnavailable(BankUnavailableException ex) {
    return new ResponseEntity<>(new ErrorResponse(ex.getMessage()), HttpStatus.BAD_GATEWAY);
  }

  @ExceptionHandler(PaymentOutcomeUnknownException.class)
  public ResponseEntity<UnknownOutcomeResponse> handleOutcomeUnknown(
      PaymentOutcomeUnknownException ex) {
    return outcomeUnknown(ex.paymentId());
  }

  /**
   * We may know the outcome, but we have no record of it, so the merchant gets the same warning.
   */
  @ExceptionHandler(OutcomeNotSavedException.class)
  public ResponseEntity<UnknownOutcomeResponse> handleOutcomeNotSaved(OutcomeNotSavedException ex) {
    LOG.error(
        "Payment {} could not be saved, bank outcome {}",
        ex.paymentId().value(),
        ex.outcome(),
        RedactedException.of(ex));
    return outcomeUnknown(ex.paymentId().value());
  }

  /** The bank client failed, and we cannot be sure whether the shopper was charged. */
  @ExceptionHandler(AcquiringBankAuthorizeException.class)
  public ResponseEntity<UnknownOutcomeResponse> handleBankClientError(
      AcquiringBankAuthorizeException ex) {
    LOG.error(
        "Payment {} could not be authorized, bank outcome {}",
        ex.paymentId().value(),
        BankOutcome.UNKNOWN,
        RedactedException.of(ex));
    return outcomeUnknown(ex.paymentId().value());
  }

  private static ResponseEntity<UnknownOutcomeResponse> outcomeUnknown(UUID paymentId) {
    return new ResponseEntity<>(UnknownOutcomeResponse.of(paymentId), HttpStatus.GATEWAY_TIMEOUT);
  }
}
