package com.checkout.payment.gateway.exception;

/** The bank did not process the payment, so the shopper was not charged. */
public class BankUnavailableException extends RuntimeException {

  public BankUnavailableException() {
    super("Bank unavailable");
  }
}
