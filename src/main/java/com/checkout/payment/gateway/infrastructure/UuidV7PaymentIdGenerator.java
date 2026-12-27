package com.checkout.payment.gateway.infrastructure;

import com.checkout.payment.gateway.application.port.PaymentIdGenerator;
import com.checkout.payment.gateway.domain.valueobject.PaymentId;
import com.fasterxml.uuid.Generators;
import com.fasterxml.uuid.impl.TimeBasedEpochGenerator;

/** Time-ordered ids, so new rows land together in a database index. */
public class UuidV7PaymentIdGenerator implements PaymentIdGenerator {

  private final TimeBasedEpochGenerator generator = Generators.timeBasedEpochGenerator();

  @Override
  public PaymentId next() {
    return new PaymentId(generator.generate());
  }
}
