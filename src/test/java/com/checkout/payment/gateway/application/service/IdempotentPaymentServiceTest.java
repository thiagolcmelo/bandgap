package com.checkout.payment.gateway.application.service;

import static com.checkout.payment.gateway.fixtures.TestPayments.CARD;
import static com.checkout.payment.gateway.fixtures.TestPayments.MONEY;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.checkout.payment.gateway.application.exception.AcquiringBankAuthorizeException;
import com.checkout.payment.gateway.application.exception.IdempotencyKeyReusedException;
import com.checkout.payment.gateway.application.exception.OutcomeNotSavedException;
import com.checkout.payment.gateway.application.exception.PaymentInProgressException;
import com.checkout.payment.gateway.application.port.AcquiringBank;
import com.checkout.payment.gateway.application.port.BankOutcome;
import com.checkout.payment.gateway.application.port.IdempotencyStore;
import com.checkout.payment.gateway.application.port.PaymentDetailsFingerprinter;
import com.checkout.payment.gateway.application.port.PaymentIdGenerator;
import com.checkout.payment.gateway.domain.aggregate.Payment;
import com.checkout.payment.gateway.domain.aggregate.PaymentState;
import com.checkout.payment.gateway.domain.repository.PaymentRepository;
import com.checkout.payment.gateway.domain.valueobject.CardDetails;
import com.checkout.payment.gateway.domain.valueobject.IdempotencyKey;
import com.checkout.payment.gateway.domain.valueobject.Money;
import com.checkout.payment.gateway.domain.valueobject.PaymentId;
import com.checkout.payment.gateway.fixtures.RecordingPaymentMonitor;
import com.checkout.payment.gateway.infrastructure.HmacPaymentDetailsFingerprinter;
import com.checkout.payment.gateway.infrastructure.InMemoryIdempotencyStore;
import com.checkout.payment.gateway.infrastructure.InMemoryPaymentRepository;
import com.checkout.payment.gateway.infrastructure.UuidV7PaymentIdGenerator;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

/** No web server and no Spring: this is the whole mechanism on its own. */
class IdempotentPaymentServiceTest {

  private static final IdempotencyKey KEY = new IdempotencyKey("order-1001");
  private static final Money OTHER_MONEY = new Money(MONEY.amount() + 1, MONEY.currency());

  private final UnreliablePayments payments = new UnreliablePayments();
  private final IdempotencyStore store = new InMemoryIdempotencyStore();
  private final PaymentDetailsFingerprinter fingerprinter =
      HmacPaymentDetailsFingerprinter.withRandomSecret();
  private final PaymentIdGenerator ids = new UuidV7PaymentIdGenerator();
  private final CountingBank bank = new CountingBank();
  private final RecordingPaymentMonitor monitor = new RecordingPaymentMonitor();

  private final IdempotentPaymentService service =
      new IdempotentPaymentService(
          new ProcessPaymentService(bank, payments, ids, monitor, Clock.systemUTC()),
          store,
          fingerprinter,
          payments,
          ids,
          monitor);

  @ParameterizedTest(name = "{0} -> {1}")
  @CsvSource({
    "AUTHORIZED,    AUTHORIZED",
    "DECLINED,      DECLINED",
    "NOT_PROCESSED, FAILED",
    "UNKNOWN,       UNKNOWN"
  })
  void repeatReturnsTheFirstOutcomeWithoutAskingTheBank(
      BankOutcome outcome, PaymentState expectedState) {
    bank.answers = () -> outcome;
    Payment first = service.handle(KEY, CARD, MONEY);

    Payment repeat = service.handle(KEY, CARD, MONEY);

    assertThat(repeat.id()).isEqualTo(first.id());
    assertThat(repeat.state()).isEqualTo(expectedState);
    assertThat(bank.calls).isEqualTo(1);
    assertThat(monitor.events())
        .containsExactly("started", "finished " + expectedState, "repeated SAME_OUTCOME");
  }

  @Test
  void keyIsInProgressWhileThePaymentIsAtTheBank() {
    List<Throwable> repeats = new ArrayList<>();
    bank.answers =
        () -> {
          repeats.add(failureOf(MONEY));
          repeats.add(failureOf(OTHER_MONEY));
          return BankOutcome.AUTHORIZED;
        };

    Payment first = service.handle(KEY, CARD, MONEY);

    assertThat(first.state()).isEqualTo(PaymentState.AUTHORIZED);
    assertThat(repeats)
        .extracting(Object::getClass)
        .containsExactly(PaymentInProgressException.class, IdempotencyKeyReusedException.class);
    assertThat(monitor.events())
        .containsExactly(
            "started",
            "repeated STILL_IN_PROGRESS",
            "repeated DIFFERENT_DETAILS",
            "finished AUTHORIZED");
    assertThat(bank.calls).isEqualTo(1);
  }

  @Test
  void keyIsInProgressBeforeItsPaymentIsSaved() {
    store.claim(KEY, fingerprinter.fingerprint(CARD, MONEY), ids.next());

    assertThatThrownBy(() -> service.handle(KEY, CARD, MONEY))
        .isInstanceOf(PaymentInProgressException.class);
    assertThat(bank.calls).isZero();
  }

  @ParameterizedTest
  @EnumSource(BankOutcome.class)
  void keyCannotBeReusedForAnotherPayment(BankOutcome outcome) {
    bank.answers = () -> outcome;
    service.handle(KEY, CARD, MONEY);

    assertThatThrownBy(() -> service.handle(KEY, CARD, OTHER_MONEY))
        .isInstanceOf(IdempotencyKeyReusedException.class);
    assertThat(bank.calls).isEqualTo(1);
  }

  @Test
  void keyIsFreedIfTheBankWasNotAsked() {
    payments.failOnSave = 1;
    assertThatThrownBy(() -> service.handle(KEY, CARD, MONEY)).isSameAs(UnreliablePayments.FAILURE);
    assertThat(bank.calls).isZero();

    assertThat(service.handle(KEY, CARD, MONEY).state()).isEqualTo(PaymentState.AUTHORIZED);
    assertThat(bank.calls).isEqualTo(1);
  }

  @Test
  void keyIsKeptIfTheOutcomeCannotBeSaved() {
    payments.failOnSave = 2;
    assertThatThrownBy(() -> service.handle(KEY, CARD, MONEY))
        .isInstanceOf(OutcomeNotSavedException.class);

    assertThatThrownBy(() -> service.handle(KEY, CARD, MONEY))
        .isInstanceOf(PaymentInProgressException.class);
    assertThat(bank.calls).isEqualTo(1);
  }

  /** The port promises never to throw. If an adapter breaks that, the shopper may be charged. */
  @Test
  void keyIsKeptIfTheBankClientThrows() {
    bank.answers =
        () -> {
          throw new IllegalStateException("a bug in the adapter");
        };
    assertThatThrownBy(() -> service.handle(KEY, CARD, MONEY))
        .isInstanceOf(AcquiringBankAuthorizeException.class);

    assertThat(service.handle(KEY, CARD, MONEY).state()).isEqualTo(PaymentState.UNKNOWN);
    assertThat(bank.calls).isEqualTo(1);
  }

  private Throwable failureOf(Money money) {
    try {
      service.handle(KEY, CARD, money);
      throw new AssertionError("Expected a failure");
    } catch (RuntimeException e) {
      return e;
    }
  }

  private static final class CountingBank implements AcquiringBank {

    private Supplier<BankOutcome> answers = () -> BankOutcome.AUTHORIZED;
    private int calls;

    @Override
    public BankOutcome authorize(CardDetails card, Money money) {
      calls++;
      return answers.get();
    }
  }

  /** The real repository, except that the chosen save fails. */
  private static final class UnreliablePayments implements PaymentRepository {

    private static final RuntimeException FAILURE = new IllegalStateException("could not save");

    private final PaymentRepository working = new InMemoryPaymentRepository();
    private int failOnSave;
    private int saves;

    @Override
    public Payment save(Payment payment) {
      saves++;
      if (saves == failOnSave) {
        throw FAILURE;
      }
      return working.save(payment);
    }

    @Override
    public Optional<Payment> findById(PaymentId id) {
      return working.findById(id);
    }
  }
}
