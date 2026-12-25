package com.vi.tenantservice.config.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.web.client.RestTemplate;

class KeycloakLogoutHandlerTest {

  private static final String ID_TOKEN = "eyJhbGciOiJSUzI1NiJ9.secret-payload.signature";

  @Test
  void logout_shouldPassTheIdTokenAsTemplateVariableSoItNeverBecomesTheUriTag() {
    var restTemplate = mock(RestTemplate.class);
    when(restTemplate.getForEntity(anyString(), eq(String.class), any(Object[].class)))
        .thenReturn(ResponseEntity.ok("ok"));
    var idToken =
        new OidcIdToken(
            ID_TOKEN,
            Instant.now(),
            Instant.now().plusSeconds(60),
            Map.of("sub", "user-1", "iss", "https://auth.example/realms/online-beratung"));
    var auth =
        new TestingAuthenticationToken(new DefaultOidcUser(java.util.List.of(), idToken), null);

    new KeycloakLogoutHandler(restTemplate)
        .logout(new MockHttpServletRequest(), new MockHttpServletResponse(), auth);

    var template = ArgumentCaptor.forClass(String.class);
    var variable = ArgumentCaptor.forClass(Object.class);
    verify(restTemplate).getForEntity(template.capture(), eq(String.class), variable.capture());
    assertThat(template.getValue())
        .doesNotContain(ID_TOKEN)
        .isEqualTo(
            "https://auth.example/realms/online-beratung/protocol/openid-connect/logout"
                + "?id_token_hint={idTokenHint}");
    assertThat(variable.getAllValues()).containsExactly(ID_TOKEN);
  }
}
