package com.vi.tenantservice.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Types;
import java.util.UUID;
import liquibase.Contexts;
import liquibase.LabelExpression;
import liquibase.Liquibase;
import liquibase.database.DatabaseFactory;
import liquibase.database.jvm.JdbcConnection;
import liquibase.resource.ClassLoaderResourceAccessor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Changeset 0053 adds the nullable Grautonwärme column, without backfill, and is re-runnable. */
class ThemingGreyWarmthMigrationTest {

  private static final String CHANGESET =
      "db/changelog/changeset/0053_tenant_theming_grey_warmth/0053-changeSet.xml";

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void addsANullableIntegerColumnWithoutBackfillAndRollsBack(boolean columnAlreadyExists)
      throws Exception {
    try (var connection =
        DriverManager.getConnection("jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=MySQL", "sa", "")) {
      var statement = connection.createStatement();
      statement.execute("CREATE TABLE tenant (id BIGINT PRIMARY KEY)");
      statement.execute("INSERT INTO tenant (id) VALUES (1)");
      if (columnAlreadyExists) {
        statement.execute("ALTER TABLE tenant ADD theming_grey_warmth INT NULL");
      }
      var migration =
          new Liquibase(
              CHANGESET,
              new ClassLoaderResourceAccessor(),
              DatabaseFactory.getInstance()
                  .findCorrectDatabaseImplementation(new JdbcConnection(connection)));

      migration.update(new Contexts(), new LabelExpression());
      migration.update(new Contexts(), new LabelExpression());

      try (var columns =
          connection.getMetaData().getColumns(null, null, "TENANT", "THEMING_GREY_WARMTH")) {
        assertThat(columns.next()).isTrue();
        assertThat(columns.getInt("DATA_TYPE")).isEqualTo(Types.INTEGER);
        assertThat(columns.getString("IS_NULLABLE")).isEqualTo("YES");
      }
      try (var rows = statement.executeQuery("SELECT theming_grey_warmth FROM tenant")) {
        assertThat(rows.next()).isTrue();
        rows.getInt(1);
        assertThat(rows.wasNull()).as("no backfill: existing Träger stay unset").isTrue();
      }
      if (!columnAlreadyExists) {
        migration.rollback(1, new Contexts(), new LabelExpression());
        assertThat(hasColumn(connection)).isFalse();
      }
    }
  }

  @Test
  void masterChangelogIncludesTheChangeset() throws Exception {
    try (var input =
        getClass().getClassLoader().getResourceAsStream("db/changelog/tenantservice-master.xml")) {
      assertThat(new String(input.readAllBytes(), StandardCharsets.UTF_8))
          .contains("<include file=\"" + CHANGESET + "\"/>");
    }
  }

  private static boolean hasColumn(Connection connection) throws Exception {
    try (var columns =
        connection.getMetaData().getColumns(null, null, "TENANT", "THEMING_GREY_WARMTH")) {
      return columns.next();
    }
  }
}
