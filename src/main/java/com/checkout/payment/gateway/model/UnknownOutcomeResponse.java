package com.checkout.payment.gateway.model;

import java.util.UUID;

/** The answer when the card may have been charged. The id lets the merchant ask us about it. */
public record UnknownOutcomeResponse(UUID id, String message) {

  private static final String WARNING =
      "The payment outcome is unknown and the card may have been charged";

  public static UnknownOutcomeResponse of(UUID id) {
    return new UnknownOutcomeResponse(id, WARNING);
  }
}
