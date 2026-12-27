package com.checkout.payment.gateway.domain.valueobject;

import com.checkout.payment.gateway.domain.exception.InvalidPaymentException;
import java.time.YearMonth;

/** A card is valid until the end of its expiry month. */
public record ExpiryDate(int month, int year) {

  public ExpiryDate {
    if (month < 1 || month > 12) {
      throw new InvalidPaymentException("Expiry month must be between 1 and 12");
    }
  }

  public boolean isExpiredAt(YearMonth current) {
    return year < current.getYear()
        || (year == current.getYear() && month < current.getMonthValue());
  }
}
