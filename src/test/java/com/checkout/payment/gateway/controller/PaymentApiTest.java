package com.checkout.payment.gateway.controller;

import static com.checkout.payment.gateway.controller.PaymentRequestJson.AMOUNT;
import static com.checkout.payment.gateway.controller.PaymentRequestJson.CURRENCY;
import static com.checkout.payment.gateway.fixtures.TestCards.AUTHORIZED_NUMBER;
import static com.checkout.payment.gateway.fixtures.TestCards.CVV;
import static com.checkout.payment.gateway.fixtures.TestCards.LEADING_ZEROS_NUMBER;
import static com.checkout.payment.gateway.fixtures.TestCards.UNANSWERED_NUMBER;
import static com.checkout.payment.gateway.fixtures.TestCards.VALID_EXPIRY;
import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalToJson;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.junit.jupiter.api.Named.named;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.checkout.payment.gateway.controller.PaymentRequestJson.Field;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import com.jayway.jsonpath.JsonPath;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.stream.Stream;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

@SpringBootTest
@AutoConfigureMockMvc
class PaymentApiTest {

  // Written out here, not shared with the code, so an accidental contract change fails the tests.
  private static final String PAYMENT_PATH = "/payment";
  private static final String BANK_PATH = "/payments";

  @RegisterExtension
  static final WireMockExtension BANK =
      WireMockExtension.newInstance().options(wireMockConfig().dynamicPort()).build();

  @DynamicPropertySource
  static void bankUrl(DynamicPropertyRegistry registry) {
    registry.add("bank.url", BANK::baseUrl);
  }

  @Autowired private MockMvc mvc;

  @Test
  void givenTheBankAuthorizes_whenPaying_thenThePaymentIsCreatedAndCanBeRetrieved()
      throws Exception {
    bankAnswers(true);

    String body =
        pay(PaymentRequestJson.valid().camelCase())
            .andExpect(status().isCreated())
            .andExpect(header().exists("Location"))
            .andExpect(jsonPath("$.status").value("Authorized"))
            .andExpect(jsonPath("$.cardNumberLastFour").value(8877))
            .andExpect(jsonPath("$.cardNumber").doesNotExist())
            .andExpect(jsonPath("$.cvv").doesNotExist())
            .andReturn()
            .getResponse()
            .getContentAsString();

    mvc.perform(get(PAYMENT_PATH + "/" + JsonPath.<String>read(body, "$.id")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("Authorized"))
        .andExpect(jsonPath("$.expiryMonth").value(VALID_EXPIRY.getMonthValue()))
        .andExpect(jsonPath("$.expiryYear").value(VALID_EXPIRY.getYear()))
        .andExpect(jsonPath("$.currency").value(CURRENCY))
        .andExpect(jsonPath("$.amount").value(AMOUNT));

    String expectedBankRequest =
        """
        {"card_number":"%s","expiry_date":"%02d/%d","currency":"%s","amount":%d,"cvv":"%s"}
        """
            .formatted(
                AUTHORIZED_NUMBER,
                VALID_EXPIRY.getMonthValue(),
                VALID_EXPIRY.getYear(),
                CURRENCY,
                AMOUNT,
                CVV);
    BANK.verify(
        postRequestedFor(urlEqualTo(BANK_PATH)).withRequestBody(equalToJson(expectedBankRequest)));
  }

  @Test
  void givenACardEndingIn0012_whenDeclined_thenTheLastFourGoOutAsANumber() throws Exception {
    bankAnswers(false);

    pay(PaymentRequestJson.valid().with(Field.CARD_NUMBER, LEADING_ZEROS_NUMBER).camelCase())
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.status").value("Declined"))
        .andExpect(jsonPath("$.cardNumberLastFour").value(12));
  }

  @Test
  void givenSnakeCaseNames_whenPaying_thenTheyAreAccepted() throws Exception {
    bankAnswers(true);

    pay(PaymentRequestJson.valid().snakeCase()).andExpect(status().isCreated());
  }

  @Test
  void givenTheBankIsUnavailable_whenPaying_thenBadGateway() throws Exception {
    BANK.stubFor(post(BANK_PATH).willReturn(aResponse().withStatus(503)));

    pay(PaymentRequestJson.valid().with(Field.CARD_NUMBER, UNANSWERED_NUMBER).camelCase())
        .andExpect(status().isBadGateway())
        .andExpect(jsonPath("$.message").value("Bank unavailable"));
  }

  @ParameterizedTest
  @MethodSource("invalidRequests")
  void givenAnInvalidRequest_whenPaying_thenTheBankIsNotCalled(PaymentRequestJson invalid)
      throws Exception {
    pay(invalid.camelCase()).andExpect(status().isBadRequest());

    BANK.verify(0, postRequestedFor(urlEqualTo(BANK_PATH)));
  }

  static Stream<Named<PaymentRequestJson>> invalidRequests() {
    YearMonth lastMonth = YearMonth.now(ZoneOffset.UTC).minusMonths(1);
    return Stream.of(
        changed("no card number", Field.CARD_NUMBER, null),
        changed("card number of 13 digits", Field.CARD_NUMBER, "2".repeat(13)),
        changed("card number of 20 digits", Field.CARD_NUMBER, "2".repeat(20)),
        changed("card number with letters", Field.CARD_NUMBER, "22224053432488ab"),
        changed("month 0", Field.EXPIRY_MONTH, 0),
        changed("month 13", Field.EXPIRY_MONTH, 13),
        named(
            "expired last month",
            PaymentRequestJson.valid()
                .with(Field.EXPIRY_MONTH, lastMonth.getMonthValue())
                .with(Field.EXPIRY_YEAR, lastMonth.getYear())),
        changed("unsupported currency", Field.CURRENCY, "XXX"),
        changed("lower-case currency", Field.CURRENCY, "gbp"),
        named("no currency", PaymentRequestJson.valid().without(Field.CURRENCY)),
        changed("amount of zero", Field.AMOUNT, 0),
        changed("negative amount", Field.AMOUNT, -1),
        changed("amount with decimals", Field.AMOUNT, 10.5),
        changed("CVV of 2 digits", Field.CVV_CODE, "12"),
        changed("CVV of 5 digits", Field.CVV_CODE, "12345"),
        named("no CVV", PaymentRequestJson.valid().without(Field.CVV_CODE)));
  }

  private static Named<PaymentRequestJson> changed(String name, Field field, Object value) {
    return named(name, PaymentRequestJson.valid().with(field, value));
  }

  private void bankAnswers(boolean authorized) {
    BANK.stubFor(post(BANK_PATH).willReturn(okJson("{\"authorized\":" + authorized + "}")));
  }

  private ResultActions pay(String body) throws Exception {
    return mvc.perform(
        MockMvcRequestBuilders.post(PAYMENT_PATH)
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
  }
}
