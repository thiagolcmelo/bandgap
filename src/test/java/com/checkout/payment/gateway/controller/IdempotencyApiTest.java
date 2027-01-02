package com.checkout.payment.gateway.controller;

import static com.checkout.payment.gateway.fixtures.PaymentRequestJson.AMOUNT;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.junit.jupiter.api.Named.named;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doCallRealMethod;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.checkout.payment.gateway.application.port.AcquiringBank;
import com.checkout.payment.gateway.application.port.BankOutcome;
import com.checkout.payment.gateway.domain.repository.PaymentRepository;
import com.checkout.payment.gateway.fixtures.PaymentRequestJson;
import com.checkout.payment.gateway.fixtures.PaymentRequestJson.Field;
import com.jayway.jsonpath.JsonPath;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** What a merchant sees when a payment is sent again with the same Idempotency-Key. */
@SpringBootTest
@AutoConfigureMockMvc
class IdempotencyApiTest {

  private static final String PAYMENT_PATH = "/payment";
  private static final String KEY_HEADER = "Idempotency-Key";
  private static final String IN_PROGRESS =
      "A payment with this Idempotency-Key is still in progress, try again shortly";
  private static final String KEY_REUSED =
      "This Idempotency-Key was already used for a different payment";
  private static final String VALID = PaymentRequestJson.valid().camelCase();
  private static final String OTHER_AMOUNT =
      PaymentRequestJson.valid().with(Field.AMOUNT, AMOUNT + 1).camelCase();

  @Autowired private MockMvc mvc;
  @MockitoBean private AcquiringBank bank;
  @MockitoSpyBean private PaymentRepository payments;

  private final String key = UUID.randomUUID().toString();

  @ParameterizedTest
  @CsvSource({
    "AUTHORIZED, 201",
    "DECLINED, 201",
    "UNKNOWN, 504",
    "NOT_PROCESSED, 502",
  })
  void repeatGetsAnIdenticalAnswer(BankOutcome outcome, int expectedStatus) throws Exception {
    when(bank.authorize(any(), any())).thenReturn(outcome);

    MockHttpServletResponse first = pay(key, VALID).andReturn().getResponse();
    MockHttpServletResponse repeat = pay(key, VALID).andReturn().getResponse();

    assertThat(first.getStatus()).isEqualTo(expectedStatus);
    assertThat(repeat.getStatus()).isEqualTo(expectedStatus);
    assertThat(repeat.getContentAsString()).isEqualTo(first.getContentAsString());
    assertThat(repeat.getHeader(HttpHeaders.LOCATION))
        .isEqualTo(first.getHeader(HttpHeaders.LOCATION));
    verify(bank, times(1)).authorize(any(), any());
  }

  @Test
  void keyInUseGives409ToARepeatAnd422ToAnotherPayment() throws Exception {
    List<MockHttpServletResponse> meanwhile = new ArrayList<>();
    when(bank.authorize(any(), any()))
        .thenAnswer(
            call -> {
              meanwhile.add(pay(key, VALID).andReturn().getResponse());
              meanwhile.add(pay(key, OTHER_AMOUNT).andReturn().getResponse());
              return BankOutcome.AUTHORIZED;
            });

    MockHttpServletResponse first =
        pay(key, VALID).andExpect(status().isCreated()).andReturn().getResponse();

    assertThat(meanwhile)
        .extracting(MockHttpServletResponse::getStatus)
        .containsExactly(HttpStatus.CONFLICT.value(), HttpStatus.UNPROCESSABLE_CONTENT.value());
    assertThat(meanwhile.get(0).getContentAsString()).contains(IN_PROGRESS);
    assertThat(idIn(meanwhile.get(0))).isEqualTo(idIn(first));
    assertThat(meanwhile.get(1).getContentAsString()).contains(KEY_REUSED).doesNotContain("\"id\"");
    verify(bank, times(1)).authorize(any(), any());
  }

  @Test
  void reusingAKeyForAnotherPaymentGives422() throws Exception {
    bankAuthorizes();
    pay(key, VALID).andExpect(status().isCreated());

    pay(key, OTHER_AMOUNT)
        .andExpect(status().is(HttpStatus.UNPROCESSABLE_CONTENT.value()))
        .andExpect(jsonPath("$.message").value(KEY_REUSED));

    verify(bank, times(1)).authorize(any(), any());
  }

  @ParameterizedTest
  @MethodSource("sameRequestWrittenDifferently")
  void sameRequestWrittenDifferentlyIsARepeat(String body) throws Exception {
    bankAuthorizes();
    String first = pay(key, VALID).andReturn().getResponse().getContentAsString();

    String repeat =
        pay(key, body)
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(repeat).isEqualTo(first);
    verify(bank, times(1)).authorize(any(), any());
  }

  static Stream<Named<String>> sameRequestWrittenDifferently() {
    return Stream.of(
        named("snake_case names", PaymentRequestJson.valid().snakeCase()),
        named("another CVV", PaymentRequestJson.valid().with(Field.CVV_CODE, "123").camelCase()));
  }

  @Test
  void withoutAKeyEveryRequestIsANewPayment() throws Exception {
    bankAuthorizes();

    String first = pay(null, VALID).andReturn().getResponse().getContentAsString();
    String second = pay(null, VALID).andReturn().getResponse().getContentAsString();

    assertThat(second).isNotEqualTo(first);
    verify(bank, times(2)).authorize(any(), any());
  }

  @Test
  void rejectedRequestDoesNotUseUpItsKey() throws Exception {
    bankAuthorizes();
    pay(key, PaymentRequestJson.valid().with(Field.AMOUNT, 0).camelCase())
        .andExpect(status().isBadRequest());

    pay(key, VALID).andExpect(status().isCreated());
  }

  @Test
  void repeatIsPaidIfTheFirstNeverReachedTheBank() throws Exception {
    bankAuthorizes();
    doThrow(new IllegalStateException("could not save"))
        .doCallRealMethod()
        .when(payments)
        .save(any());
    pay(key, VALID).andExpect(status().isInternalServerError());
    verifyNoInteractions(bank);

    pay(key, VALID).andExpect(status().isCreated());
  }

  @Test
  void repeatGives409IfTheOutcomeCouldNotBeSaved() throws Exception {
    bankAuthorizes();
    doCallRealMethod()
        .doThrow(new IllegalStateException("could not save"))
        .when(payments)
        .save(any());
    String id =
        idIn(pay(key, VALID).andExpect(status().isGatewayTimeout()).andReturn().getResponse());

    pay(key, VALID)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.id").value(id))
        .andExpect(jsonPath("$.message").value(IN_PROGRESS));
    verify(bank, times(1)).authorize(any(), any());
  }

  @ParameterizedTest
  @MethodSource("invalidKeys")
  void invalidKeyIsRejectedByHeaderName(String invalid) throws Exception {
    pay(invalid, VALID)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.status").value("Rejected"))
        .andExpect(jsonPath("$.errors[*].field").value(contains(KEY_HEADER)));

    verifyNoInteractions(bank);
  }

  static Stream<Named<String>> invalidKeys() {
    return Stream.of(
        named("empty", ""),
        named("blank", "  "),
        named("256 characters", "a".repeat(256)),
        named("not ASCII", "caf\u00e9"));
  }

  @Test
  void invalidKeyAndFieldAreReportedTogether() throws Exception {
    pay("", PaymentRequestJson.valid().with(Field.AMOUNT, 0).camelCase())
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.errors[*].field").value(contains(KEY_HEADER, "amount")));
  }

  @Test
  void idInThe409FindsThePayment() throws Exception {
    List<MockHttpServletResponse> lookups = new ArrayList<>();
    when(bank.authorize(any(), any()))
        .thenAnswer(
            call -> {
              String id = idIn(pay(key, VALID).andReturn().getResponse());
              lookups.add(mvc.perform(get(PAYMENT_PATH + "/" + id)).andReturn().getResponse());
              return BankOutcome.AUTHORIZED;
            });

    pay(key, VALID).andExpect(status().isCreated());

    assertThat(lookups)
        .extracting(MockHttpServletResponse::getStatus)
        .containsExactly(HttpStatus.OK.value());
  }

  private static String idIn(MockHttpServletResponse response) throws Exception {
    return JsonPath.read(response.getContentAsString(), "$.id");
  }

  private void bankAuthorizes() {
    when(bank.authorize(any(), any())).thenReturn(BankOutcome.AUTHORIZED);
  }

  private ResultActions pay(String idempotencyKey, String body) throws Exception {
    MockHttpServletRequestBuilder request =
        post(PAYMENT_PATH).contentType(MediaType.APPLICATION_JSON).content(body);
    if (idempotencyKey != null) {
      request.header(KEY_HEADER, idempotencyKey);
    }
    return mvc.perform(request);
  }
}
