package com.checkout.payment.gateway.configuration;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.checkout.payment.gateway.PaymentGatewayApplication;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;

class PersistenceStoreTest {

  /** A typo must not quietly keep payments in memory. */
  @Test
  void applicationDoesNotStartWithAnUnknownStore() {
    assertThatThrownBy(
            () ->
                new SpringApplicationBuilder(PaymentGatewayApplication.class)
                    .run("--server.port=0", "--persistence.store=postgress"))
        .hasMessageContaining("persistence-postgress.properties");
  }
}
