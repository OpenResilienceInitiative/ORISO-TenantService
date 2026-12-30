package com.vi.tenantservice.api.config;

import io.micrometer.common.KeyValue;
import java.net.URI;
import org.springframework.http.client.observation.ClientRequestObservationContext;
import org.springframework.http.client.observation.DefaultClientRequestObservationConvention;

/**
 * Exports outbound requests without query string, fragment or user info.
 *
 * <p>The default convention puts the full expanded request URI into the {@code http.url} span
 * attribute and the URI template into the {@code uri} metric tag. Query values can carry tokens
 * (for example {@code id_token_hint} on the Keycloak logout call) or personal data, and both values
 * are exported to SigNoz. Only scheme, host, port and path are kept.
 */
public class QueryFreeClientRequestObservationConvention
    extends DefaultClientRequestObservationConvention {

  @Override
  protected KeyValue requestUri(ClientRequestObservationContext context) {
    KeyValue original = super.requestUri(context);
    return KeyValue.of(original.getKey(), withoutQuery(original.getValue()));
  }

  @Override
  protected KeyValue uri(ClientRequestObservationContext context) {
    KeyValue original = super.uri(context);
    return KeyValue.of(original.getKey(), withoutQuery(original.getValue()));
  }

  static String withoutQuery(String value) {
    int cut = value.length();
    for (char marker : new char[] {'?', '#'}) {
      int index = value.indexOf(marker);
      if (index >= 0 && index < cut) {
        cut = index;
      }
    }
    String trimmed = value.substring(0, cut);
    try {
      URI uri = URI.create(trimmed);
      if (uri.getRawUserInfo() != null) {
        return new URI(
                uri.getScheme(), null, uri.getHost(), uri.getPort(), uri.getPath(), null, null)
            .toString();
      }
    } catch (IllegalArgumentException | java.net.URISyntaxException ignored) {
      // templates such as "/users/{id}" are not URIs; the trimmed value is already safe
    }
    return trimmed;
  }
}
