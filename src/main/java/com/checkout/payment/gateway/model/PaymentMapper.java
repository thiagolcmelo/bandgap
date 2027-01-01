package com.checkout.payment.gateway.model;

import com.checkout.payment.gateway.domain.aggregate.Payment;
import com.checkout.payment.gateway.domain.aggregate.PaymentState;
import com.checkout.payment.gateway.domain.valueobject.CardDetails;
import com.checkout.payment.gateway.domain.valueobject.CardNumber;
import com.checkout.payment.gateway.domain.valueobject.CardSummary;
import com.checkout.payment.gateway.domain.valueobject.Currency;
import com.checkout.payment.gateway.domain.valueobject.Cvv;
import com.checkout.payment.gateway.domain.valueobject.ExpiryDate;
import com.checkout.payment.gateway.domain.valueobject.Money;
import com.checkout.payment.gateway.domain.valueobject.PaymentId;
import com.checkout.payment.gateway.enums.PaymentStatus;
import java.util.List;
import java.util.Optional;

/** Translates between the API's objects and the domain's. */
public final class PaymentMapper {

  private PaymentMapper() {}

  public static CardDetails toCard(PostPaymentRequest request) {
    return new CardDetails(
        new CardNumber(request.getCardNumber()),
        new ExpiryDate(request.getExpiryMonth(), request.getExpiryYear()),
        new Cvv(request.getCvv()));
  }

  public static Money toMoney(PostPaymentRequest request) {
    return new Money(request.getAmount(), Currency.fromCode(request.getCurrency()));
  }

  /**
   * Empty if the payment is still pending or has failed, because the merchant was never given its
   * id.
   */
  public static Optional<PostPaymentResponse> toResponse(Payment payment) {
    return merchantStatus(payment.state()).map(status -> toResponse(payment, status));
  }

  private static Optional<PaymentStatus> merchantStatus(PaymentState state) {
    return switch (state) {
      case AUTHORIZED -> Optional.of(PaymentStatus.AUTHORIZED);
      case DECLINED -> Optional.of(PaymentStatus.DECLINED);
      case PENDING, UNKNOWN -> Optional.of(PaymentStatus.UNKNOWN);
      case FAILED -> Optional.empty();
    };
  }

  private static String warningFor(PaymentStatus status) {
    return switch (status) {
      case UNKNOWN -> UnknownOutcomeResponse.WARNING;
      case AUTHORIZED, DECLINED, REJECTED -> null;
    };
  }

  private static PostPaymentResponse toResponse(Payment payment, PaymentStatus status) {
    PostPaymentResponse response = new PostPaymentResponse();
    response.setId(payment.id().value());
    response.setStatus(status);
    response.setMessage(warningFor(status));
    // The contract has a number here, so "0012" goes out as 12 and readers pad it back.
    response.setCardNumberLastFour(Integer.parseInt(payment.card().lastFour()));
    response.setExpiryMonth(payment.card().expiry().month());
    response.setExpiryYear(payment.card().expiry().year());
    response.setCurrency(payment.money().currency().name());
    response.setAmount(Math.toIntExact(payment.money().amount()));
    return response;
  }

  public static Payment toDomain(PostPaymentResponse response) {
    PaymentState state =
        switch (response.getStatus()) {
          case AUTHORIZED -> PaymentState.AUTHORIZED;
          case DECLINED -> PaymentState.DECLINED;
          case UNKNOWN -> PaymentState.UNKNOWN;
          case REJECTED -> throw new IllegalArgumentException("Rejected payments are not stored");
        };
    return Payment.restore(
        new PaymentId(response.getId()),
        state,
        new CardSummary(
            "%04d".formatted(response.getCardNumberLastFour()),
            new ExpiryDate(response.getExpiryMonth(), response.getExpiryYear())),
        new Money(response.getAmount(), Currency.fromCode(response.getCurrency())),
        List.of(),
        Payment.NEVER_SAVED);
  }
}
