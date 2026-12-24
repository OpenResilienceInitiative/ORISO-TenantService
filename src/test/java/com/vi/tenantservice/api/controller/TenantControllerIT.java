package com.vi.tenantservice.api.controller;

import static com.vi.tenantservice.api.authorisation.UserRole.RESTRICTED_AGENCY_ADMIN;
import static com.vi.tenantservice.api.authorisation.UserRole.SINGLE_TENANT_ADMIN;
import static com.vi.tenantservice.api.authorisation.UserRole.TENANT_ADMIN;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.notNullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.google.common.collect.Lists;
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
import com.vi.tenantservice.api.util.MultilingualTenantTestDataBuilder;
import com.vi.tenantservice.config.security.AuthorisationService;
import com.vi.tenantservice.consultingtypeservice.generated.web.model.FullConsultingTypeResponseDTO;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.LongStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.context.jdbc.Sql.ExecutionPhase;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.context.WebApplicationContext;

@SpringBootTest(classes = TenantServiceApplication.class)
@TestPropertySource(properties = "spring.profiles.active=testing")
@AutoConfigureMockMvc(addFilters = false)
@Sql(scripts = {"/database/TenantServiceDatabase.sql", "/database/MultiTenantData.sql"})
class TenantControllerIT {

  private static final String TENANT_RESOURCE = "/tenant";
  private static final String TENANT_ACCESS = TENANT_RESOURCE + "/access";

  private static final String TENANTADMIN_RESOURCE = "/tenantadmin";
  private static final String TENANT_RESOURCE_SLASH = TENANT_RESOURCE + "/";
  private static final String TENANTADMIN_SEARCH = TENANTADMIN_RESOURCE + "/search";
  private static final String TENANTADMIN_RESOURCE_SLASH = TENANTADMIN_RESOURCE + "/";
  private static final String PUBLIC_TENANT_RESOURCE = "/tenant/public/";
  private static final String PUBLIC_TENANT_RESOURCE_BY_ID = "/tenant/public/id/";
  private static final String PUBLIC_TENANT_RESOURCE_BY_IDS = "/tenant/public/ids";
  private static final String PUBLIC_SINGLE_TENANT_RESOURCE = PUBLIC_TENANT_RESOURCE + "single";
  private static final String EXISTING_TENANT = TENANT_RESOURCE_SLASH + "1";

  private static final String EXISTING_TENANT_VIA_ADMIN = TENANTADMIN_RESOURCE_SLASH + "1";
  private static final String EXISTING_PUBLIC_TENANT = PUBLIC_TENANT_RESOURCE_BY_ID + "1";

  private static final String NON_EXISTING_TENANT_VIA_ADMIN = TENANTADMIN_RESOURCE_SLASH + "4";
  private static final String NON_EXISTING_TENANT = TENANT_RESOURCE_SLASH + "4";
  private static final String NON_EXISTING_PUBLIC_TENANT = PUBLIC_TENANT_RESOURCE_BY_ID + "4";
  private static final String AUTHORITY_WITHOUT_PERMISSIONS = "technical";
  private static final String USERNAME = "not important";
  private static final String EXISTING_SUBDOMAIN = "examplesubdomain";
  private static final String SCRIPT_CONTENT = "<script>error</script>";
  private static final int PAGE_SIZE = 3;
  private static final int CONSULTING_TYPE_ID = 2;
  private static final String ACCENT_DARK = "#8B1A2B";
  private static final String ACCENT_LIGHT = "#FFB3C7";
  private static final String SIGNAL_COLOR = "#D93025";

  @Autowired private WebApplicationContext context;

  @Autowired private com.vi.tenantservice.api.repository.TenantRepository tenantRepository;

  @Autowired
  private com.vi.tenantservice.api.repository.TenantPermissionPolicyRepository
      permissionPolicyRepository;

  @Autowired private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

  @Autowired
  private com.vi.tenantservice.api.service.SmtpPasswordEncryptionService
      smtpPasswordEncryptionService;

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

  @MockitoBean
  com.vi.tenantservice.api.service.systememail.TenantSystemMailTransport tenantMailTransport;

  @MockitoBean SubdomainExtractor subdomainExtractor;

  private MockMvc mockMvc;

  @BeforeEach
  public void setup() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    givenSingleTenantAdminCanChangeLegalTexts(true);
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

  MultilingualTenantTestDataBuilder multilingualTenantTestDataBuilder =
      new MultilingualTenantTestDataBuilder();

  @Test
  void createTenant_Should_returnStatusOk_When_calledWithValidTenantCreateParamsAndValidAuthority()
      throws Exception {
    AuthenticationMockBuilder builder = new AuthenticationMockBuilder();
    giveAuthorisationServiceReturnProperAuthoritiesForRole(TENANT_ADMIN);
    mockMvc
        .perform(
            post(TENANTADMIN_RESOURCE)
                .with(authentication(builder.withUserRole(TENANT_ADMIN.getValue()).build()))
                .contentType(APPLICATION_JSON)
                .content(
                    multilingualTenantTestDataBuilder
                        .withName("tenant")
                        .withSubdomain("subdomain")
                        .withLicensing()
                        .jsonify())
                .contentType(APPLICATION_JSON))
        .andExpect(status().isOk())
        .andExpect(jsonPath("id").exists())
        .andExpect(jsonPath("name", is("tenant")))
        .andExpect(jsonPath("subdomain", is("subdomain")))
        .andExpect(jsonPath("settings.featureStatisticsEnabled", is(false)))
        .andExpect(jsonPath("settings.featureTopicsEnabled", is(true)))
        .andExpect(jsonPath("settings.topicsInRegistrationEnabled", is(true)))
        .andExpect(jsonPath("settings.featureDemographicsEnabled", is(false)))
        .andExpect(jsonPath("settings.featureAppointmentsEnabled", is(false)))
        .andExpect(jsonPath("settings.smtpMode", is("PLATFORM")))
        // #251: conversation features come from the untouched platform preset, not the file
        .andExpect(jsonPath("settings.featureGroupChatV2Enabled", is(true)))
        .andExpect(jsonPath("settings.featureMediaUploadEnabled", is(false)))
        .andExpect(jsonPath("settings.featureToolsOICDToken", is("token")))
        .andExpect(jsonPath("settings.activeLanguages", is(Lists.newArrayList("de", "en"))));
  }

  @Test
  void createTenant_Should_returnStatusForbidden_When_calledWithoutTenantAdminAuthority()
      throws Exception {
    AuthenticationMockBuilder builder = new AuthenticationMockBuilder();
    mockMvc
        .perform(
            post(TENANTADMIN_RESOURCE)
                .with(authentication(builder.withUserRole(AUTHORITY_WITHOUT_PERMISSIONS).build()))
                .with(
                    user("not important")
                        .authorities((GrantedAuthority) () -> AUTHORITY_WITHOUT_PERMISSIONS))
                .contentType(APPLICATION_JSON)
                .content(
                    multilingualTenantTestDataBuilder
                        .withId(1L)
                        .withName("tenant")
                        .withSubdomain("subdomain")
                        .withLicensing()
                        .jsonify())
                .contentType(APPLICATION_JSON))
        .andExpect(status().isForbidden());
  }

  @Test
  void createTenant_Should_notCreateTenant_When_SubdomainIsNotUnique() throws Exception {
    AuthenticationMockBuilder builder = new AuthenticationMockBuilder();
    giveAuthorisationServiceReturnProperAuthoritiesForRole(TENANT_ADMIN);
    // given
    mockMvc
        .perform(
            post(TENANTADMIN_RESOURCE)
                .contentType(APPLICATION_JSON)
                .with(authentication(builder.withUserRole(TENANT_ADMIN.getValue()).build()))
                .content(
                    multilingualTenantTestDataBuilder
                        .withName("tenant")
                        .withSubdomain("sub")
                        .withLicensing()
                        .jsonify())
                .contentType(APPLICATION_JSON))
        .andExpect(status().isOk());
    // when
    mockMvc
        .perform(
            post(TENANTADMIN_RESOURCE)
                .contentType(APPLICATION_JSON)
                .with(authentication(builder.withUserRole(TENANT_ADMIN.getValue()).build()))
                .content(
                    multilingualTenantTestDataBuilder
                        .withId(2L)
                        .withName("another tenant")
                        .withSubdomain("sub")
                        .withLicensing()
                        .jsonify())
                .contentType(APPLICATION_JSON))
        .andExpect(status().isConflict())
        .andExpect(header().exists("X-Reason"));
  }

  @Test
  void createTenant_Should_notCreateTenant_When_calledWithTenantDataAndTenantId() throws Exception {
    AuthenticationMockBuilder builder = new AuthenticationMockBuilder();
    giveAuthorisationServiceReturnProperAuthoritiesForRole(TENANT_ADMIN);
    mockMvc
        .perform(
            post(TENANTADMIN_RESOURCE)
                .with(authentication(builder.withUserRole(TENANT_ADMIN.getValue()).build()))
                .contentType(APPLICATION_JSON)
                .content(
                    multilingualTenantTestDataBuilder
                        .withId(1L)
                        .withName("tenant")
                        .withSubdomain("subdomain")
                        .withLicensing()
                        .jsonify())
                .contentType(APPLICATION_JSON))
        .andExpect(status().isConflict());
  }

  @Test
  void
      getMultilingualTenant_Should_returnStatusOk_When_calledWithValidTenantCreateParamsAndValidAuthority()
          throws Exception {
    AuthenticationMockBuilder builder = new AuthenticationMockBuilder();
    Mockito.when(userAdminService.getTenantAdmins(1))
        .thenReturn(
            Lists.newArrayList(
                adminResponseWithMail("admin@admin.com"),
                adminResponseWithMail("admin1@admin.com")));
    when(consultingTypeService.getConsultingTypesByTenantId(1))
        .thenReturn(
            new com.vi.tenantservice.consultingtypeservice.generated.web.model
                    .FullConsultingTypeResponseDTO()
                .languageFormal(true)
                .sendFurtherStepsMessage(true)
                .welcomeMessage(
                    new com.vi.tenantservice.consultingtypeservice.generated.web.model
                            .WelcomeMessageDTO()
                        .welcomeMessageText("welcome")
                        .sendWelcomeMessage(true))
                .isVideoCallAllowed(true));

    giveAuthorisationServiceReturnProperAuthoritiesForRole(TENANT_ADMIN);
    mockMvc
        .perform(
            get(TENANTADMIN_RESOURCE + "/1")
                .with(authentication(builder.withUserRole(TENANT_ADMIN.getValue()).build()))
                .contentType(APPLICATION_JSON)
                .contentType(APPLICATION_JSON))
        .andExpect(status().isOk())
        .andExpect(jsonPath("adminEmails", contains("admin@admin.com", "admin1@admin.com")))
        .andExpect(jsonPath("settings.extendedSettings.isVideoCallAllowed", is(true)))
        .andExpect(jsonPath("settings.extendedSettings.languageFormal", is(true)))
        .andExpect(jsonPath("settings.extendedSettings.sendFurtherStepsMessage", is(true)))
        .andExpect(
            jsonPath("settings.extendedSettings.welcomeMessage.sendWelcomeMessage", is(true)))
        .andExpect(
            jsonPath("settings.extendedSettings.welcomeMessage.welcomeMessageText", is("welcome")))
        .andExpect(
            jsonPath(
                "content.dataProtectionContactTemplate.de.agencyContext.responsibleContact",
                containsString("${name}")))
        .andExpect(
            jsonPath(
                "content.dataProtectionContactTemplate.de.noAgencyContext.responsibleContact",
                notNullValue()))
        .andExpect(
            jsonPath(
                "content.dataProtectionContactTemplate.en.agencyContext.responsibleContact",
                containsString("${name}")))
        .andExpect(
            jsonPath(
                "content.dataProtectionContactTemplate.en.noAgencyContext.responsibleContact",
                notNullValue()));
  }

  private com.vi.tenantservice.useradminservice.generated.web.model.AdminResponseDTO
      adminResponseWithMail(String mail) {
    return new com.vi.tenantservice.useradminservice.generated.web.model.AdminResponseDTO()
        .embedded(
            new com.vi.tenantservice.useradminservice.generated.web.model.AdminDTO().email(mail));
  }

  @Test
  void
      updateTenant_Should_returnStatusOk_When_calledWithValidTenantCreateParamsAndTenantAdminAuthority()
          throws Exception {
    when(authorisationService.hasRole("tenant-admin")).thenReturn(true);
    AuthenticationMockBuilder builder = new AuthenticationMockBuilder();
    giveAuthorisationServiceReturnProperAuthoritiesForRole(TENANT_ADMIN);
    when(consultingTypeService.getConsultingTypesByTenantId(1))
        .thenReturn(
            new com.vi.tenantservice.consultingtypeservice.generated.web.model
                    .FullConsultingTypeResponseDTO()
                .id(CONSULTING_TYPE_ID)
                .isVideoCallAllowed(true)
                .languageFormal(true));
    MvcResult mvcResult =
        mockMvc
            .perform(
                put("/tenantadmin/1")
                    .with(authentication(builder.withUserRole(TENANT_ADMIN.getValue()).build()))
                    .contentType(APPLICATION_JSON)
                    .content(
                        multilingualTenantTestDataBuilder
                            .withId(1L)
                            .withName("tenant")
                            .withSubdomain("changed-subdomain")
                            .withSettingActiveLanguages(Lists.newArrayList("fr", "pl"))
                            .withLicensing()
                            .jsonify())
                    .contentType(APPLICATION_JSON))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.subdomain").value("changed-subdomain"))
            .andExpect(jsonPath("$.settings.topicsInRegistrationEnabled").value("true"))
            .andExpect(jsonPath("$.settings.activeLanguages").value(Lists.newArrayList("fr", "pl")))
            .andReturn();
  }

  @ParameterizedTest(name = "PATCH response body present: {0}")
  @ValueSource(booleans = {true, false})
  void updateTenantShouldUseConfirmedConsultingTypeSettingsInResponse(boolean hasPatchBody)
      throws Exception {
    var requestedName = "Settings transaction fixture";
    var currentCtsSettings =
        new FullConsultingTypeResponseDTO().id(CONSULTING_TYPE_ID).languageFormal(false);
    var savedCtsSettings =
        new FullConsultingTypeResponseDTO()
            .id(CONSULTING_TYPE_ID)
            .languageFormal(true)
            .isVideoCallAllowed(true)
            .sendFurtherStepsMessage(true);
    giveAuthorisationServiceReturnProperAuthoritiesForRole(TENANT_ADMIN);
    var ctsRead = when(consultingTypeService.getConsultingTypesByTenantId(1));
    if (hasPatchBody) {
      ctsRead
          .thenReturn(currentCtsSettings)
          .thenThrow(new ResourceAccessException("Synthetic CTS read failed after PATCH"));
    } else {
      ctsRead.thenReturn(currentCtsSettings, savedCtsSettings);
    }
    when(consultingTypeService.patchConsultingType(eq(1), eq(CONSULTING_TYPE_ID), any(), any()))
        .thenAnswer(
            call -> {
              assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
              assertThat(tenantRepository.findById(1L).orElseThrow().getName())
                  .isEqualTo(requestedName);
              return hasPatchBody ? savedCtsSettings : null;
            });
    var request =
        multilingualTenantTestDataBuilder
            .tenantDTO()
            .withId(1L)
            .withName(requestedName)
            .withSubdomain("happylife")
            .withLicensing(5)
            .withSettings();
    request
        .build()
        .getSettings()
        .setExtendedSettings(
            new com.vi.tenantservice.api.model.ConsultingTypePatchDTO().languageFormal(true));
    var actor = new AuthenticationMockBuilder().withUserRole(TENANT_ADMIN.getValue()).build();

    mockMvc
        .perform(
            put(EXISTING_TENANT_VIA_ADMIN)
                .with(authentication(actor))
                .contentType(APPLICATION_JSON)
                .content(request.jsonify()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.settings.extendedSettings.languageFormal").value(true))
        .andExpect(jsonPath("$.settings.extendedSettings.isVideoCallAllowed").value(true))
        .andExpect(jsonPath("$.settings.extendedSettings.sendFurtherStepsMessage").value(true));

    assertThat(jdbcTemplate.queryForObject("SELECT name FROM tenant WHERE id = 1", String.class))
        .isEqualTo(requestedName);
    verify(consultingTypeService)
        .patchConsultingType(
            eq(1),
            eq(CONSULTING_TYPE_ID),
            argThat(patch -> patch != null && Boolean.TRUE.equals(patch.getLanguageFormal())),
            any());
    verify(consultingTypeService, times(hasPatchBody ? 1 : 2)).getConsultingTypesByTenantId(1);
  }

  @Test
  void
      updateTenant_Should_returnStatusOk_When_calledWithValidTenantCreateParamsAndSingleTenantAdminAuthority()
          throws Exception {

    when(authorisationService.findTenantIdInAccessToken()).thenReturn(Optional.of(1L));
    when(authorisationService.hasRole(SINGLE_TENANT_ADMIN.getValue())).thenReturn(true);
    AuthenticationMockBuilder builder = new AuthenticationMockBuilder();
    when(consultingTypeService.getConsultingTypesByTenantId(1))
        .thenReturn(
            new com.vi.tenantservice.consultingtypeservice.generated.web.model
                    .FullConsultingTypeResponseDTO()
                .id(CONSULTING_TYPE_ID)
                .isVideoCallAllowed(true)
                .languageFormal(true));
    mockMvc
        .perform(
            put(EXISTING_TENANT_VIA_ADMIN)
                .with(authentication(builder.withUserRole(SINGLE_TENANT_ADMIN.getValue()).build()))
                .contentType(APPLICATION_JSON)
                .content(
                    multilingualTenantTestDataBuilder
                        .withId(1L)
                        .withName("tenant")
                        .withLicensing(5)
                        .withSubdomain("happylife")
                        .withSettingTopicsInRegistrationEnabled(true)
                        .withTranslatedImpressum("de", "new impressum")
                        .jsonify())
                .contentType(APPLICATION_JSON))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.subdomain").value("happylife"))
        .andExpect(jsonPath("$.settings.topicsInRegistrationEnabled").value("true"))
        .andExpect(jsonPath("$.content.impressum['de']").value("new impressum"))
        .andExpect(jsonPath("$.settings.featureToolsEnabled").value("true"));

    // ORISO-Admin#270: the publish through the ordinary tenant update is in the history.
    assertThat(
            jdbcTemplate.queryForList(
                "SELECT content FROM tenant_legal_text_version WHERE tenant_id = 1"
                    + " AND kind = 'IMPRINT' AND superseded_at IS NULL",
                String.class))
        .singleElement()
        .asString()
        .contains("new impressum");
  }

  @Test
  void onePermissionLookupCoversAllLegalDocumentsInMultiDomainMode() throws Exception {
    when(authorisationService.findTenantIdInAccessToken()).thenReturn(Optional.of(1L));
    when(authorisationService.hasRole(SINGLE_TENANT_ADMIN.getValue())).thenReturn(true);
    var admin =
        new AuthenticationMockBuilder().withUserRole(SINGLE_TENANT_ADMIN.getValue()).build();
    var request =
        multilingualTenantTestDataBuilder
            .tenantDTO()
            .withLicensing(5)
            .withSubdomain("happylife")
            .withTranslatedImpressum("de", "New imprint");
    request.build().getContent().setPrivacy(java.util.Map.of("de", "New privacy"));
    request.build().getContent().setTermsAndConditions(java.util.Map.of("de", "New terms"));

    mockMvc
        .perform(
            put(EXISTING_TENANT_VIA_ADMIN)
                .with(authentication(admin))
                .contentType(APPLICATION_JSON)
                .content(request.jsonify()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.subdomain").value("happylife"))
        .andExpect(jsonPath("$.content.impressum.de").value("New imprint"))
        .andExpect(jsonPath("$.content.privacy.de").value("New privacy"))
        .andExpect(jsonPath("$.content.termsAndConditions.de").value("New terms"));
    verify(applicationSettingsService).getApplicationSettings();
  }

  @Test
  void
      updateTenant_Should_returnStatusForbidden_When_attemptToChangeLegalTextBySingleTenantAdminIfItsDisallowed()
          throws Exception {

    givenSingleTenantAdminCanChangeLegalTexts(false);

    when(authorisationService.findTenantIdInAccessToken()).thenReturn(Optional.of(1L));
    when(authorisationService.hasRole(SINGLE_TENANT_ADMIN.getValue())).thenReturn(true);
    AuthenticationMockBuilder builder = new AuthenticationMockBuilder();
    mockMvc
        .perform(
            put(EXISTING_TENANT_VIA_ADMIN)
                .with(authentication(builder.withUserRole(SINGLE_TENANT_ADMIN.getValue()).build()))
                .contentType(APPLICATION_JSON)
                .content(
                    multilingualTenantTestDataBuilder
                        .withId(1L)
                        .withName("tenant")
                        .withLicensing(5)
                        .withSubdomain("happylife")
                        .withSettingTopicsInRegistrationEnabled(true)
                        .withTranslatedImpressum("de", "new impressum")
                        .jsonify())
                .contentType(APPLICATION_JSON))
        .andExpect(status().isForbidden());
  }

  private void givenSingleTenantAdminCanChangeLegalTexts(boolean value) {
    com.vi.tenantservice.applicationsettingsservice.generated.web.model.ApplicationSettingsDTO
        settingsDTO =
            new com.vi.tenantservice.applicationsettingsservice.generated.web.model
                .ApplicationSettingsDTO();
    settingsDTO.setLegalContentChangesBySingleTenantAdminsAllowed(
        new com.vi.tenantservice.applicationsettingsservice.generated.web.model.FeatureToggleDTO()
            .value(value));
    when(applicationSettingsService.getApplicationSettings()).thenReturn(settingsDTO);
  }

  @Test
  void
      updateTenant_Should_returnStatusForbidden_When_calledWithValidTenantUpdateParamsAndNoAuthorityToModifyTenant()
          throws Exception {
    AuthenticationMockBuilder builder = new AuthenticationMockBuilder();
    mockMvc
        .perform(
            put(EXISTING_TENANT_VIA_ADMIN)
                .with(authentication(builder.withUserRole("not-a-valid-admin").build()))
                .contentType(APPLICATION_JSON)
                .content(
                    multilingualTenantTestDataBuilder
                        .withId(1L)
                        .withName("tenant")
                        .withSubdomain("changed subdomain")
                        .withLicensing()
                        .jsonify())
                .contentType(APPLICATION_JSON))
        .andExpect(status().isForbidden());
  }

  @Test
  void updateTenant_Should_returnStatusNotFound_When_UpdateAttemptForNonExistingTenant()
      throws Exception {
    AuthenticationMockBuilder builder = new AuthenticationMockBuilder();
    giveAuthorisationServiceReturnProperAuthoritiesForRole(TENANT_ADMIN);
    mockMvc
        .perform(
            put(NON_EXISTING_TENANT_VIA_ADMIN)
                .with(authentication(builder.withUserRole(TENANT_ADMIN.getValue()).build()))
                .content(
                    multilingualTenantTestDataBuilder
                        .withId(1L)
                        .withName("tenant")
                        .withSubdomain("changed subdomain")
                        .withLicensing()
                        .jsonify())
                .contentType(APPLICATION_JSON))
        .andExpect(status().isNotFound());
  }

  @Test
  void updateTenant_Should_roundTripBothAccents_When_calledWithTenantAdminAuthority()
      throws Exception {
    when(authorisationService.hasRole("tenant-admin")).thenReturn(true);
    AuthenticationMockBuilder builder = new AuthenticationMockBuilder();
    giveAuthorisationServiceReturnProperAuthoritiesForRole(TENANT_ADMIN);

    mockMvc
        .perform(
            put(EXISTING_TENANT_VIA_ADMIN)
                .with(authentication(builder.withUserRole(TENANT_ADMIN.getValue()).build()))
                .contentType(APPLICATION_JSON)
                .content(
                    multilingualTenantTestDataBuilder
                        .withId(1L)
                        .withName("tenant")
                        .withSubdomain("accentsubdomain")
                        .withThemingAccents(ACCENT_DARK, ACCENT_LIGHT, SIGNAL_COLOR)
                        .withLicensing()
                        .jsonify()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.theming.primaryColor").value(ACCENT_DARK))
        .andExpect(jsonPath("$.theming.accent").value(ACCENT_LIGHT))
        .andExpect(jsonPath("$.theming.signal").value(SIGNAL_COLOR));

    mockMvc
        .perform(
            get(EXISTING_TENANT_VIA_ADMIN)
                .with(authentication(builder.withUserRole(TENANT_ADMIN.getValue()).build()))
                .contentType(APPLICATION_JSON))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.theming.primaryColor").value(ACCENT_DARK))
        .andExpect(jsonPath("$.theming.accent").value(ACCENT_LIGHT))
        .andExpect(jsonPath("$.theming.signal").value(SIGNAL_COLOR));
  }

  @Test
  void getRestrictedTenantData_Should_exposeBothAccents_When_lightAccentWasSaved()
      throws Exception {
    when(authorisationService.hasRole("tenant-admin")).thenReturn(true);
    AuthenticationMockBuilder builder = new AuthenticationMockBuilder();
    giveAuthorisationServiceReturnProperAuthoritiesForRole(TENANT_ADMIN);

    mockMvc
        .perform(
            put(EXISTING_TENANT_VIA_ADMIN)
                .with(authentication(builder.withUserRole(TENANT_ADMIN.getValue()).build()))
                .contentType(APPLICATION_JSON)
                .content(
                    multilingualTenantTestDataBuilder
                        .withId(1L)
                        .withName("tenant")
                        .withSubdomain("accentsubdomain")
                        .withThemingAccents(ACCENT_DARK, ACCENT_LIGHT, SIGNAL_COLOR)
                        .withLicensing()
                        .jsonify()))
        .andExpect(status().isOk());

    // the mail renderer and every other public consumer read the pair from this endpoint
    mockMvc
        .perform(get(EXISTING_PUBLIC_TENANT).contentType(APPLICATION_JSON))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.theming.primaryColor").value(ACCENT_DARK))
        .andExpect(jsonPath("$.theming.accent").value(ACCENT_LIGHT))
        .andExpect(jsonPath("$.theming.signal").value(SIGNAL_COLOR));
  }

  @Test
  void getTenant_Should_returnSettings() throws Exception {
    var builder = new AuthenticationMockBuilder();
    giveAuthorisationServiceReturnProperAuthoritiesForRole(TENANT_ADMIN);
    mockMvc
        .perform(
            get(EXISTING_TENANT)
                .with(authentication(builder.withUserRole(TENANT_ADMIN.getValue()).build()))
                .contentType(APPLICATION_JSON))
        .andExpect(status().isOk())
        .andExpect(jsonPath("settings.featureStatisticsEnabled", is(true)))
        .andExpect(jsonPath("settings.featureTopicsEnabled", is(true)))
        .andExpect(jsonPath("settings.topicsInRegistrationEnabled", is(true)))
        .andExpect(jsonPath("settings.featureDemographicsEnabled", is(true)))
        .andExpect(jsonPath("settings.featureAppointmentsEnabled", is(true)))
        .andExpect(jsonPath("settings.featureGroupChatV2Enabled", is(true)))
        .andExpect(jsonPath("settings.featureMediaUploadEnabled", is(true)))
        .andExpect(jsonPath("settings.activeLanguages", is(Lists.newArrayList("de"))));
  }

  @Test
  void getPublicTenant_Should_fallBackToGroupChatV2_When_formatFlagsWereNeverStored()
      throws Exception {
    // tenant 1 is seeded with featureGroupChatV2Enabled=true and no format flags (#250)
    mockMvc
        .perform(get(EXISTING_PUBLIC_TENANT).contentType(APPLICATION_JSON))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.settings.featureInternalGroupChatEnabled", is(true)))
        .andExpect(jsonPath("$.settings.featureSelfHelpGroupsEnabled", is(true)));
  }

  @Test
  void getPublicTenant_Should_fallBackToDisabledGroupChatV2_When_formatFlagsAreOmitted()
      throws Exception {
    putTenant1AsTenantAdmin(
            multilingualTenantTestDataBuilder
                .tenantDTO()
                .withSettings()
                .withGroupChatFormats(false, null, null)
                .jsonify())
        .andExpect(status().isOk());

    mockMvc
        .perform(get(EXISTING_PUBLIC_TENANT).contentType(APPLICATION_JSON))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.settings.featureGroupChatV2Enabled", is(false)))
        .andExpect(jsonPath("$.settings.featureInternalGroupChatEnabled", is(false)))
        .andExpect(jsonPath("$.settings.featureSelfHelpGroupsEnabled", is(false)));
  }

  @Test
  void updateTenant_Should_letSingleTenantAdminSwitchGroupChatFormats() throws Exception {
    when(authorisationService.findTenantIdInAccessToken()).thenReturn(Optional.of(1L));
    when(authorisationService.hasRole(SINGLE_TENANT_ADMIN.getValue())).thenReturn(true);
    when(consultingTypeService.getConsultingTypesByTenantId(1))
        .thenReturn(
            new com.vi.tenantservice.consultingtypeservice.generated.web.model
                    .FullConsultingTypeResponseDTO()
                .id(CONSULTING_TYPE_ID)
                .isVideoCallAllowed(true)
                .languageFormal(true));
    mockMvc
        .perform(
            put(EXISTING_TENANT_VIA_ADMIN)
                .with(
                    authentication(
                        new AuthenticationMockBuilder()
                            .withUserRole(SINGLE_TENANT_ADMIN.getValue())
                            .build()))
                .contentType(APPLICATION_JSON)
                .content(
                    multilingualTenantTestDataBuilder
                        .withId(1L)
                        .withName("tenant")
                        .withLicensing(5)
                        .withSubdomain("happylife")
                        .withSettingTopicsInRegistrationEnabled(true)
                        .withGroupChatFormats(true, true, false)
                        .jsonify()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.settings.featureInternalGroupChatEnabled", is(true)))
        .andExpect(jsonPath("$.settings.featureSelfHelpGroupsEnabled", is(false)));
  }

  @Test
  void updateTenant_Should_storeGroupChatFormatsSeparately() throws Exception {
    putTenant1AsTenantAdmin(
            multilingualTenantTestDataBuilder
                .tenantDTO()
                .withSettings()
                .withGroupChatFormats(true, false, true)
                .jsonify())
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.settings.featureInternalGroupChatEnabled", is(false)))
        .andExpect(jsonPath("$.settings.featureSelfHelpGroupsEnabled", is(true)));

    mockMvc
        .perform(get(EXISTING_PUBLIC_TENANT).contentType(APPLICATION_JSON))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.settings.featureGroupChatV2Enabled", is(true)))
        .andExpect(jsonPath("$.settings.featureInternalGroupChatEnabled", is(false)))
        .andExpect(jsonPath("$.settings.featureSelfHelpGroupsEnabled", is(true)));
  }

  @Test
  void updateTenant_Should_keepStoredGroupChatFormatFlags_When_updateOmitsThem() throws Exception {
    // Store an explicit override where the split flags diverge from the master switch:
    // internal group chats OFF while conversation circles ON, both under group chat v2 ON.
    putTenant1AsTenantAdmin(
            multilingualTenantTestDataBuilder
                .tenantDTO()
                .withGroupChatFormats(true, false, true)
                .jsonify())
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.settings.featureInternalGroupChatEnabled", is(false)))
        .andExpect(jsonPath("$.settings.featureSelfHelpGroupsEnabled", is(true)));

    // An unrelated update carries the master switch but omits both split flags (null = left out of
    // the request). Without preservation the settings full-replace would blank them and
    // applyDefaults() would re-derive both from featureGroupChatV2Enabled (true), flipping the
    // stored internal=false back to true.
    putTenant1AsTenantAdmin(
            multilingualTenantTestDataBuilder
                .tenantDTO()
                .withGroupChatFormats(true, null, null)
                .jsonify())
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.settings.featureInternalGroupChatEnabled", is(false)))
        .andExpect(jsonPath("$.settings.featureSelfHelpGroupsEnabled", is(true)));

    mockMvc
        .perform(get(EXISTING_PUBLIC_TENANT).contentType(APPLICATION_JSON))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.settings.featureGroupChatV2Enabled", is(true)))
        .andExpect(jsonPath("$.settings.featureInternalGroupChatEnabled", is(false)))
        .andExpect(jsonPath("$.settings.featureSelfHelpGroupsEnabled", is(true)));
  }

  @Test
  void updateTenant_Should_keepStoredDirectInviteFlags_When_updateOmitsThem() throws Exception {
    // TS#331: store direct links off for audio and video.
    putTenant1AsTenantAdmin(
            multilingualTenantTestDataBuilder
                .tenantDTO()
                .withDirectInvites(true, false, false)
                .jsonify())
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.settings.featureDirectInviteAudioEnabled", is(false)))
        .andExpect(jsonPath("$.settings.featureDirectInviteVideoEnabled", is(false)));

    // An older client saves the Träger without the keys at all; the stored values must survive.
    var request =
        (com.fasterxml.jackson.databind.node.ObjectNode)
            new com.fasterxml.jackson.databind.ObjectMapper()
                .readTree(multilingualTenantTestDataBuilder.tenantDTO().withSettings().jsonify());
    var settings = (com.fasterxml.jackson.databind.node.ObjectNode) request.get("settings");
    settings.remove(
        java.util.List.of(
            "featureDirectInviteChatEnabled",
            "featureDirectInviteAudioEnabled",
            "featureDirectInviteVideoEnabled"));
    putTenant1AsTenantAdmin(request.toString())
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.settings.featureDirectInviteAudioEnabled", is(false)))
        .andExpect(jsonPath("$.settings.featureDirectInviteVideoEnabled", is(false)));

    mockMvc
        .perform(get(EXISTING_PUBLIC_TENANT).contentType(APPLICATION_JSON))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.settings.featureDirectInviteChatEnabled", is(true)))
        .andExpect(jsonPath("$.settings.featureDirectInviteAudioEnabled", is(false)))
        .andExpect(jsonPath("$.settings.featureDirectInviteVideoEnabled", is(false)));

    // An explicit value still overrides the stored one; the omitted video keeps its stored false.
    putTenant1AsTenantAdmin(
            multilingualTenantTestDataBuilder
                .tenantDTO()
                .withDirectInvites(null, true, null)
                .jsonify())
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.settings.featureDirectInviteAudioEnabled", is(true)))
        .andExpect(jsonPath("$.settings.featureDirectInviteVideoEnabled", is(false)));

    mockMvc
        .perform(get(EXISTING_PUBLIC_TENANT).contentType(APPLICATION_JSON))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.settings.featureDirectInviteAudioEnabled", is(true)))
        .andExpect(jsonPath("$.settings.featureDirectInviteVideoEnabled", is(false)));
  }

  @Test
  void updateTenant_Should_keepStoredAgencyLinkLabelOptOut_When_updateOmitsIt() throws Exception {
    var mapper = new com.fasterxml.jackson.databind.ObjectMapper();
    var request =
        (com.fasterxml.jackson.databind.node.ObjectNode)
            mapper.readTree(multilingualTenantTestDataBuilder.tenantDTO().withSettings().jsonify());
    var settings = (com.fasterxml.jackson.databind.node.ObjectNode) request.get("settings");

    settings.put("featureAgencyLinkLabelEnabled", false);
    putTenant1AsTenantAdmin(request.toString())
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.settings.featureAgencyLinkLabelEnabled", is(false)));

    settings.remove("featureAgencyLinkLabelEnabled");
    putTenant1AsTenantAdmin(request.toString())
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.settings.featureAgencyLinkLabelEnabled", is(false)));

    settings.put("featureAgencyLinkLabelEnabled", true);
    putTenant1AsTenantAdmin(request.toString())
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.settings.featureAgencyLinkLabelEnabled", is(true)));
  }

  @Test
  void multipleSupervisorOptInSurvivesOlderClientUpdateUntilExplicitlyDisabled() throws Exception {
    var mapper = new com.fasterxml.jackson.databind.ObjectMapper();
    var request =
        (com.fasterxml.jackson.databind.node.ObjectNode)
            mapper.readTree(multilingualTenantTestDataBuilder.tenantDTO().withSettings().jsonify());
    var settings = (com.fasterxml.jackson.databind.node.ObjectNode) request.get("settings");
    String field = "featureMultipleSupervisorsEnabled";
    settings.put(field, true);
    putTenant1AsTenantAdmin(request.toString()).andExpect(status().isOk());
    settings.remove(field);
    putTenant1AsTenantAdmin(request.toString()).andExpect(status().isOk());
    org.assertj.core.api.Assertions.assertThat(
            mapper
                .readTree(tenantRepository.findById(1L).orElseThrow().getSettings())
                .path(field)
                .asBoolean())
        .isTrue();
    settings.put(field, false);
    putTenant1AsTenantAdmin(request.toString()).andExpect(status().isOk());
    org.assertj.core.api.Assertions.assertThat(
            mapper
                .readTree(tenantRepository.findById(1L).orElseThrow().getSettings())
                .path(field)
                .asBoolean())
        .isFalse();
  }

  @Test
  void collectionOptOutSurvivesAnOlderClientUpdateAndAgreesWithPublicPolicies() throws Exception {
    var mapper = new com.fasterxml.jackson.databind.ObjectMapper();
    var keys =
        java.util.List.of(
            "featureAskerEmailCollectionAgencyCounsellingEnabled",
            "featureDisplayNameEditableAgencyCounsellingEnabled",
            "featureDisplayNameEditableLiveChatEnabled",
            "featureDisplayNameEditableSelfHelpEnabled",
            "featureAskerEmailCollectionSelfHelpEnabled");
    var first =
        (com.fasterxml.jackson.databind.node.ObjectNode)
            mapper.readTree(multilingualTenantTestDataBuilder.tenantDTO().withSettings().jsonify());
    var firstSettings = (com.fasterxml.jackson.databind.node.ObjectNode) first.get("settings");
    keys.forEach(key -> firstSettings.put(key, false));
    putTenant1AsTenantAdmin(first.toString()).andExpect(status().isOk());

    // A writable raw opt-out must agree with the canonical map before any later update.
    var before =
        mockMvc
            .perform(get(EXISTING_PUBLIC_TENANT).contentType(APPLICATION_JSON))
            .andExpect(status().isOk())
            .andReturn();
    var publicBefore = mapper.readTree(before.getResponse().getContentAsString());
    for (String key : keys) {
      org.assertj.core.api.Assertions.assertThat(publicBefore.path("permissionPolicies").has(key))
          .isTrue();
      org.assertj.core.api.Assertions.assertThat(
              publicBefore.path("settings").path(key).asBoolean())
          .isFalse();
      org.assertj.core.api.Assertions.assertThat(
              publicBefore.path("permissionPolicies").path(key).path("value").asBoolean())
          .isFalse();
    }

    var older =
        (com.fasterxml.jackson.databind.node.ObjectNode)
            mapper.readTree(multilingualTenantTestDataBuilder.tenantDTO().withSettings().jsonify());
    var olderSettings = (com.fasterxml.jackson.databind.node.ObjectNode) older.get("settings");
    olderSettings.remove(keys);
    olderSettings.put("featureAskerEmailEnabled", false);
    putTenant1AsTenantAdmin(older.toString()).andExpect(status().isOk());
    var stored = mapper.readTree(tenantRepository.findById(1L).orElseThrow().getSettings());
    for (String key : keys)
      org.assertj.core.api.Assertions.assertThat(stored.path(key).asBoolean()).isFalse();
  }

  @Test
  void olderClientKeepsStoredLiveChatTypingChoiceUntilAnExplicitChange() throws Exception {
    var mapper = new com.fasterxml.jackson.databind.ObjectMapper();
    var key = "featureDisplayNameEditableLiveChatEnabled";
    var request =
        mapper.readTree(multilingualTenantTestDataBuilder.tenantDTO().withSettings().jsonify());
    var settings = (com.fasterxml.jackson.databind.node.ObjectNode) request.get("settings");
    settings.put(key, true);
    putTenant1AsTenantAdmin(request.toString()).andExpect(status().isOk());

    // Inspect storage. The effective value returned to guests also depends on the platform policy.
    settings.remove(key);
    settings.put("featureAskerEmailEnabled", false);
    putTenant1AsTenantAdmin(request.toString()).andExpect(status().isOk());
    var saved = mapper.readTree(storedSettingsOfTenant1());
    assertThat(saved.path(key)).isEqualTo(mapper.getNodeFactory().booleanNode(true));
    assertThat(saved.path("featureAskerEmailEnabled"))
        .isEqualTo(mapper.getNodeFactory().booleanNode(false));

    settings.put(key, false);
    putTenant1AsTenantAdmin(request.toString()).andExpect(status().isOk());
    assertThat(mapper.readTree(storedSettingsOfTenant1()).path(key))
        .isEqualTo(mapper.getNodeFactory().booleanNode(false));
  }

  @Test
  void olderClientDoesNotReplaceStoredCollectionOptOutsWithDefaults() throws Exception {
    var mapper = new com.fasterxml.jackson.databind.ObjectMapper();
    var keys =
        java.util.List.of(
            "featureAskerEmailCollectionAgencyCounsellingEnabled",
            "featureDisplayNameEditableAgencyCounsellingEnabled",
            "featureDisplayNameEditableLiveChatEnabled",
            "featureDisplayNameEditableSelfHelpEnabled",
            "featureAskerEmailCollectionSelfHelpEnabled");
    var first =
        (com.fasterxml.jackson.databind.node.ObjectNode)
            mapper.readTree(multilingualTenantTestDataBuilder.tenantDTO().withSettings().jsonify());
    var settings = (com.fasterxml.jackson.databind.node.ObjectNode) first.get("settings");
    keys.forEach(key -> settings.put(key, false));
    putTenant1AsTenantAdmin(first.toString()).andExpect(status().isOk());
    settings.remove(keys);
    settings.put("featureAskerEmailEnabled", false);
    putTenant1AsTenantAdmin(first.toString()).andExpect(status().isOk());
    var stored = mapper.readTree(tenantRepository.findById(1L).orElseThrow().getSettings());
    for (String key : keys) {
      org.assertj.core.api.Assertions.assertThat(stored.path(key).isBoolean()).isTrue();
      org.assertj.core.api.Assertions.assertThat(stored.path(key).asBoolean()).isFalse();
    }
    // An explicit ON is still writable; the omitted other choices keep their stored OFF.
    settings.put(keys.get(0), true);
    putTenant1AsTenantAdmin(first.toString()).andExpect(status().isOk());
    var after = mapper.readTree(tenantRepository.findById(1L).orElseThrow().getSettings());
    org.assertj.core.api.Assertions.assertThat(after.path(keys.get(0)).asBoolean()).isTrue();
    org.assertj.core.api.Assertions.assertThat(after.path(keys.get(1)).asBoolean()).isFalse();
    org.assertj.core.api.Assertions.assertThat(after.path(keys.get(2)).asBoolean()).isFalse();
  }

  @Test
  void updateTenant_Should_keepStoredGuestAccountModes_When_updateOmitsThem() throws Exception {
    // UserService#1662: the Träger offers no permanent guest accounts for video.
    putTenant1AsTenantAdmin(
            multilingualTenantTestDataBuilder
                .tenantDTO()
                .withVideoGuestAccountModes(true, true, false)
                .jsonify())
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.settings.featureGuestAccountPermanentVideoEnabled", is(false)));

    // An older client saves the Träger without the fields; the stored false must survive.
    putTenant1AsTenantAdmin(
            multilingualTenantTestDataBuilder
                .tenantDTO()
                .withVideoGuestAccountModes(null, null, null)
                .jsonify())
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.settings.featureGuestAccountPermanentVideoEnabled", is(false)));

    mockMvc
        .perform(get(EXISTING_PUBLIC_TENANT).contentType(APPLICATION_JSON))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.settings.featureGuestAccountTemporaryVideoEnabled", is(true)))
        .andExpect(jsonPath("$.settings.featureGuestAccountGuestChoosesVideoEnabled", is(true)))
        .andExpect(jsonPath("$.settings.featureGuestAccountPermanentVideoEnabled", is(false)))
        .andExpect(jsonPath("$.settings.featureGuestAccountPermanentChatEnabled", is(true)));

    // An explicit value still overrides the stored one.
    putTenant1AsTenantAdmin(
            multilingualTenantTestDataBuilder
                .tenantDTO()
                .withVideoGuestAccountModes(null, null, true)
                .jsonify())
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.settings.featureGuestAccountPermanentVideoEnabled", is(true)));
  }

  @Test
  void updateTenant_Should_keepEveryStoredGuestAccountMode_When_updateOmitsThem() throws Exception {
    // UserService#1662: each of the nine guest account caps survives an older client's save
    // independently, and each stays writable with an explicit value.
    var mapper = new com.fasterxml.jackson.databind.ObjectMapper();
    var keys = new java.util.ArrayList<String>();
    for (String mode : java.util.List.of("Temporary", "GuestChooses", "Permanent"))
      for (String medium : java.util.List.of("Chat", "Audio", "Video"))
        keys.add("featureGuestAccount" + mode + medium + "Enabled");
    var request =
        (com.fasterxml.jackson.databind.node.ObjectNode)
            mapper.readTree(multilingualTenantTestDataBuilder.tenantDTO().withSettings().jsonify());
    var settings = (com.fasterxml.jackson.databind.node.ObjectNode) request.get("settings");
    keys.forEach(key -> settings.put(key, false));
    putTenant1AsTenantAdmin(request.toString()).andExpect(status().isOk());

    settings.remove(keys);
    putTenant1AsTenantAdmin(request.toString()).andExpect(status().isOk());
    var stored = mapper.readTree(tenantRepository.findById(1L).orElseThrow().getSettings());
    for (String key : keys)
      org.assertj.core.api.Assertions.assertThat(stored.path(key).asBoolean(true))
          .as(key)
          .isFalse();

    for (String key : keys) {
      settings.removeAll();
      settings.setAll(
          (com.fasterxml.jackson.databind.node.ObjectNode)
              mapper
                  .readTree(multilingualTenantTestDataBuilder.tenantDTO().withSettings().jsonify())
                  .get("settings"));
      settings.remove(keys);
      settings.put(key, true);
      putTenant1AsTenantAdmin(request.toString()).andExpect(status().isOk());
      var after = mapper.readTree(tenantRepository.findById(1L).orElseThrow().getSettings());
      org.assertj.core.api.Assertions.assertThat(after.path(key).asBoolean()).as(key).isTrue();
      // Earlier explicit ONs stay on although this update omits them; the rest stay off.
      var enabledSoFar = keys.subList(0, keys.indexOf(key) + 1);
      for (String other : keys)
        org.assertj.core.api.Assertions.assertThat(after.path(other).isBoolean())
            .as(other + " stored after explicit " + key)
            .isTrue();
      for (String other : keys)
        org.assertj.core.api.Assertions.assertThat(after.path(other).asBoolean())
            .as(other + " after explicit " + key)
            .isEqualTo(enabledSoFar.contains(other));
    }
  }

  private org.springframework.test.web.servlet.ResultActions putTenant1AsTenantAdmin(
      String jsonRequest) throws Exception {
    when(authorisationService.hasRole(TENANT_ADMIN.getValue())).thenReturn(true);
    giveAuthorisationServiceReturnProperAuthoritiesForRole(TENANT_ADMIN);
    when(consultingTypeService.getConsultingTypesByTenantId(1))
        .thenReturn(
            new com.vi.tenantservice.consultingtypeservice.generated.web.model
                    .FullConsultingTypeResponseDTO()
                .id(CONSULTING_TYPE_ID)
                .isVideoCallAllowed(true)
                .languageFormal(true));
    AuthenticationMockBuilder builder = new AuthenticationMockBuilder();
    return mockMvc.perform(
        put(EXISTING_TENANT_VIA_ADMIN)
            .with(authentication(builder.withUserRole(TENANT_ADMIN.getValue()).build()))
            .contentType(APPLICATION_JSON)
            .content(jsonRequest));
  }

  private String storedSettingsOfTenant1() {
    return tenantRepository.findById(1L).orElseThrow().getSettings();
  }

  private String storedSmtpPasswordOfTenant1Decrypted() {
    com.vi.tenantservice.api.model.TenantSettings stored =
        com.vi.tenantservice.api.util.JsonConverter.convertFromJson(storedSettingsOfTenant1());
    return smtpPasswordEncryptionService.decrypt(stored.getSmtp().getPassword());
  }

  private String tenant1RequestWithSmtpPassword(String password) {
    return multilingualTenantTestDataBuilder.tenantDTO().withSmtp(password).jsonify();
  }

  private String tenant1RequestWithSmtpMode(String password, String mode) throws Exception {
    var mapper = new com.fasterxml.jackson.databind.ObjectMapper();
    var request =
        (com.fasterxml.jackson.databind.node.ObjectNode)
            mapper.readTree(tenant1RequestWithSmtpPassword(password));
    ((com.fasterxml.jackson.databind.node.ObjectNode) request.get("settings"))
        .put("smtpMode", mode);
    return mapper.writeValueAsString(request);
  }

  private String tenant1RequestWithTransport(
      String password, int port, boolean secure, boolean confirmed) throws Exception {
    var mapper = new com.fasterxml.jackson.databind.ObjectMapper();
    var request =
        (com.fasterxml.jackson.databind.node.ObjectNode)
            mapper.readTree(tenant1RequestWithSmtpMode(password, "OWN"));
    var smtp = (com.fasterxml.jackson.databind.node.ObjectNode) request.get("settings").get("smtp");
    smtp.put("port", port);
    smtp.put("secure", secure);
    if (confirmed) smtp.put("nonstandardTransportConfirmed", true);
    return mapper.writeValueAsString(request);
  }

  @Test
  void updateTenant_ShouldRequireFreshConfirmationForAnUnusualSmtpTransport() throws Exception {
    putTenant1AsTenantAdmin(tenant1RequestWithTransport("own-secret", 465, false, false))
        .andExpect(status().isUnprocessableEntity());
    putTenant1AsTenantAdmin(tenant1RequestWithTransport("own-secret", 465, false, true))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.settings.smtp.nonstandardTransportConfirmed").doesNotExist());
    org.assertj.core.api.Assertions.assertThat(storedSettingsOfTenant1())
        .doesNotContain("nonstandardTransportConfirmed");

    // The same stored combination survives an unrelated update from an older client.
    putTenant1AsTenantAdmin(tenant1RequestWithTransport("", 465, false, false))
        .andExpect(status().isOk());
    putTenant1AsTenantAdmin(tenant1RequestWithTransport("", 587, true, false))
        .andExpect(status().isUnprocessableEntity());
    putTenant1AsTenantAdmin(tenant1RequestWithTransport("", 587, true, true))
        .andExpect(status().isOk());
    putTenant1AsTenantAdmin(tenant1RequestWithTransport("", 2525, false, false))
        .andExpect(status().isUnprocessableEntity());
  }

  @Test
  void tenantSmtpTest_UsesStoredOwnServerVerifiedRecipientAndPersistentCooldown() throws Exception {
    putTenant1AsTenantAdmin(tenant1RequestWithSmtpMode("own-secret", "OWN"))
        .andExpect(status().isOk());
    when(authorisationService.hasRole("single-tenant-admin")).thenReturn(true);
    when(authorisationService.findTenantIdInAccessToken()).thenReturn(Optional.of(1L));
    when(authorisationService.getVerifiedEmail()).thenReturn("admin@example.org");
    when(authorisationService.getPreferredLanguage()).thenReturn("de");
    var caller =
        jwt()
            .jwt(
                token ->
                    token
                        .claim("tenantId", 1)
                        .claim("email", "admin@example.org")
                        .claim("email_verified", true)
                        .claim(
                            "realm_access",
                            java.util.Map.of("roles", java.util.List.of("single-tenant-admin"))));
    mockMvc
        .perform(post("/tenant/1/smtp-test-deliveries").with(caller))
        .andExpect(status().isNoContent());
    org.mockito.Mockito.verify(tenantMailTransport)
        .send(
            org.mockito.ArgumentMatchers.argThat(smtp -> smtp.getHost() != null),
            org.mockito.ArgumentMatchers.eq("own-secret"),
            org.mockito.ArgumentMatchers.argThat(
                request -> request.recipient().equals("admin@example.org")));
    mockMvc
        .perform(post("/tenant/1/smtp-test-deliveries").with(caller))
        .andExpect(status().isTooManyRequests())
        .andExpect(header().string("Retry-After", "60"));
  }

  @Test
  void updateTenant_Should_requireCompleteOwnSmtpAndPreserveExplicitMode() throws Exception {
    putTenant1AsTenantAdmin(tenant1RequestWithSmtpMode(null, "OWN"))
        .andExpect(status().isUnprocessableEntity());
    org.assertj.core.api.Assertions.assertThat(storedSettingsOfTenant1())
        .doesNotContain("\"smtpMode\":\"OWN\"");

    putTenant1AsTenantAdmin(tenant1RequestWithSmtpMode("own-secret", "OWN"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.settings.smtpMode").value("OWN"));
    putTenant1AsTenantAdmin(tenant1RequestWithSmtpPassword(""))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.settings.smtpMode").value("OWN"));
    org.assertj.core.api.Assertions.assertThat(storedSmtpPasswordOfTenant1Decrypted())
        .isEqualTo("own-secret");

    var mapper = new com.fasterxml.jackson.databind.ObjectMapper();
    var withoutSmtp =
        (com.fasterxml.jackson.databind.node.ObjectNode)
            mapper.readTree(tenant1RequestWithSmtpPassword(null));
    var settingsWithoutSmtp =
        (com.fasterxml.jackson.databind.node.ObjectNode) withoutSmtp.get("settings");
    settingsWithoutSmtp.remove("smtp");
    settingsWithoutSmtp.remove("smtpMode");
    putTenant1AsTenantAdmin(mapper.writeValueAsString(withoutSmtp))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.settings.smtpMode").value("OWN"))
        .andExpect(jsonPath("$.settings.smtp.host").value("smtp.example.org"));
    org.assertj.core.api.Assertions.assertThat(storedSmtpPasswordOfTenant1Decrypted())
        .isEqualTo("own-secret");

    withoutSmtp.remove("settings");
    putTenant1AsTenantAdmin(mapper.writeValueAsString(withoutSmtp))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.settings.smtpMode").value("OWN"))
        .andExpect(jsonPath("$.settings.smtp.host").value("smtp.example.org"));
    org.assertj.core.api.Assertions.assertThat(storedSmtpPasswordOfTenant1Decrypted())
        .isEqualTo("own-secret");
  }

  @Test
  void updateTenant_Should_dropStoredSmtpPassword_When_mailServerChanges() throws Exception {
    var mapper = new com.fasterxml.jackson.databind.ObjectMapper();
    putTenant1AsTenantAdmin(tenant1RequestWithSmtpMode("own-secret", "OWN"))
        .andExpect(status().isOk());

    // another host with a blank or masked password is refused and the stored settings stay
    var otherHost = mapper.readTree(tenant1RequestWithSmtpMode("", "OWN"));
    ((com.fasterxml.jackson.databind.node.ObjectNode) otherHost.get("settings").get("smtp"))
        .put("host", "other.example.org");
    putTenant1AsTenantAdmin(mapper.writeValueAsString(otherHost))
        .andExpect(status().isUnprocessableEntity());
    ((com.fasterxml.jackson.databind.node.ObjectNode) otherHost.get("settings").get("smtp"))
        .put("password", "********");
    putTenant1AsTenantAdmin(mapper.writeValueAsString(otherHost))
        .andExpect(status().isUnprocessableEntity());
    org.assertj.core.api.Assertions.assertThat(storedSettingsOfTenant1())
        .contains("smtp.example.org");
    org.assertj.core.api.Assertions.assertThat(storedSmtpPasswordOfTenant1Decrypted())
        .isEqualTo("own-secret");

    // a look-alike host is another host; different case is the same one
    ((com.fasterxml.jackson.databind.node.ObjectNode) otherHost.get("settings").get("smtp"))
        .put("host", "\u017Fmtp.example.org");
    putTenant1AsTenantAdmin(mapper.writeValueAsString(otherHost))
        .andExpect(status().isUnprocessableEntity());
    ((com.fasterxml.jackson.databind.node.ObjectNode) otherHost.get("settings").get("smtp"))
        .put("host", "SMTP.example.org");
    putTenant1AsTenantAdmin(mapper.writeValueAsString(otherHost)).andExpect(status().isOk());
    org.assertj.core.api.Assertions.assertThat(storedSmtpPasswordOfTenant1Decrypted())
        .isEqualTo("own-secret");

    // switching to the platform server with another host must not carry the password over either
    var platform = mapper.readTree(tenant1RequestWithSmtpMode("", "PLATFORM"));
    ((com.fasterxml.jackson.databind.node.ObjectNode) platform.get("settings").get("smtp"))
        .put("host", "other.example.org");
    putTenant1AsTenantAdmin(mapper.writeValueAsString(platform))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.settings.smtp.passwordSet").value(false));

    // typing the password again for the new server works
    var retyped = mapper.readTree(tenant1RequestWithSmtpMode("new-secret", "OWN"));
    ((com.fasterxml.jackson.databind.node.ObjectNode) retyped.get("settings").get("smtp"))
        .put("host", "other.example.org");
    putTenant1AsTenantAdmin(mapper.writeValueAsString(retyped)).andExpect(status().isOk());
    org.assertj.core.api.Assertions.assertThat(storedSmtpPasswordOfTenant1Decrypted())
        .isEqualTo("new-secret");
  }

  @Test
  void updateTenant_Should_notClassifyLegacyModeWhenRequestOmitsIt() throws Exception {
    org.assertj.core.api.Assertions.assertThat(storedSettingsOfTenant1())
        .doesNotContain("\"smtpMode\":\"PLATFORM\"")
        .doesNotContain("\"smtpMode\":\"OWN\"");

    putTenant1AsTenantAdmin(tenant1RequestWithSmtpPassword(null))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.settings.smtpMode").doesNotExist());
    org.assertj.core.api.Assertions.assertThat(storedSettingsOfTenant1())
        .doesNotContain("\"smtpMode\":\"PLATFORM\"")
        .doesNotContain("\"smtpMode\":\"OWN\"");
  }

  @Test
  void updateTenant_Should_neverReturnSmtpPassword_And_exposePasswordSetFlag() throws Exception {
    putTenant1AsTenantAdmin(tenant1RequestWithSmtpPassword("initial-secret"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.settings.smtp.password").doesNotExist())
        .andExpect(jsonPath("$.settings.smtp.passwordSet").value(true))
        .andExpect(jsonPath("$.settings.smtp.username").value("smtp-user"));

    // stored encrypted at rest (#183), never in plaintext
    org.assertj.core.api.Assertions.assertThat(storedSettingsOfTenant1())
        .doesNotContain("initial-secret")
        .contains("ENC:");
    org.assertj.core.api.Assertions.assertThat(storedSmtpPasswordOfTenant1Decrypted())
        .isEqualTo("initial-secret");

    var builder = new AuthenticationMockBuilder();
    mockMvc
        .perform(
            get(EXISTING_TENANT_VIA_ADMIN)
                .with(authentication(builder.withUserRole(TENANT_ADMIN.getValue()).build()))
                .contentType(APPLICATION_JSON))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.settings.smtp.password").doesNotExist())
        .andExpect(jsonPath("$.settings.smtp.passwordSet").value(true))
        .andExpect(jsonPath("$.settings.smtp.username").value("smtp-user"));

    mockMvc
        .perform(
            get(EXISTING_TENANT)
                .with(authentication(builder.withUserRole(TENANT_ADMIN.getValue()).build()))
                .contentType(APPLICATION_JSON))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.settings.smtp.password").doesNotExist())
        .andExpect(jsonPath("$.settings.smtp.passwordSet").value(true));

    mockMvc
        .perform(get(EXISTING_PUBLIC_TENANT).contentType(APPLICATION_JSON))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.settings.smtp.password").doesNotExist())
        .andExpect(jsonPath("$.settings.smtp.passwordSet").doesNotExist())
        .andExpect(jsonPath("$.settings.smtp.username").doesNotExist())
        // ORISO-Frontend#2926: the Träger's own mail server stays off the public endpoint.
        .andExpect(jsonPath("$.settings.smtp.host").doesNotExist())
        .andExpect(jsonPath("$.settings.smtp.port").doesNotExist())
        .andExpect(jsonPath("$.settings.smtp.from").doesNotExist());
  }

  @Test
  void updateTenant_Should_preserveStoredSmtpPassword_When_incomingPasswordIsBlankOrMasked()
      throws Exception {
    putTenant1AsTenantAdmin(tenant1RequestWithSmtpPassword("initial-secret"))
        .andExpect(status().isOk());

    putTenant1AsTenantAdmin(
            multilingualTenantTestDataBuilder
                .tenantDTO()
                .withSmtp("")
                .withSmtpHost("changed.example.org")
                .jsonify())
        .andExpect(status().isOk())
        // a password belongs to the mail server it was entered for
        .andExpect(jsonPath("$.settings.smtp.passwordSet").value(false));
    org.assertj.core.api.Assertions.assertThat(storedSettingsOfTenant1())
        .contains("changed.example.org");

    putTenant1AsTenantAdmin(tenant1RequestWithSmtpPassword("initial-secret"))
        .andExpect(status().isOk());

    putTenant1AsTenantAdmin(tenant1RequestWithSmtpPassword("********")).andExpect(status().isOk());
    org.assertj.core.api.Assertions.assertThat(storedSmtpPasswordOfTenant1Decrypted())
        .isEqualTo("initial-secret");
    org.assertj.core.api.Assertions.assertThat(storedSettingsOfTenant1())
        .doesNotContain("********");

    putTenant1AsTenantAdmin(tenant1RequestWithSmtpPassword(null)).andExpect(status().isOk());
    org.assertj.core.api.Assertions.assertThat(storedSmtpPasswordOfTenant1Decrypted())
        .isEqualTo("initial-secret");

    putTenant1AsTenantAdmin(tenant1RequestWithSmtpPassword("rotated-secret"))
        .andExpect(status().isOk());
    org.assertj.core.api.Assertions.assertThat(storedSmtpPasswordOfTenant1Decrypted())
        .isEqualTo("rotated-secret");
    org.assertj.core.api.Assertions.assertThat(storedSettingsOfTenant1())
        .doesNotContain("initial-secret")
        .doesNotContain("rotated-secret");
  }

  @Test
  void updateTenant_Should_reportPasswordSetFalse_When_noPasswordStored() throws Exception {
    putTenant1AsTenantAdmin(tenant1RequestWithSmtpPassword(null))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.settings.smtp.password").doesNotExist())
        .andExpect(jsonPath("$.settings.smtp.passwordSet").value(false));
  }

  @Test
  void getHealtcheck_Should_returnHealtcheck() throws Exception {
    mockMvc
        .perform(get("/actuator/health").contentType(APPLICATION_JSON))
        .andExpect(status().isOk())
        .andExpect(jsonPath("status", is("UP")));
  }

  @Test
  void
      getTenant_Should_returnStatusOk_When_calledWithExistingTenantIdAndForAuthorityThatIsTenantAdmin()
          throws Exception {
    var builder = new AuthenticationMockBuilder();
    giveAuthorisationServiceReturnProperAuthoritiesForRole(TENANT_ADMIN);
    mockMvc
        .perform(
            get(EXISTING_TENANT)
                .with(authentication(builder.withUserRole(TENANT_ADMIN.getValue()).build()))
                .contentType(APPLICATION_JSON))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(1))
        .andExpect(jsonPath("$.name").exists())
        .andExpect(jsonPath("$.subdomain").exists())
        .andExpect(jsonPath("$.licensing").exists())
        .andExpect(jsonPath("$.theming").exists())
        .andExpect(jsonPath("$.theming.logo").exists())
        .andExpect(jsonPath("$.theming.associationLogo").exists())
        .andExpect(jsonPath("$.content").exists())
        .andExpect(jsonPath("$.content.dataProtectionContactTemplate").exists())
        .andExpect(jsonPath("$.settings").exists());
  }

  @Test
  void getAllTenants_Should_returnForbidden_When_calledForAuthorityThatIsSingleTenantAdmin()
      throws Exception {
    mockMvc
        .perform(
            get(TENANT_RESOURCE)
                .with(
                    user("not important")
                        .authorities((GrantedAuthority) SINGLE_TENANT_ADMIN::getValue))
                .contentType(APPLICATION_JSON))
        .andExpect(status().isForbidden());
  }

  @Test
  void
      getAllTenants_Should_returnStatusBasicTenantLicensingData_When_calledForAuthorityThatIsTenantAdmin()
          throws Exception {
    giveAuthorisationServiceReturnProperAuthoritiesForRole(TENANT_ADMIN);
    var builder = new AuthenticationMockBuilder();
    mockMvc
        .perform(
            get(TENANT_RESOURCE)
                .with(authentication(builder.withUserRole(TENANT_ADMIN.getValue()).build()))
                .contentType(APPLICATION_JSON))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$", hasSize(4)))
        .andExpect(jsonPath("$[0].id").value(0))
        .andExpect(jsonPath("$[0].name").exists())
        .andExpect(jsonPath("$[0].subdomain").exists())
        .andExpect(jsonPath("$[0].licensing").exists())
        .andExpect(jsonPath("$[0].theming").doesNotExist())
        .andExpect(jsonPath("$[0].content").doesNotExist());
  }

  @Test
  void
      getRestrictedTenantDataBySubdomain_Should_returnStatusOk_When_calledWithExistingTenantSubdomainAndNoAuthentication()
          throws Exception {
    mockMvc
        .perform(get(PUBLIC_TENANT_RESOURCE + EXISTING_SUBDOMAIN).contentType(APPLICATION_JSON))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(2))
        .andExpect(jsonPath("$.name").exists())
        .andExpect(jsonPath("$.subdomain").exists())
        .andExpect(jsonPath("$.licensing").doesNotExist())
        .andExpect(jsonPath("$.theming").exists())
        .andExpect(jsonPath("$.content").exists())
        .andExpect(jsonPath("$.settings").exists());
  }

  @Test
  void getRestrictedTenantData_Should_determineTenantContextFromRequestAndReturnStatusOk()
      throws Exception {

    when(tenantResolverService.tryResolve()).thenReturn(Optional.of(2L));
    mockMvc
        .perform(get(PUBLIC_TENANT_RESOURCE).contentType(APPLICATION_JSON))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(2))
        .andExpect(jsonPath("$.name").exists())
        .andExpect(jsonPath("$.subdomain").exists())
        .andExpect(jsonPath("$.licensing").doesNotExist())
        .andExpect(jsonPath("$.theming").exists())
        .andExpect(jsonPath("$.content").exists())
        .andExpect(jsonPath("$.settings").exists());
  }

  @Test
  void
      getRestrictedTenantDataByTenantId_Should_returnStatusOk_When_calledWithExistingTenantIdAndNoAuthentication()
          throws Exception {

    mockMvc
        .perform(get(EXISTING_PUBLIC_TENANT).contentType(APPLICATION_JSON))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(1))
        .andExpect(jsonPath("$.name").exists())
        .andExpect(jsonPath("$.subdomain").exists())
        .andExpect(jsonPath("$.licensing").doesNotExist())
        .andExpect(jsonPath("$.theming").exists())
        .andExpect(jsonPath("$.content").exists())
        .andExpect(jsonPath("$.content.renderedPrivacy").exists())
        .andExpect(jsonPath("$.settings").exists())
        .andReturn();
  }

  @Test
  void
      getRestrictedTenantDataByTenantId_Should_returnStatusNotFound_When_calledWithNonExistingTenantIdAndNoAuthentication()
          throws Exception {
    mockMvc
        .perform(get(NON_EXISTING_PUBLIC_TENANT).contentType(APPLICATION_JSON))
        .andExpect(status().isNotFound());
  }

  @Test
  void
      getRestrictedTenantDataByTenantIds_Should_returnExistingTenantsAndOmitMissingIdsWithoutAuthentication()
          throws Exception {
    mockMvc
        .perform(
            post(PUBLIC_TENANT_RESOURCE_BY_IDS)
                .contentType(APPLICATION_JSON)
                .content("[1, 1, 9999]"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$", hasSize(1)))
        .andExpect(jsonPath("$[0].id").value(1))
        .andExpect(jsonPath("$[0].name").exists())
        .andExpect(jsonPath("$[0].licensing").doesNotExist());
  }

  @Test
  void unreadableTenantSettingsAreServerErrorForDirectReadsAndOmittedFromBatch() throws Exception {
    var tenant = tenantRepository.findById(1L).orElseThrow();
    tenant.setSettings("{\"featureDisplayNameEditableLiveChatEnabled\":\"false\"}");
    tenantRepository.saveAndFlush(tenant);

    mockMvc
        .perform(get(EXISTING_PUBLIC_TENANT).contentType(APPLICATION_JSON))
        .andExpect(status().isInternalServerError());
    mockMvc
        .perform(
            post(PUBLIC_TENANT_RESOURCE_BY_IDS).contentType(APPLICATION_JSON).content("[1, 2]"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$", hasSize(1)))
        .andExpect(jsonPath("$[0].id").value(2));
  }

  @ParameterizedTest
  @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
  void malformedPersistedTypedPolicyFailsClosedWithoutHidingOtherTenants(boolean internal)
      throws Exception {
    var policy =
        permissionPolicyRepository.saveAndFlush(
            com.vi.tenantservice.api.model.TenantPermissionPolicyEntity.builder()
                .tenantId(1L)
                .policies(internal ? "{}" : "{")
                .internalGroupChatPolicies(internal ? "{" : null)
                .updateDate(java.time.LocalDateTime.now())
                .build());
    try {
      mockMvc
          .perform(get(EXISTING_PUBLIC_TENANT).contentType(APPLICATION_JSON))
          .andExpect(status().isInternalServerError());
      mockMvc
          .perform(
              post(PUBLIC_TENANT_RESOURCE_BY_IDS).contentType(APPLICATION_JSON).content("[1, 2]"))
          .andExpect(status().isOk())
          .andExpect(jsonPath("$", hasSize(1)))
          .andExpect(jsonPath("$[0].id").value(2));
    } finally {
      permissionPolicyRepository.delete(policy);
    }
  }

  @Test
  void getRestrictedTenantDataByTenantIds_Should_rejectEmptyBatch() throws Exception {
    mockMvc
        .perform(post(PUBLIC_TENANT_RESOURCE_BY_IDS).contentType(APPLICATION_JSON).content("[]"))
        .andExpect(status().isBadRequest());
  }

  @Test
  void getRestrictedTenantDataByTenantIds_Should_rejectNullIds() throws Exception {
    mockMvc
        .perform(
            post(PUBLIC_TENANT_RESOURCE_BY_IDS).contentType(APPLICATION_JSON).content("[1, null]"))
        .andExpect(status().isBadRequest());
  }

  @Test
  void getRestrictedTenantDataByTenantIds_Should_rejectMoreThanOneHundredIds() throws Exception {
    String overLimitRequest =
        LongStream.rangeClosed(1, 101)
            .mapToObj(String::valueOf)
            .collect(Collectors.joining(",", "[", "]"));

    mockMvc
        .perform(
            post(PUBLIC_TENANT_RESOURCE_BY_IDS)
                .contentType(APPLICATION_JSON)
                .content(overLimitRequest))
        .andExpect(status().isBadRequest());
  }

  @Test
  void getTenant_Should_returnStatusOk_When_calledWithExistingTenantIdAndForTenantAdminAuthority()
      throws Exception {
    var builder = new AuthenticationMockBuilder();
    giveAuthorisationServiceReturnProperAuthoritiesForRole(TENANT_ADMIN);
    mockMvc
        .perform(
            get(EXISTING_TENANT)
                .with(authentication(builder.withUserRole(TENANT_ADMIN.getValue()).build()))
                .contentType(APPLICATION_JSON))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(1));
  }

  @Test
  void
      getTenant_Should_returnStatusOk_When_calledWithExistingTenantIdAndForSingleTenantAdminAuthority()
          throws Exception {
    var builder = new AuthenticationMockBuilder();
    giveAuthorisationServiceReturnProperAuthoritiesForRole(SINGLE_TENANT_ADMIN);
    when(authorisationService.findTenantIdInAccessToken()).thenReturn(Optional.of(1L));
    mockMvc
        .perform(
            get(EXISTING_TENANT)
                .with(authentication(builder.withUserRole(SINGLE_TENANT_ADMIN.getValue()).build()))
                .contentType(APPLICATION_JSON))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(1));
  }

  @Test
  void
      getTenant_Should_returnStatusOk_When_calledWithExistingTenantIdAndForRestrictedAgencyAdminAuthority()
          throws Exception {
    var builder = new AuthenticationMockBuilder();
    giveAuthorisationServiceReturnProperAuthoritiesForRole(TENANT_ADMIN);
    mockMvc
        .perform(
            get(EXISTING_TENANT)
                .with(authentication(builder.withUserRole(TENANT_ADMIN.getValue()).build()))
                .contentType(APPLICATION_JSON))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(1));
  }

  @Test
  void updateTenant_Should_sanitizeInput_When_calledWithExistingTenantIdAndForTenantAdminAuthority()
      throws Exception {
    String jsonRequest = prepareRequestWithInvalidScriptContent();
    when(authorisationService.hasRole(TENANT_ADMIN.getValue())).thenReturn(true);
    giveAuthorisationServiceReturnProperAuthoritiesForRole(TENANT_ADMIN);
    AuthenticationMockBuilder builder = new AuthenticationMockBuilder();
    mockMvc
        .perform(
            put(EXISTING_TENANT_VIA_ADMIN)
                .with(authentication(builder.withUserRole(TENANT_ADMIN.getValue()).build()))
                .contentType(APPLICATION_JSON)
                .content(jsonRequest)
                .contentType(APPLICATION_JSON))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.name").value("name"))
        .andExpect(jsonPath("$.subdomain").value("subdomain"))
        .andExpect(jsonPath("$.content.impressum['de']").value("<b>impressum</b>"))
        .andExpect(jsonPath("$.content.claim['de']").value("<b>claim</b>"));
  }

  @Test
  void
      updateTenant_Should_throwValidationException_When_calledWithExistingTenantIdAndForTenantAdminAuthorityButInvalidLanguageCode()
          throws Exception {
    String jsonRequest = prepareRequestWithInvalidLanguageContent();

    AuthenticationMockBuilder builder = new AuthenticationMockBuilder();
    giveAuthorisationServiceReturnProperAuthoritiesForRole(TENANT_ADMIN);
    mockMvc
        .perform(
            put(EXISTING_TENANT_VIA_ADMIN)
                .with(authentication(builder.withUserRole(TENANT_ADMIN.getValue()).build()))
                .contentType(APPLICATION_JSON)
                .content(jsonRequest)
                .contentType(APPLICATION_JSON))
        .andExpect(status().isBadRequest());
  }

  private String prepareRequestWithInvalidScriptContent() {
    return multilingualTenantTestDataBuilder
        .withId(1L)
        .withName(appendMalciousScript("name"))
        .withSubdomain(appendMalciousScript("subdomain"))
        .withContent(appendMalciousScript("<b>impressum</b>"), appendMalciousScript("<b>claim</b>"))
        .jsonify();
  }

  private String prepareRequestWithInvalidLanguageContent() {
    return multilingualTenantTestDataBuilder
        .withId(1L)
        .withName(appendMalciousScript("name"))
        .withSubdomain(appendMalciousScript("subdomain"))
        .withTranslatedImpressum("abc", "impressum")
        .jsonify();
  }

  private String appendMalciousScript(String content) {
    return content + SCRIPT_CONTENT;
  }

  @Test
  void
      getAllTenant_Should_returnStatusForbidden_When_calledWithExistingTenantIdAndForAuthorityWithoutPermissions()
          throws Exception {
    mockMvc
        .perform(
            get(EXISTING_TENANT)
                .with(
                    user(USERNAME)
                        .authorities((GrantedAuthority) () -> AUTHORITY_WITHOUT_PERMISSIONS))
                .contentType(APPLICATION_JSON))
        .andExpect(status().isForbidden());
  }

  @Test
  void
      getTenant_Should_returnStatusForbidden_When_calledWithExistingTenantIdAndForAuthorityWithoutPermissions()
          throws Exception {
    mockMvc
        .perform(
            get(TENANT_RESOURCE)
                .with(
                    user(USERNAME)
                        .authorities((GrantedAuthority) () -> AUTHORITY_WITHOUT_PERMISSIONS))
                .contentType(APPLICATION_JSON))
        .andExpect(status().isForbidden());
  }

  @Test
  void getTenant_Should_returnStatusNotFound_When_calledWithNotExistingTenantId() throws Exception {

    var builder = new AuthenticationMockBuilder();
    giveAuthorisationServiceReturnProperAuthoritiesForRole(TENANT_ADMIN);
    mockMvc
        .perform(
            get(NON_EXISTING_TENANT)
                .with(authentication(builder.withUserRole(TENANT_ADMIN.getValue()).build()))
                .contentType(APPLICATION_JSON))
        .andExpect(status().isNotFound());
  }

  @Test
  void getTenant_Should_returnStatusUnauthorized_When_calledWithoutAnyAuthorization()
      throws Exception {
    mockMvc
        .perform(get(EXISTING_TENANT).contentType(APPLICATION_JSON))
        .andExpect(status().isUnauthorized());
  }

  @Test
  @Sql(value = "/database/SingleTenantData.sql", executionPhase = ExecutionPhase.BEFORE_TEST_METHOD)
  @Sql(value = "/database/MultiTenantData.sql", executionPhase = ExecutionPhase.AFTER_TEST_METHOD)
  void getRestrictedSingleTenantData_Should_returnOkAndTheRequestedTenantData() throws Exception {
    mockMvc
        .perform(get(PUBLIC_SINGLE_TENANT_RESOURCE))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(1));
  }

  @Test
  void getRestrictedSingleTenantData_Should_returnConflict_When_notExactlyOneTenantIsFound()
      throws Exception {
    mockMvc.perform(get(PUBLIC_SINGLE_TENANT_RESOURCE)).andExpect(status().isBadRequest());
  }

  @Test
  void canAccessTenant_Should_returnStatusNoContent_When_userIsSuperAdmin() throws Exception {
    var builder = new AuthenticationMockBuilder();
    when(authorisationService.findTenantIdInAccessToken()).thenReturn(Optional.of(0L));
    when(authorisationService.hasRole(TENANT_ADMIN.getValue())).thenReturn(true);
    when(subdomainExtractor.getCurrentSubdomain()).thenReturn(Optional.of("subdomain"));

    mockMvc
        .perform(
            get(TENANT_ACCESS)
                .with(authentication(builder.withUserRole(TENANT_ADMIN.getValue()).build())))
        .andExpect(status().isNoContent());
  }

  @Test
  void canAccessTenant_Should_returnStatusOk_When_tokenHasTenantIdEqualToSubdomainTenantId()
      throws Exception {
    var builder = new AuthenticationMockBuilder();
    when(authorisationService.findTenantIdInAccessToken()).thenReturn(Optional.of(3L));
    when(subdomainExtractor.getCurrentSubdomain()).thenReturn(Optional.of("localhost"));

    mockMvc
        .perform(
            get(TENANT_ACCESS)
                .with(
                    authentication(
                        builder.withUserRole(RESTRICTED_AGENCY_ADMIN.getValue()).build())))
        .andExpect(status().isNoContent());
  }

  @Test
  void
      canAccessTenant_Should_returnStatusUnauthorized_When_tokenHasTenantIdDifferentToSubdomainTenantId()
          throws Exception {
    var builder = new AuthenticationMockBuilder();
    when(authorisationService.findTenantIdInAccessToken()).thenReturn(Optional.of(1L));

    mockMvc
        .perform(
            get(TENANT_ACCESS)
                .with(
                    authentication(
                        builder.withUserRole(RESTRICTED_AGENCY_ADMIN.getValue()).build())))
        .andExpect(status().isUnauthorized());
  }

  @Test
  void searchTenants_Should_returnOk_When_attemptedToGetTenantWithTenantAdminAuthority()
      throws Exception {
    // given
    when(authorisationService.hasRole("tenant-admin")).thenReturn(true);
    AuthenticationMockBuilder builder = new AuthenticationMockBuilder();
    giveAuthorisationServiceReturnProperAuthoritiesForRole(TENANT_ADMIN);

    // when, then
    this.mockMvc
        .perform(
            get(TENANTADMIN_SEARCH + "?query=*&page=1&perPage=10&field=NAME&order=ASC")
                .with(authentication(builder.withUserRole(TENANT_ADMIN.getValue()).build())))
        .andExpect(status().isOk())
        .andExpect(jsonPath("_embedded", hasSize(PAGE_SIZE)));
  }

  @Test
  void searchTenants_Should_returnOk_When_sortedBySubdomain() throws Exception {
    // given
    when(authorisationService.hasRole("tenant-admin")).thenReturn(true);
    AuthenticationMockBuilder builder = new AuthenticationMockBuilder();
    giveAuthorisationServiceReturnProperAuthoritiesForRole(TENANT_ADMIN);

    // when
    var content =
        this.mockMvc
            .perform(
                get(TENANTADMIN_SEARCH + "?query=*&page=1&perPage=10&field=SUBDOMAIN&order=ASC")
                    .with(authentication(builder.withUserRole(TENANT_ADMIN.getValue()).build())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("_embedded", hasSize(PAGE_SIZE)))
            .andReturn()
            .getResponse()
            .getContentAsString();

    // then
    var subdomains =
        com.jayway.jsonpath.JsonPath.<java.util.List<String>>read(
            content, "$._embedded[*].subdomain");
    org.assertj.core.api.Assertions.assertThat(subdomains).isSorted();
  }

  @Test
  void searchTenants_Should_returnOk_When_sortedByBeraterCountDescending() throws Exception {
    // given
    when(authorisationService.hasRole("tenant-admin")).thenReturn(true);
    AuthenticationMockBuilder builder = new AuthenticationMockBuilder();
    giveAuthorisationServiceReturnProperAuthoritiesForRole(TENANT_ADMIN);

    // when
    var content =
        this.mockMvc
            .perform(
                get(TENANTADMIN_SEARCH + "?query=*&page=1&perPage=10&field=BERATERCOUNT&order=DESC")
                    .with(authentication(builder.withUserRole(TENANT_ADMIN.getValue()).build())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("_embedded", hasSize(PAGE_SIZE)))
            .andReturn()
            .getResponse()
            .getContentAsString();

    // then
    var beraterCounts =
        com.jayway.jsonpath.JsonPath.<java.util.List<Integer>>read(
            content, "$._embedded[*].beraterCount");
    org.assertj.core.api.Assertions.assertThat(beraterCounts)
        .isSortedAccordingTo(java.util.Comparator.reverseOrder());
  }

  @Test
  void searchTenants_Should_returnUnauthorized_When_attemptedToGetTenantWithoutTenantAuthority()
      throws Exception {
    // when, then
    this.mockMvc
        .perform(get(TENANTADMIN_SEARCH + "?query=*&page=1&perPage=10&field=NAME&order=ASC"))
        .andExpect(status().isUnauthorized());
  }

  @Test
  void searchTenants_Should_returnCorrectTenant_When_idIsProvidedInQuery() throws Exception {
    // given
    final String tenantId = "1";
    when(authorisationService.hasRole("tenant-admin")).thenReturn(true);
    AuthenticationMockBuilder builder = new AuthenticationMockBuilder();
    giveAuthorisationServiceReturnProperAuthoritiesForRole(TENANT_ADMIN);
    // when, then
    this.mockMvc
        .perform(
            get(TENANTADMIN_SEARCH + "?query=" + tenantId + "&page=1&perPage=10&order=ASC")
                .with(authentication(builder.withUserRole(TENANT_ADMIN.getValue()).build())))
        .andExpect(status().isOk())
        .andExpect(jsonPath("_embedded", hasSize(1)))
        .andExpect(jsonPath("_embedded[0].id").value(tenantId))
        .andExpect(jsonPath("_embedded[0].name").value("Happylife Gmbh"))
        .andExpect(jsonPath("_embedded[0].subdomain").value("happylife"))
        .andExpect(jsonPath("_embedded[0].beraterCount").value(5));
  }

  @Test
  void searchTenants_Should_returnCorrectTenant_When_nameIsProvidedInQuery() throws Exception {
    // given
    final String name = "host";
    when(authorisationService.hasRole("tenant-admin")).thenReturn(true);
    AuthenticationMockBuilder builder = new AuthenticationMockBuilder();
    giveAuthorisationServiceReturnProperAuthoritiesForRole(TENANT_ADMIN);
    // when, then
    this.mockMvc
        .perform(
            get(TENANTADMIN_SEARCH + "?query=" + name + "&page=1&perPage=10&order=ASC")
                .with(authentication(builder.withUserRole(TENANT_ADMIN.getValue()).build())))
        .andExpect(status().isOk())
        .andExpect(jsonPath("_embedded", hasSize(1)))
        .andExpect(jsonPath("_embedded[0].id").value(3))
        .andExpect(jsonPath("_embedded[0].name").value("localhost tenant"))
        .andExpect(jsonPath("_embedded[0].subdomain").value("localhost"))
        .andExpect(jsonPath("_embedded[0].beraterCount").value(12));
  }

  @Test
  void searchTenants_Should_returnEmpty_When_technicalTenantIdIsProvidedInQuery() throws Exception {
    // given
    final String tenantId = "0";
    when(authorisationService.hasRole("tenant-admin")).thenReturn(true);
    AuthenticationMockBuilder builder = new AuthenticationMockBuilder();
    giveAuthorisationServiceReturnProperAuthoritiesForRole(TENANT_ADMIN);
    // when, then
    this.mockMvc
        .perform(
            get(TENANTADMIN_SEARCH + "?query=" + tenantId + "&page=1&perPage=10&order=ASC")
                .with(authentication(builder.withUserRole(TENANT_ADMIN.getValue()).build())))
        .andExpect(status().isOk())
        .andExpect(jsonPath("_embedded", hasSize(0)));
  }

  @Test
  void searchTenants_Should_returnEmpty_When_technicalTenantNameIsProvidedInQuery()
      throws Exception {
    // given
    final String name = "notenant";
    when(authorisationService.hasRole("tenant-admin")).thenReturn(true);
    AuthenticationMockBuilder builder = new AuthenticationMockBuilder();
    giveAuthorisationServiceReturnProperAuthoritiesForRole(TENANT_ADMIN);
    // when, then
    this.mockMvc
        .perform(
            get(TENANTADMIN_SEARCH + "?query=" + name + "&page=1&perPage=10&order=ASC")
                .with(authentication(builder.withUserRole(TENANT_ADMIN.getValue()).build())))
        .andExpect(status().isOk())
        .andExpect(jsonPath("_embedded", hasSize(0)));
  }

  @Test
  void getAllTenantsWithAdminData_Should_returnForbidden_When_calledWithWrongAuthority()
      throws Exception {

    mockMvc
        .perform(
            get(TENANTADMIN_RESOURCE)
                .with(
                    user("not important")
                        .authorities((GrantedAuthority) SINGLE_TENANT_ADMIN::getValue))
                .contentType(APPLICATION_JSON))
        .andExpect(status().isForbidden());
  }

  @Test
  void
      getAllTenantsWithAdminData_Should_returnAdminTenantDTOs_When_calledForAuthorityThatIsTenantAdmin()
          throws Exception {
    giveAuthorisationServiceReturnProperAuthoritiesForRole(TENANT_ADMIN);
    var builder = new AuthenticationMockBuilder();
    mockMvc
        .perform(
            get(TENANTADMIN_RESOURCE)
                .with(authentication(builder.withUserRole(TENANT_ADMIN.getValue()).build()))
                .contentType(APPLICATION_JSON))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$", hasSize(3)))
        .andExpect(jsonPath("$[0].id").value(1))
        .andExpect(jsonPath("$[0].name").exists())
        .andExpect(jsonPath("$[0].subdomain").exists())
        .andExpect(jsonPath("$[0].beraterCount").exists())
        // No tenant admins are mocked here, so the enrichment step leaves adminEmails untouched.
        // The generated AdminTenantDTO now default-initializes the field to an empty list, so it
        // serializes as an empty array rather than being absent.
        .andExpect(jsonPath("$[0].adminEmails", hasSize(0)));
  }

  // --- machine-translation provider API keys (platform-global, super admin only) ---

  private void givenSuperAdminAccessToken() {
    when(authorisationService.findTenantIdInAccessToken()).thenReturn(Optional.of(0L));
    when(authorisationService.hasRole("tenant-admin")).thenReturn(true);
  }

  @Test
  void translationApiKeys_Should_beStoredViaPut_andOnlyEverReadBackMasked() throws Exception {
    givenSuperAdminAccessToken();
    var builder = new AuthenticationMockBuilder();

    mockMvc
        .perform(
            put("/tenantadmin/translation/keys/openrouter")
                .with(authentication(builder.withUserRole(TENANT_ADMIN.getValue()).build()))
                .contentType(APPLICATION_JSON)
                .content("{\"apiKey\":\"sk-or-v1-0123456789abcd\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("openrouter", is("sk-\u2026abcd")));

    mockMvc
        .perform(
            get("/tenantadmin/translation/keys")
                .with(authentication(builder.withUserRole(TENANT_ADMIN.getValue()).build())))
        .andExpect(status().isOk())
        .andExpect(jsonPath("openrouter", is("sk-\u2026abcd")))
        .andExpect(jsonPath("mistral", is((String) null)));
  }

  @Test
  void getTranslationApiKeys_Should_returnForbidden_When_tokenIsNotSuperAdmin() throws Exception {
    when(authorisationService.findTenantIdInAccessToken()).thenReturn(Optional.of(1L));
    var builder = new AuthenticationMockBuilder();

    mockMvc
        .perform(
            get("/tenantadmin/translation/keys")
                .with(authentication(builder.withUserRole(TENANT_ADMIN.getValue()).build())))
        .andExpect(status().isForbidden());
  }

  @Test
  void setTranslationApiKey_Should_returnForbidden_When_calledWithoutTenantAdminAuthority()
      throws Exception {
    mockMvc
        .perform(
            put("/tenantadmin/translation/keys/openrouter")
                .with(
                    user("not important")
                        .authorities((GrantedAuthority) SINGLE_TENANT_ADMIN::getValue))
                .contentType(APPLICATION_JSON)
                .content("{\"apiKey\":\"sk-or-v1-0123456789abcd\"}"))
        .andExpect(status().isForbidden());
  }

  @Test
  void testTranslationApiKey_Should_returnForbidden_When_tokenIsNotSuperAdmin() throws Exception {
    when(authorisationService.findTenantIdInAccessToken()).thenReturn(Optional.of(1L));
    var builder = new AuthenticationMockBuilder();

    mockMvc
        .perform(
            post("/tenantadmin/translation/keys/mistral/test")
                .with(authentication(builder.withUserRole(TENANT_ADMIN.getValue()).build())))
        .andExpect(status().isForbidden());
  }

  @Test
  void updateTenant_Should_rejectFirstReplyChangesWhenTheDisclosureIsMissing() throws Exception {
    expectRejectedFirstReplyDisclosure(null);
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "<p>&nbsp;\u200B<br></p>"})
  void updateTenant_Should_rejectFirstReplyChangesWhenTheDisclosureIsEmpty(String disclosure)
      throws Exception {
    expectRejectedFirstReplyDisclosure(disclosure);
  }

  private void expectRejectedFirstReplyDisclosure(String disclosure) throws Exception {
    var request = tenant1FirstReplyRequest();
    request.build().getContent().setErstantwortClosing(java.util.Map.of("de", "Bis bald."));
    if (disclosure != null) {
      request
          .build()
          .getContent()
          .setErstantwortWhoReadsAlong(
              java.util.Map.of(
                  "de", disclosure,
                  "en", "An earlier English translation.",
                  "en__meta", "{\"mt\":true,\"src\":\"de\"}"));
    }

    putTenant1AsTenantAdmin(request.jsonify())
        .andExpect(status().isBadRequest())
        .andExpect(header().string("X-Reason", "ERSTANTWORT_WHO_READS_ALONG_REQUIRED"));

    var stored = tenantRepository.findById(1L).orElseThrow();
    assertThat(stored.getContentErstantwortClosing()).isNull();
    assertThat(stored.getContentErstantwortWhoReadsAlong()).isNull();
    assertThat(stored.getName()).isEqualTo("Happylife Gmbh");
  }

  @Test
  void updateTenant_Should_keepTheAuthoredDisclosure_WhenOnlyAnotherFirstReplyFieldChanges()
      throws Exception {
    String disclosure = "<p>Unser Beratungsteam liest deine Nachrichten.</p>";
    String disclosurePath = "$.content.erstantwortWhoReadsAlong['de@informal']";
    var authored = tenant1FirstReplyRequest();
    authored
        .build()
        .getContent()
        .setErstantwortWhoReadsAlong(java.util.Map.of("de@informal", disclosure));

    putTenant1AsTenantAdmin(authored.jsonify())
        .andExpect(status().isOk())
        .andExpect(jsonPath(disclosurePath, is(disclosure)));

    var closingOnly = tenant1FirstReplyRequest();
    closingOnly.build().getContent().setErstantwortClosing(java.util.Map.of("de", "Bis bald."));

    putTenant1AsTenantAdmin(closingOnly.jsonify())
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content.erstantwortClosing.de", is("Bis bald.")))
        .andExpect(jsonPath(disclosurePath, is(disclosure)));
  }

  @Test
  void updateTenant_Should_acceptTheAuthoredLanguageDeclaredByTranslationMetadata()
      throws Exception {
    String disclosure = "Our counselling team reads along.";
    var request = tenant1FirstReplyRequest();
    request
        .build()
        .getContent()
        .setErstantwortWhoReadsAlong(
            java.util.Map.of(
                "en", disclosure,
                "fr", "Notre équipe de conseil lit les messages.",
                "fr__meta", "{\"mt\":true,\"src\":\"en\"}"));

    putTenant1AsTenantAdmin(request.jsonify())
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content.erstantwortWhoReadsAlong.en", is(disclosure)))
        .andExpect(jsonPath("$.content.erstantwortWhoReadsAlong.de").doesNotExist());
  }

  @Test
  void updateTenant_Should_allowAnUnrelatedSettingChange_WhenFullPutEchoesLegacyFirstReply()
      throws Exception {
    var legacy = tenantRepository.findById(1L).orElseThrow();
    legacy.setContentErstantwortGreeting("{\"de\":\"Willkommen.\"}");
    tenantRepository.saveAndFlush(legacy);
    giveAuthorisationServiceReturnProperAuthoritiesForRole(TENANT_ADMIN);
    var caller = new AuthenticationMockBuilder().withUserRole(TENANT_ADMIN.getValue());
    var current =
        mockMvc
            .perform(get(EXISTING_TENANT_VIA_ADMIN).with(authentication(caller.build())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.settings.topicsInRegistrationEnabled", is(true)))
            .andReturn()
            .getResponse()
            .getContentAsString();
    var mapper = new com.fasterxml.jackson.databind.ObjectMapper();
    var echoed = (com.fasterxml.jackson.databind.node.ObjectNode) mapper.readTree(current);
    var settings = (com.fasterxml.jackson.databind.node.ObjectNode) echoed.get("settings");
    boolean demographicsBefore = settings.get("featureDemographicsEnabled").asBoolean(false);
    settings.put("featureDemographicsEnabled", !demographicsBefore);

    putTenant1AsTenantAdmin(mapper.writeValueAsString(echoed))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.settings.featureDemographicsEnabled", is(!demographicsBefore)))
        .andExpect(jsonPath("$.content.erstantwortGreeting.de", is("Willkommen.")))
        .andExpect(jsonPath("$.content.erstantwortWhoReadsAlong").isEmpty());
    mockMvc
        .perform(get(EXISTING_TENANT_VIA_ADMIN).with(authentication(caller.build())))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.settings.featureDemographicsEnabled", is(!demographicsBefore)));
  }

  @Test
  void updateTenant_Should_ignoreTopicSwitchesOff_WhenSingleTenantAdminSendsThem()
      throws Exception {
    // Topics are always on; a write is ignored and needs no permission:
    // https://github.com/OpenResilienceInitiative/ORISO-Frontend/issues/2926#issuecomment-7620392238
    when(authorisationService.findTenantIdInAccessToken()).thenReturn(Optional.of(1L));
    when(authorisationService.hasRole(SINGLE_TENANT_ADMIN.getValue())).thenReturn(true);
    when(consultingTypeService.getConsultingTypesByTenantId(1))
        .thenReturn(
            new com.vi.tenantservice.consultingtypeservice.generated.web.model
                    .FullConsultingTypeResponseDTO()
                .id(CONSULTING_TYPE_ID)
                .isVideoCallAllowed(true)
                .languageFormal(true));
    var mapper = new com.fasterxml.jackson.databind.ObjectMapper();
    var request =
        (com.fasterxml.jackson.databind.node.ObjectNode)
            mapper.readTree(
                multilingualTenantTestDataBuilder
                    .withId(1L)
                    .withName("tenant")
                    .withLicensing(5)
                    .withSubdomain("happylife")
                    .withSettingTopicsInRegistrationEnabled(false)
                    .jsonify());
    var settings = (com.fasterxml.jackson.databind.node.ObjectNode) request.get("settings");
    settings.put("featureTopicsEnabled", false);
    settings.put("topicsInRegistrationEnabled", false);
    var singleTenantAdmin =
        new AuthenticationMockBuilder().withUserRole(SINGLE_TENANT_ADMIN.getValue()).build();

    mockMvc
        .perform(
            put(EXISTING_TENANT_VIA_ADMIN)
                .with(authentication(singleTenantAdmin))
                .contentType(APPLICATION_JSON)
                .content(mapper.writeValueAsString(request)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.settings.featureTopicsEnabled", is(true)))
        .andExpect(jsonPath("$.settings.topicsInRegistrationEnabled", is(true)));

    mockMvc
        .perform(get(EXISTING_TENANT_VIA_ADMIN).with(authentication(singleTenantAdmin)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.settings.featureTopicsEnabled", is(true)))
        .andExpect(jsonPath("$.settings.topicsInRegistrationEnabled", is(true)));
  }

  @Test
  void createTenant_Should_rejectFirstReplyPublicationWithoutSourceDisclosure() throws Exception {
    long tenantCount = tenantRepository.count();
    var request =
        new MultilingualTenantTestDataBuilder()
            .withName("First reply tenant")
            .withSubdomain("firstreplytenant")
            .withLicensing()
            .withContent();
    request.build().getContent().setErstantwortResponseDeadlineDays(3);
    giveAuthorisationServiceReturnProperAuthoritiesForRole(TENANT_ADMIN);
    var caller = new AuthenticationMockBuilder().withUserRole(TENANT_ADMIN.getValue());

    mockMvc
        .perform(
            post(TENANTADMIN_RESOURCE)
                .with(authentication(caller.build()))
                .contentType(APPLICATION_JSON)
                .content(request.jsonify()))
        .andExpect(status().isBadRequest())
        .andExpect(header().string("X-Reason", "ERSTANTWORT_WHO_READS_ALONG_REQUIRED"));

    assertThat(tenantRepository.count()).isEqualTo(tenantCount);
  }

  private MultilingualTenantTestDataBuilder tenant1FirstReplyRequest() {
    return multilingualTenantTestDataBuilder
        .tenantDTO()
        .withSubdomain("happylife")
        .withLicensing(5)
        .withContent();
  }

  // --- Träger legal name and contact (Frank, 2026-09-23): the mail footer names the Träger's own
  // sender block, so the tenant carries an optional full legal name plus a contact e-mail and
  // phone.

  private static final String LEGAL_NAME =
      "Caritasverband für die Erzdiözese Musterstadt e.V. – Fachbereich Online-Beratung";

  private String tenant1RequestWith(String legalNameAndContactJson) throws Exception {
    String base =
        multilingualTenantTestDataBuilder
            .tenantDTO()
            .withSubdomain("happylife")
            .withLicensing(5)
            .jsonify();
    return withFields(base, legalNameAndContactJson);
  }

  /**
   * Merges extra JSON fields into a serialized request. The serialized DTO already carries these
   * keys as null, so appending them as text sent duplicate keys, which Jackson 3.1 (Spring Boot
   * 4.0.7) no longer resolves to the last value.
   */
  private static String withFields(String base, String fieldsJson) throws Exception {
    var mapper = new com.fasterxml.jackson.databind.ObjectMapper();
    var merged = (com.fasterxml.jackson.databind.node.ObjectNode) mapper.readTree(base);
    merged.setAll(
        (com.fasterxml.jackson.databind.node.ObjectNode) mapper.readTree("{" + fieldsJson + "}"));
    return mapper.writeValueAsString(merged);
  }

  private String tenant1RequestWithoutLegalNameAndContact() {
    return multilingualTenantTestDataBuilder
        .tenantDTO()
        .withSubdomain("happylife")
        .withLicensing(5)
        .jsonify();
  }

  @Test
  void updateTenant_Should_storeLegalNameAndContact_And_serveThemOnTheAdminAndTechnicalReads()
      throws Exception {
    putTenant1AsTenantAdmin(
            tenant1RequestWith(
                "\"legalName\":\""
                    + LEGAL_NAME
                    + "\",\"contactEmail\":\"beratung@caritas-musterstadt.de\","
                    + "\"contactPhone\":\"+49 761 200-0\""))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.legalName", is(LEGAL_NAME)))
        .andExpect(jsonPath("$.contactEmail", is("beratung@caritas-musterstadt.de")))
        .andExpect(jsonPath("$.contactPhone", is("+49 761 200-0")));

    var builder = new AuthenticationMockBuilder();
    mockMvc
        .perform(
            get(EXISTING_TENANT_VIA_ADMIN)
                .with(authentication(builder.withUserRole(TENANT_ADMIN.getValue()).build())))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.legalName", is(LEGAL_NAME)))
        .andExpect(jsonPath("$.contactEmail", is("beratung@caritas-musterstadt.de")))
        .andExpect(jsonPath("$.contactPhone", is("+49 761 200-0")));

    // GET /tenant/{id} is what UserService reads (as the technical user) for the mail footer.
    mockMvc
        .perform(
            get(EXISTING_TENANT)
                .with(authentication(builder.withUserRole(TENANT_ADMIN.getValue()).build())))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.legalName", is(LEGAL_NAME)))
        .andExpect(jsonPath("$.contactEmail", is("beratung@caritas-musterstadt.de")))
        .andExpect(jsonPath("$.contactPhone", is("+49 761 200-0")));
  }

  @Test
  void updateTenant_Should_keepLegalNameAndContact_When_anOlderClientOmitsThem() throws Exception {
    putTenant1AsTenantAdmin(
            tenant1RequestWith(
                "\"legalName\":\""
                    + LEGAL_NAME
                    + "\",\"contactEmail\":\"beratung@caritas-musterstadt.de\","
                    + "\"contactPhone\":\"+49 761 200-0\""))
        .andExpect(status().isOk());

    // An Admin build that predates the fields sends the whole tenant without them. Treating
    // "absent" as "empty" would silently wipe what the Träger entered on every unrelated save.
    putTenant1AsTenantAdmin(tenant1RequestWithoutLegalNameAndContact())
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.legalName", is(LEGAL_NAME)))
        .andExpect(jsonPath("$.contactEmail", is("beratung@caritas-musterstadt.de")))
        .andExpect(jsonPath("$.contactPhone", is("+49 761 200-0")));
  }

  @Test
  void updateTenant_Should_clearLegalNameAndContact_When_sentBlank() throws Exception {
    putTenant1AsTenantAdmin(
            tenant1RequestWith(
                "\"legalName\":\""
                    + LEGAL_NAME
                    + "\",\"contactEmail\":\"beratung@caritas-musterstadt.de\","
                    + "\"contactPhone\":\"+49 761 200-0\""))
        .andExpect(status().isOk());

    putTenant1AsTenantAdmin(
            tenant1RequestWith("\"legalName\":\"  \",\"contactEmail\":\"\",\"contactPhone\":\"\""))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.legalName").doesNotExist())
        .andExpect(jsonPath("$.contactEmail").doesNotExist())
        .andExpect(jsonPath("$.contactPhone").doesNotExist());

    // Blank is stored as NULL, so "not entered" has one representation and never overrides the
    // platform owner's value in a mail footer.
    org.assertj.core.api.Assertions.assertThat(
            jdbcTemplate.queryForMap(
                "SELECT legal_name, contact_email, contact_phone FROM tenant WHERE id = 1"))
        .containsEntry("LEGAL_NAME", null)
        .containsEntry("CONTACT_EMAIL", null)
        .containsEntry("CONTACT_PHONE", null);
  }

  @Test
  void updateTenant_Should_letSingleTenantAdminSetOwnLegalNameAndContact() throws Exception {
    when(authorisationService.findTenantIdInAccessToken()).thenReturn(Optional.of(1L));
    when(authorisationService.hasRole(SINGLE_TENANT_ADMIN.getValue())).thenReturn(true);
    when(consultingTypeService.getConsultingTypesByTenantId(1))
        .thenReturn(
            new com.vi.tenantservice.consultingtypeservice.generated.web.model
                    .FullConsultingTypeResponseDTO()
                .id(CONSULTING_TYPE_ID)
                .isVideoCallAllowed(true)
                .languageFormal(true));
    var builder = new AuthenticationMockBuilder();

    mockMvc
        .perform(
            put(EXISTING_TENANT_VIA_ADMIN)
                .with(authentication(builder.withUserRole(SINGLE_TENANT_ADMIN.getValue()).build()))
                .contentType(APPLICATION_JSON)
                .content(
                    tenant1RequestWith(
                        "\"legalName\":\""
                            + LEGAL_NAME
                            + "\",\"contactEmail\":\"beratung@caritas-musterstadt.de\"")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.legalName", is(LEGAL_NAME)))
        .andExpect(jsonPath("$.contactEmail", is("beratung@caritas-musterstadt.de")));
  }

  @Test
  void updateTenant_Should_rejectSingleTenantAdminSettingLegalNameOfAnotherTenant()
      throws Exception {
    when(authorisationService.findTenantIdInAccessToken()).thenReturn(Optional.of(2L));
    when(authorisationService.hasRole(SINGLE_TENANT_ADMIN.getValue())).thenReturn(true);
    var builder = new AuthenticationMockBuilder();

    mockMvc
        .perform(
            put(EXISTING_TENANT_VIA_ADMIN)
                .with(authentication(builder.withUserRole(SINGLE_TENANT_ADMIN.getValue()).build()))
                .contentType(APPLICATION_JSON)
                .content(tenant1RequestWith("\"legalName\":\"" + LEGAL_NAME + "\"")))
        .andExpect(status().isForbidden());

    org.assertj.core.api.Assertions.assertThat(
            jdbcTemplate.queryForObject("SELECT legal_name FROM tenant WHERE id = 1", String.class))
        .isNull();
  }

  @Test
  void updateTenant_Should_rejectContactEmailThatIsNoEmailAddress() throws Exception {
    putTenant1AsTenantAdmin(tenant1RequestWith("\"contactEmail\":\"beratung at caritas\""))
        .andExpect(status().isBadRequest());
  }

  @Test
  void updateTenant_Should_rejectLegalNameAndPhoneLongerThanTheOperatorFields() throws Exception {
    putTenant1AsTenantAdmin(tenant1RequestWith("\"legalName\":\"" + "x".repeat(256) + "\""))
        .andExpect(status().isBadRequest());
    putTenant1AsTenantAdmin(tenant1RequestWith("\"contactPhone\":\"" + "1".repeat(65) + "\""))
        .andExpect(status().isBadRequest());
  }

  @Test
  void updateTenant_Should_stripMarkupFromLegalNameAndContact() throws Exception {
    putTenant1AsTenantAdmin(
            tenant1RequestWith(
                "\"legalName\":\"Caritas e.V."
                    + SCRIPT_CONTENT
                    + "\",\"contactPhone\":\"0761 200"
                    + SCRIPT_CONTENT
                    + "\""))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.legalName", is("Caritas e.V.")))
        .andExpect(jsonPath("$.contactPhone", is("0761 200")));
  }

  @Test
  void createTenant_Should_storeLegalNameAndContact() throws Exception {
    AuthenticationMockBuilder builder = new AuthenticationMockBuilder();
    giveAuthorisationServiceReturnProperAuthoritiesForRole(TENANT_ADMIN);
    String base =
        multilingualTenantTestDataBuilder
            .withId(null)
            .withName("tenant")
            .withSubdomain("legalname")
            .withLicensing()
            .jsonify();
    mockMvc
        .perform(
            post(TENANTADMIN_RESOURCE)
                .with(authentication(builder.withUserRole(TENANT_ADMIN.getValue()).build()))
                .contentType(APPLICATION_JSON)
                .content(
                    withFields(
                        base,
                        "\"legalName\":\""
                            + LEGAL_NAME
                            + "\",\"contactEmail\":\"beratung@caritas-musterstadt.de\","
                            + "\"contactPhone\":\"\"")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.legalName", is(LEGAL_NAME)))
        .andExpect(jsonPath("$.contactEmail", is("beratung@caritas-musterstadt.de")))
        .andExpect(jsonPath("$.contactPhone").doesNotExist());
  }

  // --- Träger DPO (ORISO-Admin#1067): optional, inherited by the Träger's Beratungsstellen.

  private static final String DPO_JSON =
      "\"dataProtectionOfficer\":{\"nameAndLegalForm\":\"Dr. Maria Muster\","
          + "\"street\":\"Musterstraße 1\",\"postcode\":\"79106\",\"city\":\"Freiburg\","
          + "\"phoneNumber\":\"+49 761 200-0\",\"email\":\"datenschutz@caritas.de\"}";

  @Test
  void updateTenant_Should_storeDataProtectionOfficer_And_serveItOnAdminAndPublicReads()
      throws Exception {
    putTenant1AsTenantAdmin(tenant1RequestWith(DPO_JSON))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.dataProtectionOfficer.nameAndLegalForm", is("Dr. Maria Muster")))
        .andExpect(jsonPath("$.dataProtectionOfficer.phoneNumber", is("+49 761 200-0")));

    var builder = new AuthenticationMockBuilder();
    mockMvc
        .perform(
            get(EXISTING_TENANT_VIA_ADMIN)
                .with(authentication(builder.withUserRole(TENANT_ADMIN.getValue()).build())))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.dataProtectionOfficer.email", is("datenschutz@caritas.de")));

    // AgencyService reads the Träger DPO from the public restricted read (no token there).
    mockMvc
        .perform(get(EXISTING_PUBLIC_TENANT).contentType(APPLICATION_JSON))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.dataProtectionOfficer.nameAndLegalForm", is("Dr. Maria Muster")))
        .andExpect(jsonPath("$.dataProtectionOfficer.city", is("Freiburg")));
  }

  @Test
  void updateTenant_Should_keepDataProtectionOfficer_When_omitted_And_clearIt_When_allBlank()
      throws Exception {
    putTenant1AsTenantAdmin(tenant1RequestWith(DPO_JSON)).andExpect(status().isOk());

    putTenant1AsTenantAdmin(tenant1RequestWithoutLegalNameAndContact())
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.dataProtectionOfficer.nameAndLegalForm", is("Dr. Maria Muster")));

    putTenant1AsTenantAdmin(
            tenant1RequestWith(
                "\"dataProtectionOfficer\":{\"nameAndLegalForm\":\" \",\"email\":\"\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.dataProtectionOfficer").doesNotExist());
    org.assertj.core.api.Assertions.assertThat(
            jdbcTemplate.queryForObject(
                "SELECT data_protection_officer FROM tenant WHERE id = 1", String.class))
        .isNull();
  }

  @Test
  void updateTenant_Should_stripMarkupFromDataProtectionOfficer() throws Exception {
    putTenant1AsTenantAdmin(
            tenant1RequestWith(
                "\"dataProtectionOfficer\":{\"nameAndLegalForm\":\"Dr. Muster"
                    + SCRIPT_CONTENT
                    + "\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.dataProtectionOfficer.nameAndLegalForm", is("Dr. Muster")));
  }

  @Test
  void updateTenant_Should_rejectDataProtectionOfficerEmailThatIsNoEmailAddress() throws Exception {
    putTenant1AsTenantAdmin(
            tenant1RequestWith("\"dataProtectionOfficer\":{\"email\":\"datenschutz at caritas\"}"))
        .andExpect(status().isBadRequest());
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "{}|true|false",
        "{\"featureSystemNotificationEmailsEnabled\":false}|false|false",
        "{\"featureSystemNotificationEmailsEnabled\":true}|true|true"
      })
  void publicMailCapabilityReflectsDeliveryWhileAdminRetainsItsEditingDefault(
      String stored, boolean deliveryEnabled, boolean editorEnabled) throws Exception {
    jdbcTemplate.update("UPDATE tenant SET settings = ? WHERE id = 1", stored);
    var flag = "$.settings.featureSystemNotificationEmailsEnabled";
    mockMvc
        .perform(get(EXISTING_PUBLIC_TENANT))
        .andExpect(status().isOk())
        .andExpect(jsonPath(flag).value(deliveryEnabled));
    giveAuthorisationServiceReturnProperAuthoritiesForRole(TENANT_ADMIN);
    mockMvc
        .perform(
            get(EXISTING_TENANT)
                .with(
                    authentication(
                        new AuthenticationMockBuilder()
                            .withUserRole(TENANT_ADMIN.getValue())
                            .build())))
        .andExpect(status().isOk())
        .andExpect(jsonPath(flag).value(editorEnabled));
  }

  @Test
  void publicRead_Should_fillPlatformDpoToken_While_authenticatedReadKeepsItForTheEditor()
      throws Exception {
    jdbcTemplate.update("DELETE FROM platform_dpia_master_data");
    jdbcTemplate.update(
        "INSERT INTO platform_dpia_master_data (id, operator_dpo_name, update_date)"
            + " VALUES (1, 'Dr. Paula Plattform', CURRENT_TIMESTAMP)");
    jdbcTemplate.update(
        "UPDATE tenant SET content_privacy = ? WHERE id = 1",
        "{\"de\":\"<p>DSB: {<!-- -->{Plattform_Datenschutzbeauftragte}}</p>\"}");
    try {
      mockMvc
          .perform(get(EXISTING_PUBLIC_TENANT).contentType(APPLICATION_JSON))
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.content.privacy", is("<p>DSB: Dr. Paula Plattform</p>")))
          .andExpect(
              jsonPath("$.content.privacyLanguages.de", is("<p>DSB: Dr. Paula Plattform</p>")));

      // The Admin editor seeds from GET /tenant/{id}; a filled-in value there would be saved back
      // over the token on the next publish.
      var builder = new AuthenticationMockBuilder();
      giveAuthorisationServiceReturnProperAuthoritiesForRole(TENANT_ADMIN);
      mockMvc
          .perform(
              get(EXISTING_TENANT)
                  .with(authentication(builder.withUserRole(TENANT_ADMIN.getValue()).build())))
          .andExpect(status().isOk())
          .andExpect(
              jsonPath(
                  "$.content.privacy",
                  is("<p>DSB: {<!-- -->{Plattform_Datenschutzbeauftragte}}</p>")));
    } finally {
      jdbcTemplate.update("DELETE FROM platform_dpia_master_data");
    }
  }

  /**
   * A-W3: a Träger created while no default consulting type was configured has none in the
   * ConsultingTypeService. Saving its form of address used to end in a NullPointerException (HTTP
   * 500); it must create the Träger's consulting type and store the chosen value.
   */
  @Test
  void updateTenantCreatesTheMissingConsultingTypeWhenTheFormOfAddressIsSaved() throws Exception {
    giveAuthorisationServiceReturnProperAuthoritiesForRole(TENANT_ADMIN);
    when(consultingTypeService.getConsultingTypesByTenantId(1)).thenReturn(null);
    when(consultingTypeService.createDefaultConsultingTypes(1L))
        .thenReturn(
            new FullConsultingTypeResponseDTO().id(CONSULTING_TYPE_ID).languageFormal(true));
    when(consultingTypeService.patchConsultingType(eq(1), eq(CONSULTING_TYPE_ID), any(), any()))
        .thenReturn(
            new FullConsultingTypeResponseDTO().id(CONSULTING_TYPE_ID).languageFormal(false));
    var request =
        multilingualTenantTestDataBuilder
            .tenantDTO()
            .withId(1L)
            .withSubdomain("happylife")
            .withLicensing(5)
            .withSettings();
    request
        .build()
        .getSettings()
        .setExtendedSettings(
            new com.vi.tenantservice.api.model.ConsultingTypePatchDTO().languageFormal(false));

    mockMvc
        .perform(
            put(EXISTING_TENANT_VIA_ADMIN)
                .with(
                    authentication(
                        new AuthenticationMockBuilder()
                            .withUserRole(TENANT_ADMIN.getValue())
                            .build()))
                .contentType(APPLICATION_JSON)
                .content(request.jsonify()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.settings.extendedSettings.languageFormal").value(false));

    verify(consultingTypeService).createDefaultConsultingTypes(1L);
    verify(consultingTypeService)
        .patchConsultingType(
            eq(1),
            eq(CONSULTING_TYPE_ID),
            argThat(patch -> patch != null && Boolean.FALSE.equals(patch.getLanguageFormal())),
            any());
  }

  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  void unchangedOrEmptyPartialSettingsPreserveStoredFields(boolean includeFormal) throws Exception {
    giveAuthorisationServiceReturnProperAuthoritiesForRole(TENANT_ADMIN);
    when(consultingTypeService.getConsultingTypesByTenantId(1))
        .thenReturn(
            new FullConsultingTypeResponseDTO()
                .id(CONSULTING_TYPE_ID)
                .tenantId(1)
                .languageFormal(true)
                .isVideoCallAllowed(true));
    var requested = new com.vi.tenantservice.api.model.ConsultingTypePatchDTO();
    if (includeFormal) {
      requested.setLanguageFormal(true);
    }

    putTenant1WithExtendedSettings(requested)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.settings.extendedSettings.languageFormal").value(true))
        .andExpect(jsonPath("$.settings.extendedSettings.isVideoCallAllowed").value(true));

    verify(consultingTypeService).getConsultingTypesByTenantId(1);
    org.mockito.Mockito.verifyNoMoreInteractions(consultingTypeService);
  }

  @Test
  void aMatchingCreateResponseIsAlreadyTheSourceForEnrichment() throws Exception {
    giveAuthorisationServiceReturnProperAuthoritiesForRole(TENANT_ADMIN);
    when(consultingTypeService.createDefaultConsultingTypes(1L))
        .thenReturn(
            new FullConsultingTypeResponseDTO()
                .id(CONSULTING_TYPE_ID)
                .tenantId(1)
                .languageFormal(true)
                .isVideoCallAllowed(false));

    putTenant1WithExtendedSettings(
            new com.vi.tenantservice.api.model.ConsultingTypePatchDTO().languageFormal(true))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.settings.extendedSettings.languageFormal").value(true))
        .andExpect(jsonPath("$.settings.extendedSettings.isVideoCallAllowed").value(false));

    verify(consultingTypeService).getConsultingTypesByTenantId(1);
    verify(consultingTypeService).createDefaultConsultingTypes(1L);
    org.mockito.Mockito.verifyNoMoreInteractions(consultingTypeService);
  }

  /** Saving another card must not create a consulting type the admin never asked for. */
  @Test
  void updateTenantWithoutExtendedSettingsLeavesAMissingConsultingTypeAlone() throws Exception {
    giveAuthorisationServiceReturnProperAuthoritiesForRole(TENANT_ADMIN);
    when(consultingTypeService.getConsultingTypesByTenantId(1)).thenReturn(null);
    var request =
        multilingualTenantTestDataBuilder
            .tenantDTO()
            .withId(1L)
            .withSubdomain("happylife")
            .withLicensing(5)
            .withSettings();
    request.build().getSettings().setExtendedSettings(null);

    mockMvc
        .perform(
            put(EXISTING_TENANT_VIA_ADMIN)
                .with(
                    authentication(
                        new AuthenticationMockBuilder()
                            .withUserRole(TENANT_ADMIN.getValue())
                            .build()))
                .contentType(APPLICATION_JSON)
                .content(request.jsonify()))
        .andExpect(status().isOk());

    verify(consultingTypeService).getConsultingTypesByTenantId(1);
    verify(consultingTypeService, org.mockito.Mockito.never()).createDefaultConsultingTypes(1L);
    Mockito.verifyNoInteractions(applicationSettingsService);
  }

  /** An extended-settings object without any value must not create a consulting type either. */
  @Test
  void updateTenantWithEmptyExtendedSettingsLeavesAMissingConsultingTypeAlone() throws Exception {
    giveAuthorisationServiceReturnProperAuthoritiesForRole(TENANT_ADMIN);
    when(consultingTypeService.getConsultingTypesByTenantId(1)).thenReturn(null);

    putTenant1WithExtendedSettings(new com.vi.tenantservice.api.model.ConsultingTypePatchDTO())
        .andExpect(status().isOk());

    verify(consultingTypeService).getConsultingTypesByTenantId(1);
    verify(consultingTypeService, org.mockito.Mockito.never()).createDefaultConsultingTypes(1L);
    verify(consultingTypeService, org.mockito.Mockito.never())
        .patchConsultingType(any(), any(), any(), any());
  }

  @Test
  void retryAfterAnUncertainCreateReusesTheTypeAlreadyCreated() throws Exception {
    giveAuthorisationServiceReturnProperAuthoritiesForRole(TENANT_ADMIN);
    when(consultingTypeService.getConsultingTypesByTenantId(1))
        .thenReturn(null)
        .thenReturn(
            new FullConsultingTypeResponseDTO()
                .id(CONSULTING_TYPE_ID)
                .tenantId(1)
                .languageFormal(true));
    when(consultingTypeService.createDefaultConsultingTypes(1L))
        .thenThrow(new ResourceAccessException("Lost create response"));
    var requested =
        new com.vi.tenantservice.api.model.ConsultingTypePatchDTO().languageFormal(true);

    putTenant1WithExtendedSettings(requested)
        .andExpect(status().isBadGateway())
        .andExpect(header().string("X-Reason", "CONSULTING_SETTINGS_OUTCOME_UNKNOWN"));
    putTenant1WithExtendedSettings(requested)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.settings.extendedSettings.languageFormal").value(true));

    verify(consultingTypeService, times(2)).getConsultingTypesByTenantId(1);
    verify(consultingTypeService).createDefaultConsultingTypes(1L);
    Mockito.verifyNoMoreInteractions(consultingTypeService);
  }

  @Test
  void anUnrelatedCreateResponseMustNotBecomeThePatchTarget() throws Exception {
    giveAuthorisationServiceReturnProperAuthoritiesForRole(TENANT_ADMIN);
    when(consultingTypeService.createDefaultConsultingTypes(1L))
        .thenReturn(
            new FullConsultingTypeResponseDTO()
                .id(CONSULTING_TYPE_ID)
                .tenantId(8)
                .languageFormal(true));

    putTenant1WithExtendedSettings(
            new com.vi.tenantservice.api.model.ConsultingTypePatchDTO().languageFormal(false))
        .andExpect(status().isBadGateway())
        .andExpect(header().string("X-Reason", "CONSULTING_SETTINGS_OUTCOME_UNKNOWN"));

    verify(consultingTypeService).getConsultingTypesByTenantId(1);
    verify(consultingTypeService).createDefaultConsultingTypes(1L);
    Mockito.verifyNoMoreInteractions(consultingTypeService);
  }

  /** The create call may answer without a body; the consulting type is then read back. */
  @Test
  void updateTenantReadsTheCreatedConsultingTypeBackWhenTheCreateReturnsNoBody() throws Exception {
    giveAuthorisationServiceReturnProperAuthoritiesForRole(TENANT_ADMIN);
    when(consultingTypeService.getConsultingTypesByTenantId(1))
        .thenReturn(null)
        .thenReturn(
            new FullConsultingTypeResponseDTO().id(CONSULTING_TYPE_ID).languageFormal(true));
    when(consultingTypeService.createDefaultConsultingTypes(1L)).thenReturn(null);
    when(consultingTypeService.patchConsultingType(eq(1), eq(CONSULTING_TYPE_ID), any(), any()))
        .thenReturn(
            new FullConsultingTypeResponseDTO().id(CONSULTING_TYPE_ID).languageFormal(false));

    putTenant1WithExtendedSettings(
            new com.vi.tenantservice.api.model.ConsultingTypePatchDTO().languageFormal(false))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.settings.extendedSettings.languageFormal").value(false));

    verify(consultingTypeService, times(2)).getConsultingTypesByTenantId(1);
    verify(consultingTypeService).createDefaultConsultingTypes(1L);
    verify(consultingTypeService)
        .patchConsultingType(
            eq(1),
            eq(CONSULTING_TYPE_ID),
            argThat(patch -> patch != null && Boolean.FALSE.equals(patch.getLanguageFormal())),
            any());
  }

  /** If the consulting type still cannot be found after the create, nothing is patched. */
  @Test
  void updateTenantFailsWithoutPatchingWhenTheCreatedConsultingTypeCannotBeFound()
      throws Exception {
    giveAuthorisationServiceReturnProperAuthoritiesForRole(TENANT_ADMIN);
    when(consultingTypeService.getConsultingTypesByTenantId(1)).thenReturn(null);
    when(consultingTypeService.createDefaultConsultingTypes(1L)).thenReturn(null);

    putTenant1WithExtendedSettings(
            new com.vi.tenantservice.api.model.ConsultingTypePatchDTO().languageFormal(true))
        .andExpect(status().isBadGateway());

    verify(consultingTypeService).createDefaultConsultingTypes(1L);
    verify(consultingTypeService, org.mockito.Mockito.never())
        .patchConsultingType(any(), any(), any(), any());
  }

  /** A lost create response leaves the outcome unknown, like a lost PATCH response: 502. */
  @Test
  void updateTenantAnswersBadGatewayWhenTheConsultingTypeCreateIsLost() throws Exception {
    giveAuthorisationServiceReturnProperAuthoritiesForRole(TENANT_ADMIN);
    when(consultingTypeService.getConsultingTypesByTenantId(1)).thenReturn(null);
    when(consultingTypeService.createDefaultConsultingTypes(1L))
        .thenThrow(new ResourceAccessException("Synthetic CTS create timed out"));

    putTenant1WithExtendedSettings(
            new com.vi.tenantservice.api.model.ConsultingTypePatchDTO().languageFormal(true))
        .andExpect(status().isBadGateway());

    verify(consultingTypeService, org.mockito.Mockito.never())
        .patchConsultingType(any(), any(), any(), any());
  }

  /** An upstream 5xx on create is equally unconfirmed: 502. */
  @Test
  void updateTenantAnswersBadGatewayWhenTheConsultingTypeCreateFailsUpstream() throws Exception {
    giveAuthorisationServiceReturnProperAuthoritiesForRole(TENANT_ADMIN);
    when(consultingTypeService.getConsultingTypesByTenantId(1)).thenReturn(null);
    when(consultingTypeService.createDefaultConsultingTypes(1L))
        .thenThrow(
            new org.springframework.web.server.ResponseStatusException(
                org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE));

    putTenant1WithExtendedSettings(
            new com.vi.tenantservice.api.model.ConsultingTypePatchDTO().languageFormal(true))
        .andExpect(status().isBadGateway());
  }

  /** A refused create (4xx) stays the refusal it is. */
  @Test
  void updateTenantKeepsTheRefusalWhenTheConsultingTypeCreateIsForbidden() throws Exception {
    giveAuthorisationServiceReturnProperAuthoritiesForRole(TENANT_ADMIN);
    when(consultingTypeService.getConsultingTypesByTenantId(1)).thenReturn(null);
    when(consultingTypeService.createDefaultConsultingTypes(1L))
        .thenThrow(
            new org.springframework.web.server.ResponseStatusException(
                org.springframework.http.HttpStatus.FORBIDDEN));

    putTenant1WithExtendedSettings(
            new com.vi.tenantservice.api.model.ConsultingTypePatchDTO().languageFormal(true))
        .andExpect(status().isForbidden());
  }

  private org.springframework.test.web.servlet.ResultActions putTenant1WithExtendedSettings(
      com.vi.tenantservice.api.model.ConsultingTypePatchDTO extendedSettings) throws Exception {
    var request =
        multilingualTenantTestDataBuilder
            .tenantDTO()
            .withId(1L)
            .withSubdomain("happylife")
            .withLicensing(5)
            .withSettings();
    request.build().getSettings().setExtendedSettings(extendedSettings);
    return mockMvc.perform(
        put(EXISTING_TENANT_VIA_ADMIN)
            .with(
                authentication(
                    new AuthenticationMockBuilder().withUserRole(TENANT_ADMIN.getValue()).build()))
            .contentType(APPLICATION_JSON)
            .content(request.jsonify()));
  }

  /**
   * A-W3: GET returns {@code licensing: {allowedNumberOfUsers: null}} for a Träger without a quota.
   * Sending that body back unchanged was refused with 400 "Invalid request content".
   */
  @Test
  void updateTenantAcceptsTheUnsetLicensingQuotaItsOwnReadReturns() throws Exception {
    var mapper = new com.fasterxml.jackson.databind.ObjectMapper();
    var body =
        (com.fasterxml.jackson.databind.node.ObjectNode)
            mapper.readTree(
                multilingualTenantTestDataBuilder
                    .tenantDTO()
                    .withId(1L)
                    .withSubdomain("happylife")
                    .withSettings()
                    .jsonify());
    body.putObject("licensing").putNull("allowedNumberOfUsers");

    putTenant1AsTenantAdmin(body.toString()).andExpect(status().isOk());
  }
}
