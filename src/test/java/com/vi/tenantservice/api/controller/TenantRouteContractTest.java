package com.vi.tenantservice.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.vi.tenantservice.TenantServiceApplication;
import jakarta.servlet.Filter;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpMethod;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import org.yaml.snakeyaml.Yaml;

@SpringBootTest(
    classes = TenantServiceApplication.class,
    properties = {
      "spring.profiles.active=testing",
      "tenant.dpa.admin-notice-outbox.pull-enabled=true"
    })
@AutoConfigureMockMvc
class TenantRouteContractTest {

  // These task-only handlers and the two runtime metadata probes have no public client contract.
  private static final Set<String> INTERNAL_AND_OPERATIONAL =
      Set.of(
          "GET /internal/tenants/{id}/account-provisioning-policy",
          "GET /internal/tenants/{id}/system-email-context",
          "GET /internal/dpa-admin-notice-outbox",
          "GET /internal/dpa-admin-notice-outbox/{eventId:[0-9]+}",
          "POST /internal/dpa-admin-notice-outbox/{eventId:[0-9]+}/acknowledgements",
          "GET /tenant/deletions",
          "DELETE /tenant/{id}/deletion",
          "GET /version",
          "GET /version/info");

  @Autowired
  @Qualifier("requestMappingHandlerMapping")
  private RequestMappingHandlerMapping mappings;

  @Autowired private MockMvc mvc;
  @Autowired private WebApplicationContext context;

  @Test
  void everyApplicationRouteHasAContractOrAnExplicitException() throws IOException {
    var registered = new ArrayList<String>();
    mappings
        .getHandlerMethods()
        .forEach(
            (mapping, handler) -> {
              if (!handler.getBeanType().getPackageName().startsWith("com.vi.tenantservice.")) {
                return;
              }
              var methods = mapping.getMethodsCondition().getMethods();
              assertThat(methods).as("Explicit HTTP method for %s", handler).isNotEmpty();
              for (var method : methods) {
                for (var path : mapping.getPatternValues()) {
                  registered.add(method + " " + path);
                }
              }
            });
    var documented = new ArrayList<>(INTERNAL_AND_OPERATIONAL);
    try (var files = Files.list(Path.of("api"))) {
      for (var file : files.filter(p -> p.toString().matches(".*\\.ya?ml")).toList()) {
        Map<String, Object> api = new Yaml().load(Files.readString(file));
        ((Map<?, ?>) api.get("paths"))
            .forEach(
                (path, item) -> {
                  for (var key : ((Map<?, ?>) item).keySet()) {
                    if (Set.of("get", "put", "post", "delete", "patch", "options", "head", "trace")
                        .contains(key)) {
                      documented.add(key.toString().toUpperCase(Locale.ROOT) + " " + path);
                    }
                  }
                });
      }
    }
    assertThat(registered).containsExactlyInAnyOrderElementsOf(documented);
  }

  @Test
  void tenantSearchContractDocumentsTheEnforcedSizeRange() throws IOException {
    Map<String, Object> api = new Yaml().load(Files.readString(Path.of("api/tenantservice.yaml")));
    var paths = (Map<?, ?>) api.get("paths");
    var search = (Map<?, ?>) ((Map<?, ?>) paths.get("/tenantadmin/search")).get("get");
    var parameters = (java.util.List<?>) search.get("parameters");
    var perPage =
        parameters.stream()
            .map(p -> (Map<?, ?>) p)
            .filter(p -> "perPage".equals(p.get("name")))
            .findFirst()
            .orElseThrow();
    var schema = (Map<?, ?>) perPage.get("schema");
    assertThat(schema.get("minimum")).isEqualTo(1);
    assertThat(schema.get("default")).isEqualTo(10);
    assertThat(schema.get("x-server-maximum")).isEqualTo(10000);
  }

  @Test
  void everyRouteReachesItsExistingAccessChecks() throws Exception {
    // Exercise the real filter chain, then stop before MVC. Even a DELETE cannot run its handler.
    Filter reachedMvc =
        (request, response, chain) ->
            ((HttpServletResponse) response).setStatus(HttpServletResponse.SC_NO_CONTENT);
    var filter =
        MockMvcBuilders.webAppContextSetup(context)
            .apply(springSecurity())
            .addFilters(reachedMvc)
            .build();
    for (var entry : mappings.getHandlerMethods().entrySet()) {
      var handler = entry.getValue();
      if (!handler.getBeanType().getPackageName().startsWith("com.vi.tenantservice.")) {
        continue;
      }
      var mapping = entry.getKey();
      for (var path : mapping.getPatternValues()) {
        var publicRoute =
            path.startsWith("/tenant/public/")
                || Set.of("/media/{mediaId}", "/version", "/version/info").contains(path);
        if (!publicRoute && !path.equals("/tenant/access")) {
          assertThat(handler.hasMethodAnnotation(PreAuthorize.class))
              .as("Method authorization for %s", mapping)
              .isTrue();
        }
        var example = path.replaceAll("\\{[^}]+}", "1");
        for (var method : mapping.getMethodsCondition().getMethods()) {
          var httpMethod = HttpMethod.valueOf(method.name());
          var anonymous = filter.perform(request(httpMethod, example)).andReturn().getResponse();
          assertThat(anonymous.getStatus())
              .as("Anonymous %s", mapping)
              .isEqualTo(publicRoute ? 204 : 401);
          if (!publicRoute) {
            var signedIn =
                filter.perform(request(httpMethod, example).with(jwt())).andReturn().getResponse();
            assertThat(signedIn.getStatus()).as("Signed in %s", mapping).isEqualTo(204);
          }
        }
      }
    }
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "/unclassified",
        "/internal/unclassified",
        "/tenant/unlisted/private",
        "/tenantadmin/unlisted/private",
        "/tenant/public/unlisted/private",
        "/media/a/other",
        "/version/details",
        "/actuator/env",
        "/actuator/beans",
        "/swagger-ui/index.html",
        "/error"
      })
  void unlistedRoutesAreDeniedEvenToAuthenticatedCallers(String path) throws Exception {
    mvc.perform(get(path)).andExpect(status().isUnauthorized());
    mvc.perform(get(path).with(jwt())).andExpect(status().isForbidden());
  }

  @ParameterizedTest
  @ValueSource(strings = {"GET", "POST", "PUT", "DELETE"})
  void statelessApiDoesNotExposeFrameworkLogout(String method) throws Exception {
    var verb = HttpMethod.valueOf(method);
    var anonymous = mvc.perform(request(verb, "/logout")).andReturn().getResponse();
    var signedIn = mvc.perform(request(verb, "/logout").with(jwt())).andReturn().getResponse();
    assertThat(new int[] {anonymous.getStatus(), signedIn.getStatus()}).containsExactly(401, 403);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "/version",
        "/version/info",
        "/actuator/health",
        "/actuator/health/liveness",
        "/actuator/health/readiness"
      })
  void probesRemainReadableButAreNotPublicWriteTargets(String path) throws Exception {
    mvc.perform(get(path)).andExpect(status().isOk());
    mvc.perform(head(path)).andExpect(status().isOk());
    mvc.perform(post(path)).andExpect(status().isUnauthorized());
  }

  @Test
  void publicReadRoutesDoNotGrantPublicWritesOrAdditionalSubpaths() throws Exception {
    mvc.perform(post("/tenant/public/id/1")).andExpect(status().isUnauthorized());
    mvc.perform(post("/media/not-an-upload")).andExpect(status().isUnauthorized());
    mvc.perform(get("/tenant/public/dpa/other/private")).andExpect(status().isUnauthorized());
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "/tenantadmin/search?query=*",
        "/tenant/1",
        "/internal/tenants/1/system-email-context",
        "/internal/tenants/1/account-provisioning-policy",
        "/internal/dpa-admin-notice-outbox"
      })
  void authenticationAloneDoesNotGrantRoleOrTaskAccess(String path) throws Exception {
    mvc.perform(get(path)).andExpect(status().isUnauthorized());
    mvc.perform(get(path).with(jwt())).andExpect(status().isForbidden());
  }
}
