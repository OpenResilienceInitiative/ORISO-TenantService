package com.vi.tenantservice;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.LoggingEvent;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.SQLException;
import org.apache.commons.lang3.exception.ExceptionUtils;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.LoggerFactory;

/**
 * Values the database quotes in its error messages stay out of the logs (ORISO-UserService#1802).
 */
class DatabaseValueLogMaskingTest {

  private static final Logger LOGGER =
      (Logger) LoggerFactory.getLogger(DatabaseValueLogMaskingTest.class);

  @ParameterizedTest
  @ValueSource(
      strings = {
        "Duplicate entry 'SYNTHVALUE-!room:x' for key 'uk_notification_room_level'",
        "Duplicate entry 'it's SYNTHVALUE' for key 'uk'",
        "Duplicate entry 'two\nlines SYNTHVALUE' for key 'uk'",
        "Incorrect string value: 'SYNTHVALUE' for column `userservice`.`user`.`name` at row 1",
        "Incorrect datetime value: 'SYNTHVALUE' for column 'create_date' at row 1",
        "Truncated incorrect DOUBLE value: 'SYNTHVALUE'",
        "Truncated incorrect DOUBLE value: 'it's SYNTHVALUE'",
        "Duplicate entry 'SYNTHVALUE"
      })
  void aQuotedValue_Should_NotBeLogged(String error) throws Exception {
    var cause = new SQLException("(conn=5) " + error, "23000", 1062);
    var failure = new IllegalStateException("could not execute statement [" + error + "]", cause);

    assertThat(logged("failed", failure)).doesNotContain("SYNTHVALUE");
    assertThat(logged("Error: 1062-23000: " + error, null)).doesNotContain("SYNTHVALUE");
    assertThat(logged(ExceptionUtils.getStackTrace(failure), null)).doesNotContain("SYNTHVALUE");
  }

  @Test
  void theErrorCodeTheKeyAndTheStack_Should_StayReadable() throws Exception {
    String error = "Duplicate entry 'SYNTHVALUE' for key 'uk_draft'";
    var first = new SQLException(error, "23000", 1062);
    var failure = new IllegalStateException("outer [" + error + "] [insert into x]", first);

    assertThat(logged("Error: 1062-23000: " + error, null))
        .contains("Error: 1062-23000: Duplicate entry '***' for key 'uk_draft'");
    assertThat(logged("failed", failure))
        .contains("[insert into x]", "java.sql.SQLException", "DatabaseValueLogMaskingTest.java")
        .containsSubsequence("'***' for key 'uk_draft'", "'***' for key 'uk_draft'");
  }

  @Test
  void otherMessages_Should_StayUnchanged_AndBeValidJson() throws Exception {
    String message = "it's a 'quoted' value: 'kept' for key \"x\" \\ $1";

    var json = new ObjectMapper().readTree(logged(message, null));

    assertThat(json.at("/log/message").asText()).isEqualTo(message);
    assertThat(json.at("/serviceName").asText()).isEqualTo("tenants");
  }

  @Test
  void aVeryLongValue_Should_NotBreakLogging() throws Exception {
    assertThat(logged("Duplicate entry '" + "SYNTHVALUE".repeat(50_000) + "' for key 'uk'", null))
        .contains("Duplicate entry '***' for key 'uk'");
  }

  private static String logged(String message, Throwable failure) throws Exception {
    return new DeployedLogEncoder()
        .render(
            new LoggingEvent(
                Logger.class.getName(), LOGGER, Level.WARN, "{}", failure, new Object[] {message}));
  }
}
