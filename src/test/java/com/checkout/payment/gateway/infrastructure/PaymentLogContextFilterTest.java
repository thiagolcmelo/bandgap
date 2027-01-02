package com.checkout.payment.gateway.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import com.checkout.payment.gateway.domain.valueobject.PaymentId;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class PaymentLogContextFilterTest {

  @Test
  void nextRequestOnTheSameThreadDoesNotLogThisPaymentsId() throws Exception {
    PaymentId id = new PaymentId(UUID.randomUUID());

    new PaymentLogContextFilter()
        .doFilter(
            new MockHttpServletRequest(),
            new MockHttpServletResponse(),
            (request, response) -> {
              new LoggingPaymentMonitor().started(id);
              assertThat(MDC.get("paymentId")).isEqualTo(id.value().toString());
            });

    assertThat(MDC.get("paymentId")).isNull();
  }
}
