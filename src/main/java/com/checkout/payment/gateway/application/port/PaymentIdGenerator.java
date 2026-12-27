package com.checkout.payment.gateway.application.port;

import com.checkout.payment.gateway.domain.valueobject.PaymentId;

public interface PaymentIdGenerator {

  PaymentId next();
}
