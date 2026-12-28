package com.checkout.payment.gateway.exception;

import java.util.UUID;

/** The bank gave no clear answer, so the shopper may have been charged. */
public class PaymentOutcomeUnknownException extends RuntimeException {

  private final UUID paymentId;

  public PaymentOutcomeUnknownException(UUID paymentId) {
    super("The payment outcome is unknown and the card may have been charged");
    this.paymentId = paymentId;
  }

  public UUID paymentId() {
    return paymentId;
  }
}
