package com.checkout.payment.gateway.application.port;

import java.util.Objects;

/** Tells whether two requests ask for the same payment, without keeping what they contained. */
public record PaymentDetailsFingerprint(String value) {

  public PaymentDetailsFingerprint {
    Objects.requireNonNull(value, "value");
  }

  @Override
  public String toString() {
    return "PaymentDetailsFingerprint[redacted]";
  }
}
