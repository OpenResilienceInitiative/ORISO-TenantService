package com.vi.tenantservice.api.tenant;

import static java.util.Optional.empty;
import static java.util.Optional.of;
import static org.springframework.web.context.request.RequestContextHolder.currentRequestAttributes;

import com.google.common.net.InternetDomainName;
import java.util.Optional;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.ServletRequestAttributes;

@Component
public class SubdomainExtractor {

  public Optional<String> getCurrentSubdomain() {
    var request = ((ServletRequestAttributes) currentRequestAttributes()).getRequest();
    String url = HttpUrlUtils.removeHttpPrefix(request.getServerName());
    return getSubdomain(url);
  }

  public Optional<String> getSubdomain(String host) {
    final InternetDomainName domain;
    try {
      domain = InternetDomainName.from(host);
    } catch (IllegalArgumentException invalidHost) {
      // Only a valid single-label service name can yield an empty subdomain. Never use another
      // tenant source after a parse failure or expose the original Host in an exception.
      throw new AccessDeniedException("Invalid tenant host");
    }
    return domain.hasParent() ? of(domain.parts().get(0)) : empty();
  }
}
