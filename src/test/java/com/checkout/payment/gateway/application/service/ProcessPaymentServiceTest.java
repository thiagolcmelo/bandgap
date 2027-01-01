package com.checkout.payment.gateway.application.service;

import static com.checkout.payment.gateway.fixtures.TestCards.AUTHORIZED_NUMBER;
import static com.checkout.payment.gateway.fixtures.TestCards.CVV;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.checkout.payment.gateway.application.exception.AcquiringBankAuthorizeException;
import com.checkout.payment.gateway.application.exception.OutcomeNotSavedException;
import com.checkout.payment.gateway.application.port.AcquiringBank;
import com.checkout.payment.gateway.application.port.BankOutcome;
import com.checkout.payment.gateway.domain.aggregate.Payment;
import com.checkout.payment.gateway.domain.aggregate.PaymentState;
import com.checkout.payment.gateway.domain.aggregate.StateTransition;
import com.checkout.payment.gateway.domain.aggregate.TransitionActor;
import com.checkout.payment.gateway.domain.aggregate.TransitionReason;
import com.checkout.payment.gateway.domain.exception.InvalidPaymentException;
import com.checkout.payment.gateway.domain.exception.StalePaymentException;
import com.checkout.payment.gateway.domain.valueobject.CardDetails;
import com.checkout.payment.gateway.domain.valueobject.CardNumber;
import com.checkout.payment.gateway.domain.valueobject.Currency;
import com.checkout.payment.gateway.domain.valueobject.Cvv;
import com.checkout.payment.gateway.domain.valueobject.ExpiryDate;
import com.checkout.payment.gateway.domain.valueobject.Money;
import com.checkout.payment.gateway.domain.valueobject.PaymentId;
import com.checkout.payment.gateway.fixtures.Concurrently;
import com.checkout.payment.gateway.infrastructure.InMemoryPaymentRepository;
import com.checkout.payment.gateway.infrastructure.UuidV7PaymentIdGenerator;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

class ProcessPaymentServiceTest {

  private static final String MID_JUNE = "2030-06-15T12:00:00Z";
  private static final ExpiryDate VALID_EXPIRY = new ExpiryDate(4, 2031);
  private static final Money MONEY = new Money(100, Currency.GBP);
  private static final int MANY_PAYMENTS = 200;
  private static final PaymentId ID = new PaymentId(UUID.randomUUID());
  private final List<PaymentState> reported = Collections.synchronizedList(new ArrayList<>());

  private final InMemoryPaymentRepository payments = new InMemoryPaymentRepository();

  @ParameterizedTest
  @CsvSource({
    "AUTHORIZED, AUTHORIZED, BANK_AUTHORIZED",
    "DECLINED, DECLINED, BANK_DECLINED",
    "NOT_PROCESSED, FAILED, BANK_DID_NOT_PROCESS",
    "UNKNOWN, UNKNOWN, BANK_OUTCOME_UNKNOWN",
  })
  void givenABankOutcome_whenProcessed_thenThePaymentIsSavedWithItsStateAndHistory(
      BankOutcome outcome, PaymentState expected, TransitionReason reason) {
    serviceAt(MID_JUNE, (c, m) -> outcome).handle(card(VALID_EXPIRY), MONEY);

    assertThat(payments.findById(ID))
        .hasValueSatisfying(
            saved -> {
              assertThat(saved.state()).isEqualTo(expected);
              assertThat(saved.transitions())
                  .containsExactly(
                      new StateTransition(
                          PaymentState.PENDING,
                          expected,
                          reason,
                          TransitionActor.PAYMENT_PROCESSING));
            });
  }

  @Test
  void givenAPayment_whenTheBankIsAsked_thenItIsAlreadySavedAsPending() {
    List<PaymentState> savedWhenAsked = new ArrayList<>();
    AcquiringBank bank =
        (c, m) -> {
          payments.findById(ID).map(Payment::state).ifPresent(savedWhenAsked::add);
          return BankOutcome.AUTHORIZED;
        };

    serviceAt(MID_JUNE, bank).handle(card(VALID_EXPIRY), MONEY);

    assertThat(savedWhenAsked).containsExactly(PaymentState.PENDING);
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
        serviceAt(now, (c, m) -> BankOutcome.AUTHORIZED)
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
  void givenThePendingPaymentCannotBeSaved_whenProcessed_thenTheBankIsNotAsked() {
    AcquiringBank untouched =
        (c, m) -> {
          throw new AssertionError("The bank must not be asked");
        };
    // The id is taken, so saving a new payment under it is refused.
    payments.save(Payment.pending(ID, card(VALID_EXPIRY).summary(), MONEY));

    assertThatThrownBy(() -> serviceAt(MID_JUNE, untouched).handle(card(VALID_EXPIRY), MONEY))
        .isInstanceOf(StalePaymentException.class);
  }

  @ParameterizedTest
  @EnumSource(BankOutcome.class)
  void givenSomeoneElseSavedMeanwhile_whenTheBankAnswers_thenTheirChangeIsKeptAndTheOutcomeReported(
      BankOutcome outcome) {
    AcquiringBank bank =
        (c, m) -> {
          Payment theirs = payments.findById(ID).orElseThrow();
          theirs.transitionTo(
              PaymentState.UNKNOWN,
              TransitionReason.BANK_OUTCOME_UNKNOWN,
              TransitionActor.PAYMENT_PROCESSING);
          payments.save(theirs);
          return outcome;
        };

    assertThatThrownBy(() -> serviceAt(MID_JUNE, bank).handle(card(VALID_EXPIRY), MONEY))
        .isInstanceOfSatisfying(
            OutcomeNotSavedException.class,
            e -> {
              assertThat(e.paymentId()).isEqualTo(ID);
              assertThat(e.outcome()).isEqualTo(outcome);
            })
        .hasCauseInstanceOf(StalePaymentException.class);
    assertThat(payments.findById(ID)).map(Payment::state).contains(PaymentState.UNKNOWN);
    assertThat(reported).isEmpty();
  }

  /** Card numbers can't tell the payments apart once stored, so the amount does. */
  @Test
  void givenManyPaymentsAtOnce_whenProcessed_thenEachIsStoredWithItsOwnOutcome() throws Exception {
    BankOutcome[] outcomes = BankOutcome.values();
    AcquiringBank bank = (c, m) -> outcomes[(int) (m.amount() % outcomes.length)];
    Clock clock = Clock.fixed(Instant.parse(MID_JUNE), ZoneOffset.UTC);
    ProcessPaymentService service =
        new ProcessPaymentService(
            bank, payments, new UuidV7PaymentIdGenerator(), reported::add, clock);

    List<Payment> processed =
        Concurrently.run(
            MANY_PAYMENTS, i -> service.handle(card(VALID_EXPIRY), new Money(i + 1, Currency.GBP)));

    assertThat(processed).extracting(Payment::id).doesNotHaveDuplicates();
    assertThat(processed)
        .allSatisfy(
            payment -> {
              Payment stored = payments.findById(payment.id()).orElseThrow();
              assertThat(stored.money()).isEqualTo(payment.money());
              assertThat(stored.state()).isEqualTo(payment.state());
              assertThat(stored.transitions()).isEqualTo(payment.transitions()).hasSize(1);
              assertThat(stored.state())
                  .isEqualTo(
                      switch (bank.authorize(null, stored.money())) {
                        case AUTHORIZED -> PaymentState.AUTHORIZED;
                        case DECLINED -> PaymentState.DECLINED;
                        case NOT_PROCESSED -> PaymentState.FAILED;
                        case UNKNOWN -> PaymentState.UNKNOWN;
                      });
            });
  }

  /** A failure with the bank client results in a payment with UNKNOWN state. */
  @Test
  void givenAValidCard_whenTheBankClientThrows_thenThePaymentStateIsUnknown() {
    RuntimeException bug = new IllegalStateException("a bug in the bank client");
    AcquiringBank bank =
        (card, money) -> {
          throw bug;
        };

    assertThatThrownBy(() -> serviceAt(MID_JUNE, bank).handle(card(VALID_EXPIRY), MONEY))
        .isInstanceOfSatisfying(
            AcquiringBankAuthorizeException.class, e -> assertThat(e.paymentId()).isEqualTo(ID))
        .hasCause(bug);

    assertThat(payments.findById(ID)).map(Payment::state).contains(PaymentState.UNKNOWN);
    assertThat(reported).containsExactly(PaymentState.UNKNOWN);
  }

  @ParameterizedTest
  @CsvSource({
    "AUTHORIZED, AUTHORIZED",
    "DECLINED, DECLINED",
    "NOT_PROCESSED, FAILED",
    "UNKNOWN, UNKNOWN",
  })
  void givenABankOutcome_whenProcessed_thenTheFinalStateIsReportedOnce(
      BankOutcome outcome, PaymentState expected) {
    serviceAt(MID_JUNE, (c, m) -> outcome).handle(card(VALID_EXPIRY), MONEY);

    assertThat(reported).containsExactly(expected);
  }

  private ProcessPaymentService serviceAt(String now, AcquiringBank bank) {
    Clock clock = Clock.fixed(Instant.parse(now), ZoneOffset.UTC);
    return new ProcessPaymentService(bank, payments, () -> ID, reported::add, clock);
  }

  private static CardDetails card(ExpiryDate expiry) {
    return new CardDetails(new CardNumber(AUTHORIZED_NUMBER), expiry, new Cvv(CVV));
  }
}
