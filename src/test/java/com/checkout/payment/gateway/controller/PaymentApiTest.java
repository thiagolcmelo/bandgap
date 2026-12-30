package com.checkout.payment.gateway.controller;

import static com.checkout.payment.gateway.fixtures.PaymentRequestJson.AMOUNT;
import static com.checkout.payment.gateway.fixtures.PaymentRequestJson.CURRENCY;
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
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.junit.jupiter.api.Named.named;
import static org.junit.jupiter.params.provider.Arguments.arguments;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.checkout.payment.gateway.domain.aggregate.Payment;
import com.checkout.payment.gateway.domain.aggregate.PaymentState;
import com.checkout.payment.gateway.domain.repository.PaymentRepository;
import com.checkout.payment.gateway.domain.valueobject.PaymentId;
import com.checkout.payment.gateway.exception.EventProcessingException;
import com.checkout.payment.gateway.fixtures.PaymentRequestJson;
import com.checkout.payment.gateway.fixtures.PaymentRequestJson.Field;
import com.checkout.payment.gateway.fixtures.TestPayments;
import com.github.tomakehurst.wiremock.http.Fault;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import com.jayway.jsonpath.JsonPath;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

@SpringBootTest
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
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
  @Autowired private PaymentRepository payments;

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
            .andExpect(jsonPath("$.message").doesNotHaveJsonPath())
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

  @Test
  void givenTheConnectionBreaks_whenPaying_thenTheMerchantIsWarnedAndThePaymentIsKept()
      throws Exception {
    BANK.stubFor(post(BANK_PATH).willReturn(aResponse().withFault(Fault.CONNECTION_RESET_BY_PEER)));

    String body =
        pay(PaymentRequestJson.valid().camelCase())
            .andExpect(status().isGatewayTimeout())
            .andExpect(
                jsonPath("$.message")
                    .value("The payment outcome is unknown and the card may have been charged"))
            .andExpect(jsonPath("$.status").doesNotExist())
            .andReturn()
            .getResponse()
            .getContentAsString();

    UUID id = UUID.fromString(JsonPath.read(body, "$.id"));
    assertThat(payments.findById(new PaymentId(id)))
        .map(Payment::state)
        .contains(PaymentState.UNKNOWN);
    mvc.perform(get(PAYMENT_PATH + "/" + id))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(id.toString()))
        .andExpect(jsonPath("$.status").value("Unknown"))
        .andExpect(
            jsonPath("$.message")
                .value("The payment outcome is unknown and the card may have been charged"))
        .andExpect(jsonPath("$.cardNumberLastFour").value(8877))
        .andExpect(jsonPath("$.expiryMonth").value(VALID_EXPIRY.getMonthValue()))
        .andExpect(jsonPath("$.expiryYear").value(VALID_EXPIRY.getYear()))
        .andExpect(jsonPath("$.currency").value(CURRENCY))
        .andExpect(jsonPath("$.amount").value(AMOUNT));
  }

  @ParameterizedTest
  @EnumSource(names = {"AUTHORIZED", "DECLINED"})
  void givenAClearOutcome_whenRetrieved_thenThereIsNoMessageField(PaymentState state)
      throws Exception {
    Payment payment = TestPayments.inState(state);
    payments.save(payment);

    mvc.perform(get(PAYMENT_PATH + "/" + payment.id().value()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.message").doesNotHaveJsonPath())
        .andExpect(jsonPath("$.length()").value(7));
  }

  @Test
  void givenAnUnknownId_whenRetrieved_thenItIsLoggedWithoutAStackTrace(CapturedOutput output)
      throws Exception {
    UUID id = UUID.randomUUID();

    mvc.perform(get(PAYMENT_PATH + "/" + id)).andExpect(status().isNotFound());

    assertThat(output)
        .contains("Payment not found: Invalid ID " + id)
        .doesNotContain("ERROR", EventProcessingException.class.getSimpleName());
  }

  @ParameterizedTest
  @EnumSource(names = {"PENDING", "FAILED"})
  void givenAPaymentInAnInternalState_whenRetrieved_thenItIsNotFound(PaymentState state)
      throws Exception {
    Payment payment = TestPayments.inState(state);
    payments.save(payment);

    mvc.perform(get(PAYMENT_PATH + "/" + payment.id().value()))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.message").value("Page not found"))
        .andExpect(jsonPath("$.status").doesNotExist());
  }

  @ParameterizedTest
  @MethodSource("requestsSpringRefuses")
  void givenARequestSpringRefuses_whenSent_thenItKeepsItsStatusInOurErrorShape(
      MockHttpServletRequestBuilder request, HttpStatus expected) throws Exception {
    mvc.perform(request)
        .andExpect(status().is(expected.value()))
        .andExpect(jsonPath("$.message").value(expected.getReasonPhrase()))
        .andExpect(jsonPath("$.length()").value(1));
  }

  static Stream<Arguments> requestsSpringRefuses() {
    return Stream.of(
        arguments(
            named("wrong method", MockMvcRequestBuilders.delete(PAYMENT_PATH)),
            HttpStatus.METHOD_NOT_ALLOWED),
        arguments(
            named(
                "wrong media type",
                MockMvcRequestBuilders.post(PAYMENT_PATH)
                    .contentType(MediaType.TEXT_PLAIN)
                    .content("pay")),
            HttpStatus.UNSUPPORTED_MEDIA_TYPE),
        arguments(named("unknown path", get("/nothing-here")), HttpStatus.NOT_FOUND),
        arguments(named("id that isn't a UUID", get(PAYMENT_PATH + "/1")), HttpStatus.BAD_REQUEST));
  }

  @ParameterizedTest
  @MethodSource("invalidRequests")
  void givenAnInvalidField_whenPaying_thenItIsRejectedByNameWithoutAskingTheBank(
      PaymentRequestJson invalid, List<String> expectedFields) throws Exception {
    pay(invalid.camelCase())
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.status").value("Rejected"))
        .andExpect(jsonPath("$.id").doesNotExist())
        .andExpect(jsonPath("$.errors[*].field").value(contains(expectedFields.toArray())));

    BANK.verify(0, postRequestedFor(urlEqualTo(BANK_PATH)));
  }

  static Stream<Arguments> invalidRequests() {
    YearMonth lastMonth = YearMonth.now(ZoneOffset.UTC).minusMonths(1);
    return Stream.of(
        changed("no card number", Field.CARD_NUMBER, null),
        changed("card number of 13 digits", Field.CARD_NUMBER, "2".repeat(13)),
        changed("card number of 20 digits", Field.CARD_NUMBER, "2".repeat(20)),
        changed("card number with letters", Field.CARD_NUMBER, "22224053432488ab"),
        changed("month 0", Field.EXPIRY_MONTH, 0),
        changed("month 13", Field.EXPIRY_MONTH, 13),
        rejected(
            "expired last month",
            PaymentRequestJson.valid()
                .with(Field.EXPIRY_MONTH, lastMonth.getMonthValue())
                .with(Field.EXPIRY_YEAR, lastMonth.getYear()),
            "expiryDate"),
        rejected("no expiry year", without(Field.EXPIRY_YEAR), "expiryDate"),
        changed("unsupported currency", Field.CURRENCY, "XXX"),
        changed("lower-case currency", Field.CURRENCY, "gbp"),
        rejected("no currency", without(Field.CURRENCY), "currency"),
        changed("amount of zero", Field.AMOUNT, 0),
        changed("negative amount", Field.AMOUNT, -1),
        rejected("no amount", without(Field.AMOUNT), "amount"),
        changed("CVV of 2 digits", Field.CVV_CODE, "12"),
        changed("CVV of 5 digits", Field.CVV_CODE, "12345"),
        rejected("no CVV", without(Field.CVV_CODE), "cvv"),
        rejected(
            "several problems at once",
            PaymentRequestJson.valid()
                .with(Field.CARD_NUMBER, "1")
                .with(Field.CURRENCY, "XXX")
                .with(Field.CVV_CODE, "1"),
            "cardNumber",
            "currency",
            "cvv"));
  }

  @ParameterizedTest
  @MethodSource("unreadableBodies")
  void givenABodyThatCannotBeRead_whenPaying_thenItIsRejectedWithoutQuotingIt(String body)
      throws Exception {
    pay(body)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.status").value("Rejected"))
        .andExpect(jsonPath("$.message").value("The request body could not be read"))
        .andExpect(jsonPath("$.errors").isEmpty());

    BANK.verify(0, postRequestedFor(urlEqualTo(BANK_PATH)));
  }

  static Stream<Named<String>> unreadableBodies() {
    return Stream.of(
        named("broken JSON", "{\"cardNumber\":"),
        named("no object", "null"),
        unreadable("amount as text", Field.AMOUNT, "100"),
        unreadable("empty amount", Field.AMOUNT, ""),
        unreadable("amount with decimals", Field.AMOUNT, 10.5),
        unreadable("amount too large", Field.AMOUNT, 3_000_000_000L),
        unreadable("month as text", Field.EXPIRY_MONTH, "4"),
        unreadable("year as text", Field.EXPIRY_YEAR, "2030"));
  }

  @ParameterizedTest
  @MethodSource("numbersSentForText")
  void givenATextFieldSentAsANumber_whenPaying_thenItIsAccepted(Field field, Object value)
      throws Exception {
    bankAnswers(true);

    pay(PaymentRequestJson.valid().with(field, value).camelCase()).andExpect(status().isCreated());
  }

  static Stream<Arguments> numbersSentForText() {
    return Stream.of(
        arguments(Field.CARD_NUMBER, Long.parseLong(AUTHORIZED_NUMBER)),
        arguments(Field.CVV_CODE, Integer.parseInt(CVV)));
  }

  private static Arguments changed(String name, Field field, Object value) {
    return rejected(name, PaymentRequestJson.valid().with(field, value), field.camelCaseName());
  }

  private static Arguments rejected(String name, PaymentRequestJson request, String... fields) {
    return arguments(named(name, request), List.of(fields));
  }

  private static PaymentRequestJson without(Field field) {
    return PaymentRequestJson.valid().without(field);
  }

  private static Named<String> unreadable(String name, Field field, Object value) {
    return named(name, PaymentRequestJson.valid().with(field, value).camelCase());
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
