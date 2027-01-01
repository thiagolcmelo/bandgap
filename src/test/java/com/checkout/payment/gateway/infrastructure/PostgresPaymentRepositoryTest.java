package com.checkout.payment.gateway.infrastructure;

import com.checkout.payment.gateway.domain.repository.PaymentRepository;
import com.checkout.payment.gateway.domain.repository.PaymentRepositoryContract;
import com.checkout.payment.gateway.fixtures.TestPostgres;
import org.jooq.SQLDialect;
import org.jooq.impl.DSL;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers(disabledWithoutDocker = true)
class PostgresPaymentRepositoryTest extends PaymentRepositoryContract {

  private final PostgresPaymentRepository payments =
      new PostgresPaymentRepository(DSL.using(TestPostgres.dataSource(), SQLDialect.POSTGRES));

  @Override
  protected PaymentRepository payments() {
    return payments;
  }
}
