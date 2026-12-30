package com.checkout.payment.gateway.acceptance;

import com.jayway.jsonpath.JsonPath;
import java.net.http.HttpResponse;
import java.util.List;
import org.springframework.http.HttpStatus;

/** What the gateway told the shop. */
record Answer(HttpStatus status, String body) {

  static Answer of(HttpResponse<String> response) {
    return new Answer(HttpStatus.valueOf(response.statusCode()), response.body());
  }

  String paymentId() {
    return read("$.id");
  }

  String paymentStatus() {
    return read("$.status");
  }

  String message() {
    return read("$.message");
  }

  List<String> wrongDetails() {
    return read("$.errors[*].field");
  }

  <T> T read(String path) {
    return JsonPath.read(body, path);
  }
}
