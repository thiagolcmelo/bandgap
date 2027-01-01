package com.checkout.payment.gateway.controller;

import static com.checkout.payment.gateway.fixtures.TestCards.AUTHORIZED_NUMBER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.checkout.payment.gateway.application.port.AcquiringBank;
import com.checkout.payment.gateway.application.port.BankOutcome;
import com.checkout.payment.gateway.domain.aggregate.PaymentState;
import com.checkout.payment.gateway.fixtures.PaymentRequestJson;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
public class PaymentMetricsApiTest {

  @Autowired private MockMvc mvc;

  @MockitoBean private AcquiringBank bank;

  private double finishedPayments(String state) throws Exception {
    String name = "payments_finished_total{state=\"" + state + "\"} ";
    return metrics()
        .lines()
        .filter(line -> line.startsWith(name))
        .mapToDouble(line -> Double.parseDouble(line.substring(name.length())))
        .findFirst()
        .orElseThrow(() -> new AssertionError("No line starts with " + name));
  }

  private String metrics() throws Exception {
    return mvc.perform(get("/actuator/prometheus"))
        .andExpect(status().isOk())
        .andReturn()
        .getResponse()
        .getContentAsString();
  }

  @ParameterizedTest
  @CsvSource({
    "AUTHORIZED, AUTHORIZED",
    "DECLINED, DECLINED",
    "NOT_PROCESSED, FAILED",
    "UNKNOWN, UNKNOWN",
  })
  void givenABankOutcome_whenPaying_thenThePaymentIsCountedByItsState(
      BankOutcome outcome, PaymentState state) throws Exception {
    when(bank.authorize(any(), any())).thenReturn(outcome);

    double before = finishedPayments(state.toString());

    String body =
        mvc.perform(
                post("/payment")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(PaymentRequestJson.valid().camelCase()))
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(finishedPayments(state.toString())).isEqualTo(before + 1);

    assertThat(body).doesNotContain(AUTHORIZED_NUMBER);
    assertThat(metrics()).doesNotContain(AUTHORIZED_NUMBER);
  }
}
