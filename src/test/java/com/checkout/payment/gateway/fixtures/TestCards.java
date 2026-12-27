package com.checkout.payment.gateway.fixtures;

import java.time.YearMonth;
import java.time.ZoneOffset;

/** Card values the tests share. The simulator decides by the last digit of the number. */
public final class TestCards {

  public static final String AUTHORIZED_NUMBER = "2222405343248877";
  public static final String UNANSWERED_NUMBER = "2222405343248870";
  public static final String LEADING_ZEROS_NUMBER = "22224053432400012";
  public static final String CVV = "987";

  /** Relative to today, so it never expires under the tests. */
  public static final YearMonth VALID_EXPIRY = YearMonth.now(ZoneOffset.UTC).plusYears(1);

  private TestCards() {}
}
