package com.checkout.payment.gateway.infrastructure;

/** The paths of the bank's API that the gateway calls. */
enum BankEndpoint {
  AUTHORIZE("/payments");

  private final String path;

  BankEndpoint(String path) {
    this.path = path;
  }

  String path() {
    return path;
  }
}
