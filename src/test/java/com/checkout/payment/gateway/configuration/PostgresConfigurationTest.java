package com.checkout.payment.gateway.configuration;

import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.checkout.payment.gateway.PaymentGatewayApplication;
import com.checkout.payment.gateway.fixtures.PaymentRequestJson;
import com.checkout.payment.gateway.fixtures.TestPostgres;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import com.jayway.jsonpath.JsonPath;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Starts and stops the whole application with its payments in Postgres, as a restart would. */
@Testcontainers(disabledWithoutDocker = true)
@ExtendWith(OutputCaptureExtension.class)
class PostgresConfigurationTest {

  private static final String BANK_PATH = "/payments";
  private static final String SECRET =
      "--idempotency.fingerprint-secret=dGhpcyBpcyBub3QgYSBzZWNyZXQsIG9ubHkgYSB0ZXN0";
  private static final String SECRET_WARNING = "set IDEMPOTENCY_FINGERPRINT_SECRET";

  @RegisterExtension
  static final WireMockExtension BANK =
      WireMockExtension.newInstance().options(wireMockConfig().dynamicPort()).build();

  private final HttpClient http = HttpClient.newHttpClient();

  @Test
  void paymentAndItsKeySurviveARestart() throws Exception {
    BANK.stubFor(post(BANK_PATH).willReturn(okJson("{\"authorized\":true}")));
    String key = UUID.randomUUID().toString();
    HttpResponse<String> first;
    try (ConfigurableApplicationContext application = start(SECRET)) {
      first = pay(application, key);
    }

    HttpResponse<String> repeat;
    HttpResponse<String> lookup;
    try (ConfigurableApplicationContext restarted = start(SECRET)) {
      repeat = pay(restarted, key);
      lookup = lookUp(restarted, JsonPath.read(first.body(), "$.id"));
    }

    assertThat(first.statusCode()).isEqualTo(HttpStatus.CREATED.value());
    assertThat(repeat.statusCode()).isEqualTo(HttpStatus.CREATED.value());
    assertThat(repeat.body()).isEqualTo(first.body());
    assertThat(lookup.body()).isEqualTo(first.body());
    BANK.verify(1, postRequestedFor(urlEqualTo(BANK_PATH)));
  }

  @Test
  void publicSecretIsUsedWithAWarning(CapturedOutput output) {
    start().close();

    assertThat(output).contains(SECRET_WARNING);
  }

  @Test
  void ownSecretIsUsedWithoutAWarning(CapturedOutput output) {
    start(SECRET).close();

    assertThat(output).doesNotContain(SECRET_WARNING);
  }

  /** In memory a random secret is fine, but here it would break every repeat after a restart. */
  @Test
  void applicationDoesNotStartWithAnEmptyFingerprintSecret() {
    assertThatThrownBy(() -> start("--idempotency.fingerprint-secret="))
        .hasStackTraceContaining("The fingerprint secret must be at least 32 bytes in Base64");
  }

  private static ConfigurableApplicationContext start(String... settings) {
    return new SpringApplicationBuilder(PaymentGatewayApplication.class)
        .run(
            Stream.concat(
                    Stream.of(
                        "--server.port=0",
                        "--persistence.store=postgres",
                        "--bank.url=" + BANK.baseUrl(),
                        "--spring.datasource.url=" + TestPostgres.dataSource().getUrl(),
                        "--spring.datasource.username=" + TestPostgres.dataSource().getUsername(),
                        "--spring.datasource.password=" + TestPostgres.dataSource().getPassword()),
                    Stream.of(settings))
                .toArray(String[]::new));
  }

  private HttpResponse<String> pay(ConfigurableApplicationContext application, String key)
      throws Exception {
    return send(
        request(application, "/payment")
            .header("Content-Type", MediaType.APPLICATION_JSON_VALUE)
            .header("Idempotency-Key", key)
            .POST(HttpRequest.BodyPublishers.ofString(PaymentRequestJson.valid().camelCase())));
  }

  private HttpResponse<String> lookUp(ConfigurableApplicationContext application, String id)
      throws Exception {
    return send(request(application, "/payment/" + id));
  }

  private HttpResponse<String> send(HttpRequest.Builder request) throws Exception {
    return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
  }

  private static HttpRequest.Builder request(
      ConfigurableApplicationContext application, String path) {
    String port = application.getEnvironment().getProperty("local.server.port");
    return HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
  }
}
