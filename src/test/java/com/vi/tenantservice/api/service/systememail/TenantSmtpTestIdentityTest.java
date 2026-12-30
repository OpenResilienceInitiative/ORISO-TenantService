package com.vi.tenantservice.api.service.systememail;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

class TenantSmtpTestIdentityTest {
  private final TenantSmtpTestIdentity identity = new TenantSmtpTestIdentity();

  @ParameterizedTest
  @ValueSource(strings = {"tenant-admin", "single-tenant-admin"})
  void allowsTheTraegerAdminOfExactlyThisTenant(String role) {
    assertThat(identity.allows(caller(40, true, role), 40)).isTrue();
  }

  @Test
  void refusesEveryoneElse() {
    assertThat(identity.allows(caller(41, true, "tenant-admin"), 40)).isFalse();
    assertThat(identity.allows(caller(0, true, "tenant-admin"), 40)).isFalse();
    assertThat(identity.allows(caller(0, true, "tenant-admin"), 0)).isFalse();
    assertThat(identity.allows(caller(40, false, "tenant-admin"), 40)).isFalse();
    assertThat(identity.allows(caller(40, true, "agency-admin"), 40)).isFalse();
    assertThat(identity.allows(caller(40, true, "tenant-admin", "technical"), 40)).isFalse();
  }

  private static Authentication caller(long tenantId, boolean verified, String... roles) {
    return new JwtAuthenticationToken(
        Jwt.withTokenValue("token")
            .header("alg", "none")
            .claim("tenantId", tenantId)
            .claim("email_verified", verified)
            .claim("realm_access", Map.of("roles", List.of(roles)))
            .build());
  }
}
