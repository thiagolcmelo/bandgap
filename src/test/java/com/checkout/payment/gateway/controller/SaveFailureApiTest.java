package com.checkout.payment.gateway.controller;

import static com.checkout.payment.gateway.fixtures.TestCards.AUTHORIZED_NUMBER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doCallRealMethod;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.checkout.payment.gateway.application.port.AcquiringBank;
import com.checkout.payment.gateway.application.port.BankOutcome;
import com.checkout.payment.gateway.domain.aggregate.Payment;
import com.checkout.payment.gateway.domain.aggregate.PaymentState;
import com.checkout.payment.gateway.domain.repository.PaymentRepository;
import com.checkout.payment.gateway.domain.valueobject.PaymentId;
import com.checkout.payment.gateway.fixtures.PaymentRequestJson;
import com.jayway.jsonpath.JsonPath;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** What the merchant sees when a payment can't be stored. */
@SpringBootTest
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class SaveFailureApiTest {

  private static final String PAYMENT_PATH = "/payment";

  /** Quotes the card, as a database's message could. */
  private static final RuntimeException SAVE_FAILURE =
      new IllegalStateException("could not store " + AUTHORIZED_NUMBER);

  @Autowired private MockMvc mvc;
  @MockitoBean private AcquiringBank bank;
  @MockitoSpyBean private PaymentRepository payments;

  @ParameterizedTest
  @EnumSource(BankOutcome.class)
  void givenTheOutcomeCannotBeSaved_whenPaying_thenTheMerchantIsWarnedAndItStaysPending(
      BankOutcome outcome, CapturedOutput output) throws Exception {
    when(bank.authorize(any(), any())).thenReturn(outcome);
    doCallRealMethod().doThrow(SAVE_FAILURE).when(payments).save(any());

    String body =
        pay()
            .andExpect(status().isGatewayTimeout())
            .andExpect(
                jsonPath("$.message")
                    .value("The payment outcome is unknown and the card may have been charged"))
            .andReturn()
            .getResponse()
            .getContentAsString();

    String id = JsonPath.read(body, "$.id");
    assertThat(payments.findById(new PaymentId(UUID.fromString(id))))
        .map(Payment::state)
        .contains(PaymentState.PENDING);
    assertThat(output)
        .contains("ERROR", "Payment " + id, outcome.name(), SAVE_FAILURE.getClass().getName())
        .doesNotContain(AUTHORIZED_NUMBER);

    mvc.perform(get(PAYMENT_PATH + "/" + id))
        .andExpect(status().isOk())
        .andExpect(
            jsonPath("$.message")
                .value("The payment outcome is unknown and the card may have been charged"))
        .andExpect(jsonPath("$.id").value(id))
        .andExpect(jsonPath("$.status").value("Unknown"));
  }

  @Test
  void givenThePendingPaymentCannotBeSaved_whenPaying_thenTheBankIsNotAskedAndNoDetailLeaks(
      CapturedOutput output) throws Exception {
    doThrow(SAVE_FAILURE).when(payments).save(any());

    pay()
        .andExpect(status().isInternalServerError())
        .andExpect(
            content().json("{\"message\":\"Something went wrong\"}", JsonCompareMode.STRICT));

    verifyNoInteractions(bank);
    assertThat(output)
        .contains("ERROR", "Unexpected error", SAVE_FAILURE.getClass().getName())
        .doesNotContain(AUTHORIZED_NUMBER);
  }

  private ResultActions pay() throws Exception {
    return mvc.perform(
        post(PAYMENT_PATH)
            .contentType(MediaType.APPLICATION_JSON)
            .content(PaymentRequestJson.valid().camelCase()));
  }
}
