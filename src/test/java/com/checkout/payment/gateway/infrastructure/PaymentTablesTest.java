package com.checkout.payment.gateway.infrastructure;

import static com.checkout.payment.gateway.infrastructure.jooq.Tables.PAYMENTS;
import static com.checkout.payment.gateway.infrastructure.jooq.Tables.PAYMENT_TRANSITIONS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.jooq.Field;
import org.jooq.Table;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Creates the tables in a real Postgres. Skipped on a machine without Docker. */
@Testcontainers(disabledWithoutDocker = true)
class PaymentTablesTest {

  @Container
  private static final PostgreSQLContainer POSTGRES =
      new PostgreSQLContainer("postgres:18.7-alpine");

  private static JdbcClient database;

  @BeforeAll
  static void createTheTables() {
    var dataSource =
        new DriverManagerDataSource(
            POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
    Flyway.configure().dataSource(dataSource).load().migrate();
    database = JdbcClient.create(dataSource);
  }

  /** A new column must be added here too, so nobody stores more about a card by accident. */
  @Test
  void onlyTheLastFourDigitsAndExpiryAreStoredAboutACard() {
    assertThat(columnsOf("payments"))
        .containsExactlyInAnyOrder(
            "id",
            "state",
            "last_four",
            "expiry_month",
            "expiry_year",
            "currency",
            "amount",
            "version",
            "created_at");
  }

  /** jOOQ reads the SQL files without a database, so this compares its classes with a real one. */
  @Test
  void generatedClassesHaveTheSameColumnsAsPostgres() {
    assertThat(fieldsOf(PAYMENTS)).containsExactlyInAnyOrderElementsOf(columnsOf("payments"));
    assertThat(fieldsOf(PAYMENT_TRANSITIONS))
        .containsExactlyInAnyOrderElementsOf(columnsOf("payment_transitions"));
  }

  @Test
  void transitionsCannotShareAPosition() {
    UUID payment = savePayment();
    saveTransition(payment, 0);

    assertThatThrownBy(() -> saveTransition(payment, 0)).isInstanceOf(DuplicateKeyException.class);
  }

  @Test
  void transitionNeedsItsPayment() {
    assertThatThrownBy(() -> saveTransition(UUID.randomUUID(), 0))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  private static List<String> fieldsOf(Table<?> table) {
    return table.fieldStream().map(Field::getName).toList();
  }

  private static List<String> columnsOf(String table) {
    return database
        .sql("SELECT column_name FROM information_schema.columns WHERE table_name = ?")
        .param(table)
        .query(String.class)
        .list();
  }

  private static UUID savePayment() {
    UUID id = UUID.randomUUID();
    database
        .sql(
            """
            INSERT INTO payments
              (id, state, last_four, expiry_month, expiry_year, currency, amount, version)
            VALUES (?, 'PENDING', '8877', 4, 2030, 'GBP', 100, 1)
            """)
        .param(id)
        .update();
    return id;
  }

  private static void saveTransition(UUID payment, int position) {
    database
        .sql(
            """
            INSERT INTO payment_transitions
              (payment_id, position, from_state, to_state, reason, actor)
            VALUES (?, ?, 'PENDING', 'AUTHORIZED', 'BANK_AUTHORIZED', 'PAYMENT_PROCESSING')
            """)
        .params(payment, position)
        .update();
  }
}
