package com.checkout.payment.gateway.application.port;

import com.checkout.payment.gateway.domain.valueobject.PaymentId;
import java.util.List;

/**
 * Finds payments that have been Pending for so long that no request can still be working on them.
 */
public interface StuckPayments {

  /** The oldest ones first. They may have changed by the time they are read. */
  List<PaymentId> find(int limit);
}
