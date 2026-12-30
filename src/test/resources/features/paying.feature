Feature: Paying by card
  A shop sends us a card payment. We ask the shopper's bank and tell the shop what it said.

  Scenario Outline: The bank decides whether the payment goes through
    Given the bank <answers> payments
    When the shop takes a payment of 10.50 GBP
    Then the payment is <result>

    Examples:
      | answers  | result     |
      | approves | authorized |
      | declines | declined   |

  Scenario: The shop looks up a payment later
    Given the bank approves payments
    And the shop has taken a payment of 25.00 EUR
    When the shop looks up the payment
    Then it sees an authorized payment of 25.00 EUR
    And it sees only the last four digits of the card
