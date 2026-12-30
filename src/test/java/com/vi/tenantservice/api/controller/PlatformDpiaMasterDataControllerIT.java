package com.vi.tenantservice.api.controller;

import static com.vi.tenantservice.api.authorisation.UserRole.TENANT_ADMIN;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.vi.tenantservice.TenantServiceApplication;
import com.vi.tenantservice.api.authorisation.Authority;
import com.vi.tenantservice.api.authorisation.UserRole;
import com.vi.tenantservice.api.config.apiclient.ApplicationSettingsApiControllerFactory;
import com.vi.tenantservice.api.config.apiclient.ConsultingTypeServiceApiControllerFactory;
import com.vi.tenantservice.api.service.consultingtype.ApplicationSettingsService;
import com.vi.tenantservice.api.service.consultingtype.ConsultingTypeService;
import com.vi.tenantservice.api.service.consultingtype.UserAdminService;
import com.vi.tenantservice.api.service.httpheader.SecurityHeaderSupplier;
import com.vi.tenantservice.api.tenant.SubdomainExtractor;
import com.vi.tenantservice.api.tenant.TenantResolverService;
import com.vi.tenantservice.config.security.AuthorisationService;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * Integration tests for the platform-level DPIA operator master data endpoints (ORISO-Admin#735):
 * super-admin maintained singleton via /tenantadmin/dpia, public read-only view via
 * /tenant/public/dpia.
 */
@SpringBootTest(classes = TenantServiceApplication.class)
@TestPropertySource(properties = "spring.profiles.active=testing")
@AutoConfigureMockMvc(addFilters = false)
@Sql(scripts = {"/database/TenantServiceDatabase.sql", "/database/MultiTenantData.sql"})
class PlatformDpiaMasterDataControllerIT {

  private static final String ADMIN_DPIA_RESOURCE = "/tenantadmin/dpia";
  private static final String PUBLIC_DPIA_RESOURCE = "/tenant/public/dpia";
  private static final String AUTHORITY_WITHOUT_PERMISSIONS = "technical";

  private static final String FULL_PAYLOAD =
      """
      {
        "operator": {
          "legalName": "Deutscher Caritasverband e. V.",
          "shortName": "DCV",
          "address": "Karlstrasse 40, 79104 Freiburg",
          "contactEmail": "datenschutz@example.org",
          "contactPhone": "+49 761 200-0",
          "dpoName": "Jane Doe",
          "department": "Online counselling",
          "responsiblePerson": "John Doe"
        },
        "supervisoryAuthority": {
          "legalFramework": "KDG",
          "name": "Diocesan data protection officer",
          "address": "Some Street 1, 50667 Cologne",
          "email": "supervision@example.org"
        },
        "document": {
          "documentDate": "2026-01-29",
          "nextReviewDate": "2027-01-29"
        },
        "keyFigures": {
          "tenants": {"count": 12, "asOfDate": "2026-08-01"},
          "counsellingCentres": {"count": 340, "asOfDate": "2026-08-01"},
          "activeCounsellors": {"count": 1500, "asOfDate": "2026-08-01"},
          "registeredClients": {"count": 52000, "asOfDate": "2026-08-01"}
        }
      }
      """;

  @Autowired private WebApplicationContext context;
  @Autowired private JdbcTemplate jdbcTemplate;

  @Autowired
  private com.vi.tenantservice.api.repository.PlatformDpiaMasterDataRepository
      platformDpiaMasterDataRepository;

  @MockitoBean AuthorisationService authorisationService;
  @MockitoBean ApplicationSettingsService applicationSettingsService;
  @MockitoBean ApplicationSettingsApiControllerFactory applicationSettingsApiControllerFactory;
  @MockitoBean ConsultingTypeServiceApiControllerFactory consultingTypeServiceApiControllerFactory;

  @MockitoBean
  com.vi.tenantservice.consultingtypeservice.generated.web.ConsultingTypeControllerApi
      consultingTypeControllerApi;

  @MockitoBean SecurityHeaderSupplier securityHeaderSupplier;
  @MockitoBean TenantResolverService tenantResolverService;
  @MockitoBean ConsultingTypeService consultingTypeService;
  @MockitoBean UserAdminService userAdminService;
  @MockitoBean SubdomainExtractor subdomainExtractor;

  private MockMvc mockMvc;

  @BeforeEach
  public void setup() {
    // the singleton survives @Sql re-seeding - reset it so tests are order-independent
    platformDpiaMasterDataRepository.deleteAll();
    jdbcTemplate.update("DELETE FROM platform_dpia_section_text");
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    when(consultingTypeServiceApiControllerFactory.createControllerApi())
        .thenReturn(consultingTypeControllerApi);
    when(consultingTypeControllerApi.getApiClient())
        .thenReturn(mock(com.vi.tenantservice.consultingtypeservice.generated.ApiClient.class));
    when(securityHeaderSupplier.getCsrfHttpHeaders()).thenReturn(mock(HttpHeaders.class));
    when(securityHeaderSupplier.getKeycloakAndCsrfHttpHeaders())
        .thenReturn(mock(HttpHeaders.class));
  }

  private void giveAuthorisationServiceReturnProperAuthoritiesForRole(UserRole userRole) {
    when(authorisationService.hasAuthority(Mockito.any()))
        .thenAnswer(
            invocation ->
                Authority.getAuthoritiesByUserRole(userRole).contains(invocation.getArgument(0)));
    if (userRole == UserRole.TENANT_ADMIN) {
      // Every Träger admin holds tenant-admin too; the platform admin is the one from tenant 0.
      when(authorisationService.hasRole(UserRole.TENANT_ADMIN.getValue())).thenReturn(true);
      when(authorisationService.findTenantIdInAccessToken()).thenReturn(Optional.of(0L));
    }
  }

  private void saveFullMasterData() throws Exception {
    AuthenticationMockBuilder builder = new AuthenticationMockBuilder();
    giveAuthorisationServiceReturnProperAuthoritiesForRole(TENANT_ADMIN);
    mockMvc
        .perform(
            put(ADMIN_DPIA_RESOURCE)
                .with(authentication(builder.withUserRole(TENANT_ADMIN.getValue()).build()))
                .contentType(APPLICATION_JSON)
                .content(FULL_PAYLOAD))
        .andExpect(status().isOk());
  }

  @Test
  void updatePlatformDpiaMasterData_Should_persistAndEchoMasterData_When_superAdminAuthority()
      throws Exception {
    AuthenticationMockBuilder builder = new AuthenticationMockBuilder();
    giveAuthorisationServiceReturnProperAuthoritiesForRole(TENANT_ADMIN);
    mockMvc
        .perform(
            put(ADMIN_DPIA_RESOURCE)
                .with(authentication(builder.withUserRole(TENANT_ADMIN.getValue()).build()))
                .contentType(APPLICATION_JSON)
                .content(FULL_PAYLOAD))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.operator.legalName", is("Deutscher Caritasverband e. V.")))
        .andExpect(jsonPath("$.supervisoryAuthority.legalFramework", is("KDG")))
        .andExpect(jsonPath("$.document.nextReviewDate", is("2027-01-29")))
        .andExpect(jsonPath("$.keyFigures.registeredClients.count", is(52000)));

    mockMvc
        .perform(
            get(ADMIN_DPIA_RESOURCE)
                .with(authentication(builder.withUserRole(TENANT_ADMIN.getValue()).build()))
                .contentType(APPLICATION_JSON))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.operator.shortName", is("DCV")))
        .andExpect(jsonPath("$.keyFigures.tenants.asOfDate", is("2026-08-01")));
  }

  @Test
  void updatePlatformDpiaMasterData_Should_overwriteSingleton_When_calledTwice() throws Exception {
    saveFullMasterData();
    Long originalId = platformDpiaMasterDataRepository.findAll().getFirst().getId();
    AuthenticationMockBuilder builder = new AuthenticationMockBuilder();
    mockMvc
        .perform(
            put(ADMIN_DPIA_RESOURCE)
                .with(authentication(builder.withUserRole(TENANT_ADMIN.getValue()).build()))
                .contentType(APPLICATION_JSON)
                .content("{\"operator\": {\"legalName\": \"New operator\"}}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.operator.legalName", is("New operator")));

    mockMvc
        .perform(
            get(ADMIN_DPIA_RESOURCE)
                .with(authentication(builder.withUserRole(TENANT_ADMIN.getValue()).build()))
                .contentType(APPLICATION_JSON))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.operator.legalName", is("New operator")))
        .andExpect(jsonPath("$.operator.shortName").doesNotExist());
    assertThat(platformDpiaMasterDataRepository.findAll())
        .singleElement()
        .satisfies(
            row -> {
              assertThat(row.getId()).isEqualTo(originalId).isEqualTo(1L);
              assertThat(row.getOperatorLegalName()).isEqualTo("New operator");
              assertThat(row.getKeyFigureTenants()).isNull();
            });
  }

  @Test
  void database_Should_rejectSecondMasterDataRow() throws Exception {
    saveFullMasterData();
    assertThatThrownBy(
            () ->
                jdbcTemplate.update(
                    "INSERT INTO platform_dpia_master_data (id, operator_legal_name, update_date) VALUES (999999, 'Second operator', CURRENT_TIMESTAMP)"))
        .isInstanceOf(DataIntegrityViolationException.class);
    assertThat(platformDpiaMasterDataRepository.count()).isEqualTo(1);
  }

  @Test
  void database_Should_rejectNonSingletonIdEvenWhenEmpty() {
    assertThatThrownBy(
            () ->
                jdbcTemplate.update(
                    "INSERT INTO platform_dpia_master_data (id, update_date) VALUES (2, CURRENT_TIMESTAMP)"))
        .isInstanceOf(DataIntegrityViolationException.class);
    assertThat(platformDpiaMasterDataRepository.count()).isZero();
  }

  private ResultActions putAsPlatformAdmin(String body) throws Exception {
    giveAuthorisationServiceReturnProperAuthoritiesForRole(TENANT_ADMIN);
    return mockMvc.perform(
        put(ADMIN_DPIA_RESOURCE)
            .with(
                authentication(
                    new AuthenticationMockBuilder().withUserRole(TENANT_ADMIN.getValue()).build()))
            .contentType(APPLICATION_JSON)
            .content(body));
  }

  private ResultActions getAsPlatformAdmin() throws Exception {
    return mockMvc.perform(
        get(ADMIN_DPIA_RESOURCE)
            .with(
                authentication(
                    new AuthenticationMockBuilder()
                        .withUserRole(TENANT_ADMIN.getValue())
                        .build())));
  }

  private static String sections(String key, String text, String status) {
    return """
        {"sections": [{"section": "%s", "text": "%s", "status": "%s"}]}
        """
        .formatted(key, text, status);
  }

  @Test
  void publishedSection_Should_beReturnedToAdminAndPublic() throws Exception {
    putAsPlatformAdmin(sections("governance", "<p>Board</p>", "PUBLISHED"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.sections[0].section", is("governance")))
        .andExpect(jsonPath("$.sections[0].status", is("PUBLISHED")));

    getAsPlatformAdmin().andExpect(jsonPath("$.sections[0].text", is("<p>Board</p>")));
    mockMvc
        .perform(get(PUBLIC_DPIA_RESOURCE))
        .andExpect(jsonPath("$.sections[0].section", is("governance")))
        .andExpect(jsonPath("$.sections[0].text", is("<p>Board</p>")))
        .andExpect(jsonPath("$.sections[0].status").doesNotExist());
  }

  @Test
  void draft_Should_notBePublic_andShouldNotReplaceThePublishedText() throws Exception {
    putAsPlatformAdmin(sections("governance", "<p>first draft</p>", "DRAFT"))
        .andExpect(jsonPath("$.sections[0].status", is("DRAFT")));
    mockMvc.perform(get(PUBLIC_DPIA_RESOURCE)).andExpect(jsonPath("$.sections").doesNotExist());

    putAsPlatformAdmin(sections("governance", "<p>live</p>", "PUBLISHED"));
    putAsPlatformAdmin(sections("governance", "<p>next</p>", "DRAFT"))
        .andExpect(jsonPath("$.sections[0].text", is("<p>next</p>")))
        .andExpect(jsonPath("$.sections[0].status", is("DRAFT")));

    mockMvc
        .perform(get(PUBLIC_DPIA_RESOURCE))
        .andExpect(jsonPath("$.sections[0].text", is("<p>live</p>")));

    // saving the published text as a draft again leaves nothing pending
    putAsPlatformAdmin(sections("governance", "<p>live</p>", "DRAFT"))
        .andExpect(jsonPath("$.sections[0].status", is("PUBLISHED")));
  }

  @Test
  void publishingBlankText_Should_removeTheSection() throws Exception {
    putAsPlatformAdmin(sections("annexIndex", "<p>Annex</p>", "PUBLISHED"));
    putAsPlatformAdmin(sections("annexIndex", "<p></p>", "DRAFT"));
    mockMvc
        .perform(get(PUBLIC_DPIA_RESOURCE))
        .andExpect(jsonPath("$.sections[0].text", is("<p>Annex</p>")));

    putAsPlatformAdmin(sections("annexIndex", "<p></p>", "PUBLISHED"))
        .andExpect(jsonPath("$.sections", hasSize(0)));
    mockMvc.perform(get(PUBLIC_DPIA_RESOURCE)).andExpect(jsonPath("$.sections").doesNotExist());
  }

  @Test
  void emptySectionList_Should_leaveMasterDataAlone() throws Exception {
    saveFullMasterData();

    putAsPlatformAdmin("{\"sections\":[]}").andExpect(jsonPath("$.operator.shortName", is("DCV")));
    putAsPlatformAdmin("{\"sections\":null}")
        .andExpect(jsonPath("$.operator.shortName", is("DCV")));
  }

  @Test
  void savingOneSection_Should_keepTheOthers() throws Exception {
    putAsPlatformAdmin(sections("governance", "<p>live</p>", "PUBLISHED"));

    putAsPlatformAdmin(sections("annexIndex", "<p>draft</p>", "DRAFT"))
        .andExpect(jsonPath("$.sections", hasSize(2)));
    mockMvc
        .perform(get(PUBLIC_DPIA_RESOURCE))
        .andExpect(jsonPath("$.sections", hasSize(1)))
        .andExpect(jsonPath("$.sections[0].text", is("<p>live</p>")));
  }

  @Test
  void sectionsAndMasterData_Should_notOverwriteEachOther() throws Exception {
    saveFullMasterData();
    putAsPlatformAdmin(sections("escalationChain", "<p>Chain</p>", "PUBLISHED"))
        .andExpect(jsonPath("$.operator.shortName", is("DCV")))
        .andExpect(jsonPath("$.keyFigures.tenants.count", is(12)));

    saveFullMasterData();
    getAsPlatformAdmin()
        .andExpect(jsonPath("$.operator.shortName", is("DCV")))
        .andExpect(jsonPath("$.sections[0].text", is("<p>Chain</p>")));
  }

  @Test
  void sectionText_Should_beSanitizedButKeepFormatting() throws Exception {
    putAsPlatformAdmin(
            sections(
                "identityCheck",
                "<h2>Check</h2><script>alert(1)</script><ul><li onclick='x()'><strong>ID</strong>"
                    + "</li></ul><blockquote><a href='javascript:alert(1)'>bad</a></blockquote>",
                "PUBLISHED"))
        .andExpect(status().isOk());

    mockMvc
        .perform(get(PUBLIC_DPIA_RESOURCE))
        .andExpect(
            jsonPath(
                "$.sections[0].text",
                is(
                    "<h2>Check</h2><ul><li><strong>ID</strong></li></ul>"
                        + "<blockquote>bad</blockquote>")));
  }

  @Test
  void unknownSection_Should_beRejected() throws Exception {
    putAsPlatformAdmin(sections("nope", "<p>x</p>", "PUBLISHED"))
        .andExpect(status().isBadRequest());
  }

  @Test
  void sectionWrite_Should_beForbidden_When_noSuperAdminAuthority() throws Exception {
    mockMvc
        .perform(
            put(ADMIN_DPIA_RESOURCE)
                .with(
                    user("not important")
                        .authorities((GrantedAuthority) () -> AUTHORITY_WITHOUT_PERMISSIONS))
                .contentType(APPLICATION_JSON)
                .content(sections("governance", "<p>x</p>", "PUBLISHED")))
        .andExpect(status().isForbidden());
    mockMvc.perform(get(PUBLIC_DPIA_RESOURCE)).andExpect(jsonPath("$.sections").doesNotExist());
  }

  @Test
  void updatePlatformDpiaMasterData_Should_sanitizeHtmlInFreeTextFields() throws Exception {
    AuthenticationMockBuilder builder = new AuthenticationMockBuilder();
    giveAuthorisationServiceReturnProperAuthoritiesForRole(TENANT_ADMIN);
    mockMvc
        .perform(
            put(ADMIN_DPIA_RESOURCE)
                .with(authentication(builder.withUserRole(TENANT_ADMIN.getValue()).build()))
                .contentType(APPLICATION_JSON)
                .content(
                    "{\"operator\": {\"legalName\": \"<script>alert(1)</script>Legal name\"}}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.operator.legalName", is("Legal name")));
  }

  @Test
  void getPlatformDpiaMasterData_Should_returnForbidden_When_noSuperAdminAuthority()
      throws Exception {
    AuthenticationMockBuilder builder = new AuthenticationMockBuilder();
    mockMvc
        .perform(
            get(ADMIN_DPIA_RESOURCE)
                .with(authentication(builder.withUserRole(AUTHORITY_WITHOUT_PERMISSIONS).build()))
                .with(
                    user("not important")
                        .authorities((GrantedAuthority) () -> AUTHORITY_WITHOUT_PERMISSIONS))
                .contentType(APPLICATION_JSON))
        .andExpect(status().isForbidden());
  }

  @Test
  void updatePlatformDpiaMasterData_Should_returnForbidden_When_noSuperAdminAuthority()
      throws Exception {
    AuthenticationMockBuilder builder = new AuthenticationMockBuilder();
    mockMvc
        .perform(
            put(ADMIN_DPIA_RESOURCE)
                .with(authentication(builder.withUserRole(AUTHORITY_WITHOUT_PERMISSIONS).build()))
                .with(
                    user("not important")
                        .authorities((GrantedAuthority) () -> AUTHORITY_WITHOUT_PERMISSIONS))
                .contentType(APPLICATION_JSON)
                .content(FULL_PAYLOAD))
        .andExpect(status().isForbidden());
  }

  @Test
  void getPlatformDpiaMasterData_Should_returnEmptyGroups_When_nothingStoredYet() throws Exception {
    AuthenticationMockBuilder builder = new AuthenticationMockBuilder();
    giveAuthorisationServiceReturnProperAuthoritiesForRole(TENANT_ADMIN);
    mockMvc
        .perform(
            get(ADMIN_DPIA_RESOURCE)
                .with(authentication(builder.withUserRole(TENANT_ADMIN.getValue()).build()))
                .contentType(APPLICATION_JSON))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.operator").exists())
        .andExpect(jsonPath("$.operator.legalName").doesNotExist())
        // the editor tells a service with free texts from an older one by this key
        .andExpect(jsonPath("$.sections", hasSize(0)));
  }

  @Test
  void getPublicDpiaMasterData_Should_returnMasterDataWithBranding_When_tenantContextResolves()
      throws Exception {
    saveFullMasterData();
    when(tenantResolverService.tryResolve()).thenReturn(Optional.of(2L));

    mockMvc
        .perform(get(PUBLIC_DPIA_RESOURCE).contentType(APPLICATION_JSON))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.operator.legalName", is("Deutscher Caritasverband e. V.")))
        .andExpect(jsonPath("$.supervisoryAuthority.legalFramework", is("KDG")))
        .andExpect(jsonPath("$.keyFigures.activeCounsellors.count", is(1500)))
        .andExpect(jsonPath("$.branding.tenantName").exists())
        .andExpect(jsonPath("$.branding.theming").exists())
        .andExpect(jsonPath("$.branding.theming.logo", is("base64encoded logo")))
        // secrets and non-master-data must never appear on the public endpoint
        .andExpect(jsonPath("$.settings").doesNotExist())
        .andExpect(jsonPath("$.branding.settings").doesNotExist())
        .andExpect(jsonPath("$.branding.smtp").doesNotExist())
        .andExpect(jsonPath("$.licensing").doesNotExist());
  }

  @Test
  void getPublicDpiaMasterData_Should_returnPlatformBranding_When_noTenantContext()
      throws Exception {
    saveFullMasterData();
    when(tenantResolverService.tryResolve()).thenReturn(Optional.empty());

    mockMvc
        .perform(get(PUBLIC_DPIA_RESOURCE).contentType(APPLICATION_JSON))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.operator.legalName", is("Deutscher Caritasverband e. V.")))
        .andExpect(jsonPath("$.branding").exists())
        .andExpect(jsonPath("$.branding.theming.logo", is("base64encoded logo")));
  }

  @Test
  void getPublicBrandingAsset_ShouldServeInheritedPlatformLogoAsHttpImage() throws Exception {
    jdbcTemplate.update(
        "UPDATE tenant SET theming_logo = ? WHERE id = 0", "data:image/png;base64,aWNvbg==");
    when(tenantResolverService.tryResolve()).thenReturn(Optional.of(2L));

    mockMvc
        .perform(get("/tenant/public/branding/logo"))
        .andExpect(status().isOk())
        .andExpect(content().contentType("image/png"))
        .andExpect(content().bytes("icon".getBytes(StandardCharsets.UTF_8)));
  }
}
