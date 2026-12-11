package com.vi.tenantservice.api.controller.interceptor;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class CorrelationIdFilterTest {

  private final CorrelationIdFilter filter = new CorrelationIdFilter();

  @AfterEach
  void clearMdc() {
    MDC.clear();
  }

  /**
   * The tracing filter runs outside this filter and puts traceId/spanId into the MDC. Clearing the
   * whole MDC here dropped them for every log line written after this filter returned, so those
   * lines could no longer be joined to their trace in SigNoz.
   */
  @Test
  void doFilter_shouldKeepMdcEntriesItDidNotSet() throws Exception {
    MDC.put("traceId", "4bf92f3577b34da6a3ce929d0e0e4736");
    MDC.put("spanId", "00f067aa0ba902b7");

    filter.doFilter(new MockHttpServletRequest(), new MockHttpServletResponse(), (req, res) -> {});

    assertThat(MDC.get("traceId")).isEqualTo("4bf92f3577b34da6a3ce929d0e0e4736");
    assertThat(MDC.get("spanId")).isEqualTo("00f067aa0ba902b7");
    assertThat(MDC.get("CID")).isNull();
  }

  @Test
  void doFilter_shouldExposeCorrelationIdToTheChainAndEchoAGeneratedOne() throws Exception {
    var seen = new AtomicReference<String>();
    var response = new MockHttpServletResponse();

    filter.doFilter(new MockHttpServletRequest(), response, (req, res) -> seen.set(MDC.get("CID")));

    assertThat(seen.get()).isNotBlank();
    assertThat(response.getHeader("X-Correlation-ID")).isEqualTo(seen.get());
  }

  @Test
  void doFilter_shouldRejectAnUnsafeIncomingCorrelationId() throws Exception {
    var seen = new AtomicReference<String>();
    var request = new MockHttpServletRequest();
    request.addHeader("X-Correlation-ID", "max.mustermann@example.org\nforged=line");

    var response = new MockHttpServletResponse();
    filter.doFilter(request, response, (req, res) -> seen.set(MDC.get("CID")));

    assertThat(seen.get()).doesNotContain("@").doesNotContain("\n").isNotBlank();
    assertThat(response.getHeader("X-Correlation-ID")).isEqualTo(seen.get());
  }

  @Test
  void doFilter_shouldKeepAWellFormedIncomingCorrelationId() throws Exception {
    var seen = new AtomicReference<String>();
    var request = new MockHttpServletRequest();
    request.addHeader("X-Correlation-ID", "3f2b6c1e-9a1d-4c55-8f0e-2b7d9e4a1c10");

    filter.doFilter(request, new MockHttpServletResponse(), (req, res) -> seen.set(MDC.get("CID")));

    assertThat(seen.get()).isEqualTo("3f2b6c1e-9a1d-4c55-8f0e-2b7d9e4a1c10");
  }

  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.CsvSource({
    "max.mustermann@example.org, false",
    "015112345678 ext, false",
    "abcdefg, false",
    "abcdefgh, true",
    "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa, true",
    "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa, false"
  })
  void doFilter_shouldOnlyKeepIdsOfSafeCharactersAndLength(String incoming, boolean kept)
      throws Exception {
    var seen = new AtomicReference<String>();
    var request = new MockHttpServletRequest();
    request.addHeader("X-Correlation-ID", incoming);

    filter.doFilter(request, new MockHttpServletResponse(), (req, res) -> seen.set(MDC.get("CID")));

    assertThat(seen.get().equals(incoming)).isEqualTo(kept);
  }
}
