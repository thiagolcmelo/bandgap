package com.checkout.payment.gateway.exception;

import com.checkout.payment.gateway.application.exception.OutcomeNotSavedException;
import com.checkout.payment.gateway.domain.exception.InvalidPaymentException;
import com.checkout.payment.gateway.model.ErrorResponse;
import com.checkout.payment.gateway.model.FieldViolation;
import com.checkout.payment.gateway.model.RejectedPaymentResponse;
import com.checkout.payment.gateway.model.UnknownOutcomeResponse;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;

@ControllerAdvice
public class CommonExceptionHandler {

  private static final Logger LOG = LoggerFactory.getLogger(CommonExceptionHandler.class);

  /** An unknown id is the caller's mistake, not ours, so it isn't an error in our log. */
  @ExceptionHandler(EventProcessingException.class)
  public ResponseEntity<ErrorResponse> handleException(EventProcessingException ex) {
    LOG.info("Payment not found: {}", ex.getMessage());
    return new ResponseEntity<>(new ErrorResponse("Page not found"), HttpStatus.NOT_FOUND);
  }

  @ExceptionHandler(InvalidPaymentException.class)
  public ResponseEntity<RejectedPaymentResponse> handleInvalidPayment(InvalidPaymentException ex) {
    return rejected(ex.getMessage(), List.of());
  }

  @ExceptionHandler(PaymentRejectedException.class)
  public ResponseEntity<RejectedPaymentResponse> handleRejected(PaymentRejectedException ex) {
    return rejected(ex.getMessage(), ex.violations());
  }

  /** The parser's own message is neither returned nor logged: it can quote the request. */
  @ExceptionHandler(HttpMessageNotReadableException.class)
  public ResponseEntity<RejectedPaymentResponse> handleUnreadable(
      HttpMessageNotReadableException ex) {
    return rejected("The request body could not be read", List.of());
  }

  private static ResponseEntity<RejectedPaymentResponse> rejected(
      String message, List<FieldViolation> violations) {
    LOG.info(
        "Payment rejected, fields {}", violations.stream().map(FieldViolation::field).toList());
    return new ResponseEntity<>(
        RejectedPaymentResponse.of(message, violations), HttpStatus.BAD_REQUEST);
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

  private static ResponseEntity<UnknownOutcomeResponse> outcomeUnknown(UUID paymentId) {
    return new ResponseEntity<>(UnknownOutcomeResponse.of(paymentId), HttpStatus.GATEWAY_TIMEOUT);
  }
}
