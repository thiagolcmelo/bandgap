package com.checkout.payment.gateway.infrastructure;

import com.checkout.payment.gateway.application.port.AcquiringBank;
import com.checkout.payment.gateway.application.port.BankOutcome;
import com.checkout.payment.gateway.domain.valueobject.CardDetails;
import com.checkout.payment.gateway.domain.valueobject.Money;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.net.ConnectException;
import java.net.http.HttpConnectTimeoutException;
import java.time.Duration;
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

  /** How one call ended. The port doesn't need to know that a connection was never opened. */
  private enum CallResult {
    AUTHORIZED,
    DECLINED,
    NEVER_CONNECTED,
    REFUSED_BY_BANK,
    UNKNOWN
  }

  private final RestClient http;
  private final Duration retryPause;

  public SimulatorBankClient(RestClient http, Duration retryPause) {
    this.http = http;
    this.retryPause = retryPause;
  }

  /**
   * Calls the bank again only if it was never reached, and only once. In every other case the bank
   * may have acted on the first call, so a second one could charge the shopper twice.
   */
  @Override
  public BankOutcome authorize(CardDetails card, Money money) {
    CallResult first = call(card, money);
    boolean retry = first == CallResult.NEVER_CONNECTED && pausedBeforeRetry();
    return outcomeOf(retry ? call(card, money) : first);
  }

  private static BankOutcome outcomeOf(CallResult result) {
    return switch (result) {
      case AUTHORIZED -> BankOutcome.AUTHORIZED;
      case DECLINED -> BankOutcome.DECLINED;
      case NEVER_CONNECTED, REFUSED_BY_BANK -> BankOutcome.NOT_PROCESSED;
      case UNKNOWN -> BankOutcome.UNKNOWN;
    };
  }

  /** False if the thread was told to stop, for example because the application is closing. */
  private boolean pausedBeforeRetry() {
    try {
      Thread.sleep(retryPause.toMillis());
      return true;
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      return false;
    }
  }

  private CallResult call(CardDetails card, Money money) {
    try {
      BankResponse response =
          http.post()
              .uri(BankEndpoint.AUTHORIZE.path())
              .contentType(MediaType.APPLICATION_JSON)
              .body(BankRequest.of(card, money))
              .retrieve()
              .body(BankResponse.class);
      return resultOf(response);
    } catch (RestClientResponseException e) {
      return logged(resultOf(e.getStatusCode()), "status " + e.getStatusCode().value());
    } catch (ResourceAccessException e) {
      return logged(resultOf(e.getCause()), e.getMostSpecificCause().getClass().getSimpleName());
    } catch (RuntimeException e) {
      // Such as a reply that isn't the JSON we expect.
      return logged(CallResult.UNKNOWN, e.getClass().getSimpleName());
    }
  }

  private static CallResult resultOf(BankResponse response) {
    if (response == null || response.authorized() == null) {
      return logged(CallResult.UNKNOWN, "no decision in the reply");
    }
    return response.authorized() ? CallResult.AUTHORIZED : CallResult.DECLINED;
  }

  /**
   * A 4xx means the bank refused the request itself. That a 503 means "not processed" is our
   * assumption: the simulator uses it for a bank that is down, but its contract doesn't promise it.
   */
  private static CallResult resultOf(HttpStatusCode status) {
    return switch (HttpStatus.Series.valueOf(status.value())) {
      case CLIENT_ERROR -> CallResult.REFUSED_BY_BANK;
      case SERVER_ERROR ->
          status.isSameCodeAs(HttpStatus.SERVICE_UNAVAILABLE)
              ? CallResult.REFUSED_BY_BANK
              : CallResult.UNKNOWN;
      case INFORMATIONAL, SUCCESSFUL, REDIRECTION -> CallResult.UNKNOWN;
    };
  }

  /** Without a connection nothing was sent. After that, the bank may have acted on it. */
  private static CallResult resultOf(Throwable networkFailure) {
    boolean neverConnected =
        networkFailure instanceof ConnectException
            || networkFailure instanceof HttpConnectTimeoutException;
    return neverConnected ? CallResult.NEVER_CONNECTED : CallResult.UNKNOWN;
  }

  /**
   * Neither the bank's reply nor an exception's message is ever logged: both can quote the card
   * number back to us.
   */
  private static CallResult logged(CallResult result, String cause) {
    LOG.warn("The bank call failed, result {}: {}", result, cause);
    return result;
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
