package com.checkout.payment.gateway.configuration;

import com.checkout.payment.gateway.application.port.IdempotencyStore;
import com.checkout.payment.gateway.application.port.PaymentDetailsFingerprinter;
import com.checkout.payment.gateway.application.port.PaymentMonitor;
import com.checkout.payment.gateway.application.service.SettleStuckPaymentsService;
import com.checkout.payment.gateway.domain.repository.PaymentRepository;
import com.checkout.payment.gateway.infrastructure.HmacPaymentDetailsFingerprinter;
import com.checkout.payment.gateway.infrastructure.PostgresIdempotencyStore;
import com.checkout.payment.gateway.infrastructure.PostgresPaymentRepository;
import com.checkout.payment.gateway.infrastructure.PostgresStuckPayments;
import com.checkout.payment.gateway.infrastructure.StorageTimers;
import com.checkout.payment.gateway.infrastructure.StuckPaymentsGauge;
import com.checkout.payment.gateway.infrastructure.StuckPaymentsJob;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import org.jooq.DSLContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Keeps payments and idempotency keys in Postgres. Always both: if a restart forgot only the keys,
 * a repeat would charge the shopper again.
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "persistence.store", havingValue = "postgres")
public class PostgresConfiguration {

  private static final Logger LOG = LoggerFactory.getLogger(PostgresConfiguration.class);

  @Bean
  public PaymentRepository paymentRepository(DSLContext database, MeterRegistry registry) {
    return new StorageTimers(registry).around(new PostgresPaymentRepository(database));
  }

  @Bean
  public IdempotencyStore idempotencyStore(DSLContext database, MeterRegistry registry) {
    return new StorageTimers(registry).around(new PostgresIdempotencyStore(database));
  }

  /** Only here: in memory, a crash forgets the payment too, so none stays behind. */
  @Bean
  public StuckPaymentsGauge stuckPaymentsGauge(
      DSLContext database,
      MeterRegistry registry,
      @Value("${payments.stuck.after}") Duration stuckAfter) {
    return new StuckPaymentsGauge(database, registry, stuckAfter);
  }

  @Bean
  public StuckPaymentsJob stuckPaymentsJob(
      DSLContext database,
      PaymentRepository payments,
      PaymentMonitor monitor,
      @Value("${payments.stuck.after}") Duration stuckAfter) {
    return new StuckPaymentsJob(
        new SettleStuckPaymentsService(
            new PostgresStuckPayments(database, stuckAfter), payments, monitor));
  }

  /** The stored keys outlive the application, so the secret may not be a random one here. */
  @Bean
  public PaymentDetailsFingerprinter paymentDetailsFingerprinter(
      @Value("${idempotency.fingerprint-secret}") String secret,
      @Value("${idempotency.local-fingerprint-secret}") String localSecret) {
    if (secret.equals(localSecret)) {
      LOG.warn(
          "The fingerprint secret is the public one, for local use only. Anywhere else, set"
              + " IDEMPOTENCY_FINGERPRINT_SECRET to the output of: openssl rand -base64 32");
    }
    return HmacPaymentDetailsFingerprinter.withSecret(secret);
  }
}
