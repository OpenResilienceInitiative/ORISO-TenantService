package com.vi.tenantservice.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.vi.tenantservice.TenantServiceApplication;
import com.vi.tenantservice.api.config.apiclient.ApplicationSettingsApiControllerFactory;
import com.vi.tenantservice.api.config.apiclient.ConsultingTypeServiceApiControllerFactory;
import com.vi.tenantservice.api.service.consultingtype.ApplicationSettingsService;
import com.vi.tenantservice.api.service.consultingtype.ConsultingTypeService;
import com.vi.tenantservice.api.service.consultingtype.UserAdminService;
import com.vi.tenantservice.api.service.httpheader.SecurityHeaderSupplier;
import com.vi.tenantservice.config.security.JwtAuthConverter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * ORISO-Admin#1724: the Admin publishes one legal text with a full-tenant PUT built from a fresh
 * GET, so publishing the imprint re-sends the privacy policy as read. That echo is no publication:
 * the privacy history must not gain a row, and its version in force must not be closed.
 */
@SpringBootTest(classes = TenantServiceApplication.class)
@TestPropertySource(properties = "spring.profiles.active=testing")
@Sql(scripts = {"/database/TenantServiceDatabase.sql", "/database/MultiTenantData.sql"})
class TenantLegalVersionRoundTripIT {

  private static final long PLATFORM = 0L;
  private static final ObjectMapper MAPPER = new ObjectMapper();

  /**
   * Multilingual HTML as the Admin editor sends it, with machine-translation provenance. Short: the
   * H2 test schema keeps the content columns at 255 characters.
   */
  private static final String PRIVACY_DE =
      "<h2 id=\"dsb\">DSB</h2><p><a href=\"mailto:a&#64;b.org\">a&#64;b.org</a> &amp; "
          + "{{Plattform_Datenschutzbeauftragte}}</p>";

  private static final String PRIVACY_EN = "<p><strong>Privacy</strong> &#43; more</p>";

  private static final String PRIVACY_EN_META = "{\"mt\":true,\"src\":\"de\"}";

  @Autowired private WebApplicationContext context;
  @Autowired private JwtAuthConverter jwtAuthConverter;
  @Autowired private JdbcTemplate jdbcTemplate;

  @MockitoBean private ApplicationSettingsService applicationSettingsService;

  @MockitoBean
  private ApplicationSettingsApiControllerFactory applicationSettingsApiControllerFactory;

  @MockitoBean
  private ConsultingTypeServiceApiControllerFactory consultingTypeServiceApiControllerFactory;

  @MockitoBean
  private com.vi.tenantservice.consultingtypeservice.generated.web.ConsultingTypeControllerApi
      consultingTypeControllerApi;

  @MockitoBean private SecurityHeaderSupplier securityHeaderSupplier;
  @MockitoBean private ConsultingTypeService consultingTypeService;
  @MockitoBean private UserAdminService userAdminService;

  private MockMvc mvc;

  @BeforeEach
  void setUp() {
    jdbcTemplate.update("DELETE FROM tenant_legal_text_version");
    mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    when(consultingTypeServiceApiControllerFactory.createControllerApi())
        .thenReturn(consultingTypeControllerApi);
    when(consultingTypeControllerApi.getApiClient())
        .thenReturn(mock(com.vi.tenantservice.consultingtypeservice.generated.ApiClient.class));
    when(securityHeaderSupplier.getCsrfHttpHeaders()).thenReturn(mock(HttpHeaders.class));
    when(securityHeaderSupplier.getKeycloakAndCsrfHttpHeaders())
        .thenReturn(mock(HttpHeaders.class));
  }

  @Test
  void publishingTheImprint_Should_notRecordAPrivacyVersion_When_thePrivacyIsEchoedAsRead()
      throws Exception {
    jdbcTemplate.update(
        "UPDATE tenant SET content_impressum = NULL, content_privacy = NULL WHERE id = ?",
        PLATFORM);
    publish(
        "privacy",
        Map.of("de", PRIVACY_DE, "en", PRIVACY_EN, "en__meta", PRIVACY_EN_META, "fr", ""));
    publish("impressum", Map.of("de", "<p>Impressum v1</p>", "en", "<p>Imprint v1</p>"));
    var privacyBefore = history("PRIVACY");
    assertThat(privacyBefore).hasSize(1);

    publish("impressum", Map.of("de", "<p>Impressum v2</p>", "en", "<p>Imprint v2</p>"));

    assertThat(history("IMPRINT")).hasSize(2);
    assertThat(history("PRIVACY")).isEqualTo(privacyBefore);
  }

  @Test
  void publishingTheImprint_Should_notRecordAPrivacyVersion_When_theStoredPrivacyIsLegacyJson()
      throws Exception {
    // Written before the converter's canonical form (spacing, key order): same wording.
    jdbcTemplate.update(
        "UPDATE tenant SET content_privacy = ? WHERE id = ?",
        "{ \"en\" : \"<p>Privacy</p>\",\n  \"de\" : \"<p>Datenschutz</p>\" }",
        PLATFORM);
    seedOpenVersion(
        "PRIVACY", "{ \"en\" : \"<p>Privacy</p>\",\n  \"de\" : \"<p>Datenschutz</p>\" }");
    var privacyBefore = history("PRIVACY");

    publish("impressum", Map.of("de", "<p>Impressum v2</p>"));

    assertThat(history("PRIVACY")).isEqualTo(privacyBefore);
  }

  @Test
  void publishingTheImprint_Should_notRecordAPrivacyVersion_When_theStoredPrivacyIsLegacyHtml()
      throws Exception {
    // Stored before the sanitiser normalised it: the editor round trip rewrites the markup only.
    jdbcTemplate.update(
        "UPDATE tenant SET content_privacy = ? WHERE id = ?",
        "{\"de\":\"<p>Datenschutz<br></p><p>Kontakt: a@example.org</p>\"}",
        PLATFORM);
    seedOpenVersion("PRIVACY", "{\"de\":\"<p>Datenschutz<br></p><p>Kontakt: a@example.org</p>\"}");
    var privacyBefore = history("PRIVACY");

    publish("impressum", Map.of("de", "<p>Impressum v2</p>"));

    assertThat(history("PRIVACY")).isEqualTo(privacyBefore);
  }

  @Test
  void changingThePrivacy_Should_stillRecordAVersionAndCloseTheOldOne() throws Exception {
    publish("privacy", Map.of("de", "<p>Datenschutz v1</p>"));
    publish("privacy", Map.of("de", "<p>Datenschutz v2</p>"));

    var privacy = history("PRIVACY");
    assertThat(privacy).hasSize(2);
    assertThat(privacy.get(0).get("CONTENT")).isEqualTo("{\"de\":\"<p>Datenschutz v2</p>\"}");
    assertThat(privacy.get(0).get("SUPERSEDED_AT")).isNull();
    assertThat(privacy.get(1).get("SUPERSEDED_AT")).isNotNull();
  }

  /** What the Admin does: a fresh full GET, one legal text replaced, the whole tenant PUT back. */
  private void publish(String field, Map<String, String> text) throws Exception {
    String read =
        mvc.perform(get("/tenantadmin/" + PLATFORM).with(platformAdmin()))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    var body = (ObjectNode) MAPPER.readTree(read);
    ((ObjectNode) body.get("content")).set(field, MAPPER.valueToTree(text));
    mvc.perform(
            put("/tenantadmin/" + PLATFORM)
                .with(platformAdmin())
                .contentType(APPLICATION_JSON)
                .content(MAPPER.writeValueAsString(body)))
        .andExpect(status().isOk());
  }

  private void seedOpenVersion(String kind, String content) {
    jdbcTemplate.update(
        "INSERT INTO tenant_legal_text_version (id, tenant_id, kind, content, published_at)"
            + " VALUES (?, ?, ?, ?, TIMESTAMP '2026-11-01 10:00:00')",
        900_001L,
        PLATFORM,
        kind,
        content);
  }

  private List<Map<String, Object>> history(String kind) {
    return jdbcTemplate.queryForList(
        "SELECT id, content, published_at, superseded_at FROM tenant_legal_text_version"
            + " WHERE tenant_id = ? AND kind = ? ORDER BY id DESC",
        PLATFORM,
        kind);
  }

  private RequestPostProcessor platformAdmin() {
    var realmRoles = new ArrayList<>(List.of("tenant-admin", "default-roles-online-beratung"));
    return jwt()
        .jwt(
            token ->
                token
                    .subject("platform-admin-subject")
                    .claim("username", "platform-admin")
                    .claim("tenantId", String.valueOf(PLATFORM))
                    .claim("realm_access", Map.of("roles", realmRoles)))
        .authorities(token -> jwtAuthConverter.convert(token).getAuthorities());
  }
}
