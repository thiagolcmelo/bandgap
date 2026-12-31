package com.checkout.payment.gateway.configuration;

import com.checkout.payment.gateway.application.port.AcquiringBank;
import com.checkout.payment.gateway.application.port.IdempotencyStore;
import com.checkout.payment.gateway.application.port.PaymentDetailsFingerprinter;
import com.checkout.payment.gateway.application.port.PaymentIdGenerator;
import com.checkout.payment.gateway.application.service.GetPaymentService;
import com.checkout.payment.gateway.application.service.IdempotentPaymentService;
import com.checkout.payment.gateway.application.service.ProcessPaymentService;
import com.checkout.payment.gateway.domain.repository.PaymentRepository;
import com.checkout.payment.gateway.infrastructure.UuidV7PaymentIdGenerator;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The application services, and the id generator and clock they use. */
@Configuration
public class ApplicationServiceConfiguration {

  @Bean
  public Clock clock() {
    return Clock.systemUTC();
  }

  @Bean
  public PaymentIdGenerator paymentIdGenerator() {
    return new UuidV7PaymentIdGenerator();
  }

  @Bean
  public ProcessPaymentService processPaymentService(
      AcquiringBank bank, PaymentRepository payments, PaymentIdGenerator ids, Clock clock) {
    return new ProcessPaymentService(bank, payments, ids, clock);
  }

  @Bean
  public IdempotentPaymentService idempotentPaymentService(
      ProcessPaymentService processPayment,
      IdempotencyStore store,
      PaymentDetailsFingerprinter fingerprinter,
      PaymentRepository payments,
      PaymentIdGenerator ids) {
    return new IdempotentPaymentService(processPayment, store, fingerprinter, payments, ids);
  }

  @Bean
  public GetPaymentService getPaymentService(PaymentRepository payments) {
    return new GetPaymentService(payments);
  }
}
