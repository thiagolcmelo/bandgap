package com.checkout.payment.gateway.application.port;

import com.checkout.payment.gateway.domain.valueobject.CardDetails;
import com.checkout.payment.gateway.domain.valueobject.Money;

public interface AcquiringBank {

  /**
   * @throws BankUnavailableException if the bank gave no usable answer
   */
  BankDecision authorize(CardDetails card, Money money);
}
