package com.checkout.payment.gateway.domain.aggregate;

/** Why a payment changed state. */
public enum TransitionReason {
  BANK_AUTHORIZED,
  BANK_DECLINED,
  BANK_DID_NOT_PROCESS,
  BANK_OUTCOME_UNKNOWN,
  /** Nobody saved an outcome, for example because the gateway crashed. */
  NO_OUTCOME_IN_TIME
}
