package com.vi.tenantservice.api.tenant;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/**
 * The resolver used to log the whole token claim map at DEBUG: e-mail, preferred_username and name
 * of the person calling. The package was set to DEBUG in the base properties, so this ran in every
 * profile; the claims must never reach the log at any level.
 */
class AccessTokenTenantResolverLoggingTest {

  private final Logger logger = (Logger) LoggerFactory.getLogger(AccessTokenTenantResolver.class);
  private final ListAppender<ILoggingEvent> appender = new ListAppender<>();
  private Level previousLevel;

  @BeforeEach
  void captureDebugLogs() {
    previousLevel = logger.getLevel();
    logger.setLevel(Level.DEBUG);
    appender.start();
    logger.addAppender(appender);
  }

  @AfterEach
  void restore() {
    logger.detachAppender(appender);
    logger.setLevel(previousLevel);
    SecurityContextHolder.clearContext();
  }

  @Test
  void resolve_shouldNotWriteTokenClaimsToTheLog() {
    var jwt =
        Jwt.withTokenValue("token")
            .header("alg", "none")
            .claim("tenantId", 7)
            .claim("email", "max.mustermann@example.org")
            .claim("preferred_username", "max.mustermann")
            .claim("name", "Max Mustermann")
            .issuedAt(Instant.now())
            .expiresAt(Instant.now().plusSeconds(60))
            .build();
    var request = new MockHttpServletRequest();
    request.setUserPrincipal(new JwtAuthenticationToken(jwt, List.of(), "name"));

    var tenantId = new AccessTokenTenantResolver().resolve(request);

    assertThat(tenantId).contains(7L);
    assertThat(appender.list)
        .extracting(ILoggingEvent::getFormattedMessage)
        .noneMatch(m -> m.contains("example.org") || m.contains("Mustermann"));
  }
}
