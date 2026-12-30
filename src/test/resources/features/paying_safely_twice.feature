Feature: Sending the same payment again safely
  A shop that lost our answer can send the payment again under the same reference, and the shopper
  is charged only once.

  Scenario Outline: The same payment again gets the same answer
    Given the bank <answers> payments
    And the shop has taken a payment of 10.50 GBP with reference "order-1001"
    When the shop takes a payment of 10.50 GBP with reference "order-1001"
    Then the payment is <result>
    And it is the same payment as before
    And the bank was asked once

    Examples:
      | answers  | result     |
      | approves | authorized |
      | declines | declined   |

  Scenario: A reference can't be used for a different amount
    Given the bank approves payments
    And the shop has taken a payment of 10.50 GBP with reference "order-1001"
    When the shop takes a payment of 99.00 GBP with reference "order-1001"
    Then the shop is told that the reference belongs to another payment
    And the bank was asked once

  Scenario: Without a reference, the same details are two payments
    Given the bank approves payments
    And the shop has taken a payment of 10.50 GBP
    When the shop takes a payment of 10.50 GBP
    Then the payment is authorized
    And it is a different payment from before
    And the bank was asked twice

  Scenario: The same payment many times at once
    Given the bank approves payments
    When the shop sends a payment of 10.50 GBP with reference "order-1001" 50 times at once
    Then every answer is either that one payment or "still in progress"
    And the bank was asked once
