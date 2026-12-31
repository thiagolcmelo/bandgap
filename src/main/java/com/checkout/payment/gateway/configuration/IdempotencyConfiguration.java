package com.checkout.payment.gateway.configuration;

import com.checkout.payment.gateway.application.port.IdempotencyStore;
import com.checkout.payment.gateway.application.port.PaymentDetailsFingerprinter;
import com.checkout.payment.gateway.infrastructure.HmacPaymentDetailsFingerprinter;
import com.checkout.payment.gateway.infrastructure.InMemoryIdempotencyStore;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Where idempotency keys are kept, and how requests are compared. */
@Configuration
public class IdempotencyConfiguration {

  @Bean
  public IdempotencyStore idempotencyStore() {
    return new InMemoryIdempotencyStore();
  }

  /** The keys live in memory, so a new secret at each start is enough and needs no setup. */
  @Bean
  public PaymentDetailsFingerprinter requestFingerprinter() {
    return HmacPaymentDetailsFingerprinter.withRandomSecret();
  }
}
