package com.checkout.payment.gateway.configuration;

import com.checkout.payment.gateway.application.port.IdempotencyStore;
import com.checkout.payment.gateway.application.port.PaymentDetailsFingerprinter;
import com.checkout.payment.gateway.domain.repository.PaymentRepository;
import com.checkout.payment.gateway.infrastructure.HmacPaymentDetailsFingerprinter;
import com.checkout.payment.gateway.infrastructure.PostgresIdempotencyStore;
import com.checkout.payment.gateway.infrastructure.PostgresPaymentRepository;
import org.jooq.DSLContext;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Keeps payments and idempotency keys in Postgres. Always both: if a restart forgot only the keys,
 * a repeat would charge the shopper again.
 */
@Configuration
@ConditionalOnProperty(name = "persistence.store", havingValue = "postgres")
public class PostgresConfiguration {

  @Bean
  public PaymentRepository paymentRepository(DSLContext database) {
    return new PostgresPaymentRepository(database);
  }

  @Bean
  public IdempotencyStore idempotencyStore(DSLContext database) {
    return new PostgresIdempotencyStore(database);
  }

  /** The stored keys outlive the application, so the secret is required here. */
  @Bean
  public PaymentDetailsFingerprinter paymentDetailsFingerprinter(
      @Value("${idempotency.fingerprint-secret}") String secret) {
    return HmacPaymentDetailsFingerprinter.withSecret(secret);
  }
}
