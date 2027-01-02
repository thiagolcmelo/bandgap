package com.checkout.payment.gateway.infrastructure;

import com.checkout.payment.gateway.application.port.IdempotencyStore;
import com.checkout.payment.gateway.application.port.IdempotencyStoreContract;
import com.checkout.payment.gateway.fixtures.TestPostgres;
import org.jooq.SQLDialect;
import org.jooq.impl.DSL;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers(disabledWithoutDocker = true)
class PostgresIdempotencyStoreTest extends IdempotencyStoreContract {

  private final PostgresIdempotencyStore store =
      new PostgresIdempotencyStore(DSL.using(TestPostgres.dataSource(), SQLDialect.POSTGRES));

  @Override
  protected IdempotencyStore store() {
    return store;
  }
}
