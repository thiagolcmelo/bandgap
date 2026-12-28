package com.checkout.payment.gateway.infrastructure;

import com.checkout.payment.gateway.application.port.AcquiringBank;
import com.checkout.payment.gateway.application.port.BankOutcome;
import com.checkout.payment.gateway.domain.valueobject.CardDetails;
import com.checkout.payment.gateway.domain.valueobject.Money;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.net.ConnectException;
import java.net.http.HttpConnectTimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

/**
 * Talks to the bank in the bank's own format, and decides what a failed call means. The question is
 * always the same: could the bank have charged the shopper?
 */
public class SimulatorBankClient implements AcquiringBank {

  private static final Logger LOG = LoggerFactory.getLogger(SimulatorBankClient.class);

  private final RestClient http;

  public SimulatorBankClient(RestClient http) {
    this.http = http;
  }

  @Override
  public BankOutcome authorize(CardDetails card, Money money) {
    try {
      BankResponse response =
          http.post()
              .uri(BankEndpoint.AUTHORIZE.path())
              .contentType(MediaType.APPLICATION_JSON)
              .body(BankRequest.of(card, money))
              .retrieve()
              .body(BankResponse.class);
      return outcomeOf(response);
    } catch (RestClientResponseException e) {
      return logged(outcomeOf(e.getStatusCode()), "status " + e.getStatusCode().value());
    } catch (ResourceAccessException e) {
      return logged(outcomeOf(e.getCause()), e.getMostSpecificCause().getClass().getSimpleName());
    } catch (RuntimeException e) {
      // Such as a reply that isn't the JSON we expect.
      return logged(BankOutcome.UNKNOWN, e.getClass().getSimpleName());
    }
  }

  private static BankOutcome outcomeOf(BankResponse response) {
    if (response == null || response.authorized() == null) {
      return logged(BankOutcome.UNKNOWN, "no decision in the reply");
    }
    return response.authorized() ? BankOutcome.AUTHORIZED : BankOutcome.DECLINED;
  }

  /**
   * A 4xx means the bank refused the request itself. That a 503 means "not processed" is our
   * assumption: the simulator uses it for a bank that is down, but its contract doesn't promise it.
   */
  private static BankOutcome outcomeOf(HttpStatusCode status) {
    return switch (HttpStatus.Series.valueOf(status.value())) {
      case CLIENT_ERROR -> BankOutcome.NOT_PROCESSED;
      case SERVER_ERROR ->
          status.isSameCodeAs(HttpStatus.SERVICE_UNAVAILABLE)
              ? BankOutcome.NOT_PROCESSED
              : BankOutcome.UNKNOWN;
      case INFORMATIONAL, SUCCESSFUL, REDIRECTION -> BankOutcome.UNKNOWN;
    };
  }

  /** Without a connection nothing was sent. After that, the bank may have acted on it. */
  private static BankOutcome outcomeOf(Throwable networkFailure) {
    boolean neverConnected =
        networkFailure instanceof ConnectException
            || networkFailure instanceof HttpConnectTimeoutException;
    return neverConnected ? BankOutcome.NOT_PROCESSED : BankOutcome.UNKNOWN;
  }

  /**
   * Neither the bank's reply nor an exception's message is ever logged: both can quote the card
   * number back to us.
   */
  private static BankOutcome logged(BankOutcome outcome, String cause) {
    LOG.warn("The bank call failed, outcome {}: {}", outcome, cause);
    return outcome;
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
