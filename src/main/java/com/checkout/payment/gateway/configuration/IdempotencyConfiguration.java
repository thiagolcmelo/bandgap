package com.checkout.payment.gateway.configuration;

import com.checkout.payment.gateway.application.port.IdempotencyStore;
import com.checkout.payment.gateway.application.port.PaymentDetailsFingerprinter;
import com.checkout.payment.gateway.infrastructure.HmacPaymentDetailsFingerprinter;
import com.checkout.payment.gateway.infrastructure.InMemoryIdempotencyStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Where idempotency keys are kept, and how requests are compared. */
@Configuration
@ConditionalOnProperty(name = "persistence.store", havingValue = "in-memory")
public class IdempotencyConfiguration {

  @Bean
  public IdempotencyStore idempotencyStore() {
    return new InMemoryIdempotencyStore();
  }

  /**
   * The secret must outlive the keys. In memory they live as long as the application, so without
   * the setting a new secret is made at each start.
   */
  @Bean
  public PaymentDetailsFingerprinter paymentDetailsFingerprinter(
      @Value("${idempotency.fingerprint-secret:}") String secret) {
    return secret.isBlank()
        ? HmacPaymentDetailsFingerprinter.withRandomSecret()
        : HmacPaymentDetailsFingerprinter.withSecret(secret);
  }
}
