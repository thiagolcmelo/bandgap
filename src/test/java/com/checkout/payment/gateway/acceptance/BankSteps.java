package com.checkout.payment.gateway.acceptance;

import static org.assertj.core.api.Assertions.assertThat;

import io.cucumber.java.After;
import io.cucumber.java.Before;
import io.cucumber.java.ParameterType;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;

public class BankSteps {

  @Before
  public void openTheBank() {
    PretendBank.open();
  }

  @After
  public void closeTheBank() {
    PretendBank.close();
  }

  @ParameterType(
      "approves payments|declines payments|is unavailable|cannot be reached"
          + "|hangs up after receiving the payment|reports an error of its own"
          + "|sends an answer that makes no sense")
  public BankBehaviour behaviour(String words) {
    return BankBehaviour.from(words);
  }

  @Given("the bank {behaviour}")
  public void theBank(BankBehaviour behaviour) {
    PretendBank.behaveAs(behaviour);
  }

  @Then("the bank was never asked")
  public void neverAsked() {
    assertAsked(0);
  }

  @Then("the bank was asked once")
  public void askedOnce() {
    assertAsked(1);
  }

  @Then("the bank was asked twice")
  public void askedTwice() {
    assertAsked(2);
  }

  private static void assertAsked(int times) {
    assertThat(PretendBank.timesAsked())
        .as("how many times the bank was asked for a payment")
        .isEqualTo(times);
  }
}
