package com.vi.tenantservice.api.util;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.util.List;
import org.slf4j.LoggerFactory;

/** Check the logging event before any console pattern can hide an attached exception. */
public final class LogAssertions {
  private LogAssertions() {}

  public static List<String> assertPrivateLogs(
      Class<?> source, Runnable action, String... markers) {
    return assertPrivateLogs(source.getName(), Level.DEBUG, action, markers);
  }

  public static List<String> assertPrivateLogs(
      String source, Level effectiveLevel, Runnable action, String... markers) {
    var logger = (Logger) LoggerFactory.getLogger(source);
    var level = logger.getLevel();
    var events = new ListAppender<ILoggingEvent>();
    events.start();
    logger.addAppender(events);
    try {
      logger.setLevel(effectiveLevel);
      action.run();
      for (var event : events.list) {
        assertThat(event.getFormattedMessage()).doesNotContain(markers);
        assertThat(event.getThrowableProxy())
            .as("Exception text can contain claims or upstream bodies")
            .isNull();
      }
      return events.list.stream().map(ILoggingEvent::getFormattedMessage).toList();
    } finally {
      logger.setLevel(level);
      logger.detachAppender(events);
      events.stop();
    }
  }
}
