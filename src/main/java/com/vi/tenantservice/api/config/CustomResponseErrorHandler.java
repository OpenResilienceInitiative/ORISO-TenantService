package com.vi.tenantservice.api.config;

import java.io.IOException;
import java.net.URI;
import org.springframework.http.HttpMethod;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.web.client.DefaultResponseErrorHandler;
import org.springframework.web.server.ResponseStatusException;

/**
 * Custom rest template error handler to deal with unexpected client errors.
 *
 * <p>The message names the method and the URL without query string, fragment or user info. It is
 * logged and recorded on the exported client span, and query values can carry tokens or personal
 * data.
 */
public class CustomResponseErrorHandler extends DefaultResponseErrorHandler {

  @Override
  public void handleError(URI url, HttpMethod method, ClientHttpResponse response)
      throws IOException {
    throw new ResponseStatusException(
        response.getStatusCode(),
        method.name()
            + " "
            + QueryFreeClientRequestObservationConvention.withoutQuery(url.toString()));
  }
}
