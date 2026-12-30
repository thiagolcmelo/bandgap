package com.checkout.payment.gateway.exception;

/**
 * Stands in for another exception in the log. It keeps the types and stack traces but drops the
 * messages, because a library's message can quote the data it failed on, such as a card number.
 */
final class RedactedException extends Exception {

  private RedactedException(Throwable original) {
    super(
        original.getClass().getName(),
        original.getCause() == null ? null : new RedactedException(original.getCause()));
    setStackTrace(original.getStackTrace());
  }

  static RedactedException of(Throwable original) {
    return new RedactedException(original);
  }
}
