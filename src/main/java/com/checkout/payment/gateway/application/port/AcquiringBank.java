package com.checkout.payment.gateway.application.port;

import com.checkout.payment.gateway.domain.valueobject.CardDetails;
import com.checkout.payment.gateway.domain.valueobject.Money;

public interface AcquiringBank {

  /** A failed call is an outcome too, never an exception. When in doubt, it is UNKNOWN. */
  BankOutcome authorize(CardDetails card, Money money);
}
