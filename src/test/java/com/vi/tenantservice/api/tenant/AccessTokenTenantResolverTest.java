package com.vi.tenantservice.api.tenant;

import static com.vi.tenantservice.api.util.LogAssertions.assertPrivateLogs;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

@ExtendWith(MockitoExtension.class)
class AccessTokenTenantResolverTest {
  private static final String EMAIL = "private@example.invalid";
  private final AccessTokenTenantResolver resolver = new AccessTokenTenantResolver();
  @Mock HttpServletRequest request;

  static Stream<Object> validIds() {
    return Stream.of(7, 7L, "7");
  }

  @ParameterizedTest
  @MethodSource("validIds")
  void resolvesSupportedIdsWithoutLoggingIdentityClaims(Object value) {
    authenticate(Map.of("tenantId", value));

    assertPrivateLogs(
        AccessTokenTenantResolver.class,
        () -> assertThat(resolver.resolve(request)).contains(7L),
        EMAIL,
        "fixture-token");
  }

  @Test
  void missingIdentifierStillResolvesToEmpty() {
    authenticate(Map.of());
    assertThat(resolver.resolve(request)).isEmpty();
  }

  @Test
  void invalidNumericTenantIdsDoNotBecomeExceptionText() {
    assertRejectedWithoutValue(EMAIL);
  }

  @Test
  void unsupportedTenantClaimsDoNotBecomeExceptionText() {
    assertRejectedWithoutValue(Map.of("email", EMAIL));
  }

  private void assertRejectedWithoutValue(Object claim) {
    authenticate(Map.of("tenantId", claim));
    assertThatThrownBy(() -> resolver.resolve(request))
        .isInstanceOf(AccessDeniedException.class)
        .hasMessageNotContaining(EMAIL)
        .hasNoCause();
  }

  private void authenticate(Map<String, Object> claims) {
    var identity =
        Jwt.withTokenValue("fixture-token")
            .header("alg", "RS256")
            .claim("email", EMAIL)
            .claims(map -> map.putAll(claims))
            .build();
    when(request.getUserPrincipal()).thenReturn(new JwtAuthenticationToken(identity));
  }
}
