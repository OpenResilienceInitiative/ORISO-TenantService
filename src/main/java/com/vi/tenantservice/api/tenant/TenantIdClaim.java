package com.vi.tenantservice.api.tenant;

import java.util.Optional;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.oauth2.jwt.Jwt;

/** Interpret the same tenant ID for authorization and for outbound tenant headers. */
public final class TenantIdClaim {

  private TenantIdClaim() {}

  public static Optional<Long> read(Jwt jwt) {
    var claim = jwt.getClaims().get("tenantId");
    if (claim == null) {
      return Optional.empty();
    }
    try {
      return switch (claim) {
        case Integer i -> Optional.of(i.longValue());
        case Long l -> Optional.of(l);
        case String s -> Optional.of(Long.parseLong(s));
        default -> throw invalidClaim();
      };
    } catch (NumberFormatException ignored) {
      // The parser's message would expose the claim in the exception chain.
      throw invalidClaim();
    }
  }

  private static AccessDeniedException invalidClaim() {
    return new AccessDeniedException("Invalid tenantId in the access token");
  }
}
