package com.vi.tenantservice.api.tenant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

class TenantRequestHostTest {

  @ParameterizedTest
  @ValueSource(strings = {"127.0.0.1", "[::1]", "private-name..invalid"})
  void invalidHostsNeverFallBackToAnInternalHeaderOrRevealTheHost(String host) {
    assertThatThrownBy(() -> resolve(host))
        .isInstanceOf(AccessDeniedException.class)
        .hasMessage("Invalid tenant host")
        .hasNoCause();
  }

  @Test
  void keepsServiceNamesAndTenantSubdomainsDistinct() {
    assertThat(resolve("localhost")).isEmpty();
    assertThat(resolve("consultingtypeservice")).isEmpty();
    assertThat(resolve("North.counselling.example")).contains("north");
  }

  private Optional<String> resolve(String host) {
    var previous = RequestContextHolder.getRequestAttributes();
    var request = new MockHttpServletRequest();
    request.setServerName(host);
    request.addHeader("tenantId", "7");
    try {
      RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
      return new SubdomainExtractor().getCurrentSubdomain();
    } finally {
      RequestContextHolder.setRequestAttributes(previous);
    }
  }
}
