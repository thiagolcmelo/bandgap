package com.checkout.payment.gateway.fixtures;

import org.flywaydb.core.Flyway;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * One throwaway Postgres, with our tables, for every test that needs it. It starts when it is first
 * used, and Testcontainers removes it when the tests end.
 */
public final class TestPostgres {

  private static final DriverManagerDataSource DATA_SOURCE = start();

  private TestPostgres() {}

  public static DriverManagerDataSource dataSource() {
    return DATA_SOURCE;
  }

  @SuppressWarnings("resource")
  private static DriverManagerDataSource start() {
    PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:18.7-alpine");
    postgres.start();
    DriverManagerDataSource dataSource =
        new DriverManagerDataSource(
            postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
    Flyway.configure().dataSource(dataSource).load().migrate();
    return dataSource;
  }
}
