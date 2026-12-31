package com.vi.tenantservice.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Connection;
import java.sql.DriverManager;
import java.util.List;
import liquibase.Contexts;
import liquibase.LabelExpression;
import liquibase.Liquibase;
import liquibase.database.DatabaseFactory;
import liquibase.database.jvm.JdbcConnection;
import liquibase.resource.ClassLoaderResourceAccessor;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.testcontainers.containers.MariaDBContainer;

/** ORISO-Frontend#2976: "on" that the Admin panel only echoed back is not an admin decision. */
class MediaAiScanEchoedDefaultsMigrationIT {

  private static final String CHANGELOG =
      "db/changelog/changeset/0055_media_ai_scan_echoed_defaults/0055-changeSet.xml";
  private static final String MASTER = "featureMediaAiScanEnabled";
  private static final String ONE_ON_ONE = "featureMediaAiScanOneOnOneChatsEnabled";
  private static final String GROUP = "featureMediaAiScanGroupChatsEnabled";
  private static final String TEAM = "featureMediaAiScanTeamDiscussionsEnabled";
  private static final String VIDEO = "featureVideoCallsEnabled";
  private static final List<String> CHAT_TYPES =
      List.of(
          "featureMediaAiScanAnonymousChatsEnabled",
          "featureMediaAiScanOneOnOneChatsEnabled",
          "featureMediaAiScanGroupChatsEnabled",
          "featureMediaAiScanSupervisionChatsEnabled",
          "featureMediaAiScanTeamDiscussionsEnabled");
  private static final String ON = "{\"value\":true,\"mode\":\"SUGGESTED\"}";
  private static final String OFF = "{\"value\":false,\"mode\":\"SUGGESTED\"}";
  private static final String REQUIRED = "{\"value\":true,\"mode\":\"ENFORCED\"}";

  @Test
  void resetsOnlyValuesNobodyChose() throws Exception {
    try (var mariaDb = new MariaDBContainer<>("mariadb:10.11.18")) {
      mariaDb.start();
      try (Connection connection =
          DriverManager.getConnection(
              mariaDb.getJdbcUrl(), mariaDb.getUsername(), mariaDb.getPassword())) {
        var jdbc = new JdbcTemplate(new SingleConnectionDataSource(connection, true));
        jdbc.execute("CREATE TABLE tenant (id BIGINT PRIMARY KEY, settings TEXT)");
        jdbc.execute(
            "CREATE TABLE tenant_permission_policy (id BIGINT PRIMARY KEY, policies LONGTEXT)");
        // 1: a whole map echoed back, with a real "off" and a real requirement in it
        policies(
            jdbc,
            1,
            "{'%s':%s,'%s':%s,'%s':%s,'%s':%s,'%s':%s}"
                .formatted(MASTER, ON, ONE_ON_ONE, ON, GROUP, OFF, TEAM, REQUIRED, VIDEO, ON));
        // 2: one chat type switched on by the Traeger
        policies(jdbc, 2, "{'%s':%s}".formatted(ONE_ON_ONE, ON));
        settings(jdbc, 1, "{'%s':true,'%s':true,'%s':true}".formatted(MASTER, ONE_ON_ONE, VIDEO));
        settings(jdbc, 2, "{'%s':false,'%s':true}".formatted(MASTER, ONE_ON_ONE));
        // 10-14: per chat type, an echoed "on"; 20-24 and 30-34: "off" and "required" beside the
        // same echo; 40-44: the chat type alone, which is a choice
        for (int type = 0; type < CHAT_TYPES.size(); type++) {
          String key = CHAT_TYPES.get(type);
          policies(jdbc, 10 + type, "{'%s':%s,'%s':%s}".formatted(MASTER, ON, key, ON));
          policies(jdbc, 20 + type, "{'%s':%s,'%s':%s}".formatted(MASTER, ON, key, OFF));
          policies(jdbc, 30 + type, "{'%s':%s,'%s':%s}".formatted(MASTER, ON, key, REQUIRED));
          policies(jdbc, 40 + type, "{'%s':%s,'%s':%s}".formatted(MASTER, OFF, key, ON));
          settings(jdbc, 10 + type, "{'%s':true,'%s':true}".formatted(MASTER, key));
          settings(jdbc, 20 + type, "{'%s':true,'%s':false}".formatted(MASTER, key));
          settings(jdbc, 40 + type, "{'%s':false,'%s':true}".formatted(MASTER, key));
        }
        jdbc.update("INSERT INTO tenant VALUES (3, ?)", "{'feature.legacy': 'true'}");
        jdbc.update("INSERT INTO tenant VALUES (4, NULL)");

        var database =
            DatabaseFactory.getInstance()
                .findCorrectDatabaseImplementation(new JdbcConnection(connection));
        new Liquibase(CHANGELOG, new ClassLoaderResourceAccessor(), database)
            .update(new Contexts(), new LabelExpression());

        var echoed = json(jdbc, "tenant_permission_policy", "policies", 1);
        assertThat(List.of(MASTER, ONE_ON_ONE)).noneMatch(echoed::has);
        assertThat(echoed.get(GROUP)).isEqualTo(new ObjectMapper().readTree(OFF));
        assertThat(echoed.get(TEAM)).isEqualTo(new ObjectMapper().readTree(REQUIRED));
        assertThat(echoed.get(VIDEO)).isEqualTo(new ObjectMapper().readTree(ON));
        assertThat(json(jdbc, "tenant_permission_policy", "policies", 2).get(ONE_ON_ONE))
            .isEqualTo(new ObjectMapper().readTree(ON));

        var echoedSettings = json(jdbc, "tenant", "settings", 1);
        assertThat(echoedSettings.get(MASTER).isBoolean()).isTrue();
        assertThat(echoedSettings.get(MASTER).booleanValue()).isFalse();
        assertThat(echoedSettings.get(ONE_ON_ONE).booleanValue()).isFalse();
        assertThat(echoedSettings.get(VIDEO).booleanValue()).isTrue();
        assertThat(json(jdbc, "tenant", "settings", 2).get(ONE_ON_ONE).booleanValue()).isTrue();
        for (int type = 0; type < CHAT_TYPES.size(); type++) {
          String key = CHAT_TYPES.get(type);
          var mapper = new ObjectMapper();
          assertThat(json(jdbc, "tenant_permission_policy", "policies", 10 + type))
              .as(key)
              .isEmpty();
          assertThat(json(jdbc, "tenant_permission_policy", "policies", 20 + type))
              .isEqualTo(mapper.readTree("{\"%s\":%s}".formatted(key, OFF)));
          assertThat(json(jdbc, "tenant_permission_policy", "policies", 30 + type))
              .isEqualTo(mapper.readTree("{\"%s\":%s}".formatted(key, REQUIRED)));
          assertThat(json(jdbc, "tenant_permission_policy", "policies", 40 + type).get(key))
              .isEqualTo(mapper.readTree(ON));
          var allOff = mapper.readTree("{\"%s\":false,\"%s\":false}".formatted(MASTER, key));
          assertThat(json(jdbc, "tenant", "settings", 10 + type)).as(key).isEqualTo(allOff);
          assertThat(json(jdbc, "tenant", "settings", 20 + type)).as(key).isEqualTo(allOff);
          assertThat(json(jdbc, "tenant", "settings", 40 + type).get(key).booleanValue()).isTrue();
        }
        assertThat(jdbc.queryForObject("SELECT settings FROM tenant WHERE id = 3", String.class))
            .isEqualTo("{'feature.legacy': 'true'}");
      }
    }
  }

  private static void policies(JdbcTemplate jdbc, long id, String policies) {
    jdbc.update(
        "INSERT INTO tenant_permission_policy VALUES (?, ?)", id, policies.replace('\'', '"'));
  }

  private static void settings(JdbcTemplate jdbc, long id, String settings) {
    jdbc.update("INSERT INTO tenant VALUES (?, ?)", id, settings.replace('\'', '"'));
  }

  private static JsonNode json(JdbcTemplate jdbc, String table, String column, long id)
      throws Exception {
    return new ObjectMapper()
        .readTree(
            jdbc.queryForObject(
                "SELECT " + column + " FROM " + table + " WHERE id = ?", String.class, id));
  }
}
