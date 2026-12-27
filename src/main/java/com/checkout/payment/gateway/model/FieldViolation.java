package com.checkout.payment.gateway.model;

/** One field of a request and what is wrong with it. Never carries the value. */
public record FieldViolation(String field, String message) {}
