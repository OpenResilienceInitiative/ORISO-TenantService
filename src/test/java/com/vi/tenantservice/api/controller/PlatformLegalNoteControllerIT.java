package com.vi.tenantservice.api.controller;

import static com.vi.tenantservice.api.authorisation.UserRole.TENANT_ADMIN;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.is;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/** The platform legal note (ORISO-Admin#698): public read, super-admin maintained. */
@SpringBootTest(classes = TenantServiceApplication.class)
@TestPropertySource(properties = "spring.profiles.active=testing")
@AutoConfigureMockMvc(addFilters = false)
@Sql(scripts = {"/database/TenantServiceDatabase.sql", "/database/MultiTenantData.sql"})
class PlatformLegalNoteControllerIT {

  private static final String AUTHORITY_WITHOUT_PERMISSIONS = "technical";
  private static final String ADMIN_RESOURCE = "/tenantadmin/platform-legal-note";
  private static final String PUBLIC_RESOURCE = "/tenant/public/platform/legal-note";

  @Autowired private WebApplicationContext context;

  @Autowired
  private com.vi.tenantservice.api.repository.PlatformLegalNoteRepository
      platformLegalNoteRepository;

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
    platformLegalNoteRepository.deleteAll();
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

  private void put(String body) throws Exception {
    giveAuthorisationServiceReturnProperAuthoritiesForRole(TENANT_ADMIN);
    mockMvc
        .perform(
            MockMvcRequestBuilders.put(ADMIN_RESOURCE)
                .with(
                    authentication(
                        new AuthenticationMockBuilder()
                            .withUserRole(TENANT_ADMIN.getValue())
                            .build()))
                .contentType(APPLICATION_JSON)
                .content(body))
        .andExpect(status().isOk());
  }

  @Test
  void publicNote_Should_beEmpty_When_nothingIsMaintained() throws Exception {
    mockMvc
        .perform(get(PUBLIC_RESOURCE))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.imprint").isEmpty())
        .andExpect(jsonPath("$.dataProtection").isEmpty());
  }

  @Test
  void publicNote_Should_returnTheStoredPlainTextPerLanguage() throws Exception {
    put(
        """
        {"imprint": {"de": "Betrieb: Verein & Co., +49 761\\n\\nZweiter Absatz", "en": "   "},
         "dataProtection": {"de@informal": "<script>alert(1)</script><b>Du</b> bist hier"}}
        """);

    mockMvc
        .perform(get(PUBLIC_RESOURCE))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.imprint.de", is("Betrieb: Verein & Co., +49 761\n\nZweiter Absatz")))
        .andExpect(jsonPath("$.imprint.en").doesNotExist())
        .andExpect(jsonPath("$.dataProtection['de@informal']", is("Du bist hier")));
  }

  @Test
  void update_Should_replaceTheSingleRow() throws Exception {
    put("{\"imprint\": {\"de\": \"alt\"}}");
    put("{\"dataProtection\": {\"de\": \"neu\"}}");

    mockMvc
        .perform(get(PUBLIC_RESOURCE))
        .andExpect(jsonPath("$.imprint").isEmpty())
        .andExpect(jsonPath("$.dataProtection.de", is("neu")));
    assertThat(platformLegalNoteRepository.count()).isEqualTo(1);
  }

  @Test
  void update_Should_beRejected_When_languageKeyOrLengthIsInvalid() throws Exception {
    giveAuthorisationServiceReturnProperAuthoritiesForRole(TENANT_ADMIN);
    for (var body :
        new String[] {
          "{\"imprint\": {\"deutsch\": \"x\"}}",
          "{\"imprint\": {\"de\": \"" + "x".repeat(4001) + "\"}}"
        }) {
      mockMvc
          .perform(
              MockMvcRequestBuilders.put(ADMIN_RESOURCE)
                  .with(
                      authentication(
                          new AuthenticationMockBuilder()
                              .withUserRole(TENANT_ADMIN.getValue())
                              .build()))
                  .contentType(APPLICATION_JSON)
                  .content(body))
          .andExpect(status().isBadRequest());
    }
  }

  @Test
  void adminResource_Should_beForbidden_When_noSuperAdminAuthority() throws Exception {
    var builder = new AuthenticationMockBuilder();
    for (var request :
        new org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder[] {
          get(ADMIN_RESOURCE),
          MockMvcRequestBuilders.put(ADMIN_RESOURCE).contentType(APPLICATION_JSON).content("{}")
        }) {
      mockMvc
          .perform(
              request
                  .with(authentication(builder.withUserRole(AUTHORITY_WITHOUT_PERMISSIONS).build()))
                  .with(
                      user("not important")
                          .authorities((GrantedAuthority) () -> AUTHORITY_WITHOUT_PERMISSIONS)))
          .andExpect(status().isForbidden());
    }
  }
}
