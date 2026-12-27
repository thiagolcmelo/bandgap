package com.checkout.payment.gateway.model;

import com.fasterxml.jackson.annotation.JsonAlias;
import java.io.Serializable;

public class PostPaymentRequest implements Serializable {

  @JsonAlias("card_number")
  private String cardNumber;

  @JsonAlias("expiry_month")
  private int expiryMonth;

  @JsonAlias("expiry_year")
  private int expiryYear;

  private String currency;
  private int amount;
  private String cvv;

  public String getCardNumber() {
    return cardNumber;
  }

  public void setCardNumber(String cardNumber) {
    this.cardNumber = cardNumber;
  }

  public int getExpiryMonth() {
    return expiryMonth;
  }

  public void setExpiryMonth(int expiryMonth) {
    this.expiryMonth = expiryMonth;
  }

  public int getExpiryYear() {
    return expiryYear;
  }

  public void setExpiryYear(int expiryYear) {
    this.expiryYear = expiryYear;
  }

  public String getCurrency() {
    return currency;
  }

  public void setCurrency(String currency) {
    this.currency = currency;
  }

  public int getAmount() {
    return amount;
  }

  public void setAmount(int amount) {
    this.amount = amount;
  }

  public String getCvv() {
    return cvv;
  }

  public void setCvv(String cvv) {
    this.cvv = cvv;
  }

  /** Leaves out the card number and CVV, so logging a request can't leak them. */
  @Override
  public String toString() {
    return "PostPaymentRequest{"
        + "expiryMonth="
        + expiryMonth
        + ", expiryYear="
        + expiryYear
        + ", currency='"
        + currency
        + '\''
        + ", amount="
        + amount
        + '}';
  }
}
