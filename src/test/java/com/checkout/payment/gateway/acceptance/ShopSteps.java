package com.checkout.payment.gateway.acceptance;

import static org.assertj.core.api.Assertions.assertThat;

import com.checkout.payment.gateway.domain.valueobject.Currency;
import com.checkout.payment.gateway.domain.valueobject.Money;
import com.checkout.payment.gateway.fixtures.Concurrently;
import com.checkout.payment.gateway.fixtures.PaymentRequestJson;
import com.checkout.payment.gateway.fixtures.PaymentRequestJson.Field;
import com.checkout.payment.gateway.fixtures.TestCards;
import io.cucumber.java.ParameterType;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import java.math.BigDecimal;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpStatus;

/** Cucumber makes a new instance for each scenario, so the fields never leak into the next one. */
public class ShopSteps {

  private static final String CHARGE_WARNING =
      "The payment outcome is unknown and the card may have been charged";
  private static final String BANK_UNAVAILABLE = "Bank unavailable";
  private static final String OTHER_PAYMENT =
      "This Idempotency-Key was already used for a different payment";
  private static final int MINOR_UNIT_DIGITS = 2;

  /** Makes "order-1001" a different key in each scenario. */
  private final String scenario = UUID.randomUUID() + "-";

  private final Shop shop;
  private Answer before;
  private Answer answer;
  private List<Answer> answers;

  public ShopSteps(@LocalServerPort int port) {
    this.shop = new Shop(port);
  }

  @ParameterType("(\\d+\\.\\d{2}) (GBP|USD|EUR)")
  public Money money(String amount, String currency) {
    long minorUnits = new BigDecimal(amount).movePointRight(MINOR_UNIT_DIGITS).longValueExact();
    return new Money(minorUnits, Currency.fromCode(currency));
  }

  @Given("the shop has taken a payment of {money}")
  @When("the shop takes a payment of {money}")
  public void pay(Money money) throws Exception {
    remember(shop.pay(paymentOf(money), null));
  }

  @Given("the shop has taken a payment of {money} with reference {string}")
  @When("the shop takes a payment of {money} with reference {string}")
  public void payWithReference(Money money, String reference) throws Exception {
    remember(shop.pay(paymentOf(money), scenario + reference));
  }

  @When("the shop sends a payment of {money} with reference {string} {int} times at once")
  public void payManyTimesAtOnce(Money money, String reference, int times) throws Exception {
    answers = Concurrently.run(times, i -> shop.pay(paymentOf(money), scenario + reference));
  }

  @When("the shop sends a payment with these mistakes:")
  public void payWithMistakes(Map<String, String> mistakes) throws Exception {
    PaymentRequestJson payment = PaymentRequestJson.valid();
    mistakes.forEach((detail, value) -> PaymentDetail.from(detail).set(payment, value));
    remember(shop.pay(payment, null));
  }

  @When("the shop takes a payment with a card that expired last month")
  public void payWithAnExpiredCard() throws Exception {
    YearMonth lastMonth = YearMonth.now(ZoneOffset.UTC).minusMonths(1);
    remember(
        shop.pay(
            PaymentRequestJson.valid()
                .with(Field.EXPIRY_MONTH, lastMonth.getMonthValue())
                .with(Field.EXPIRY_YEAR, lastMonth.getYear()),
            null));
  }

  @When("the shop looks up the payment")
  public void lookUp() throws Exception {
    remember(shop.lookUp(answer.paymentId()));
  }

  @When("the shop pays twice with reference {string}")
  public void payTwiceWithReference(String reference) throws Exception {
    Money amount = money("10", "USD");
    String paymentReference = scenario + reference;
    remember(shop.pay(paymentOf(amount), paymentReference));
    remember(shop.pay(paymentOf(amount), paymentReference));
  }

  @Then("the payment is authorized")
  public void authorized() {
    assertPaid("Authorized");
  }

  @Then("the payment is declined")
  public void declined() {
    assertPaid("Declined");
  }

  @Then("it sees an authorized payment of {money}")
  public void seesAnAuthorizedPayment(Money money) {
    assertAnswered(HttpStatus.OK);
    assertThat(answer.paymentStatus()).isEqualTo("Authorized");
    assertThat(answer.<Integer>read("$.amount")).isEqualTo((int) money.amount());
    assertThat(answer.<String>read("$.currency")).isEqualTo(money.currency().name());
  }

  @Then("it sees only the last four digits of the card")
  public void seesOnlyTheLastFourDigits() {
    String number = TestCards.AUTHORIZED_NUMBER;
    assertThat(answer.<Integer>read("$.cardNumberLastFour"))
        .isEqualTo(Integer.parseInt(number.substring(number.length() - 4)));
    assertThat(answer.body()).doesNotContain(number);
  }

  @Then("the payment is rejected because of:")
  public void rejected(List<String> details) {
    assertAnswered(HttpStatus.BAD_REQUEST);
    assertThat(answer.paymentStatus()).isEqualTo("Rejected");
    assertThat(answer.wrongDetails())
        .as("the details reported as wrong")
        .containsExactlyInAnyOrderElementsOf(
            details.stream().map(detail -> PaymentDetail.from(detail).apiName()).toList());
  }

  @Then("the shop is told that the bank is unavailable")
  public void bankUnavailable() {
    assertAnswered(HttpStatus.BAD_GATEWAY);
    assertThat(answer.message()).isEqualTo(BANK_UNAVAILABLE);
  }

  @Then("the shop is not warned about a possible charge")
  public void notWarned() {
    assertThat(answer.body()).doesNotContain(CHARGE_WARNING);
  }

  @Then("the shop is warned that the shopper may have been charged")
  public void warned() {
    assertAnswered(HttpStatus.GATEWAY_TIMEOUT);
    assertThat(answer.message()).isEqualTo(CHARGE_WARNING);
  }

  @Then("it sees that the outcome is unknown, with the same warning")
  public void seesAnUnknownOutcome() {
    assertAnswered(HttpStatus.OK);
    assertThat(answer.paymentId()).isEqualTo(before.paymentId());
    assertThat(answer.paymentStatus()).isEqualTo("Unknown");
    assertThat(answer.message()).isEqualTo(before.message());
  }

  @Then("it is the same payment as before")
  public void samePayment() {
    assertThat(answer).as("the answer to the repeated payment").isEqualTo(before);
  }

  @Then("it gets the same answer as before")
  public void sameAnswer() {
    assertThat(answer).as("the answer to the repeated payment").isEqualTo(before);
  }

  @Then("it is a different payment from before")
  public void differentPayment() {
    assertThat(answer.paymentId()).isNotEqualTo(before.paymentId());
  }

  @Then("the shop is told that the reference belongs to another payment")
  public void referenceTaken() {
    assertAnswered(HttpStatus.UNPROCESSABLE_CONTENT);
    assertThat(answer.message()).isEqualTo(OTHER_PAYMENT);
  }

  @Then("every answer is either that one payment or {string}")
  public void onePaymentOr(String inProgress) {
    assertThat(answers)
        .extracting(Answer::status)
        .contains(HttpStatus.CREATED)
        .isSubsetOf(HttpStatus.CREATED, HttpStatus.CONFLICT);
    assertThat(answers)
        .filteredOn(each -> each.status() == HttpStatus.CREATED)
        .extracting(Answer::paymentId)
        .as("the ids of the payments made")
        .containsOnly(firstPaymentId());
    assertThat(answers)
        .filteredOn(each -> each.status() == HttpStatus.CONFLICT)
        .allSatisfy(each -> assertThat(each.message()).contains(inProgress));
  }

  private String firstPaymentId() {
    return answers.stream()
        .filter(each -> each.status() == HttpStatus.CREATED)
        .map(Answer::paymentId)
        .findFirst()
        .orElseThrow();
  }

  private void assertPaid(String expectedStatus) {
    assertAnswered(HttpStatus.CREATED);
    assertThat(answer.paymentStatus()).isEqualTo(expectedStatus);
  }

  private void assertAnswered(HttpStatus expected) {
    assertThat(answer.status()).as("the gateway answered %s", answer.body()).isEqualTo(expected);
  }

  private void remember(Answer latest) {
    before = answer;
    answer = latest;
  }

  private static PaymentRequestJson paymentOf(Money money) {
    return PaymentRequestJson.valid()
        .with(Field.AMOUNT, money.amount())
        .with(Field.CURRENCY, money.currency().name());
  }
}
