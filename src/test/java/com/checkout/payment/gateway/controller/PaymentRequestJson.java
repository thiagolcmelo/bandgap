package com.checkout.payment.gateway.controller;

import static com.checkout.payment.gateway.fixtures.TestCards.AUTHORIZED_NUMBER;
import static com.checkout.payment.gateway.fixtures.TestCards.CVV;
import static com.checkout.payment.gateway.fixtures.TestCards.VALID_EXPIRY;

import java.util.LinkedHashMap;
import java.util.Map;
import tools.jackson.databind.json.JsonMapper;

/** A valid payment request that a test changes one field of. */
final class PaymentRequestJson {

  enum Field {
    CARD_NUMBER("cardNumber", "card_number"),
    EXPIRY_MONTH("expiryMonth", "expiry_month"),
    EXPIRY_YEAR("expiryYear", "expiry_year"),
    CURRENCY("currency", "currency"),
    AMOUNT("amount", "amount"),
    CVV_CODE("cvv", "cvv");

    private final String camelCase;
    private final String snakeCase;

    Field(String camelCase, String snakeCase) {
      this.camelCase = camelCase;
      this.snakeCase = snakeCase;
    }

    String camelCaseName() {
      return camelCase;
    }
  }

  static final String CURRENCY = "GBP";
  static final int AMOUNT = 100;

  private final Map<Field, Object> values = new LinkedHashMap<>();

  static PaymentRequestJson valid() {
    return new PaymentRequestJson()
        .with(Field.CARD_NUMBER, AUTHORIZED_NUMBER)
        .with(Field.EXPIRY_MONTH, VALID_EXPIRY.getMonthValue())
        .with(Field.EXPIRY_YEAR, VALID_EXPIRY.getYear())
        .with(Field.CURRENCY, CURRENCY)
        .with(Field.AMOUNT, AMOUNT)
        .with(Field.CVV_CODE, CVV);
  }

  PaymentRequestJson with(Field field, Object value) {
    values.put(field, value);
    return this;
  }

  PaymentRequestJson without(Field field) {
    values.remove(field);
    return this;
  }

  String camelCase() {
    return json(false);
  }

  String snakeCase() {
    return json(true);
  }

  private String json(boolean snake) {
    Map<String, Object> named = new LinkedHashMap<>();
    values.forEach((field, value) -> named.put(snake ? field.snakeCase : field.camelCase, value));
    return JsonMapper.shared().writeValueAsString(named);
  }
}
