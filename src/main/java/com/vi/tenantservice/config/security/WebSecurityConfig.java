package com.vi.tenantservice.config.security;

import com.vi.tenantservice.api.config.SpringFoxConfig;
import jakarta.servlet.DispatcherType;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

/** Security configuration: Keycloak-issued JWTs via the OAuth2 resource server. */
@Configuration
@EnableMethodSecurity(prePostEnabled = true)
@EnableWebSecurity
@RequiredArgsConstructor
public class WebSecurityConfig {

  // Only the listed methods may reach these handlers. Method security and tenant/task
  // checks still decide whether the authenticated caller may perform a protected action.
  private static final String[] PUBLIC_GET = {
    "/actuator/health",
    "/actuator/health/liveness",
    "/actuator/health/readiness",
    "/media/{mediaId}",
    "/tenant/public/",
    "/tenant/public/branding/{asset}",
    "/tenant/public/branding/{tenantId}/{asset}",
    "/tenant/public/dpa/confirm/{token}",
    "/tenant/public/dpia",
    "/tenant/public/id/{tenantId}",
    "/tenant/public/platform",
    "/tenant/public/platform/legal-note",
    "/tenant/public/single",
    "/tenant/public/{subdomain}",
    "/version",
    "/version/info"
  };

  private static final String[] PUBLIC_POST = {
    "/tenant/public/dpa/confirm/{token}", "/tenant/public/dpa/forward", "/tenant/public/ids"
  };

  private static final String[] PROTECTED_GET = {
    "/internal/dpa-admin-notice-outbox",
    "/internal/dpa-admin-notice-outbox/{eventId:[0-9]+}",
    "/internal/tenants/{id}/account-provisioning-policy",
    "/internal/tenants/{id}/system-email-context",
    "/tenant",
    "/tenant/access",
    "/tenant/deletions",
    "/tenant/{id}",
    "/tenantadmin",
    "/tenantadmin/controls",
    "/tenantadmin/controls/account-inactivity",
    "/tenantadmin/controls/chat-recovery",
    "/tenantadmin/controls/session-policy",
    "/tenantadmin/controls/session-policy/history",
    "/tenantadmin/dpia",
    "/tenantadmin/legal-proposal-distributions",
    "/tenantadmin/platform-legal-note",
    "/tenantadmin/search",
    "/tenantadmin/statistics/names",
    "/tenantadmin/tenant-ids/next-free",
    "/tenantadmin/tenant-ids/reservations/{id}",
    "/tenantadmin/tenant-ids/reservations/{id}/assignment",
    "/tenantadmin/tenant-ids/{id}/availability",
    "/tenantadmin/translation/keys",
    "/tenantadmin/{id}",
    "/tenantadmin/{id}/dpa/gate",
    "/tenantadmin/{id}/dpa/signatures",
    "/tenantadmin/{id}/dpa/status",
    "/tenantadmin/{id}/dpa/versions",
    "/tenantadmin/{id}/legal-draft-archives",
    "/tenantadmin/{id}/legal-draft-archives/{archiveId}",
    "/tenantadmin/{id}/legal-drafts/{kind}",
    "/tenantadmin/{id}/legal-proposals",
    "/tenantadmin/{id}/legal-proposals/{proposalId}",
    "/tenantadmin/{id}/legal-versions",
    "/tenantadmin/{id}/permission-policies"
  };

  private static final String[] PROTECTED_POST = {
    "/internal/dpa-admin-notice-outbox/{eventId:[0-9]+}/acknowledgements",
    "/tenant/translate/group-chat-author-content",
    "/tenant/{tenantId}/internal/system-email-deliveries",
    "/tenant/{tenantId}/smtp-test-deliveries",
    "/tenantadmin",
    "/tenantadmin/consulting-settings/sync",
    "/tenantadmin/legal-proposal-distributions",
    "/tenantadmin/media",
    "/tenantadmin/tenant-ids/reservations",
    "/tenantadmin/tenant-ids/reservations/{id}/release",
    "/tenantadmin/translate",
    "/tenantadmin/translation/keys/{provider}/test",
    "/tenantadmin/{id}/dpa/invite",
    "/tenantadmin/{id}/dpa/sign",
    "/tenantadmin/{id}/dpa/v2/sign",
    "/tenantadmin/{id}/legal-proposals/{proposalId}/adopt",
    "/tenantadmin/{id}/legal-proposals/{proposalId}/dismiss"
  };

  private static final String[] PROTECTED_PUT = {
    "/tenantadmin/controls",
    "/tenantadmin/controls/account-inactivity",
    "/tenantadmin/controls/chat-recovery",
    "/tenantadmin/controls/session-policy",
    "/tenantadmin/dpia",
    "/tenantadmin/platform-legal-note",
    "/tenantadmin/translation/keys/{provider}",
    "/tenantadmin/{id}",
    "/tenantadmin/{id}/approval",
    "/tenantadmin/{id}/dpa",
    "/tenantadmin/{id}/dpa/v2",
    "/tenantadmin/{id}/legal-drafts/{kind}",
    "/tenantadmin/{id}/permission-policies",
    "/tenantadmin/{id}/status"
  };

  private static final String[] PROTECTED_DELETE = {
    "/tenant/{id}",
    "/tenant/{id}/deletion",
    "/tenantadmin/tenant-ids/reservations/{id}",
    "/tenantadmin/{id}/legal-drafts/{kind}"
  };

  @Autowired JwtAuthConverterProperties jwtAuthConverterProperties;

  @Autowired AuthorisationService authorisationService;

  @Autowired TechnicalServiceIdentity technicalServiceIdentity;

  @Autowired TaskServiceIdentity taskServiceIdentity;

  @Bean
  public JwtAuthConverter jwtAuthConverter() {
    return new JwtAuthConverter(
        jwtAuthConverterProperties,
        authorisationService,
        technicalServiceIdentity,
        taskServiceIdentity);
  }

  @Bean
  public SecurityFilterChain filterChain(HttpSecurity http, Optional<SpringFoxConfig> springFox)
      throws Exception {
    http.csrf(csrf -> csrf.disable())
        // The API is bearer-only. LogoutFilter would otherwise redirect /logout before denyAll.
        .logout(logout -> logout.disable())
        .sessionManagement(
            session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .authorizeHttpRequests(
            authorize -> {
              // A container error dispatch must preserve the original status. A direct request
              // for /error remains subject to the same deny rule as any other unknown path.
              authorize.dispatcherTypeMatchers(DispatcherType.ERROR).permitAll();
              if (springFox.isPresent()) {
                authorize
                    .requestMatchers(HttpMethod.GET, SpringFoxConfig.WHITE_LIST)
                    .permitAll()
                    .requestMatchers(HttpMethod.HEAD, SpringFoxConfig.WHITE_LIST)
                    .permitAll();
              }
              authorize
                  .requestMatchers(HttpMethod.GET, PUBLIC_GET)
                  .permitAll()
                  .requestMatchers(HttpMethod.HEAD, PUBLIC_GET)
                  .permitAll()
                  .requestMatchers(HttpMethod.POST, PUBLIC_POST)
                  .permitAll()
                  .requestMatchers(HttpMethod.GET, PROTECTED_GET)
                  .authenticated()
                  .requestMatchers(HttpMethod.HEAD, PROTECTED_GET)
                  .authenticated()
                  .requestMatchers(HttpMethod.POST, PROTECTED_POST)
                  .authenticated()
                  .requestMatchers(HttpMethod.PUT, PROTECTED_PUT)
                  .authenticated()
                  .requestMatchers(HttpMethod.DELETE, PROTECTED_DELETE)
                  .authenticated()
                  .anyRequest()
                  .denyAll();
            })
        .headers(
            headers ->
                headers
                    .xssProtection(xss -> xss.disable())
                    .contentSecurityPolicy(csp -> csp.policyDirectives("script-src 'self'")))
        .oauth2ResourceServer(
            oauth2 -> oauth2.jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthConverter())));

    return http.build();
  }
}
