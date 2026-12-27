package com.checkout.payment.gateway.infrastructure;

import com.checkout.payment.gateway.application.port.AcquiringBank;
import com.checkout.payment.gateway.application.port.BankDecision;
import com.checkout.payment.gateway.application.port.BankUnavailableException;
import com.checkout.payment.gateway.domain.valueobject.CardDetails;
import com.checkout.payment.gateway.domain.valueobject.Money;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/** Talks to the bank in the bank's own format. */
public class SimulatorBankClient implements AcquiringBank {

  private final RestClient http;

  public SimulatorBankClient(RestClient http) {
    this.http = http;
  }

  @Override
  public BankDecision authorize(CardDetails card, Money money) {
    BankResponse response;
    try {
      response =
          http.post()
              .uri(BankEndpoint.AUTHORIZE.path())
              .contentType(MediaType.APPLICATION_JSON)
              .body(BankRequest.of(card, money))
              .retrieve()
              .body(BankResponse.class);
    } catch (RestClientException e) {
      throw new BankUnavailableException("The bank call failed", e);
    }
    if (response == null || response.authorized() == null) {
      throw new BankUnavailableException("The bank sent no decision", null);
    }
    return response.authorized() ? BankDecision.AUTHORIZED : BankDecision.DECLINED;
  }

  record BankRequest(
      @JsonProperty("card_number") String cardNumber,
      @JsonProperty("expiry_date") String expiryDate,
      String currency,
      long amount,
      String cvv) {

    static BankRequest of(CardDetails card, Money money) {
      return new BankRequest(
          card.number().value(),
          "%02d/%d".formatted(card.expiry().month(), card.expiry().year()),
          money.currency().name(),
          money.amount(),
          card.cvv().value());
    }

    @Override
    public String toString() {
      return "BankRequest[redacted]";
    }
  }

  record BankResponse(Boolean authorized) {}
}
