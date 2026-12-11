package com.vi.tenantservice.api.controller.interceptor;

import static org.apache.commons.lang3.StringUtils.isEmpty;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Slf4j
@Component
public class CorrelationIdFilter extends OncePerRequestFilter {

  private static final String HEADER_NAME = "X-Correlation-ID";
  private static final String MDC_NAME = "CID";

  /** Only opaque ids: no '@', whitespace or line breaks can reach the logs from this header. */
  private static final Pattern SAFE_CORRELATION_ID = Pattern.compile("[A-Za-z0-9-]{8,64}");

  @Override
  @SuppressWarnings("NullableProblems")
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {

    var correlationId = request.getHeader(HEADER_NAME);

    if (isEmpty(correlationId) || !SAFE_CORRELATION_ID.matcher(correlationId).matches()) {
      log.debug("No usable correlation-id header '{}' has been found in request.", HEADER_NAME);

      correlationId = UUID.randomUUID().toString();
      log.debug("Set correlation id '{}' in response header '{}'.", correlationId, HEADER_NAME);
      response.addHeader(HEADER_NAME, correlationId);
    } else {
      log.debug("Correlation-id header '{}' found.", HEADER_NAME);
    }

    MDC.put(MDC_NAME, correlationId);
    try {
      chain.doFilter(request, response);
    } finally {
      MDC.remove(MDC_NAME);
    }
  }
}
