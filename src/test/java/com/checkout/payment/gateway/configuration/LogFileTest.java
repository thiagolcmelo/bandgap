package com.checkout.payment.gateway.configuration;

import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.serverError;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;

import com.checkout.payment.gateway.PaymentGatewayApplication;
import com.checkout.payment.gateway.fixtures.PaymentRequestJson;
import com.checkout.payment.gateway.fixtures.TestCards;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import com.jayway.jsonpath.JsonPath;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.logging.LoggingSystem;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.http.MediaType;

/** The log file that the dashboard reads. Each line is one JSON object. */
class LogFileTest {

  private static final String BANK_PATH = "/payments";

  @RegisterExtension
  static final WireMockExtension BANK =
      WireMockExtension.newInstance().options(wireMockConfig().dynamicPort()).build();

  @TempDir private Path folder;

  @Test
  void paymentIsFoundByItsIdWithoutCardData() throws Exception {
    BANK.stubFor(post(BANK_PATH).willReturn(okJson("{\"authorized\":true}")));

    String id = payWithALogFile();

    assertThat(linesAbout(id))
        .extracting(line -> line.get("message"))
        .containsExactly("Payment " + id + " started", "Payment " + id + " is AUTHORIZED");
    assertThat(linesAbout(id))
        .last()
        .satisfies(line -> assertThat(line).containsEntry("state", "AUTHORIZED"));
    assertThat(file()).content().doesNotContain(TestCards.AUTHORIZED_NUMBER, "cvv");
  }

  @Test
  void bankFailureIsFoundByThePaymentsId() throws Exception {
    BANK.stubFor(post(BANK_PATH).willReturn(serverError()));

    String id = payWithALogFile();

    assertThat(linesAbout(id))
        .extracting(line -> line.get("message"))
        .containsExactly(
            "Payment " + id + " started",
            "The bank call failed, result UNKNOWN: status 500",
            "Payment " + id + " is UNKNOWN");
  }

  private String payWithALogFile() throws Exception {
    try (ConfigurableApplicationContext application = start(file())) {
      return JsonPath.read(pay(application).body(), "$.id");
    }
  }

  private List<Map<String, Object>> linesAbout(String id) throws Exception {
    return Files.readAllLines(file()).stream()
        .map(line -> JsonPath.<Map<String, Object>>read(line, "$"))
        .filter(line -> id.equals(line.get("paymentId")))
        .toList();
  }

  private Path file() {
    return folder.resolve("gateway.log");
  }

  /** Logging is set up once per JVM, and another test may have done it without a file. */
  private static ConfigurableApplicationContext start(Path file) {
    LoggingSystem.get(LogFileTest.class.getClassLoader()).cleanUp();
    return new SpringApplicationBuilder(PaymentGatewayApplication.class)
        .run("--server.port=0", "--bank.url=" + BANK.baseUrl(), "--logging.file.name=" + file);
  }

  private static HttpResponse<String> pay(ConfigurableApplicationContext application)
      throws Exception {
    String port = application.getEnvironment().getProperty("local.server.port");
    HttpRequest request =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/payment"))
            .header("Content-Type", MediaType.APPLICATION_JSON_VALUE)
            .POST(HttpRequest.BodyPublishers.ofString(PaymentRequestJson.valid().camelCase()))
            .build();
    return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
  }
}
