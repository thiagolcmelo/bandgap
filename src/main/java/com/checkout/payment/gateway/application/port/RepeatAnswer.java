package com.checkout.payment.gateway.application.port;

/** What a merchant gets when a request comes with a key that was used before. */
public enum RepeatAnswer {
  SAME_OUTCOME,
  STILL_IN_PROGRESS,
  DIFFERENT_DETAILS
}
