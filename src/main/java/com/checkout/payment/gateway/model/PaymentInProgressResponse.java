package com.checkout.payment.gateway.model;

import java.util.UUID;

/** The answer to a repeat that came too early. The id lets the merchant look the payment up. */
public record PaymentInProgressResponse(UUID id, String message) {}
