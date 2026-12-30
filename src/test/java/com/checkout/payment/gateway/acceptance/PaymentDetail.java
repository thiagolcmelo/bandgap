package com.checkout.payment.gateway.acceptance;

import com.checkout.payment.gateway.fixtures.PaymentRequestJson;
import com.checkout.payment.gateway.fixtures.PaymentRequestJson.Field;
import java.util.Arrays;

/** The details of a payment, as the feature files name them and as the API does. */
enum PaymentDetail {
  CARD_NUMBER("card number", "cardNumber"),
  EXPIRY_DATE("expiry date", "expiryDate"),
  CURRENCY("currency", "currency"),
  AMOUNT("amount", "amount"),
  SECURITY_CODE("security code", "cvv");

  private final String words;
  private final String apiName;

  PaymentDetail(String words, String apiName) {
    this.words = words;
    this.apiName = apiName;
  }

  static PaymentDetail from(String words) {
    return Arrays.stream(values())
        .filter(detail -> detail.words.equals(words))
        .findFirst()
        .orElseThrow(() -> new IllegalArgumentException("Not a payment detail: " + words));
  }

  String apiName() {
    return apiName;
  }

  void set(PaymentRequestJson request, String value) {
    switch (this) {
      case CARD_NUMBER -> request.with(Field.CARD_NUMBER, value);
      case CURRENCY -> request.with(Field.CURRENCY, value);
      case AMOUNT -> request.with(Field.AMOUNT, Integer.valueOf(value));
      case SECURITY_CODE -> request.with(Field.CVV_CODE, value);
      case EXPIRY_DATE -> throw new IllegalArgumentException("Use the expired card step");
    }
  }
}
