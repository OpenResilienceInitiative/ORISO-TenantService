package com.vi.tenantservice.api.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import java.net.URI;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.client.MockClientHttpResponse;
import org.springframework.web.server.ResponseStatusException;

/**
 * The exception message ends up in logs and, now that the RestTemplate is observed, in the error
 * recorded on the exported client span. Query values can carry tokens or personal data, so the
 * message keeps only method, scheme, host, port and path.
 */
class CustomResponseErrorHandlerTest {

  @ParameterizedTest
  @ValueSource(ints = {400, 401, 404, 500, 503})
  void handleError_shouldKeepStatusAndPathButDropQueryAndUserInfo(int status) throws Exception {
    URI url =
        URI.create(
            "https://svc:secret@keycloak.example:8443/realms/online-beratung/logout"
                + "?id_token_hint=secret-id-token&email=max.mustermann@example.org#frag");
    var response = new MockClientHttpResponse(new byte[0], HttpStatus.valueOf(status));

    ResponseStatusException exception =
        catchThrowableOfType(
            ResponseStatusException.class,
            () -> new CustomResponseErrorHandler().handleError(url, HttpMethod.GET, response));

    assertThat(exception.getStatusCode().value()).isEqualTo(status);
    assertThat(exception.getReason())
        .isEqualTo("GET https://keycloak.example:8443/realms/online-beratung/logout");
    assertThat(exception.getMessage())
        .doesNotContain("secret-id-token")
        .doesNotContain("id_token_hint")
        .doesNotContain("max.mustermann")
        .doesNotContain("secret@")
        .doesNotContain("frag");
  }
}
