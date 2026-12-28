package com.checkout.payment.gateway.application.port;

/** What we know after asking the bank. */
public enum BankOutcome {
  AUTHORIZED,
  DECLINED,
  /** The bank did not process the request, so the shopper was not charged. */
  NOT_PROCESSED,
  /** The bank may have processed the request, so the shopper may have been charged. */
  UNKNOWN
}
