package com.checkout.payment.gateway.service;

import com.checkout.payment.gateway.domain.exception.InvalidPaymentException;
import com.checkout.payment.gateway.domain.valueobject.CardNumber;
import com.checkout.payment.gateway.domain.valueobject.Currency;
import com.checkout.payment.gateway.domain.valueobject.Cvv;
import com.checkout.payment.gateway.domain.valueobject.ExpiryDate;
import com.checkout.payment.gateway.domain.valueobject.IdempotencyKey;
import com.checkout.payment.gateway.domain.valueobject.Money;
import com.checkout.payment.gateway.exception.PaymentRejectedException;
import com.checkout.payment.gateway.model.FieldViolation;
import com.checkout.payment.gateway.model.PostPaymentRequest;
import java.time.Clock;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * Reports every problem with a request at once. The rules themselves belong to the domain's value
 * objects; this only asks each of them and notes which field failed.
 */
@Component
public class PaymentRequestValidator {

  private static final String IDEMPOTENCY_KEY_HEADER = "Idempotency-Key";

  private final Clock clock;

  public PaymentRequestValidator(Clock clock) {
    this.clock = clock;
  }

  /**
   * @param idempotencyKey null if the merchant sent none
   * @throws PaymentRejectedException naming each invalid field
   */
  public void validate(PostPaymentRequest request, String idempotencyKey) {
    List<FieldViolation> violations = new ArrayList<>();
    if (idempotencyKey != null) {
      check(violations, IDEMPOTENCY_KEY_HEADER, () -> new IdempotencyKey(idempotencyKey));
    }
    check(violations, "cardNumber", () -> new CardNumber(request.getCardNumber()));
    // A date can only be expired once it is a date, so the second check depends on the first.
    if (check(
        violations,
        "expiryMonth",
        () -> new ExpiryDate(request.getExpiryMonth(), request.getExpiryYear()))) {
      check(
          violations,
          "expiryDate",
          () ->
              new ExpiryDate(request.getExpiryMonth(), request.getExpiryYear())
                  .requireNotExpiredAt(YearMonth.now(clock)));
    }
    check(violations, "currency", () -> Currency.fromCode(request.getCurrency()));
    check(violations, "amount", () -> Money.requirePositive(request.getAmount()));
    check(violations, "cvv", () -> new Cvv(request.getCvv()));
    if (!violations.isEmpty()) {
      throw new PaymentRejectedException(violations);
    }
  }

  private static boolean check(List<FieldViolation> violations, String field, Runnable rule) {
    try {
      rule.run();
      return true;
    } catch (InvalidPaymentException e) {
      violations.add(new FieldViolation(field, e.getMessage()));
      return false;
    }
  }
}
