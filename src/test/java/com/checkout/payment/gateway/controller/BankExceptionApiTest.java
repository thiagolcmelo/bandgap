package com.checkout.payment.gateway.controller;

import static com.checkout.payment.gateway.fixtures.TestCards.AUTHORIZED_NUMBER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.checkout.payment.gateway.application.port.AcquiringBank;
import com.checkout.payment.gateway.fixtures.PaymentRequestJson;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** What the merchant sees when a bug makes the bank client throw. */
@SpringBootTest
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class BankExceptionApiTest {

  private static final String WARNING =
      "The payment outcome is unknown and the card may have been charged";

  /** Quotes the card, as a library's message could. */
  private static final RuntimeException BUG =
      new IllegalStateException("could not read " + AUTHORIZED_NUMBER);

  @Autowired private MockMvc mvc;
  @MockitoBean private AcquiringBank bank;

  @Test
  void givenTheBankClientThrows_whenPaying_thenTheMerchantIsWarnedAndCanLookItUp(
      CapturedOutput output) throws Exception {
    when(bank.authorize(any(), any())).thenThrow(BUG);

    // Assert that a merchant gets the expected 504
    String body =
        mvc.perform(
                post("/payment")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(PaymentRequestJson.valid().camelCase()))
            .andExpect(status().isGatewayTimeout())
            .andExpect(jsonPath("$.id").isNotEmpty())
            .andExpect(jsonPath("$.message").value(WARNING))
            .andReturn()
            .getResponse()
            .getContentAsString();

    // Assert no sensitive information is leaked in the response
    assertThat(body).doesNotContain(AUTHORIZED_NUMBER, BUG.getMessage());

    // Assert checking the payment is consistent with the recent error
    String id = JsonPath.read(body, "$.id");
    mvc.perform(get("/payment/" + id))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("Unknown"))
        .andExpect(jsonPath("$.message").value(WARNING));

    // Assert relevant information is logged
    assertThat(output)
        .contains("ERROR", id, BUG.getClass().getName())
        .doesNotContain(AUTHORIZED_NUMBER);
  }
}
