Feature: When the bank lets us down
  What matters is whether the shopper could have been charged. If so, the shop must be warned.

  Scenario Outline: The bank did not take the payment, so nobody was charged
    Given the bank <problem>
    When the shop takes a payment of 10.50 GBP
    Then the shop is told that the bank is unavailable
    And the shop is not warned about a possible charge

    Examples:
      | problem           |
      | is unavailable    |
      | cannot be reached |

  Scenario Outline: The bank's answer is lost, so the shopper may have been charged
    Given the bank <problem>
    When the shop takes a payment of 10.50 GBP
    Then the shop is warned that the shopper may have been charged
    When the shop looks up the payment
    Then it sees that the outcome is unknown, with the same warning

    Examples:
      | problem                              |
      | hangs up after receiving the payment |
      | reports an error of its own          |
      | sends an answer that makes no sense  |
