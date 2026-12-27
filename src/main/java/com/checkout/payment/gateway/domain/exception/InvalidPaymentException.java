package com.checkout.payment.gateway.domain.exception;

/** The data given can't form a payment. The message never contains card data. */
public class InvalidPaymentException extends RuntimeException {

  public InvalidPaymentException(String message) {
    super(message);
  }
}
