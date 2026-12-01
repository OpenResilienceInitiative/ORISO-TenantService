package com.vi.tenantservice;

import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.joran.JoranConfigurator;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.ConsoleAppender;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/** Renders log events exactly as the deployed profiles of logback-spring.xml write them. */
public final class DeployedLogEncoder {

  private final ConsoleAppender<ILoggingEvent> appender;

  @SuppressWarnings("unchecked")
  public DeployedLogEncoder() throws Exception {
    var context = new LoggerContext();
    var configurator = new JoranConfigurator();
    configurator.setContext(context);
    configurator.doConfigure(
        new ByteArrayInputStream(deployedSection().getBytes(StandardCharsets.UTF_8)));
    appender =
        (ConsoleAppender<ILoggingEvent>)
            context.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME).getAppender("STDOUT");
  }

  public String render(ILoggingEvent event) {
    return new String(appender.getEncoder().encode(event), StandardCharsets.UTF_8);
  }

  /** Plain logback does not know springProfile, so take what the deployed profiles get. */
  private static String deployedSection() throws IOException {
    try (InputStream in = DeployedLogEncoder.class.getResourceAsStream("/logback-spring.xml")) {
      String xml = new String(in.readAllBytes(), StandardCharsets.UTF_8);
      String start = "<springProfile name=\"!testing\">";
      int from = xml.indexOf(start) + start.length();
      return "<configuration>"
          + xml.substring(from, xml.indexOf("</springProfile>", from))
          + "</configuration>";
    }
  }
}
