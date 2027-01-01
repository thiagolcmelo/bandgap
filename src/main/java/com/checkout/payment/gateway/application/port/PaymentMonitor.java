package com.checkout.payment.gateway.application.port;

import com.checkout.payment.gateway.domain.aggregate.PaymentState;

public interface PaymentMonitor {
  void finished(PaymentState state);
}
