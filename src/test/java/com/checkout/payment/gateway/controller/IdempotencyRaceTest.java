package com.checkout.payment.gateway.controller;

import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;

import com.checkout.payment.gateway.fixtures.Concurrently;
import com.checkout.payment.gateway.fixtures.PaymentRequestJson;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import com.jayway.jsonpath.JsonPath;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** The promise that matters most, over real HTTP: many identical requests, one charge. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
class IdempotencyRaceTest {

  private static final int IDENTICAL_REQUESTS = 50;
  private static final int REPETITIONS = 5;
  private static final int BANK_DELAY_MILLIS = 100;
  private static final String BANK_PATH = "/payments";

  @RegisterExtension
  static final WireMockExtension BANK =
      WireMockExtension.newInstance().options(wireMockConfig().dynamicPort()).build();

  @DynamicPropertySource
  static void bankUrl(DynamicPropertyRegistry registry) {
    registry.add("bank.url", BANK::baseUrl);
  }

  @LocalServerPort private int port;

  private final HttpClient http =
      HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();

  @RepeatedTest(REPETITIONS)
  void givenManyIdenticalRequestsAtOnce_whenPaying_thenTheShopperIsChargedOnce() throws Exception {
    // The delay lets most repeats arrive while the first is at the bank. The result is the same
    // without it.
    BANK.stubFor(
        post(BANK_PATH)
            .willReturn(okJson("{\"authorized\":true}").withFixedDelay(BANK_DELAY_MILLIS)));
    HttpRequest payment = payment(UUID.randomUUID().toString());

    List<HttpResponse<String>> responses =
        Concurrently.run(
            IDENTICAL_REQUESTS, i -> http.send(payment, HttpResponse.BodyHandlers.ofString()));

    BANK.verify(1, postRequestedFor(urlEqualTo(BANK_PATH)));
    assertThat(responses)
        .extracting(HttpResponse::statusCode)
        .isSubsetOf(HttpStatus.CREATED.value(), HttpStatus.CONFLICT.value())
        .contains(HttpStatus.CREATED.value());
    assertThat(responses)
        .filteredOn(response -> response.statusCode() == HttpStatus.CREATED.value())
        .extracting(response -> idOf(response))
        .containsOnly(idOf(http.send(payment, HttpResponse.BodyHandlers.ofString())));
  }

  private static String idOf(HttpResponse<String> response) {
    return JsonPath.read(response.body(), "$.id");
  }

  private HttpRequest payment(String idempotencyKey) {
    return HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/payment"))
        .header("Content-Type", MediaType.APPLICATION_JSON_VALUE)
        .header("Idempotency-Key", idempotencyKey)
        .POST(HttpRequest.BodyPublishers.ofString(PaymentRequestJson.valid().camelCase()))
        .build();
  }
}
