package com.checkout.payment.gateway.application.port;

import com.checkout.payment.gateway.domain.valueobject.CardDetails;
import com.checkout.payment.gateway.domain.valueobject.Money;

public interface PaymentDetailsFingerprinter {

  /**
   * Equal for two requests with the same card number, expiry date, amount and currency. The CVV is
   * left out, because nothing derived from it may be stored.
   */
  PaymentDetailsFingerprint fingerprint(CardDetails card, Money money);
}
