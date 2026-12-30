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
import java.net.ConnectException;
import java.net.ServerSocket;
import java.net.SocketException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.stream.Stream;
import javax.net.ssl.SSLHandshakeException;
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
import org.springframework.http.HttpMethod;
import org.springframework.http.client.ClientHttpRequest;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/** Uses the client as the application configures it, only with shorter waits. */
@ExtendWith(OutputCaptureExtension.class)
class SimulatorBankClientTest {

  private static final String BANK_PATH = "/payments";
  private static final String AUTHORIZED_REPLY = "{\"authorized\":true}";
  private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(2);
  private static final Duration READ_TIMEOUT = Duration.ofMillis(300);
  private static final Duration RETRY_PAUSE = Duration.ofMillis(1);
  private static final int ALWAYS = Integer.MAX_VALUE;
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
  void givenAStatusWithoutADecision_whenAsked_thenOnlyA4xxOr503MeansNotProcessedAndItIsNotRetried(
      int status, BankOutcome expected) {
    assertThat(outcomeWhen(aResponse().withStatus(status))).isEqualTo(expected);

    BANK.verify(1, postRequestedFor(urlEqualTo(BANK_PATH)));
  }

  @ParameterizedTest
  @MethodSource("unreadableReplies")
  void givenAReplyWithoutAReadableDecision_whenAsked_thenTheOutcomeIsUnknownAndItIsNotRetried(
      ResponseDefinitionBuilder reply) {
    assertThat(outcomeWhen(reply)).isEqualTo(BankOutcome.UNKNOWN);

    BANK.verify(1, postRequestedFor(urlEqualTo(BANK_PATH)));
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
  void givenAnAnswerThatComesTooLate_whenAsked_thenTheOutcomeIsUnknownAndItIsNotRetried(
      ResponseDefinitionBuilder reply) {
    assertThat(outcomeWhen(reply)).isEqualTo(BankOutcome.UNKNOWN);

    BANK.verify(1, postRequestedFor(urlEqualTo(BANK_PATH)));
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

  @ParameterizedTest
  @CsvSource({
    "200, true, AUTHORIZED",
    "200, false, DECLINED",
    "400, , NOT_PROCESSED",
    "503, , NOT_PROCESSED",
    "500, , UNKNOWN",
  })
  void givenOnlyTheFirstConnectionFails_whenAsked_thenTheSecondCallDecides(
      int status, Boolean authorized, BankOutcome expected) {
    BANK.stubFor(
        post(BANK_PATH)
            .willReturn(okJson("{\"authorized\":" + authorized + "}").withStatus(status)));
    UnreliableNetwork network = new UnreliableNetwork(1, new ConnectException());

    assertThat(bankOver(network).authorize(CARD, MONEY)).isEqualTo(expected);

    assertThat(network.attempts()).isEqualTo(2);
    BANK.verify(1, postRequestedFor(urlEqualTo(BANK_PATH)));
  }

  /** Simulated, because a connection that hangs can't be produced reliably on every machine. */
  @ParameterizedTest
  @MethodSource("failuresToConnect")
  void givenItNeverConnects_whenAsked_thenItIsTriedTwiceAndWasNotProcessed(IOException failure) {
    UnreliableNetwork network = new UnreliableNetwork(ALWAYS, failure);

    assertThat(bankOver(network).authorize(CARD, MONEY)).isEqualTo(BankOutcome.NOT_PROCESSED);

    assertThat(network.attempts()).isEqualTo(2);
  }

  static Stream<IOException> failuresToConnect() {
    return Stream.of(new ConnectException(), new HttpConnectTimeoutException("connect timed out"));
  }

  @ParameterizedTest
  @MethodSource("otherNetworkFailures")
  void givenAnyOtherNetworkFailure_whenAsked_thenItIsNotRetried(IOException failure) {
    UnreliableNetwork network = new UnreliableNetwork(ALWAYS, failure);

    assertThat(bankOver(network).authorize(CARD, MONEY)).isEqualTo(BankOutcome.UNKNOWN);

    assertThat(network.attempts()).isEqualTo(1);
  }

  static Stream<IOException> otherNetworkFailures() {
    return Stream.of(
        new HttpTimeoutException("request timed out"),
        new SocketException("Connection reset"),
        new SSLHandshakeException("handshake failed"),
        new IOException("anything else"));
  }

  @Test
  void givenTheThreadIsInterrupted_whenPausingBeforeTheRetry_thenItStopsAndStaysInterrupted() {
    UnreliableNetwork network = new UnreliableNetwork(ALWAYS, new ConnectException());
    network.interruptCallerOnFailure();

    BankOutcome outcome = bankOver(network).authorize(CARD, MONEY);

    // Reading the flag also clears it, so it can't leak into the next test.
    assertThat(Thread.interrupted()).isTrue();
    assertThat(outcome).isEqualTo(BankOutcome.NOT_PROCESSED);
    assertThat(network.attempts()).isEqualTo(1);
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
        .acquiringBank(RestClient.builder(), url, CONNECT_TIMEOUT, READ_TIMEOUT, RETRY_PAUSE);
  }

  private static AcquiringBank bankOver(UnreliableNetwork network) {
    RestClient http = RestClient.builder().baseUrl(BANK.baseUrl()).requestFactory(network).build();
    return new SimulatorBankClient(http, RETRY_PAUSE);
  }

  /** Fails to send the first requests, then lets the rest through to the bank. */
  private static final class UnreliableNetwork implements ClientHttpRequestFactory {

    private final ClientHttpRequestFactory working =
        new JdkClientHttpRequestFactory(
            HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build());
    private final int failures;
    private final IOException failure;
    private int attempts;
    private boolean interruptCaller;

    UnreliableNetwork(int failures, IOException failure) {
      this.failures = failures;
      this.failure = failure;
    }

    void interruptCallerOnFailure() {
      interruptCaller = true;
    }

    int attempts() {
      return attempts;
    }

    @Override
    public ClientHttpRequest createRequest(URI uri, HttpMethod method) throws IOException {
      attempts++;
      if (attempts > failures) {
        return working.createRequest(uri, method);
      }
      if (interruptCaller) {
        Thread.currentThread().interrupt();
      }
      throw failure;
    }
  }
}
