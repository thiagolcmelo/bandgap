package com.checkout.payment.gateway.fixtures;

import static com.checkout.payment.gateway.fixtures.TestCards.AUTHORIZED_NUMBER;
import static com.checkout.payment.gateway.fixtures.TestCards.CVV;
import static com.checkout.payment.gateway.fixtures.TestCards.VALID_EXPIRY;

import com.checkout.payment.gateway.domain.aggregate.Payment;
import com.checkout.payment.gateway.domain.aggregate.PaymentState;
import com.checkout.payment.gateway.domain.valueobject.CardDetails;
import com.checkout.payment.gateway.domain.valueobject.CardNumber;
import com.checkout.payment.gateway.domain.valueobject.Currency;
import com.checkout.payment.gateway.domain.valueobject.Cvv;
import com.checkout.payment.gateway.domain.valueobject.ExpiryDate;
import com.checkout.payment.gateway.domain.valueobject.Money;
import com.checkout.payment.gateway.domain.valueobject.PaymentId;
import java.util.List;
import java.util.UUID;

/** Domain objects the tests share. */
public final class TestPayments {

  public static final Money MONEY = new Money(100, Currency.GBP);
  public static final CardDetails CARD =
      new CardDetails(
          new CardNumber(AUTHORIZED_NUMBER),
          new ExpiryDate(VALID_EXPIRY.getMonthValue(), VALID_EXPIRY.getYear()),
          new Cvv(CVV));

  private TestPayments() {}

  /** Not saved yet, with a new id each time and no history. */
  public static Payment inState(PaymentState state) {
    return Payment.restore(
        new PaymentId(UUID.randomUUID()),
        state,
        CARD.summary(),
        MONEY,
        List.of(),
        Payment.NEVER_SAVED);
  }
}
