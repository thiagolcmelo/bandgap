package com.checkout.payment.gateway.model;

import java.util.UUID;

/** The answer when the card may have been charged. The id lets the merchant ask us about it. */
public record UnknownOutcomeResponse(UUID id, String message) {}
