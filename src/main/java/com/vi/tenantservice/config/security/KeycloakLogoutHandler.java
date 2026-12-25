package com.vi.tenantservice.config.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.web.authentication.logout.LogoutHandler;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

@Component
@Slf4j
public class KeycloakLogoutHandler implements LogoutHandler {

  private final RestTemplate restTemplate;

  public KeycloakLogoutHandler(RestTemplate restTemplate) {
    this.restTemplate = restTemplate;
  }

  @Override
  public void logout(
      HttpServletRequest request, HttpServletResponse response, Authentication auth) {
    logoutFromKeycloak((OidcUser) auth.getPrincipal());
  }

  private void logoutFromKeycloak(OidcUser user) {
    String endSessionEndpoint = user.getIssuer() + "/protocol/openid-connect/logout";
    // The ID token is passed as a URI template variable, never as part of the template:
    // the RestTemplate is observed, and the template becomes the "uri" metric tag and
    // span attribute exported to SigNoz.
    ResponseEntity<String> logoutResponse =
        restTemplate.getForEntity(
            endSessionEndpoint + "?id_token_hint={idTokenHint}",
            String.class,
            user.getIdToken().getTokenValue());
    if (logoutResponse.getStatusCode().is2xxSuccessful()) {
      log.info("Successfulley logged out from Keycloak");
    } else {
      log.error("Could not propagate logout to Keycloak");
    }
  }
}
