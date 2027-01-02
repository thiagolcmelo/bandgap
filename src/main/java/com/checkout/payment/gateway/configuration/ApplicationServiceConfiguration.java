package com.checkout.payment.gateway.configuration;

import com.checkout.payment.gateway.application.port.AcquiringBank;
import com.checkout.payment.gateway.application.port.IdempotencyStore;
import com.checkout.payment.gateway.application.port.PaymentDetailsFingerprinter;
import com.checkout.payment.gateway.application.port.PaymentIdGenerator;
import com.checkout.payment.gateway.application.port.PaymentMonitor;
import com.checkout.payment.gateway.application.service.GetPaymentService;
import com.checkout.payment.gateway.application.service.IdempotentPaymentService;
import com.checkout.payment.gateway.application.service.ProcessPaymentService;
import com.checkout.payment.gateway.domain.repository.PaymentRepository;
import com.checkout.payment.gateway.infrastructure.LoggingPaymentMonitor;
import com.checkout.payment.gateway.infrastructure.MicrometerPaymentMonitor;
import com.checkout.payment.gateway.infrastructure.PaymentLogContextFilter;
import com.checkout.payment.gateway.infrastructure.PaymentMonitors;
import com.checkout.payment.gateway.infrastructure.UuidV7PaymentIdGenerator;
import io.micrometer.core.instrument.MeterRegistry;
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
  public PaymentMonitor paymentMonitor(MeterRegistry registry) {
    return new PaymentMonitors(new MicrometerPaymentMonitor(registry), new LoggingPaymentMonitor());
  }

  @Bean
  public PaymentLogContextFilter paymentLogContextFilter() {
    return new PaymentLogContextFilter();
  }

  @Bean
  public PaymentIdGenerator paymentIdGenerator() {
    return new UuidV7PaymentIdGenerator();
  }

  @Bean
  public ProcessPaymentService processPaymentService(
      AcquiringBank bank,
      PaymentRepository payments,
      PaymentIdGenerator ids,
      PaymentMonitor monitor,
      Clock clock) {
    return new ProcessPaymentService(bank, payments, ids, monitor, clock);
  }

  @Bean
  public IdempotentPaymentService idempotentPaymentService(
      ProcessPaymentService processPayment,
      IdempotencyStore store,
      PaymentDetailsFingerprinter fingerprinter,
      PaymentRepository payments,
      PaymentIdGenerator ids,
      PaymentMonitor monitor) {
    return new IdempotentPaymentService(
        processPayment, store, fingerprinter, payments, ids, monitor);
  }

  @Bean
  public GetPaymentService getPaymentService(PaymentRepository payments) {
    return new GetPaymentService(payments);
  }
}
