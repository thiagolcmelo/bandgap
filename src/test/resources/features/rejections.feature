Feature: Rejecting a payment that can't be right
  Mistakes are caught before the bank is involved, and the shop hears about all of them at once.

  Background:
    Given the bank approves payments

  Scenario: Every mistake is reported at once
    When the shop sends a payment with these mistakes:
      | card number   | 123 |
      | currency      | BRL |
      | amount        | 0   |
      | security code | 1   |
    Then the payment is rejected because of:
      | card number   |
      | currency      |
      | amount        |
      | security code |
    And the bank was never asked

  Scenario: The card has expired
    When the shop takes a payment with a card that expired last month
    Then the payment is rejected because of:
      | expiry date |
    And the bank was never asked
