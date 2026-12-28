package com.checkout.payment.gateway.infrastructure;

import static com.checkout.payment.gateway.fixtures.TestCards.AUTHORIZED_NUMBER;
import static com.checkout.payment.gateway.fixtures.TestPayments.CARD;
import static com.checkout.payment.gateway.fixtures.TestPayments.MONEY;
import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Named.named;

import com.checkout.payment.gateway.application.port.AcquiringBank;
import com.checkout.payment.gateway.application.port.BankOutcome;
import com.checkout.payment.gateway.configuration.AcquiringBankConfiguration;
import com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder;
import com.github.tomakehurst.wiremock.http.Fault;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import java.io.IOException;
import java.net.ServerSocket;
import java.net.http.HttpConnectTimeoutException;
import java.time.Duration;
import java.util.stream.Stream;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.web.client.RestClient;

/** Uses the client as the application configures it, only with a shorter read timeout. */
@ExtendWith(OutputCaptureExtension.class)
class SimulatorBankClientTest {

  private static final String BANK_PATH = "/payments";
  private static final String AUTHORIZED_REPLY = "{\"authorized\":true}";
  private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(2);
  private static final Duration READ_TIMEOUT = Duration.ofMillis(300);
  private static final int LONGER_THAN_READ_TIMEOUT = 1_500;

  @RegisterExtension
  static final WireMockExtension BANK =
      WireMockExtension.newInstance().options(wireMockConfig().dynamicPort()).build();

  @ParameterizedTest
  @CsvSource({"true, AUTHORIZED", "false, DECLINED"})
  void givenADecision_whenAsked_thenItIsReturned(boolean authorized, BankOutcome expected) {
    assertThat(outcomeWhen(okJson("{\"authorized\":" + authorized + "}"))).isEqualTo(expected);
  }

  @ParameterizedTest
  @CsvSource({
    "400, NOT_PROCESSED",
    "401, NOT_PROCESSED",
    "404, NOT_PROCESSED",
    "422, NOT_PROCESSED",
    "429, NOT_PROCESSED",
    "503, NOT_PROCESSED",
    "500, UNKNOWN",
    "501, UNKNOWN",
    "502, UNKNOWN",
    "504, UNKNOWN",
    "599, UNKNOWN",
    "302, UNKNOWN",
    "204, UNKNOWN",
  })
  void givenAStatusWithoutADecision_whenAsked_thenOnlyA4xxOr503MeansNotProcessed(
      int status, BankOutcome expected) {
    assertThat(outcomeWhen(aResponse().withStatus(status))).isEqualTo(expected);
  }

  @ParameterizedTest
  @MethodSource("unreadableReplies")
  void givenAReplyWithoutAReadableDecision_whenAsked_thenTheOutcomeIsUnknown(
      ResponseDefinitionBuilder reply) {
    assertThat(outcomeWhen(reply)).isEqualTo(BankOutcome.UNKNOWN);
  }

  static Stream<Named<ResponseDefinitionBuilder>> unreadableReplies() {
    return Stream.of(
        named("empty body", okJson("")),
        named("empty object", okJson("{}")),
        named("null decision", okJson("{\"authorized\":null}")),
        named("decision that isn't a boolean", okJson("{\"authorized\":\"maybe\"}")),
        named("broken JSON", okJson("{\"authorized\":")),
        named(
            "HTML page",
            aResponse().withHeader("Content-Type", "text/html").withBody("<html></html>")));
  }

  @ParameterizedTest
  @EnumSource(Fault.class)
  void givenTheConnectionBreaks_whenAsked_thenTheOutcomeIsUnknownAndItIsNotRetried(Fault fault) {
    assertThat(outcomeWhen(aResponse().withFault(fault))).isEqualTo(BankOutcome.UNKNOWN);

    BANK.verify(1, postRequestedFor(urlEqualTo(BANK_PATH)));
  }

  @ParameterizedTest
  @MethodSource("slowReplies")
  void givenAnAnswerThatComesTooLate_whenAsked_thenTheOutcomeIsUnknown(
      ResponseDefinitionBuilder reply) {
    assertThat(outcomeWhen(reply)).isEqualTo(BankOutcome.UNKNOWN);
  }

  static Stream<Named<ResponseDefinitionBuilder>> slowReplies() {
    return Stream.of(
        named("nothing in time", okJson(AUTHORIZED_REPLY).withFixedDelay(LONGER_THAN_READ_TIMEOUT)),
        named(
            "body that trickles in",
            okJson(AUTHORIZED_REPLY).withChunkedDribbleDelay(5, LONGER_THAN_READ_TIMEOUT)));
  }

  @Test
  void givenNobodyListening_whenAsked_thenItWasNotProcessed() throws IOException {
    int closedPort;
    try (ServerSocket socket = new ServerSocket(0)) {
      closedPort = socket.getLocalPort();
    }

    assertThat(bankAt("http://localhost:" + closedPort).authorize(CARD, MONEY))
        .isEqualTo(BankOutcome.NOT_PROCESSED);
  }

  /** Simulated, because a connection that hangs can't be produced reliably on every machine. */
  @Test
  void givenTheConnectionTimesOut_whenAsked_thenItWasNotProcessed() {
    RestClient neverConnects =
        RestClient.builder()
            .baseUrl(BANK.baseUrl())
            .requestFactory(
                (uri, method) -> {
                  throw new HttpConnectTimeoutException("connect timed out");
                })
            .build();

    assertThat(new SimulatorBankClient(neverConnects).authorize(CARD, MONEY))
        .isEqualTo(BankOutcome.NOT_PROCESSED);
  }

  @ParameterizedTest
  @CsvSource({"400", "500", "200"})
  void givenAReplyThatQuotesTheCard_whenItFails_thenTheCardIsNotLogged(
      int status, CapturedOutput output) {
    outcomeWhen(aResponse().withStatus(status).withBody("bad card " + AUTHORIZED_NUMBER));

    assertThat(output).contains("The bank call failed").doesNotContain(AUTHORIZED_NUMBER);
  }

  private static BankOutcome outcomeWhen(ResponseDefinitionBuilder reply) {
    BANK.stubFor(post(BANK_PATH).willReturn(reply));
    return bankAt(BANK.baseUrl()).authorize(CARD, MONEY);
  }

  private static AcquiringBank bankAt(String url) {
    return new AcquiringBankConfiguration()
        .acquiringBank(RestClient.builder(), url, CONNECT_TIMEOUT, READ_TIMEOUT);
  }
}
