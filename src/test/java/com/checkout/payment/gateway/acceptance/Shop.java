package com.checkout.payment.gateway.acceptance;

import com.checkout.payment.gateway.fixtures.PaymentRequestJson;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.springframework.http.MediaType;

/** The merchant's side of the API, over real HTTP. */
final class Shop {

  private static final String PAYMENT_PATH = "/payment";

  private final HttpClient http =
      HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();
  private final String gatewayUrl;

  Shop(int gatewayPort) {
    this.gatewayUrl = "http://localhost:" + gatewayPort + PAYMENT_PATH;
  }

  /**
   * @param reference sent as the Idempotency-Key, or null for none
   */
  Answer pay(PaymentRequestJson payment, String reference)
      throws IOException, InterruptedException {
    HttpRequest.Builder request =
        HttpRequest.newBuilder(URI.create(gatewayUrl))
            .header("Content-Type", MediaType.APPLICATION_JSON_VALUE)
            .POST(HttpRequest.BodyPublishers.ofString(payment.camelCase()));
    if (reference != null) {
      request.header("Idempotency-Key", reference);
    }
    return send(request.build());
  }

  Answer lookUp(String paymentId) throws IOException, InterruptedException {
    return send(HttpRequest.newBuilder(URI.create(gatewayUrl + "/" + paymentId)).build());
  }

  private Answer send(HttpRequest request) throws IOException, InterruptedException {
    return Answer.of(http.send(request, HttpResponse.BodyHandlers.ofString()));
  }
}
