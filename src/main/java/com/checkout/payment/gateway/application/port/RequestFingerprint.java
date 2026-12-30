package com.checkout.payment.gateway.application.port;

import java.util.Objects;

/** Tells whether two requests ask for the same payment, without keeping what they contained. */
public record RequestFingerprint(String value) {

  public RequestFingerprint {
    Objects.requireNonNull(value, "value");
  }

  @Override
  public String toString() {
    return "RequestFingerprint[redacted]";
  }
}
