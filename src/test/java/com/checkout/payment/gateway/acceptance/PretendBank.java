package com.checkout.payment.gateway.acceptance;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder;
import com.github.tomakehurst.wiremock.http.Fault;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.ServerSocket;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;

/** The bank, played by WireMock. It keeps its port, so it can go away and come back. */
final class PretendBank {

  private static final String PAYMENTS_PATH = "/payments";
  private static final int PORT = freePort();

  private static WireMockServer server;

  private PretendBank() {}

  static String url() {
    return "http://localhost:" + PORT;
  }

  /** A new bank for each scenario, with nothing left over from the one before. */
  static void open() {
    server = new WireMockServer(wireMockConfig().port(PORT));
    server.start();
  }

  static void close() {
    if (server.isRunning()) {
      server.stop();
    }
  }

  static void behaveAs(BankBehaviour behaviour) {
    boolean reachable =
        switch (behaviour) {
          case APPROVES -> answer(okJson("{\"authorized\":true}"));
          case DECLINES -> answer(okJson("{\"authorized\":false}"));
          case UNAVAILABLE -> answer(status(HttpStatus.SERVICE_UNAVAILABLE));
          case HANGS_UP -> answer(aResponse().withFault(Fault.CONNECTION_RESET_BY_PEER));
          case FAILS -> answer(status(HttpStatus.INTERNAL_SERVER_ERROR));
          case TALKS_NONSENSE -> answer(okJson("perhaps"));
          case UNREACHABLE -> false;
        };
    if (!reachable) {
      server.stop();
    }
  }

  static int timesAsked() {
    return server.findAll(postRequestedFor(urlEqualTo(PAYMENTS_PATH))).size();
  }

  /**
   * The connection is closed after each answer. Otherwise the gateway could reuse one that belonged
   * to the previous scenario's bank.
   */
  private static boolean answer(ResponseDefinitionBuilder response) {
    server.stubFor(
        post(PAYMENTS_PATH).willReturn(response.withHeader(HttpHeaders.CONNECTION, "close")));
    return true;
  }

  private static ResponseDefinitionBuilder status(HttpStatus status) {
    return aResponse().withStatus(status.value());
  }

  private static int freePort() {
    try (ServerSocket socket = new ServerSocket(0)) {
      return socket.getLocalPort();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
