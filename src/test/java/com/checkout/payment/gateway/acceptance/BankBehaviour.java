package com.checkout.payment.gateway.acceptance;

import java.util.Arrays;

/** What the bank does with every payment, as the feature files word it. */
public enum BankBehaviour {
  APPROVES("approves payments"),
  DECLINES("declines payments"),
  UNAVAILABLE("is unavailable"),
  UNREACHABLE("cannot be reached"),
  HANGS_UP("hangs up after receiving the payment"),
  FAILS("reports an error of its own"),
  TALKS_NONSENSE("sends an answer that makes no sense");

  private final String words;

  BankBehaviour(String words) {
    this.words = words;
  }

  static BankBehaviour from(String words) {
    return Arrays.stream(values())
        .filter(behaviour -> behaviour.words.equals(words))
        .findFirst()
        .orElseThrow(() -> new IllegalArgumentException("The bank can't do this: " + words));
  }
}
