package com.checkout.payment.gateway.application.service;

import static com.checkout.payment.gateway.fixtures.TestCards.AUTHORIZED_NUMBER;
import static com.checkout.payment.gateway.fixtures.TestCards.CVV;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.checkout.payment.gateway.application.port.AcquiringBank;
import com.checkout.payment.gateway.application.port.BankDecision;
import com.checkout.payment.gateway.application.port.BankUnavailableException;
import com.checkout.payment.gateway.domain.aggregate.Payment;
import com.checkout.payment.gateway.domain.aggregate.PaymentState;
import com.checkout.payment.gateway.domain.exception.InvalidPaymentException;
import com.checkout.payment.gateway.domain.valueobject.CardDetails;
import com.checkout.payment.gateway.domain.valueobject.CardNumber;
import com.checkout.payment.gateway.domain.valueobject.Currency;
import com.checkout.payment.gateway.domain.valueobject.Cvv;
import com.checkout.payment.gateway.domain.valueobject.ExpiryDate;
import com.checkout.payment.gateway.domain.valueobject.Money;
import com.checkout.payment.gateway.domain.valueobject.PaymentId;
import com.checkout.payment.gateway.infrastructure.InMemoryPaymentRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ProcessPaymentServiceTest {

  private static final String MID_JUNE = "2030-06-15T12:00:00Z";
  private static final ExpiryDate VALID_EXPIRY = new ExpiryDate(4, 2031);
  private static final Money MONEY = new Money(100, Currency.GBP);
  private static final PaymentId ID = new PaymentId(UUID.randomUUID());

  private final InMemoryPaymentRepository payments = new InMemoryPaymentRepository();

  @ParameterizedTest
  @CsvSource({"AUTHORIZED, AUTHORIZED", "DECLINED, DECLINED"})
  void givenABankDecision_whenProcessed_thenThePaymentIsSavedWithThatState(
      BankDecision decision, PaymentState expected) {
    Payment payment = serviceAt(MID_JUNE, (c, m) -> decision).handle(card(VALID_EXPIRY), MONEY);

    assertThat(payment.state()).isEqualTo(expected);
    assertThat(payments.findById(ID)).contains(payment);
  }

  @ParameterizedTest
  @CsvSource({
    "2030-06-15T12:00:00Z, 6, 2030", // this month
    "2030-06-30T23:59:59Z, 6, 2030", // last second of the expiry month
    "2030-06-15T12:00:00Z, 7, 2030", // next month
    "2030-06-15T12:00:00Z, 1, 2031", // earlier month, later year
    "2030-12-31T23:59:59Z, 1, 2031", // across the year boundary
  })
  void givenACardStillValid_whenProcessed_thenTheBankIsAsked(String now, int month, int year) {
    Payment payment =
        serviceAt(now, (c, m) -> BankDecision.AUTHORIZED)
            .handle(card(new ExpiryDate(month, year)), MONEY);

    assertThat(payment.state()).isEqualTo(PaymentState.AUTHORIZED);
  }

  @ParameterizedTest
  @CsvSource({
    "2030-06-15T12:00:00Z, 5, 2030", // last month
    "2030-07-01T00:00:00Z, 6, 2030", // first second after the expiry month
    "2030-06-15T12:00:00Z, 12, 2029", // later month, earlier year
    "2031-01-01T00:00:00Z, 12, 2030", // across the year boundary
  })
  void givenAnExpiredCard_whenProcessed_thenItIsRefusedWithoutAskingTheBank(
      String now, int month, int year) {
    AcquiringBank untouched =
        (c, m) -> {
          throw new AssertionError("The bank must not be asked");
        };

    assertThatThrownBy(
            () -> serviceAt(now, untouched).handle(card(new ExpiryDate(month, year)), MONEY))
        .isInstanceOf(InvalidPaymentException.class)
        .hasMessage("Card has expired");
    assertThat(payments.findById(ID)).isEmpty();
  }

  @Test
  void givenAnUnavailableBank_whenProcessed_thenNothingIsSaved() {
    AcquiringBank unavailable =
        (c, m) -> {
          throw new BankUnavailableException("down", null);
        };

    assertThatThrownBy(() -> serviceAt(MID_JUNE, unavailable).handle(card(VALID_EXPIRY), MONEY))
        .isInstanceOf(BankUnavailableException.class);
    assertThat(payments.findById(ID)).isEmpty();
  }

  private ProcessPaymentService serviceAt(String now, AcquiringBank bank) {
    Clock clock = Clock.fixed(Instant.parse(now), ZoneOffset.UTC);
    return new ProcessPaymentService(bank, payments, () -> ID, clock);
  }

  private static CardDetails card(ExpiryDate expiry) {
    return new CardDetails(new CardNumber(AUTHORIZED_NUMBER), expiry, new Cvv(CVV));
  }
}
