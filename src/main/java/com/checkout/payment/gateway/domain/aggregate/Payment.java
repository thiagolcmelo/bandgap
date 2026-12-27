package com.checkout.payment.gateway.domain.aggregate;

import com.checkout.payment.gateway.domain.valueobject.CardSummary;
import com.checkout.payment.gateway.domain.valueobject.Money;
import com.checkout.payment.gateway.domain.valueobject.PaymentId;
import java.util.Objects;

public record Payment(PaymentId id, PaymentState state, CardSummary card, Money money) {

  public Payment {
    Objects.requireNonNull(id, "id");
    Objects.requireNonNull(state, "state");
    Objects.requireNonNull(card, "card");
    Objects.requireNonNull(money, "money");
  }
}
