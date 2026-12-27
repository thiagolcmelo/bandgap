package com.checkout.payment.gateway.configuration;

import com.checkout.payment.gateway.domain.repository.PaymentRepository;
import com.checkout.payment.gateway.infrastructure.InMemoryPaymentRepository;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Which adapter stores each aggregate. */
@Configuration
public class RepositoryConfiguration {

  @Bean
  public PaymentRepository paymentRepository() {
    return new InMemoryPaymentRepository();
  }
}
