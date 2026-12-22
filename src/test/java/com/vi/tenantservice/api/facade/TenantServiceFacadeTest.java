package com.vi.tenantservice.api.facade;

import static com.vi.tenantservice.api.util.LogAssertions.assertPrivateLogs;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.google.common.collect.Lists;
import com.google.common.collect.Maps;
import com.vi.tenantservice.api.authorisation.Authority.AuthorityValue;
import com.vi.tenantservice.api.converter.ConsultingTypePatchDTOConverter;
import com.vi.tenantservice.api.converter.EffectivePermissionSettingsApplier;
import com.vi.tenantservice.api.converter.EffectiveThemingApplier;
import com.vi.tenantservice.api.converter.InheritedBrandingEchoStripper;
import com.vi.tenantservice.api.converter.TenantConverter;
import com.vi.tenantservice.api.exception.TenantBadRequestException;
import com.vi.tenantservice.api.exception.TenantIdAllocationConflictException;
import com.vi.tenantservice.api.exception.TenantIdAllocationExhaustedException;
import com.vi.tenantservice.api.exception.TenantNotFoundException;
import com.vi.tenantservice.api.exception.TenantValidationException;
import com.vi.tenantservice.api.model.ConsultingTypePatchDTO;
import com.vi.tenantservice.api.model.Content;
import com.vi.tenantservice.api.model.InternalGroupChatPolicies;
import com.vi.tenantservice.api.model.InternalGroupChatRecipientScope;
import com.vi.tenantservice.api.model.MultilingualContent;
import com.vi.tenantservice.api.model.MultilingualTenantDTO;
import com.vi.tenantservice.api.model.OnboardingDpaAcceptanceDTO;
import com.vi.tenantservice.api.model.PermissionPolicyMode;
import com.vi.tenantservice.api.model.RecipientScopePermissionPolicy;
import com.vi.tenantservice.api.model.RestrictedTenantDTO;
import com.vi.tenantservice.api.model.Settings;
import com.vi.tenantservice.api.model.TenantAdminAllowedPermissionToggles;
import com.vi.tenantservice.api.model.TenantAdminControls;
import com.vi.tenantservice.api.model.TenantDTO;
import com.vi.tenantservice.api.model.TenantEntity;
import com.vi.tenantservice.api.model.TenantRestrictedData;
import com.vi.tenantservice.api.model.Theming;
import com.vi.tenantservice.api.service.NewTenantPresetService;
import com.vi.tenantservice.api.service.SingleDomainTenantOverrideService;
import com.vi.tenantservice.api.service.TemplateRenderer;
import com.vi.tenantservice.api.service.TemplateService;
import com.vi.tenantservice.api.service.TenantAdminControlsService;
import com.vi.tenantservice.api.service.TenantDpaStatusService;
import com.vi.tenantservice.api.service.TenantDpaStatusService.AdminSignatureForm;
import com.vi.tenantservice.api.service.TenantIdAllocationService;
import com.vi.tenantservice.api.service.TenantLegalProposalService;
import com.vi.tenantservice.api.service.TenantLegalVersionService;
import com.vi.tenantservice.api.service.TenantPermissionPolicyService;
import com.vi.tenantservice.api.service.TenantService;
import com.vi.tenantservice.api.service.TranslationService;
import com.vi.tenantservice.api.service.consultingtype.ApplicationSettingsService;
import com.vi.tenantservice.api.service.consultingtype.ConsultingSettingsTelemetry;
import com.vi.tenantservice.api.service.consultingtype.ConsultingTypeService;
import com.vi.tenantservice.api.service.consultingtype.UserAdminService;
import com.vi.tenantservice.api.tenant.SubdomainExtractor;
import com.vi.tenantservice.api.tenant.TenantResolverService;
import com.vi.tenantservice.api.validation.SubdomainValidator;
import com.vi.tenantservice.api.validation.TenantInputSanitizer;
import com.vi.tenantservice.config.security.AuthorisationService;
import com.vi.tenantservice.consultingtypeservice.generated.web.model.FullConsultingTypeResponseDTO;
import com.vi.tenantservice.consultingtypeservice.generated.web.model.NewMessageDTO;
import com.vi.tenantservice.consultingtypeservice.generated.web.model.NotificationsDTO;
import com.vi.tenantservice.consultingtypeservice.generated.web.model.TeamSessionsDTO;
import com.vi.tenantservice.consultingtypeservice.generated.web.model.WelcomeMessageDTO;
import com.vi.tenantservice.useradminservice.generated.web.model.AdminDTO;
import com.vi.tenantservice.useradminservice.generated.web.model.AdminResponseDTO;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.RestClientException;

@ExtendWith(MockitoExtension.class)
class TenantServiceFacadeTest {

  private static final Long ID = 1L;
  public static final String DE = "de";
  public static final String SINGLE_DOMAIN_SUBDOMAIN_NAME = "app";
  public static final int CONSULTING_TYPE_ID = 2;
  private final MultilingualTenantDTO tenantMultilingualDTO = getMultilingualTenantDTO();

  @Mock TemplateRenderer templateRenderer;

  private MultilingualTenantDTO getMultilingualTenantDTO() {
    var tenantDTO = new MultilingualTenantDTO();
    Settings settings = new Settings();
    settings.setExtendedSettings(new ConsultingTypePatchDTO());
    tenantDTO.settings(settings);
    return tenantDTO;
  }

  private final TenantDTO tenantDTO = new TenantDTO();
  private final MultilingualTenantDTO sanitizedTenantDTO = getMultilingualTenantDTO();
  private final RestrictedTenantDTO restrictedTenantDTO = new RestrictedTenantDTO();
  private final TenantEntity tenantEntity = new TenantEntity();

  @Mock private TenantConverter converter;

  @Spy private ConsultingTypePatchDTOConverter consultingTypePatchDTOConverter;

  @Mock private TenantService tenantService;
  @Mock private jakarta.persistence.EntityManager entityManager;

  @Mock private TenantInputSanitizer tenantInputSanitizer;

  // Real instance on purpose: the subdomain format rule is production behaviour of the facade, and
  // a mocked validator would let a malformed subdomain through every test in this class.
  @Spy private SubdomainValidator subdomainValidator = new SubdomainValidator();

  @Mock private TenantFacadeAuthorisationService tenantFacadeAuthorisationService;

  @Mock private AuthorisationService authorisationService;

  @Mock private TranslationService translationService;

  @Mock private ConsultingTypeService consultingTypeService;

  @Mock private ConsultingSettingsTelemetry settingsTelemetry;

  @Mock private ApplicationSettingsService applicationSettingsService;

  @Mock private SubdomainExtractor subdomainExtractor;

  @Mock private UserAdminService userAdminService;

  @Mock private TenantResolverService tenantResolverService;

  @Mock private TenantDpaStatusService tenantDpaStatusService;

  @Mock private com.vi.tenantservice.api.service.TenantDpaService tenantDpaService;

  @Mock
  private TenantFacadeDependentSettingsOverrideService tenantFacadeDependentSettingsOverrideService;

  @Mock private TenantAdminControlsService tenantAdminControlsService;

  @Mock private NewTenantPresetService newTenantPresetService;

  @Spy
  private EffectivePermissionSettingsApplier effectivePermissionSettingsApplier =
      new EffectivePermissionSettingsApplier();

  @Spy private EffectiveThemingApplier effectiveThemingApplier = new EffectiveThemingApplier();

  @Spy
  private InheritedBrandingEchoStripper inheritedBrandingEchoStripper =
      new InheritedBrandingEchoStripper();

  @Mock private SingleDomainTenantOverrideService singleDomainTenantOverrideService;
  @Mock private TenantIdAllocationService tenantIdAllocationService;
  @Mock private TenantPermissionPolicyService tenantPermissionPolicyService;
  @Mock private TenantLegalVersionService tenantLegalVersionService;
  @Mock private TenantLegalProposalService tenantLegalProposalService;

  @Mock private com.vi.tenantservice.api.service.DeletionAuditReporter deletionAuditReporter;

  @InjectMocks private TenantServiceFacade tenantServiceFacade;

  @BeforeEach
  public void initialize() {
    ReflectionTestUtils.setField(tenantServiceFacade, "entityManager", entityManager);
    tenantEntity.setId(ID);
    // The history service wraps the real save; the mock has to run it like the real one does.
    lenient()
        .when(tenantLegalVersionService.saveRecordingPublications(any(), any()))
        .thenAnswer(invocation -> ((Supplier<?>) invocation.getArgument(1)).get());
  }

  @Test
  void searchMeasuresRealOwnerHttpCallsAndPreservesCallerScopeHeaders() {
    var server =
        new com.github.tomakehurst.wiremock.WireMockServer(
            com.github.tomakehurst.wiremock.core.WireMockConfiguration.options().dynamicPort());
    server.start();
    try {
      server.stubFor(
          com.github.tomakehurst.wiremock.client.WireMock.get(
                  com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo(
                      "/useradmin/tenantadmins"))
              .willReturn(
                  com.github.tomakehurst.wiremock.client.WireMock.aResponse()
                      .withHeader("Content-Type", "application/json")
                      .withBody("[{\"_embedded\":{\"email\":\"owner@example.test\"}}]")
                      .withFixedDelay(10)));
      var factory =
          new com.vi.tenantservice.api.config.apiclient.UserAdminServiceApiControllerFactory();
      org.springframework.test.util.ReflectionTestUtils.setField(
          factory, "userServiceApiUrl", server.baseUrl());
      org.springframework.test.util.ReflectionTestUtils.setField(
          factory, "restTemplate", new org.springframework.web.client.RestTemplate());
      var headers = new org.springframework.http.HttpHeaders();
      headers.set("Authorization", "Bearer synthetic-test");
      headers.set("X-CSRF-TOKEN", "synthetic-csrf");
      var supplier = mock(com.vi.tenantservice.api.service.httpheader.SecurityHeaderSupplier.class);
      when(supplier.getKeycloakAndCsrfHttpHeaders())
          .thenAnswer(ignored -> new org.springframework.http.HttpHeaders(headers));
      when(tenantResolverService.tryResolve()).thenReturn(Optional.of(42L));
      var owner = new UserAdminService(tenantResolverService, factory, supplier);
      org.springframework.test.util.ReflectionTestUtils.setField(
          tenantServiceFacade, "userAdminService", owner);
      var ids = java.util.stream.LongStream.rangeClosed(1, 12).boxed().toList();
      when(tenantService.searchableTenantIds(Optional.empty())).thenReturn(ids);
      var data = mock(com.vi.tenantservice.api.model.TenantData.class);
      when(data.getId()).thenReturn(12L);
      when(tenantService.searchTenantData(any(), any(), any(), any()))
          .thenReturn(new org.springframework.data.domain.PageImpl<>(List.of(data)));
      long start = System.nanoTime();
      var result = tenantServiceFacade.findTenantsExceptTechnicalByInfix("owner", 0, 1, "id", true);
      long elapsed = java.util.concurrent.TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
      assertThat(result.get("totalElements")).isEqualTo(1);
      server.verify(
          12,
          com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor(
                  com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo(
                      "/useradmin/tenantadmins"))
              .withHeader(
                  "Authorization",
                  com.github.tomakehurst.wiremock.client.WireMock.equalTo("Bearer synthetic-test"))
              .withHeader(
                  "X-CSRF-TOKEN",
                  com.github.tomakehurst.wiremock.client.WireMock.equalTo("synthetic-csrf"))
              .withHeader(
                  "tenantId", com.github.tomakehurst.wiremock.client.WireMock.equalTo("42")));
      verify(tenantService)
          .searchTenantData(
              eq(List.of("owner")),
              eq(java.util.Map.of("owner", Set.copyOf(ids))),
              any(),
              eq(Optional.empty()));
      System.out.println(
          "TENANT_SEARCH_HTTP candidates="
              + ids.size()
              + " calls="
              + server.getAllServeEvents().size()
              + " elapsedMs="
              + elapsed
              + " artificialDelayMsPerCall=10");
    } finally {
      server.stop();
    }
  }

  @Test
  void searchResolvesAllCandidateEmailsBeforePagingAndReusesForEnrichment() {
    when(tenantService.searchableTenantIds(Optional.empty())).thenReturn(List.of(1L, 2L));
    when(userAdminService.getTenantAdmins(1))
        .thenReturn(
            List.of(
                new AdminResponseDTO().embedded(new AdminDTO().email("Müller@example.test")),
                new AdminResponseDTO().embedded(new AdminDTO().email("second@example.test"))));
    when(userAdminService.getTenantAdmins(2)).thenReturn(List.of());
    var data = mock(com.vi.tenantservice.api.model.TenantData.class);
    when(data.getId()).thenReturn(1L);
    when(tenantService.searchTenantData(eq(List.of("muller", "second")), any(), any(), any()))
        .thenReturn(new org.springframework.data.domain.PageImpl<>(List.of(data)));
    var result =
        tenantServiceFacade.findTenantsExceptTechnicalByInfix(
            "MULLER\u2003second", 0, 1, "id", true);
    assertThat(result.get("totalElements")).isEqualTo(1);
    verify(tenantService)
        .searchTenantData(
            eq(List.of("muller", "second")),
            eq(java.util.Map.of("muller", Set.of(1L), "second", Set.of(1L))),
            any(),
            eq(Optional.empty()));
    verify(userAdminService, times(1)).getTenantAdmins(1);
    verify(userAdminService, times(1)).getTenantAdmins(2);
  }

  @Test
  void searchOwnerFailureIsExplicitAndDoesNotRunPagedQuery() {
    when(tenantService.searchableTenantIds(Optional.empty())).thenReturn(List.of(1L));
    when(userAdminService.getTenantAdmins(1))
        .thenThrow(new IllegalStateException("owner unavailable"));
    assertThrows(
        IllegalStateException.class,
        () -> tenantServiceFacade.findTenantsExceptTechnicalByInfix("email", 0, 1, "id", true));
    verify(tenantService, never()).searchTenantData(any(), any(), any(), any());
  }

  @Test
  void clearedAndSentinelSearchDoNotResolveCandidateOwners() {
    when(tenantService.searchTenantData(eq(List.of()), eq(java.util.Map.of()), any(), any()))
        .thenReturn(org.springframework.data.domain.Page.empty());
    tenantServiceFacade.findTenantsExceptTechnicalByInfix(null, 0, 1, "id", true);
    tenantServiceFacade.findTenantsExceptTechnicalByInfix(" \u2003 ", 0, 1, "id", true);
    tenantServiceFacade.findTenantsExceptTechnicalByInfix("*", 0, 1, "id", true);
    verify(tenantService, never()).searchableTenantIds(any());
    verifyNoInteractions(userAdminService);
  }

  @Test
  void purgeTenantMarkedForDeletion_Should_removeTheRowWithItsSignatureEvidence() {
    tenantEntity.setDeleteDate(java.time.LocalDateTime.of(2026, 11, 20, 3, 0));
    when(tenantService.findTenantById(ID)).thenReturn(Optional.of(tenantEntity));

    tenantServiceFacade.purgeTenantMarkedForDeletion(ID);

    var order = inOrder(tenantDpaService, tenantService);
    order.verify(tenantDpaService).deleteSignaturesForTenant(ID);
    order.verify(tenantService).delete(tenantEntity);
  }

  @Test
  void purgeTenantMarkedForDeletion_Should_refuse_When_theTraegerIsNotMarked() {
    when(tenantService.findTenantById(ID)).thenReturn(Optional.of(tenantEntity));

    var thrown =
        org.junit.jupiter.api.Assertions.assertThrows(
            org.springframework.web.server.ResponseStatusException.class,
            () -> tenantServiceFacade.purgeTenantMarkedForDeletion(ID));

    assertThat(thrown.getStatusCode().value()).isEqualTo(409);
    verify(tenantService, never()).delete(any());
    verifyNoInteractions(tenantDpaService);
  }

  @Test
  void purgeTenantMarkedForDeletion_Should_answerNotFound_When_theTraegerIsAlreadyGone() {
    when(tenantService.findTenantById(ID)).thenReturn(Optional.empty());

    org.junit.jupiter.api.Assertions.assertThrows(
        com.vi.tenantservice.api.exception.TenantNotFoundException.class,
        () -> tenantServiceFacade.purgeTenantMarkedForDeletion(ID));

    verifyNoInteractions(tenantDpaService);
  }

  @Test
  void deleteTenant_Should_markTheTraegerThenCascade_AndReportItAsScheduled() {
    when(tenantService.findTenantById(ID)).thenReturn(Optional.of(tenantEntity));
    when(tenantService.markForDeletion(ID)).thenReturn(true);
    var cascaded = cascadeResult(true);
    when(userAdminService.markTenantContentsForDeletion(ID)).thenReturn(cascaded);

    var result = tenantServiceFacade.deleteTenant(ID);

    assertThat(result).isSameAs(cascaded);
    var order =
        inOrder(
            tenantFacadeAuthorisationService,
            tenantService,
            deletionAuditReporter,
            userAdminService);
    order.verify(tenantFacadeAuthorisationService).assertCanDeleteTenant();
    order.verify(tenantService).markForDeletion(ID);
    order.verify(deletionAuditReporter).reportTenantScheduled(ID);
    order.verify(userAdminService).markTenantContentsForDeletion(ID);
    // The row stays until the nightly jobs have removed everything in it (ORISO-Admin#1525).
    verify(tenantService, never()).delete(any());
    verify(deletionAuditReporter, never()).reportTenantExecuted(any());
  }

  @Test
  void deleteTenant_Should_repeatOnlyTheCascade_When_theTraegerIsAlreadyInDeletion() {
    when(tenantService.findTenantById(ID)).thenReturn(Optional.of(tenantEntity));
    when(tenantService.markForDeletion(ID)).thenReturn(false);
    when(userAdminService.markTenantContentsForDeletion(ID)).thenReturn(cascadeResult(true));

    tenantServiceFacade.deleteTenant(ID);

    verify(userAdminService).markTenantContentsForDeletion(ID);
    verifyNoInteractions(deletionAuditReporter);
  }

  @Test
  void deleteTenant_Should_keepTheMarkAndAnswerServiceUnavailable_When_UserServiceIsDown() {
    when(tenantService.findTenantById(ID)).thenReturn(Optional.of(tenantEntity));
    when(tenantService.markForDeletion(ID)).thenReturn(true);
    when(userAdminService.markTenantContentsForDeletion(ID))
        .thenThrow(new org.springframework.web.client.ResourceAccessException("down"));

    var thrown =
        org.junit.jupiter.api.Assertions.assertThrows(
            org.springframework.web.server.ResponseStatusException.class,
            () -> tenantServiceFacade.deleteTenant(ID));

    assertThat(thrown.getStatusCode().value()).isEqualTo(503);
    verify(deletionAuditReporter).reportTenantScheduled(ID);
    verify(tenantService, never()).delete(any());
  }

  @Test
  void deleteTenant_Should_refuseEverything_When_theCallerIsNotThePlatformAdministrator() {
    org.mockito.Mockito.doThrow(
            new org.springframework.security.access.AccessDeniedException("Träger admin"))
        .when(tenantFacadeAuthorisationService)
        .assertCanDeleteTenant();

    org.junit.jupiter.api.Assertions.assertThrows(
        org.springframework.security.access.AccessDeniedException.class,
        () -> tenantServiceFacade.deleteTenant(ID));

    verify(tenantService, never()).markForDeletion(any());
    verifyNoInteractions(userAdminService, deletionAuditReporter);
  }

  @Test
  void deleteTenant_Should_refuseTheMainTenant_When_singleDomainMultitenancyRunsUnderIt() {
    givenMainTenantSetting("Main");
    tenantEntity.setSubdomain("main");
    when(tenantService.findTenantById(ID)).thenReturn(Optional.of(tenantEntity));

    var thrown =
        org.junit.jupiter.api.Assertions.assertThrows(
            com.vi.tenantservice.api.exception.TenantValidationException.class,
            () -> tenantServiceFacade.deleteTenant(ID));

    assertThat(thrown.getStatusExceptionReason())
        .isEqualTo(
            com.vi.tenantservice.api.exception.httpresponse.HttpStatusExceptionReason
                .MAIN_TENANT_NOT_DELETABLE);
    verify(tenantService, never()).markForDeletion(any());
    verifyNoInteractions(userAdminService, deletionAuditReporter);
  }

  @Test
  void
      deleteTenant_Should_deleteAnotherTraeger_When_singleDomainMultitenancyRunsUnderAMainTenant() {
    givenMainTenantSetting("main");
    tenantEntity.setSubdomain("other");
    when(tenantService.findTenantById(ID)).thenReturn(Optional.of(tenantEntity));
    when(tenantService.markForDeletion(ID)).thenReturn(true);
    when(userAdminService.markTenantContentsForDeletion(ID)).thenReturn(cascadeResult(true));

    tenantServiceFacade.deleteTenant(ID);

    verify(tenantService).markForDeletion(ID);
  }

  @Test
  void deleteTenant_Should_markNothing_When_theMainTenantSettingCannotBeRead() {
    ReflectionTestUtils.setField(tenantServiceFacade, "multitenancyWithSingleDomain", true);
    when(applicationSettingsService.getApplicationSettings())
        .thenThrow(new org.springframework.web.client.ResourceAccessException("down"));
    when(tenantService.findTenantById(ID)).thenReturn(Optional.of(tenantEntity));

    var thrown =
        org.junit.jupiter.api.Assertions.assertThrows(
            org.springframework.web.server.ResponseStatusException.class,
            () -> tenantServiceFacade.deleteTenant(ID));

    assertThat(thrown.getStatusCode().value()).isEqualTo(503);
    verify(tenantService, never()).markForDeletion(any());
    verifyNoInteractions(userAdminService);
  }

  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.NullAndEmptySource
  @org.junit.jupiter.params.provider.ValueSource(strings = {"  "})
  void deleteTenant_Should_markNothing_When_theMainTenantSettingHasNoValue(String value) {
    tenantEntity.setSubdomain("any");
    givenMainTenantSetting(value);
    when(tenantService.findTenantById(ID)).thenReturn(Optional.of(tenantEntity));

    var thrown =
        org.junit.jupiter.api.Assertions.assertThrows(
            org.springframework.web.server.ResponseStatusException.class,
            () -> tenantServiceFacade.deleteTenant(ID));

    assertThat(thrown.getStatusCode().value()).isEqualTo(503);
    verify(tenantService, never()).markForDeletion(any());
    verifyNoInteractions(userAdminService, deletionAuditReporter);
  }

  @Test
  void deleteTenant_Should_markNothing_When_theMainTenantSettingIsMissing() {
    ReflectionTestUtils.setField(tenantServiceFacade, "multitenancyWithSingleDomain", true);
    when(applicationSettingsService.getApplicationSettings())
        .thenReturn(
            new com.vi.tenantservice.applicationsettingsservice.generated.web.model
                .ApplicationSettingsDTO());
    when(tenantService.findTenantById(ID)).thenReturn(Optional.of(tenantEntity));

    var thrown =
        org.junit.jupiter.api.Assertions.assertThrows(
            org.springframework.web.server.ResponseStatusException.class,
            () -> tenantServiceFacade.deleteTenant(ID));

    assertThat(thrown.getStatusCode().value()).isEqualTo(503);
    verify(tenantService, never()).markForDeletion(any());
  }

  @Test
  void deleteTenant_Should_markNothing_When_theTenantDoesNotExist() {
    when(tenantService.findTenantById(ID)).thenReturn(Optional.empty());

    org.junit.jupiter.api.Assertions.assertThrows(
        com.vi.tenantservice.api.exception.TenantNotFoundException.class,
        () -> tenantServiceFacade.deleteTenant(ID));

    verify(tenantService, never()).markForDeletion(any());
    verifyNoInteractions(userAdminService, deletionAuditReporter);
  }

  @Test
  void deleteTenant_Should_markNothing_When_theTechnicalTenantIsRefused() {
    org.junit.jupiter.api.Assertions.assertThrows(
        com.vi.tenantservice.api.exception.TenantBadRequestException.class,
        () -> tenantServiceFacade.deleteTenant(0L));

    verify(tenantService, never()).markForDeletion(any());
    verifyNoInteractions(userAdminService, deletionAuditReporter);
  }

  private void givenMainTenantSetting(String subdomain) {
    ReflectionTestUtils.setField(tenantServiceFacade, "multitenancyWithSingleDomain", true);
    var settings =
        new com.vi.tenantservice.applicationsettingsservice.generated.web.model
            .ApplicationSettingsDTO();
    settings.setMainTenantSubdomainForSingleDomainMultitenancy(
        new com.vi.tenantservice.applicationsettingsservice.generated.web.model.SettingDTO()
            .value(subdomain));
    when(applicationSettingsService.getApplicationSettings()).thenReturn(settings);
  }

  private static com.vi.tenantservice.useradminservice.generated.web.model.TenantDeletionResultDTO
      cascadeResult(boolean complete) {
    return new com.vi.tenantservice.useradminservice.generated.web.model.TenantDeletionResultDTO()
        .complete(complete)
        .invites(0L)
        .consultants(0L)
        .adviceSeekers(0L)
        .agencyAdmins(0L)
        .tenantAdmins(0L)
        .agencies(0L)
        .failures(List.of());
  }

  @Test
  void getPlatformBrandingTenant_Should_notConsultTheMainTenant_When_singleDomainIsDisabled() {
    when(translationService.getCurrentLanguageContext()).thenReturn(DE);
    when(tenantService.findRestrictedTenantDataById(0L)).thenReturn(Optional.empty());

    assertThat(tenantServiceFacade.getPlatformBrandingTenant()).isEmpty();

    verifyNoInteractions(applicationSettingsService);
  }

  private void givenSingleDomainWithMainTenant(String subdomain) {
    ReflectionTestUtils.setField(tenantServiceFacade, "multitenancyWithSingleDomain", true);
    var settings =
        new com.vi.tenantservice.applicationsettingsservice.generated.web.model
            .ApplicationSettingsDTO();
    settings.setMainTenantSubdomainForSingleDomainMultitenancy(
        new com.vi.tenantservice.applicationsettingsservice.generated.web.model.SettingDTO()
            .value(subdomain));
    when(applicationSettingsService.getApplicationSettings()).thenReturn(settings);
    when(translationService.getCurrentLanguageContext()).thenReturn(DE);
  }

  private TenantRestrictedData tenantDataWithTheming(Theming theming) {
    TenantRestrictedData data = mock(TenantRestrictedData.class);
    when(converter.toRestrictedTenantDTO(data, DE))
        .thenReturn(new RestrictedTenantDTO().theming(theming));
    return data;
  }

  @Test
  void
      getPlatformBrandingTenant_Should_fillOnlyTheImageGapsOfTheTechnicalTenantFromTheMainTenant() {
    givenSingleDomainWithMainTenant("app");
    var technical = new Theming().logo("technical-logo");
    var main =
        new Theming()
            .logo("main-logo")
            .favicon("main-icon")
            .associationLogo("main-association")
            .primaryColor("#123456");
    var technicalData = tenantDataWithTheming(technical);
    var mainData = tenantDataWithTheming(main);
    when(tenantService.findRestrictedTenantDataById(0L)).thenReturn(Optional.of(technicalData));
    when(tenantService.findRestrictedTenantDataBySubdomain("app"))
        .thenReturn(Optional.of(mainData));

    Theming platform = tenantServiceFacade.getPlatformBrandingTenant().orElseThrow().getTheming();

    assertThat(platform.getLogo()).isEqualTo("technical-logo");
    assertThat(platform.getFavicon()).isEqualTo("main-icon");
    assertThat(platform.getAssociationLogo()).isEqualTo("main-association");
    // #328: a platform colour set on the main tenant is inherited like its images.
    assertThat(platform.getPrimaryColor()).isEqualTo("#123456");
  }

  @Test
  void
      getPlatformBrandingTenant_Should_inheritTheMainTenantColours_When_theTechnicalTenantHasNoRow() {
    givenSingleDomainWithMainTenant("app");
    var main =
        new Theming()
            .logo("main-logo")
            .primaryColor("#a5000a")
            .accent("#fdeaea")
            .signal("#b1005e")
            .secondaryColor("#000000")
            .assistantName("Main assistant");
    var mainData = tenantDataWithTheming(main);
    when(tenantService.findRestrictedTenantDataById(0L)).thenReturn(Optional.empty());
    when(tenantService.findRestrictedTenantDataBySubdomain("app"))
        .thenReturn(Optional.of(mainData));

    RestrictedTenantDTO platform = tenantServiceFacade.getPlatformBrandingTenant().orElseThrow();

    assertThat(platform.getId()).isZero();
    assertThat(platform.getTheming().getPrimaryColor()).isEqualTo("#a5000a");
    assertThat(platform.getTheming().getAccent()).isEqualTo("#fdeaea");
    assertThat(platform.getTheming().getSignal()).isEqualTo("#b1005e");
    assertThat(platform.getTheming().getSecondaryColor()).isNull();
    assertThat(platform.getTheming().getAssistantName()).isNull();
  }

  @Test
  void getPlatformBrandingTenant_Should_inheritTheMainTenantGreyWarmthLikeItsSignalColour() {
    givenSingleDomainWithMainTenant("app");
    var main = new Theming().logo("main-logo").signal("#b1005e").greyWarmth(-6);
    var mainData = tenantDataWithTheming(main);
    when(tenantService.findRestrictedTenantDataById(0L)).thenReturn(Optional.empty());
    when(tenantService.findRestrictedTenantDataBySubdomain("app"))
        .thenReturn(Optional.of(mainData));

    Theming platform = tenantServiceFacade.getPlatformBrandingTenant().orElseThrow().getTheming();

    assertThat(platform.getSignal()).isEqualTo("#b1005e");
    assertThat(platform.getGreyWarmth()).isEqualTo(-6);
  }

  @Test
  void updateTenant_Should_refuseAGreyWarmthOutOfRangeBeforeSanitizingOrSaving() {
    tenantMultilingualDTO.setTheming(new Theming().greyWarmth(13));

    assertThatThrownBy(() -> tenantServiceFacade.updateTenant(ID, tenantMultilingualDTO))
        .isInstanceOf(TenantBadRequestException.class);

    verify(tenantService, never()).update(any());
  }

  @Test
  void getPlatformBrandingTenant_Should_fillAColourGap_When_theTechnicalTenantHasAllImages() {
    givenSingleDomainWithMainTenant("app");
    var technical =
        new Theming()
            .logo("technical-logo")
            .favicon("technical-icon")
            .associationLogo("technical-association")
            .primaryColor("#00796b")
            .accent("#e0f2f1");
    var main =
        new Theming()
            .logo("main-logo")
            .favicon("main-icon")
            .associationLogo("main-association")
            .primaryColor("#a5000a")
            .accent("#fdeaea")
            .signal("#b1005e");
    var technicalData = tenantDataWithTheming(technical);
    var mainData = tenantDataWithTheming(main);
    when(tenantService.findRestrictedTenantDataById(0L)).thenReturn(Optional.of(technicalData));
    when(tenantService.findRestrictedTenantDataBySubdomain("app"))
        .thenReturn(Optional.of(mainData));

    Theming platform = tenantServiceFacade.getPlatformBrandingTenant().orElseThrow().getTheming();

    assertThat(platform.getSignal()).isEqualTo("#b1005e");
    assertThat(platform.getPrimaryColor()).isEqualTo("#00796b");
    assertThat(platform.getAccent()).isEqualTo("#e0f2f1");
    assertThat(platform.getLogo()).isEqualTo("technical-logo");
    assertThat(platform.getFavicon()).isEqualTo("technical-icon");
    assertThat(platform.getAssociationLogo()).isEqualTo("technical-association");
  }

  @Test
  void getPlatformBrandingTenant_Should_stayPresentAndEmpty_When_theTechnicalTenantHasNoBranding() {
    // Admin reads an empty platform as "no platform colour"; a 404 would make it fall back to the
    // Träger's own colour (usePlatformBranding).
    givenSingleDomainWithMainTenant("app");
    var technicalData = tenantDataWithTheming(new Theming());
    var mainData = tenantDataWithTheming(new Theming().secondaryColor("#000000"));
    when(tenantService.findRestrictedTenantDataById(0L)).thenReturn(Optional.of(technicalData));
    when(tenantService.findRestrictedTenantDataBySubdomain("app"))
        .thenReturn(Optional.of(mainData));

    RestrictedTenantDTO platform = tenantServiceFacade.getPlatformBrandingTenant().orElseThrow();

    assertThat(platform.getId()).isZero();
    assertThat(platform.getTheming().getPrimaryColor()).isNull();
    assertThat(platform.getTheming().getLogo()).isNull();
  }

  @Test
  void getPlatformBrandingTenant_Should_retryTheSettings_When_theyWereUnavailable() {
    ReflectionTestUtils.setField(tenantServiceFacade, "multitenancyWithSingleDomain", true);
    ReflectionTestUtils.setField(tenantServiceFacade, "mainTenantImagesCacheSeconds", 300L);
    when(translationService.getCurrentLanguageContext()).thenReturn(DE);
    var settings =
        new com.vi.tenantservice.applicationsettingsservice.generated.web.model
            .ApplicationSettingsDTO();
    settings.setMainTenantSubdomainForSingleDomainMultitenancy(
        new com.vi.tenantservice.applicationsettingsservice.generated.web.model.SettingDTO()
            .value("app"));
    when(applicationSettingsService.getApplicationSettings())
        .thenThrow(new IllegalStateException("down"))
        .thenReturn(settings);
    when(tenantService.findRestrictedTenantDataById(0L)).thenReturn(Optional.empty());
    var mainData = tenantDataWithTheming(new Theming().primaryColor("#a5000a"));
    when(tenantService.findRestrictedTenantDataBySubdomain("app"))
        .thenReturn(Optional.of(mainData));

    assertThat(tenantServiceFacade.getPlatformBrandingTenant()).isEmpty();
    assertThat(
            tenantServiceFacade
                .getPlatformBrandingTenant()
                .orElseThrow()
                .getTheming()
                .getPrimaryColor())
        .isEqualTo("#a5000a");
  }

  @Test
  void getPlatformBrandingTenant_Should_keepTheTechnicalTenantColour_When_bothHaveOne() {
    givenSingleDomainWithMainTenant("app");
    var technicalData = tenantDataWithTheming(new Theming().primaryColor("#00796b"));
    var mainData = tenantDataWithTheming(new Theming().primaryColor("#a5000a").logo("l"));
    when(tenantService.findRestrictedTenantDataById(0L)).thenReturn(Optional.of(technicalData));
    when(tenantService.findRestrictedTenantDataBySubdomain("app"))
        .thenReturn(Optional.of(mainData));

    Theming platform = tenantServiceFacade.getPlatformBrandingTenant().orElseThrow().getTheming();

    assertThat(platform.getPrimaryColor()).isEqualTo("#00796b");
    assertThat(platform.getLogo()).isEqualTo("l");
  }

  @Test
  void getPlatformBrandingTenant_Should_useTheMainTenantImages_When_theTechnicalTenantHasNoRow() {
    givenSingleDomainWithMainTenant("app");
    var mainData = tenantDataWithTheming(new Theming().logo("main-logo"));
    when(tenantService.findRestrictedTenantDataById(0L)).thenReturn(Optional.empty());
    when(tenantService.findRestrictedTenantDataBySubdomain("app"))
        .thenReturn(Optional.of(mainData));

    assertThat(tenantServiceFacade.getPlatformBrandingTenant().orElseThrow().getTheming().getLogo())
        .isEqualTo("main-logo");
  }

  @Test
  void getPlatformBrandingTenant_Should_inheritNothing_When_theMainSubdomainIsBlank() {
    givenSingleDomainWithMainTenant(" ");
    when(tenantService.findRestrictedTenantDataById(0L)).thenReturn(Optional.empty());

    assertThat(tenantServiceFacade.getPlatformBrandingTenant()).isEmpty();
    verify(tenantService, never()).findRestrictedTenantDataBySubdomain(any());
  }

  @Test
  void getPlatformBrandingTenant_Should_inheritNothing_When_theMainTenantDoesNotExist() {
    givenSingleDomainWithMainTenant("gone");
    when(tenantService.findRestrictedTenantDataById(0L)).thenReturn(Optional.empty());
    when(tenantService.findRestrictedTenantDataBySubdomain("gone")).thenReturn(Optional.empty());

    assertThat(tenantServiceFacade.getPlatformBrandingTenant()).isEmpty();
  }

  @Test
  void getPlatformBrandingTenant_Should_degrade_When_theSettingsServiceReturnsNothing() {
    ReflectionTestUtils.setField(tenantServiceFacade, "multitenancyWithSingleDomain", true);
    when(translationService.getCurrentLanguageContext()).thenReturn(DE);
    when(tenantService.findRestrictedTenantDataById(0L)).thenReturn(Optional.empty());
    when(applicationSettingsService.getApplicationSettings()).thenReturn(null);

    assertThat(tenantServiceFacade.getPlatformBrandingTenant()).isEmpty();
  }

  @Test
  void getPlatformBrandingTenant_Should_askTheSettingsServiceOnlyOncePerCacheWindow() {
    givenSingleDomainWithMainTenant("app");
    ReflectionTestUtils.setField(tenantServiceFacade, "mainTenantImagesCacheSeconds", 10L);
    var mainData = tenantDataWithTheming(new Theming().logo("main-logo"));
    when(tenantService.findRestrictedTenantDataById(0L)).thenReturn(Optional.empty());
    when(tenantService.findRestrictedTenantDataBySubdomain("app"))
        .thenReturn(Optional.of(mainData));

    tenantServiceFacade.getPlatformBrandingTenant();
    tenantServiceFacade.getPlatformBrandingTenant();

    verify(applicationSettingsService, times(1)).getApplicationSettings();
  }

  @Test
  void createTenant_Should_offerTheLatestPlatformTemplatesAndRecordInitialLegalTexts() {
    when(tenantInputSanitizer.sanitize(tenantMultilingualDTO)).thenReturn(sanitizedTenantDTO);
    when(converter.toEntity(tenantMultilingualDTO)).thenReturn(tenantEntity);
    when(tenantService.create(tenantEntity, null)).thenReturn(tenantEntity);

    tenantServiceFacade.createTenant(tenantMultilingualDTO);

    verify(tenantLegalVersionService)
        .saveRecordingPublications(eq(TenantLegalVersionService.PublishedLegalTexts.NONE), any());
    verify(tenantLegalProposalService).deliverLatestTemplatesTo(ID);
  }

  @Test
  void createTenant_Should_stillSucceed_When_theTemplateOfferFails() {
    when(tenantInputSanitizer.sanitize(tenantMultilingualDTO)).thenReturn(sanitizedTenantDTO);
    when(converter.toEntity(tenantMultilingualDTO)).thenReturn(tenantEntity);
    when(tenantService.create(tenantEntity, null)).thenReturn(tenantEntity);
    when(tenantLegalProposalService.deliverLatestTemplatesTo(ID))
        .thenThrow(new IllegalStateException("database hiccup"));

    tenantServiceFacade.createTenant(tenantMultilingualDTO);

    verify(tenantService, never()).delete(any());
  }

  @Test
  void updateTenant_Should_recordLegalHistoryAgainstTheTextsStoredBeforeTheUpdate() {
    tenantEntity.setContentImpressum("{\"de\":\"old imprint\"}");
    tenantEntity.setContentPrivacy("{\"de\":\"old privacy\"}");
    when(tenantInputSanitizer.sanitize(tenantMultilingualDTO)).thenReturn(sanitizedTenantDTO);
    when(tenantService.findTenantById(ID)).thenReturn(Optional.of(tenantEntity));
    when(converter.toEntity(tenantEntity, sanitizedTenantDTO))
        .thenAnswer(
            invocation -> {
              // The real converter mutates the stored entity in place.
              tenantEntity.setContentPrivacy("{\"de\":\"new privacy\"}");
              return tenantEntity;
            });
    givenConsultingTypeReturnsConsultingTypeByTenantId();
    when(tenantService.update(eq(tenantEntity), any())).thenReturn(tenantEntity);
    when(converter.toMultilingualDTO(tenantEntity)).thenReturn(sanitizedTenantDTO);

    tenantServiceFacade.updateTenant(ID, tenantMultilingualDTO);

    verify(tenantLegalVersionService)
        .saveRecordingPublications(
            eq(
                new TenantLegalVersionService.PublishedLegalTexts(
                    "{\"de\":\"old imprint\"}", "{\"de\":\"old privacy\"}")),
            any());
    verify(tenantService).update(eq(tenantEntity), any());
  }

  @Test
  void createTenant_Should_createTenant() {
    // given
    when(tenantInputSanitizer.sanitize(tenantMultilingualDTO)).thenReturn(sanitizedTenantDTO);
    when(converter.toEntity(tenantMultilingualDTO)).thenReturn(tenantEntity);
    when(tenantService.create(tenantEntity, null)).thenReturn(tenantEntity);

    // when
    tenantServiceFacade.createTenant(tenantMultilingualDTO);

    // then
    verify(converter).toEntity(sanitizedTenantDTO);
    verify(tenantService).create(tenantEntity, null);
    verify(consultingTypeService).provisionNewTenant(tenantEntity.getId(), null);
    verifyNoInteractions(applicationSettingsService);
  }

  @Test
  void createTenant_Should_applyPlatformPresetToEmptySettings_WhenDefaultFileIsNull() {
    when(tenantInputSanitizer.sanitize(tenantMultilingualDTO)).thenReturn(sanitizedTenantDTO);
    when(converter.toEntity(tenantMultilingualDTO)).thenReturn(tenantEntity);
    when(tenantService.create(tenantEntity, null)).thenReturn(tenantEntity);
    when(tenantService.getDefaultTenantSettings()).thenReturn(null);

    tenantServiceFacade.createTenant(tenantMultilingualDTO);

    ArgumentCaptor<com.vi.tenantservice.api.model.TenantSettings> settings =
        ArgumentCaptor.forClass(com.vi.tenantservice.api.model.TenantSettings.class);
    verify(newTenantPresetService).applyCurrentPlatformPreset(settings.capture());
    assertThat(settings.getValue()).isNotNull();
  }

  @Test
  void createTenant_Should_notSaveMainTenantSubDomain_When_activeLanguageHasIncorrectContent() {
    // given
    tenantMultilingualDTO.settings(new Settings().activeLanguages(Lists.newArrayList(null, "de")));

    // when
    assertThrows(
        TenantValidationException.class,
        () -> {
          tenantServiceFacade.createTenant(tenantMultilingualDTO);
        });
  }

  @Test
  void createTenant_Should_passReservationTokenToAllocationAwareCreate_When_tokenIsProvided() {
    // given (TEN-INV-U1: manual IDs are no longer rejected upfront; they are re-validated
    // against the allocation ledger inside the creating transaction)
    tenantMultilingualDTO.setTenantIdReservationToken("reservation-token");
    when(tenantInputSanitizer.sanitize(tenantMultilingualDTO)).thenReturn(sanitizedTenantDTO);
    when(converter.toEntity(sanitizedTenantDTO)).thenReturn(tenantEntity);
    when(tenantService.create(tenantEntity, "reservation-token")).thenReturn(tenantEntity);

    // when
    tenantServiceFacade.createTenant(tenantMultilingualDTO);

    // then
    verify(tenantService).create(tenantEntity, "reservation-token");
  }

  // --- onboarding DPA acceptance (#569, TEN-INV-U9) ---------------------------------------

  private OnboardingDpaAcceptanceDTO onboardingAcceptance() {
    return new OnboardingDpaAcceptanceDTO()
        .accepted(true)
        .signerUserId("kc-admin-id")
        .signerUsername("toni@traeger-nord.example")
        .signerName("Toni Tenantadmin")
        .signerPosition("Geschäftsführung")
        .signerEmail("toni@traeger-nord.example")
        .signerOrganisation("Träger Nord e.V.")
        .dpaVersion("2026-07-01T12:00:00");
  }

  /**
   * The acceptance the invitee gave in the public onboarding must land in the append-only audit
   * trail — otherwise the tenant's DPA status can never resolve to VALID and the freshly onboarded
   * admin logs straight into the non-bypassable blocker (#569 defect 1 + 2).
   */
  @Test
  void createTenant_Should_persistTheOnboardingDpaAcceptance_When_itIsSubmitted() {
    // given
    tenantMultilingualDTO.setOnboardingDpaAcceptance(onboardingAcceptance());
    when(tenantInputSanitizer.sanitize(tenantMultilingualDTO)).thenReturn(sanitizedTenantDTO);
    when(converter.toEntity(sanitizedTenantDTO)).thenReturn(tenantEntity);
    when(tenantService.create(tenantEntity, null)).thenReturn(tenantEntity);

    // when
    tenantServiceFacade.createTenant(tenantMultilingualDTO);

    // then
    var formCaptor = ArgumentCaptor.forClass(AdminSignatureForm.class);
    verify(tenantDpaStatusService)
        .signOnboarding(
            org.mockito.ArgumentMatchers.eq(ID),
            org.mockito.ArgumentMatchers.eq("kc-admin-id"),
            org.mockito.ArgumentMatchers.eq("toni@traeger-nord.example"),
            org.mockito.ArgumentMatchers.eq(LocalDateTime.of(2026, 7, 1, 12, 0)),
            formCaptor.capture());
    var form = formCaptor.getValue();
    assertThat(form.signerName()).isEqualTo("Toni Tenantadmin");
    assertThat(form.signerPosition()).isEqualTo("Geschäftsführung");
    assertThat(form.signerEmail()).isEqualTo("toni@traeger-nord.example");
    assertThat(form.signerOrganisation()).isEqualTo("Träger Nord e.V.");
    assertThat(form.formDataJson()).contains("PUBLIC_TENANT_ADMIN_ONBOARDING");
    assertThat(form.formDataJson()).contains("\"accepted\":true");
  }

  /**
   * The signer fields are PLAIN TEXT of a legal record. Running them through the HTML sanitizer
   * entity-encoded the audit trail (#569 defect 2), so the stored signature no longer matched what
   * the signer submitted. They are persisted verbatim; consumers encode at render time.
   */
  @Test
  void createTenant_Should_storeTheOnboardingSignerFieldsVerbatim() {
    // given a signer whose plain-text fields carry characters an HTML sanitizer would mangle
    tenantMultilingualDTO.setOnboardingDpaAcceptance(
        onboardingAcceptance()
            .signerUsername("toni&nord")
            .signerName("Toni & Söhne <Tenantadmin>")
            .signerPosition("Leitung Recht & Ordnung")
            .signerEmail("toni+dpa@traeger-nord.example")
            .signerOrganisation("Träger & Nord e.V."));
    when(tenantInputSanitizer.sanitize(tenantMultilingualDTO)).thenReturn(sanitizedTenantDTO);
    when(converter.toEntity(sanitizedTenantDTO)).thenReturn(tenantEntity);
    when(tenantService.create(tenantEntity, null)).thenReturn(tenantEntity);

    // when
    tenantServiceFacade.createTenant(tenantMultilingualDTO);

    // then
    var formCaptor = ArgumentCaptor.forClass(AdminSignatureForm.class);
    verify(tenantDpaStatusService)
        .signOnboarding(
            org.mockito.ArgumentMatchers.eq(ID),
            org.mockito.ArgumentMatchers.eq("kc-admin-id"),
            org.mockito.ArgumentMatchers.eq("toni&nord"),
            any(),
            formCaptor.capture());
    var form = formCaptor.getValue();
    assertThat(form.signerName()).isEqualTo("Toni & Söhne <Tenantadmin>");
    assertThat(form.signerPosition()).isEqualTo("Leitung Recht & Ordnung");
    assertThat(form.signerEmail()).isEqualTo("toni+dpa@traeger-nord.example");
    assertThat(form.signerOrganisation()).isEqualTo("Träger & Nord e.V.");
    assertThat(form.formDataJson()).contains("Toni & Söhne <Tenantadmin>");
    assertThat(form.formDataJson()).contains("Träger & Nord e.V.");
  }

  /** Verbatim is not unbounded: an over-long field is rejected instead of silently truncated. */
  @Test
  void createTenant_Should_rollback_When_aSignerFieldExceedsItsColumnLength() {
    // given
    tenantMultilingualDTO.setOnboardingDpaAcceptance(
        onboardingAcceptance().signerName("x".repeat(256)));
    when(tenantInputSanitizer.sanitize(tenantMultilingualDTO)).thenReturn(sanitizedTenantDTO);
    when(converter.toEntity(sanitizedTenantDTO)).thenReturn(tenantEntity);
    when(tenantService.create(tenantEntity, null)).thenReturn(tenantEntity);

    // when
    assertThrows(
        RuntimeException.class, () -> tenantServiceFacade.createTenant(tenantMultilingualDTO));

    // then
    verify(tenantService).delete(tenantEntity);
    verify(tenantDpaStatusService, never()).signOnboarding(anyLong(), any(), any(), any(), any());
  }

  /**
   * Never report a successful onboarding for an unrecorded acceptance: a failing signature write
   * rolls the tenant creation back (reservation restored) so the invite link stays retryable.
   */
  @Test
  void
      createTenant_Should_rollbackWithReservationToken_When_theOnboardingAcceptanceCannotBeStored() {
    // given
    tenantMultilingualDTO.setTenantIdReservationToken("reservation-token");
    tenantMultilingualDTO.setOnboardingDpaAcceptance(onboardingAcceptance());
    when(tenantInputSanitizer.sanitize(tenantMultilingualDTO)).thenReturn(sanitizedTenantDTO);
    when(converter.toEntity(sanitizedTenantDTO)).thenReturn(tenantEntity);
    when(tenantService.create(tenantEntity, "reservation-token")).thenReturn(tenantEntity);
    doThrow(new IllegalStateException("private-signer"))
        .when(tenantDpaStatusService)
        .signOnboarding(anyLong(), any(), any(), any(), any());

    // when
    assertPrivateLogs(
        TenantServiceFacade.class,
        () ->
            assertThrows(
                IllegalStateException.class,
                () -> tenantServiceFacade.createTenant(tenantMultilingualDTO)),
        "private-signer");

    // then
    verify(tenantIdAllocationService, never()).confirmAssignment(anyLong(), any());
    verify(tenantService).delete(tenantEntity);
    verify(tenantIdAllocationService).rollbackAssignment(ID, "reservation-token");
  }

  @Test
  void assignmentIsConfirmedAfterTheCatalogueAndTheSubmittedDpa() {
    tenantMultilingualDTO.setTenantIdReservationToken("reservation-token");
    tenantMultilingualDTO.setOnboardingDpaAcceptance(onboardingAcceptance());
    when(tenantInputSanitizer.sanitize(tenantMultilingualDTO)).thenReturn(sanitizedTenantDTO);
    when(converter.toEntity(sanitizedTenantDTO)).thenReturn(tenantEntity);
    when(tenantService.create(tenantEntity, "reservation-token")).thenReturn(tenantEntity);

    tenantServiceFacade.createTenant(tenantMultilingualDTO);

    var order = inOrder(consultingTypeService, tenantDpaStatusService, tenantIdAllocationService);
    order.verify(consultingTypeService).provisionNewTenant(ID, null);
    order.verify(tenantDpaStatusService).signOnboarding(anyLong(), any(), any(), any(), any());
    order.verify(tenantIdAllocationService).confirmAssignment(ID, "reservation-token");
  }

  @Test
  void createTenant_Should_notTouchTheAuditTrail_When_noOnboardingAcceptanceIsSubmitted() {
    // given (platform admin seeding a tenant directly — tenant B of the chain test)
    when(tenantInputSanitizer.sanitize(tenantMultilingualDTO)).thenReturn(sanitizedTenantDTO);
    when(converter.toEntity(tenantMultilingualDTO)).thenReturn(tenantEntity);
    when(tenantService.create(tenantEntity, null)).thenReturn(tenantEntity);

    // when
    tenantServiceFacade.createTenant(tenantMultilingualDTO);

    // then
    verifyNoInteractions(tenantDpaStatusService);
  }

  @Test
  void createTenant_Should_rollback_When_theAcceptanceCheckboxWasNotTicked() {
    // given
    tenantMultilingualDTO.setOnboardingDpaAcceptance(onboardingAcceptance().accepted(false));
    when(tenantInputSanitizer.sanitize(tenantMultilingualDTO)).thenReturn(sanitizedTenantDTO);
    when(converter.toEntity(sanitizedTenantDTO)).thenReturn(tenantEntity);
    when(tenantService.create(tenantEntity, null)).thenReturn(tenantEntity);

    // when
    assertThrows(
        RuntimeException.class, () -> tenantServiceFacade.createTenant(tenantMultilingualDTO));

    // then
    verify(tenantService).delete(tenantEntity);
    verify(tenantDpaStatusService, never()).signOnboarding(anyLong(), any(), any(), any(), any());
  }

  @Test
  void createTenant_Should_refuseBeforeAnyWrite_When_theCallerMayNotCreateTenants() {
    // TenantService#352: a Träger admin is refused up front, so there is nothing to roll back
    tenantMultilingualDTO.setTenantIdReservationToken("reservation-token");
    doThrow(new AccessDeniedException("Only the platform administrator may create a Träger"))
        .when(tenantFacadeAuthorisationService)
        .assertMayCreateTenants();

    assertThrows(
        AccessDeniedException.class, () -> tenantServiceFacade.createTenant(tenantMultilingualDTO));

    verify(tenantInputSanitizer, never()).sanitize(any());
    verify(tenantIdAllocationService, never()).getStatus(anyLong());
    verify(tenantService, never()).create(any(), any());
    verify(consultingTypeService, never()).provisionNewTenant(anyLong(), nullable(String.class));
    verify(tenantService, never()).delete(any());
    verify(tenantIdAllocationService, never()).rollbackAssignment(anyLong(), any());
  }

  @Test
  void createTenant_Should_rollbackWithReservationToken_When_consultingTypeCreationFails() {
    // given (TEN-INV hardening: a consumed invite reservation must be restored, not deleted)
    tenantMultilingualDTO.setTenantIdReservationToken("reservation-token");
    when(tenantInputSanitizer.sanitize(tenantMultilingualDTO)).thenReturn(sanitizedTenantDTO);
    when(converter.toEntity(sanitizedTenantDTO)).thenReturn(tenantEntity);
    when(tenantService.create(tenantEntity, "reservation-token")).thenReturn(tenantEntity);
    doThrow(new RestClientException("consulting type service down"))
        .when(consultingTypeService)
        .provisionNewTenant(tenantEntity.getId(), null);

    // The local exception type is mapped to HTTP 400 by ExceptionHandlerAdvice.
    assertPrivateLogs(
        TenantServiceFacade.class,
        () ->
            assertThrows(
                TenantBadRequestException.class,
                () -> tenantServiceFacade.createTenant(tenantMultilingualDTO)),
        "consulting type service down");

    // then
    verify(tenantService).delete(tenantEntity);
    verify(tenantIdAllocationService).rollbackAssignment(ID, "reservation-token");
  }

  @Test
  void createTenant_Should_keepLedgerRow_When_rollbackTenantDeleteFails() {
    // given (TEN-INV hardening: if the tenant row survives, the ASSIGNED ledger row must too)
    when(tenantInputSanitizer.sanitize(tenantMultilingualDTO)).thenReturn(sanitizedTenantDTO);
    when(converter.toEntity(sanitizedTenantDTO)).thenReturn(tenantEntity);
    when(tenantService.create(tenantEntity, null)).thenReturn(tenantEntity);
    doThrow(new RestClientException("consulting type service down"))
        .when(consultingTypeService)
        .provisionNewTenant(tenantEntity.getId(), null);
    doThrow(new RuntimeException("delete failed")).when(tenantService).delete(tenantEntity);

    assertPrivateLogs(
        TenantServiceFacade.class,
        () ->
            assertThrows(
                TenantBadRequestException.class,
                () -> tenantServiceFacade.createTenant(tenantMultilingualDTO)),
        "delete failed");

    // then
    verify(tenantIdAllocationService, never()).rollbackAssignment(anyLong(), any());
  }

  @Test
  void aReservationWithoutItsIdCannotBeRetriedAsAutoAllocation() {
    TenantEntity missingId = new TenantEntity();
    tenantMultilingualDTO.setTenantIdReservationToken("proof");
    when(tenantInputSanitizer.sanitize(tenantMultilingualDTO)).thenReturn(sanitizedTenantDTO);
    when(converter.toEntity(sanitizedTenantDTO)).thenReturn(missingId);
    when(tenantService.create(missingId, "proof"))
        .thenThrow(new TenantIdAllocationConflictException("no matching reservation"));

    assertThrows(
        TenantIdAllocationConflictException.class,
        () -> tenantServiceFacade.createTenant(tenantMultilingualDTO));

    verify(tenantService).create(missingId, "proof");
    verifyNoInteractions(consultingTypeService);
  }

  @Test
  void createTenant_Should_throwExhausted_When_autoIdAllocationRetriesAreUsedUp() {
    // given (TEN-INV hardening: AUTO exhaustion is a 503 contention condition, not a 409)
    TenantEntity autoEntity = new TenantEntity();
    when(tenantInputSanitizer.sanitize(tenantMultilingualDTO)).thenReturn(sanitizedTenantDTO);
    when(converter.toEntity(sanitizedTenantDTO)).thenReturn(autoEntity);
    when(tenantService.create(autoEntity, null))
        .thenThrow(new TenantIdAllocationConflictException("lost the race"));

    // when
    assertThrows(
        TenantIdAllocationExhaustedException.class,
        () -> tenantServiceFacade.createTenant(tenantMultilingualDTO));

    // then (the facade's retry budget is aligned with the allocation service's)
    verify(tenantService, times(TenantIdAllocationService.MAX_AUTO_ATTEMPTS))
        .create(autoEntity, null);
  }

  @Test
  void createTenant_Should_throwConflict_When_manualIdIsTaken() {
    // given (manual mode keeps its 409 and is never retried)
    when(tenantInputSanitizer.sanitize(tenantMultilingualDTO)).thenReturn(sanitizedTenantDTO);
    when(converter.toEntity(sanitizedTenantDTO)).thenReturn(tenantEntity);
    when(tenantService.create(tenantEntity, null))
        .thenThrow(new TenantIdAllocationConflictException("taken"));

    // when
    assertThrows(
        TenantIdAllocationConflictException.class,
        () -> tenantServiceFacade.createTenant(tenantMultilingualDTO));

    // then
    verify(tenantService, times(1)).create(tenantEntity, null);
  }

  @Test
  void updateTenant_Should_updateTenant_When_tenantIsFoundAndUserIsMultipleTenantAdmin() {
    // given
    when(tenantInputSanitizer.sanitize(tenantMultilingualDTO)).thenReturn(sanitizedTenantDTO);
    when(tenantService.findTenantById(ID)).thenReturn(Optional.of(tenantEntity));
    when(converter.toEntity(tenantEntity, sanitizedTenantDTO)).thenReturn(tenantEntity);
    givenConsultingTypeReturnsConsultingTypeByTenantId();
    when(tenantService.update(eq(tenantEntity), any())).thenReturn(tenantEntity);
    when(converter.toMultilingualDTO(tenantEntity)).thenReturn(sanitizedTenantDTO);

    // when
    tenantServiceFacade.updateTenant(ID, tenantMultilingualDTO);

    // then
    verify(tenantService).findTenantById(ID);
    verify(converter).toEntity(tenantEntity, sanitizedTenantDTO);
    verify(tenantService).update(eq(tenantEntity), any());
  }

  @Test
  void updateTenant_Should_notReadThePlatformTheming_When_noThemeIsSubmitted() {
    // given: a metadata-only save; unreadable tenant-0 settings must not be able to reject it.
    sanitizedTenantDTO.setTheming(null);
    when(tenantInputSanitizer.sanitize(tenantMultilingualDTO)).thenReturn(sanitizedTenantDTO);
    when(tenantService.findTenantById(ID)).thenReturn(Optional.of(tenantEntity));
    when(converter.toEntity(tenantEntity, sanitizedTenantDTO)).thenReturn(tenantEntity);
    givenConsultingTypeReturnsConsultingTypeByTenantId();
    when(tenantService.update(eq(tenantEntity), any())).thenReturn(tenantEntity);
    when(converter.toMultilingualDTO(tenantEntity)).thenReturn(sanitizedTenantDTO);

    // when
    tenantServiceFacade.updateTenant(ID, tenantMultilingualDTO);

    // then
    verify(tenantService, never()).findRestrictedTenantDataById(0L);
    verify(tenantService, never()).findTenantById(0L);
    verify(tenantService).update(eq(tenantEntity), any());
  }

  @Test
  void updateTenant_Should_keepStoredAvatarSets_When_anyAdminLeavesThemOut() {
    // ORISO-Admin#1527 review: an Admin built before the avatar sets never sends them. On every
    // update path (platform admin, permitted Träger admin, restricted Träger admin) that save must
    // keep the stored choice instead of clearing it.
    tenantEntity.setThemingAvatarSetAskers("persons");
    tenantEntity.setThemingAvatarSetCounsellors("initials");
    sanitizedTenantDTO.setTheming(new Theming().primaryColor("#111111"));
    givenAnUpdateOf(tenantEntity);

    tenantServiceFacade.updateTenant(ID, tenantMultilingualDTO);

    assertThat(sanitizedTenantDTO.getTheming().getAvatarSetAskers())
        .isEqualTo(Theming.AvatarSetAskersEnum.PERSONS);
    assertThat(sanitizedTenantDTO.getTheming().getAvatarSetCounsellors())
        .isEqualTo(Theming.AvatarSetCounsellorsEnum.INITIALS);
  }

  @Test
  void updateTenant_Should_keepAStoredGreyWarmth_When_theAdminLeavesItOut() {
    tenantEntity.setThemingGreyWarmth(4);
    sanitizedTenantDTO.setTheming(new Theming().primaryColor("#111111"));
    givenAnUpdateOf(tenantEntity);
    var seenByLockCheck = new java.util.concurrent.atomic.AtomicReference<Integer>(-99);
    doAnswer(
            invocation -> {
              seenByLockCheck.set(
                  invocation.<MultilingualTenantDTO>getArgument(0).getTheming().getGreyWarmth());
              return null;
            })
        .when(tenantFacadeAuthorisationService)
        .assertUserHasSufficientPermissionsToChangeAttributes(
            eq(sanitizedTenantDTO), eq(tenantEntity), Mockito.any(), Mockito.any());

    tenantServiceFacade.updateTenant(ID, tenantMultilingualDTO);

    assertThat(seenByLockCheck.get()).isNull();
    assertThat(sanitizedTenantDTO.getTheming().getGreyWarmth()).isEqualTo(4);
  }

  @Test
  void updateTenant_Should_clearAStoredGreyWarmth_When_thePlatformValueIsSent() {
    tenantEntity.setThemingGreyWarmth(4);
    sanitizedTenantDTO.setTheming(new Theming().greyWarmth(6));
    givenAnUpdateOf(tenantEntity);
    when(translationService.getCurrentLanguageContext()).thenReturn(DE);
    var platformData = tenantDataWithTheming(new Theming().greyWarmth(6));
    when(tenantService.findRestrictedTenantDataById(0L)).thenReturn(Optional.of(platformData));
    var seenByLockCheck = new java.util.concurrent.atomic.AtomicReference<Integer>(-99);
    doAnswer(
            invocation -> {
              seenByLockCheck.set(
                  invocation.<MultilingualTenantDTO>getArgument(0).getTheming().getGreyWarmth());
              return null;
            })
        .when(tenantFacadeAuthorisationService)
        .assertUserHasSufficientPermissionsToChangeAttributes(
            eq(sanitizedTenantDTO), eq(tenantEntity), Mockito.any(), Mockito.any());

    tenantServiceFacade.updateTenant(ID, tenantMultilingualDTO);

    // The lock check sees the reset as a change (6 vs stored 4); the stored value becomes null.
    assertThat(seenByLockCheck.get()).isEqualTo(6);
    assertThat(sanitizedTenantDTO.getTheming().getGreyWarmth()).isNull();
  }

  @Test
  void updateTenant_Should_keepTheOwnGreyWarmth_When_itEqualsTheStoredAndThePlatformValue() {
    // Stored 4 as its own; the platform later chose 4 too. A re-save of 4 (also by a restricted
    // admin, for whom the lock sees no change) must not silently turn it into "inherit".
    tenantEntity.setThemingGreyWarmth(4);
    sanitizedTenantDTO.setTheming(new Theming().greyWarmth(4));
    givenAnUpdateOf(tenantEntity);
    when(translationService.getCurrentLanguageContext()).thenReturn(DE);
    var platformData = tenantDataWithTheming(new Theming().greyWarmth(4));
    when(tenantService.findRestrictedTenantDataById(0L)).thenReturn(Optional.of(platformData));

    tenantServiceFacade.updateTenant(ID, tenantMultilingualDTO);

    assertThat(sanitizedTenantDTO.getTheming().getGreyWarmth()).isEqualTo(4);
  }

  @Test
  void createTenant_Should_storeAGreyWarmthEqualToThePlatformValueAsTheTraegersOwn() {
    // On create nothing is stripped: a value equal to the platform value is the Träger's own.
    sanitizedTenantDTO.setTheming(new Theming().greyWarmth(6));
    when(tenantInputSanitizer.sanitize(tenantMultilingualDTO)).thenReturn(sanitizedTenantDTO);
    when(converter.toEntity(sanitizedTenantDTO)).thenReturn(tenantEntity);
    when(tenantService.create(tenantEntity, null)).thenReturn(tenantEntity);
    TenantRestrictedData platformData = mock(TenantRestrictedData.class);
    lenient()
        .when(converter.toRestrictedTenantDTO(platformData, DE))
        .thenReturn(new RestrictedTenantDTO().theming(new Theming().greyWarmth(6)));
    lenient()
        .when(tenantService.findRestrictedTenantDataById(0L))
        .thenReturn(Optional.of(platformData));

    tenantServiceFacade.createTenant(tenantMultilingualDTO);

    verify(converter).toEntity(sanitizedTenantDTO);
    assertThat(sanitizedTenantDTO.getTheming().getGreyWarmth()).isEqualTo(6);
  }

  @Test
  void updateTenant_Should_keepAnExplicitAvatarSet_And_notRestoreAnUnknownStoredOne() {
    tenantEntity.setThemingAvatarSetAskers("persons");
    tenantEntity.setThemingAvatarSetCounsellors("dinosaurs");
    sanitizedTenantDTO.setTheming(
        new Theming().avatarSetAskers(Theming.AvatarSetAskersEnum.GEOMETRY));
    givenAnUpdateOf(tenantEntity);

    tenantServiceFacade.updateTenant(ID, tenantMultilingualDTO);

    assertThat(sanitizedTenantDTO.getTheming().getAvatarSetAskers())
        .isEqualTo(Theming.AvatarSetAskersEnum.GEOMETRY);
    // an unknown stored name reads as unset, so there is nothing to keep
    assertThat(sanitizedTenantDTO.getTheming().getAvatarSetCounsellors()).isNull();
  }

  private void givenAnUpdateOf(TenantEntity entity) {
    when(tenantInputSanitizer.sanitize(tenantMultilingualDTO)).thenReturn(sanitizedTenantDTO);
    when(tenantService.findTenantById(ID)).thenReturn(Optional.of(entity));
    when(converter.toEntity(entity, sanitizedTenantDTO)).thenReturn(entity);
    givenConsultingTypeReturnsConsultingTypeByTenantId();
    when(tenantService.update(eq(entity), any())).thenReturn(entity);
    when(converter.toMultilingualDTO(entity)).thenReturn(sanitizedTenantDTO);
  }

  private void givenConsultingTypeReturnsConsultingTypeByTenantId() {

    when(consultingTypeService.getConsultingTypesByTenantId(ID.intValue()))
        .thenReturn(new FullConsultingTypeResponseDTO().id(CONSULTING_TYPE_ID));
  }

  @Test
  void updateTenant_Should_throwBadRequest_When_languageKeyIsNotValid() {
    // given
    HashMap<String, String> claim = Maps.newHashMap();
    claim.put("en", "english claim");
    claim.put("not existent", "not existing claim");
    tenantMultilingualDTO.setContent(new MultilingualContent().claim(claim));

    // when
    assertThrows(
        TenantValidationException.class,
        () -> {
          tenantServiceFacade.updateTenant(ID, tenantMultilingualDTO);
        });
  }

  @Test
  void updateTenant_Should_passValidation_When_languageKeyIsValid() {
    // given
    when(tenantInputSanitizer.sanitize(tenantMultilingualDTO)).thenReturn(sanitizedTenantDTO);
    when(tenantService.findTenantById(ID)).thenReturn(Optional.of(tenantEntity));
    when(converter.toEntity(tenantEntity, sanitizedTenantDTO)).thenReturn(tenantEntity);
    HashMap<String, String> claim = Maps.newHashMap();
    claim.put("en", "english claim");
    claim.put("de", "german claim");
    tenantMultilingualDTO.setContent(new MultilingualContent().claim(claim));
    givenConsultingTypeReturnsConsultingTypeByTenantId();
    when(tenantService.update(eq(tenantEntity), any())).thenReturn(tenantEntity);
    when(converter.toMultilingualDTO(tenantEntity)).thenReturn(sanitizedTenantDTO);
    // when
    tenantServiceFacade.updateTenant(ID, tenantMultilingualDTO);

    // then
    verify(tenantService).findTenantById(ID);
    verify(converter).toEntity(tenantEntity, sanitizedTenantDTO);
    verify(tenantService).update(eq(tenantEntity), any());
  }

  @Test
  void updateTenant_Should_passValidation_When_translationMetadataKeyIsValid() {
    // given
    when(tenantInputSanitizer.sanitize(tenantMultilingualDTO)).thenReturn(sanitizedTenantDTO);
    when(tenantService.findTenantById(ID)).thenReturn(Optional.of(tenantEntity));
    when(converter.toEntity(tenantEntity, sanitizedTenantDTO)).thenReturn(tenantEntity);
    HashMap<String, String> privacy = Maps.newHashMap();
    privacy.put("en", "english privacy text");
    privacy.put("en__meta", "{\"mt\":true,\"src\":\"de\"}");
    tenantMultilingualDTO.setContent(new MultilingualContent().privacy(privacy));
    givenConsultingTypeReturnsConsultingTypeByTenantId();
    when(tenantService.update(eq(tenantEntity), any())).thenReturn(tenantEntity);
    when(converter.toMultilingualDTO(tenantEntity)).thenReturn(sanitizedTenantDTO);

    // when
    tenantServiceFacade.updateTenant(ID, tenantMultilingualDTO);

    // then
    verify(tenantService).update(eq(tenantEntity), any());
  }

  @Test
  void updateTenant_Should_ThrowTenantNotFoundException_When_IdNotFound() {
    // then
    assertThrows(
        TenantNotFoundException.class,
        () -> {

          // when
          tenantServiceFacade.updateTenant(ID, tenantMultilingualDTO);
        });
    verify(tenantService).findTenantById(ID);
  }

  @Test
  void
      updateTenant_Should_updateTenantAndExtendedTenantSettings_When_tenantIsFoundAndUserIsSingleTenantAdminForThatTenant() {
    // given
    when(tenantInputSanitizer.sanitize(tenantMultilingualDTO)).thenReturn(sanitizedTenantDTO);
    when(tenantService.findTenantById(ID)).thenReturn(Optional.of(tenantEntity));
    when(converter.toEntity(
            Mockito.any(TenantEntity.class), Mockito.any(MultilingualTenantDTO.class)))
        .thenReturn(tenantEntity);
    when(tenantService.update(eq(tenantEntity), any())).thenReturn(tenantEntity);
    when(converter.toMultilingualDTO(tenantEntity)).thenReturn(sanitizedTenantDTO);
    sanitizedTenantDTO
        .getSettings()
        .getExtendedSettings()
        .languageFormal(false)
        .welcomeMessage(
            new com.vi.tenantservice.api.model.WelcomeMessageDTO().sendWelcomeMessage(false));
    var notifications =
        new NotificationsDTO()
            .teamSessions(
                new TeamSessionsDTO().newMessage(new NewMessageDTO().allTeamConsultants(true)));
    var stored =
        new FullConsultingTypeResponseDTO()
            .id(CONSULTING_TYPE_ID)
            .languageFormal(true)
            .isVideoCallAllowed(true)
            .sendFurtherStepsMessage(false)
            .welcomeMessage(
                new WelcomeMessageDTO().sendWelcomeMessage(true).welcomeMessageText("hello"))
            .notifications(notifications);
    when(consultingTypeService.getConsultingTypesByTenantId(ID.intValue())).thenReturn(stored);
    when(consultingTypeService.patchConsultingType(
            Mockito.eq(ID.intValue()), Mockito.eq(CONSULTING_TYPE_ID), any(), any()))
        .thenReturn(
            new FullConsultingTypeResponseDTO()
                .id(CONSULTING_TYPE_ID)
                .languageFormal(false)
                .welcomeMessage(new WelcomeMessageDTO().sendWelcomeMessage(false)));
    // when
    tenantServiceFacade.updateTenant(ID, tenantMultilingualDTO);

    // then
    verify(tenantService).findTenantById(ID);
    verify(converter).toEntity(tenantEntity, sanitizedTenantDTO);
    verify(tenantService).update(eq(tenantEntity), any());
    var captor =
        ArgumentCaptor.forClass(
            com.vi.tenantservice.consultingtypeservice.generated.web.model.ConsultingTypePatchDTO
                .class);
    verify(consultingTypeService)
        .patchConsultingType(
            Mockito.eq(ID.intValue()), Mockito.eq(CONSULTING_TYPE_ID), captor.capture(), any());
    var patch = captor.getValue();
    assertThat(patch.getLanguageFormal()).isFalse();
    assertThat(patch.getIsVideoCallAllowed()).isTrue();
    assertThat(patch.getSendFurtherStepsMessage()).isFalse();
    assertThat(patch.getWelcomeMessage().getSendWelcomeMessage()).isFalse();
    assertThat(patch.getWelcomeMessage().getWelcomeMessageText()).isEqualTo("hello");
    assertThat(patch.getNotifications()).isEqualTo(notifications);
    assertThat(stored.getWelcomeMessage().getSendWelcomeMessage()).isTrue();
    verify(consultingTypeService).getConsultingTypesByTenantId(ID.intValue());
  }

  @Test
  void
      updateTenant_Should_updateTenantButNotExtendedTenantSettings_When_tenantIsFoundAndExtendedTenantSettingsDidNotChange() {
    // given
    when(tenantInputSanitizer.sanitize(tenantMultilingualDTO)).thenReturn(sanitizedTenantDTO);
    when(tenantService.findTenantById(ID)).thenReturn(Optional.of(tenantEntity));
    when(converter.toEntity(
            Mockito.any(TenantEntity.class), Mockito.any(MultilingualTenantDTO.class)))
        .thenReturn(tenantEntity);
    when(tenantService.update(eq(tenantEntity), any())).thenReturn(tenantEntity);
    when(converter.toMultilingualDTO(tenantEntity)).thenReturn(sanitizedTenantDTO);

    tenantEntity.setId(ID);
    sanitizedTenantDTO.getSettings().getExtendedSettings().languageFormal(false);
    when(consultingTypeService.getConsultingTypesByTenantId(ID.intValue()))
        .thenReturn(
            new FullConsultingTypeResponseDTO().id(CONSULTING_TYPE_ID).languageFormal(false));
    // when
    tenantServiceFacade.updateTenant(ID, tenantMultilingualDTO);

    // then
    verify(tenantService).findTenantById(ID);
    verify(converter).toEntity(tenantEntity, sanitizedTenantDTO);
    verify(tenantService).update(eq(tenantEntity), any());
    verify(consultingTypeService).getConsultingTypesByTenantId(ID.intValue());
    verify(consultingTypeService, never())
        .patchConsultingType(
            Mockito.anyInt(),
            Mockito.anyInt(),
            Mockito.any(
                com.vi.tenantservice.consultingtypeservice.generated.web.model
                    .ConsultingTypePatchDTO.class),
            any());
  }

  @Test
  void updateTenant_Should_ThrowAccessDeniedException_When_UserNotAuthorizedToPerformOperation() {
    // given
    doThrow(AccessDeniedException.class)
        .when(tenantFacadeAuthorisationService)
        .assertUserIsAuthorizedToAccessTenant(ID);
    // then
    assertThrows(
        AccessDeniedException.class,
        () -> {
          // when
          tenantServiceFacade.updateTenant(ID, tenantMultilingualDTO);
        });
    verify(tenantService, Mockito.never()).findTenantById(ID);
  }

  @Test
  void
      updateTenant_Should_ThrowAccessDeniedException_When_UserIsSingleTenantAdminAndDoesAndTokenIdAttributeDoesNotMatch() {
    // given
    when(tenantService.findTenantById(ID)).thenReturn(Optional.of(tenantEntity));
    when(tenantInputSanitizer.sanitize(tenantMultilingualDTO)).thenReturn(sanitizedTenantDTO);

    Mockito.doThrow(AccessDeniedException.class)
        .when(tenantFacadeAuthorisationService)
        .assertUserHasSufficientPermissionsToChangeAttributes(
            Mockito.any(MultilingualTenantDTO.class),
            Mockito.any(TenantEntity.class),
            Mockito.any(),
            Mockito.any());

    // then
    assertThrows(
        AccessDeniedException.class,
        () -> {
          // when
          tenantServiceFacade.updateTenant(ID, tenantMultilingualDTO);
        });
  }

  @Test
  void findTenantById_Should_notFindTenant_When_NotExistingIdIsPassedForSingleTenantAdmin() {
    // when
    Optional<TenantDTO> tenantById = tenantServiceFacade.findTenantById(2L);

    // then
    assertThat(tenantById).isNotPresent();
  }

  @Test
  void findTenantById_Should_findTenant_When_ExistingIdIsPassedForSingleTenantAdmin() {
    // given
    when(tenantService.findTenantDataById(ID)).thenReturn(Optional.of(tenantEntity));
    when(translationService.getCurrentLanguageContext()).thenReturn("de");
    when(converter.toDTO(tenantEntity, "de")).thenReturn(tenantDTO);
    // when
    Optional<TenantDTO> tenantById = tenantServiceFacade.findTenantById(ID);
    assertThat(tenantById).contains(tenantDTO);
  }

  @Test
  void findMultilingualTenantById_Should_findTenant_When_ExistingIdIsPassedForSingleTenantAdmin() {
    // given
    when(tenantService.findTenantDataById(ID)).thenReturn(Optional.of(tenantEntity));
    tenantEntity.setId(1L);
    tenantMultilingualDTO.setId(1L);
    when(consultingTypeService.getConsultingTypesByTenantId(Mockito.anyInt()))
        .thenReturn(new FullConsultingTypeResponseDTO());
    when(converter.toMultilingualDTO(tenantEntity)).thenReturn(tenantMultilingualDTO);
    when(userAdminService.getTenantAdmins(1))
        .thenReturn(
            Lists.newArrayList(
                new AdminResponseDTO().embedded(new AdminDTO().email("admin@admin.com"))));
    when(authorisationService.hasAuthority(AuthorityValue.GET_TENANT_ADMIN_DATA)).thenReturn(true);
    // when
    Optional<MultilingualTenantDTO> tenantById = tenantServiceFacade.findMultilingualTenantById(ID);
    assertThat(tenantById).contains(tenantMultilingualDTO);
    assertThat(tenantById.get().getAdminEmails()).containsOnly("admin@admin.com");
  }

  @Test
  void getAllTenant_Should_CallServiceToGetAllTenants() {
    // when
    tenantServiceFacade.getAllTenants();
    // then
    verify(tenantService).getAllTenantData();
  }

  @Test
  void getSingleTenant_Should_findTenant_When_onlyOneTenantIsPresent() {
    // given
    when(tenantService.getAllTenantData()).thenReturn(List.of(tenantEntity));
    when(translationService.getCurrentLanguageContext()).thenReturn(DE);
    when(converter.toRestrictedTenantDTO(tenantEntity, DE)).thenReturn(restrictedTenantDTO);

    // when
    tenantServiceFacade.getSingleTenant();

    // then
    verify(tenantService).getAllTenantData();
    verify(converter).toRestrictedTenantDTO(tenantEntity, DE);
  }

  @Test
  void getSingleTenant_Should_applyEffectivePlatformControls_toPublicSettings() {
    // given: platform disallows video calls; the tenant itself has them on
    var publicDto =
        new RestrictedTenantDTO().settings(new Settings().featureVideoCallsEnabled(true));
    when(tenantService.getAllTenantData()).thenReturn(List.of(tenantEntity));
    when(translationService.getCurrentLanguageContext()).thenReturn(DE);
    when(converter.toRestrictedTenantDTO(tenantEntity, DE)).thenReturn(publicDto);
    when(tenantAdminControlsService.getControls())
        .thenReturn(
            new TenantAdminControls()
                .allowedPermissionToggles(
                    new TenantAdminAllowedPermissionToggles().videoCalls(false)));

    // when
    var result = tenantServiceFacade.getSingleTenant();

    // then: the public settings served to the counselling app reflect the platform constraint
    assertThat(result).isPresent();
    assertThat(result.get().getSettings().getFeatureVideoCallsEnabled()).isFalse();
  }

  @Test
  void findRestrictedTenantsByIds_Should_loadPlatformControlsOnceForTheBatch() {
    var firstTenant = mock(TenantRestrictedData.class);
    var secondTenant = mock(TenantRestrictedData.class);
    var firstDto = new RestrictedTenantDTO().id(1L).settings(new Settings());
    var secondDto = new RestrictedTenantDTO().id(2L).settings(new Settings());
    when(tenantService.findRestrictedTenantDataByIds(Set.of(1L, 2L)))
        .thenReturn(List.of(firstTenant, secondTenant));
    when(translationService.getCurrentLanguageContext()).thenReturn(DE);
    when(converter.toRestrictedTenantDTO(firstTenant, DE)).thenReturn(firstDto);
    when(converter.toRestrictedTenantDTO(secondTenant, DE)).thenReturn(secondDto);
    when(tenantAdminControlsService.getControls()).thenReturn(new TenantAdminControls());

    when(tenantPermissionPolicyService.getResolvedPolicies(Set.of(1L, 2L)))
        .thenReturn(Map.of(1L, Map.of(), 2L, Map.of()));
    when(tenantPermissionPolicyService.getResolvedInternalGroupChatPolicies(Set.of(1L, 2L)))
        .thenReturn(
            Map.of(1L, new InternalGroupChatPolicies(), 2L, new InternalGroupChatPolicies()));
    when(tenantPermissionPolicyService.getResolvedCalendarPolicies(Set.of(1L, 2L)))
        .thenReturn(
            Map.of(
                1L,
                new com.vi.tenantservice.api.model.CalendarPolicies(),
                2L,
                new com.vi.tenantservice.api.model.CalendarPolicies()));
    when(tenantPermissionPolicyService.getResolvedCaseSharingPolicies(Set.of(1L, 2L)))
        .thenReturn(
            Map.of(
                1L,
                caseSharingPolicies(com.vi.tenantservice.api.model.CaseSharingMode.CASE_HANDOVER),
                2L,
                caseSharingPolicies(
                    com.vi.tenantservice.api.model.CaseSharingMode.TEAM_COUNSELLING)));

    var result = tenantServiceFacade.findRestrictedTenantsByIds(Set.of(1L, 2L));

    assertThat(result).containsExactly(firstDto, secondDto);
    assertThat(result.get(0).getCaseSharing().getMode().getValue())
        .isEqualTo(com.vi.tenantservice.api.model.CaseSharingMode.CASE_HANDOVER);
    assertThat(result.get(1).getCaseSharing().getMode().getValue())
        .isEqualTo(com.vi.tenantservice.api.model.CaseSharingMode.TEAM_COUNSELLING);
    verify(tenantAdminControlsService, times(1)).getControls();
  }

  @Test
  void findRestrictedTenantsByIds_Should_omitTenant_When_itsCaseSharingPolicyIsUnreadable() {
    var firstTenant = mock(TenantRestrictedData.class);
    var secondTenant = mock(TenantRestrictedData.class);
    var firstDto = new RestrictedTenantDTO().id(1L).settings(new Settings());
    var secondDto = new RestrictedTenantDTO().id(2L).settings(new Settings());
    when(tenantService.findRestrictedTenantDataByIds(Set.of(1L, 2L)))
        .thenReturn(List.of(firstTenant, secondTenant));
    when(translationService.getCurrentLanguageContext()).thenReturn(DE);
    when(converter.toRestrictedTenantDTO(firstTenant, DE)).thenReturn(firstDto);
    when(converter.toRestrictedTenantDTO(secondTenant, DE)).thenReturn(secondDto);
    when(tenantAdminControlsService.getControls()).thenReturn(new TenantAdminControls());
    when(tenantPermissionPolicyService.getResolvedPolicies(Set.of(1L, 2L)))
        .thenReturn(Map.of(1L, Map.of(), 2L, Map.of()));
    when(tenantPermissionPolicyService.getResolvedInternalGroupChatPolicies(Set.of(1L, 2L)))
        .thenReturn(
            Map.of(1L, new InternalGroupChatPolicies(), 2L, new InternalGroupChatPolicies()));
    when(tenantPermissionPolicyService.getResolvedCalendarPolicies(Set.of(1L, 2L)))
        .thenReturn(
            Map.of(
                1L,
                new com.vi.tenantservice.api.model.CalendarPolicies(),
                2L,
                new com.vi.tenantservice.api.model.CalendarPolicies()));
    // the case sharing policy of tenant 2 could not be read
    when(tenantPermissionPolicyService.getResolvedCaseSharingPolicies(Set.of(1L, 2L)))
        .thenReturn(
            Map.of(
                1L,
                caseSharingPolicies(com.vi.tenantservice.api.model.CaseSharingMode.CASE_HANDOVER)));

    var result = tenantServiceFacade.findRestrictedTenantsByIds(Set.of(1L, 2L));

    assertThat(result).containsExactly(firstDto);
  }

  private static com.vi.tenantservice.api.model.CaseSharingPolicies caseSharingPolicies(
      com.vi.tenantservice.api.model.CaseSharingMode mode) {
    return new com.vi.tenantservice.api.model.CaseSharingPolicies()
        .mode(
            new com.vi.tenantservice.api.model.CaseSharingModePermissionPolicy()
                .value(mode)
                .mode(com.vi.tenantservice.api.model.PermissionPolicyMode.SUGGESTED));
  }

  @Test
  void findRestrictedTenantsByIds_Should_omitTenant_When_itsCalendarPolicyIsUnreadable() {
    var firstTenant = mock(TenantRestrictedData.class);
    var secondTenant = mock(TenantRestrictedData.class);
    var firstDto = new RestrictedTenantDTO().id(1L).settings(new Settings());
    var secondDto = new RestrictedTenantDTO().id(2L).settings(new Settings());
    when(tenantService.findRestrictedTenantDataByIds(Set.of(1L, 2L)))
        .thenReturn(List.of(firstTenant, secondTenant));
    when(translationService.getCurrentLanguageContext()).thenReturn(DE);
    when(converter.toRestrictedTenantDTO(firstTenant, DE)).thenReturn(firstDto);
    when(converter.toRestrictedTenantDTO(secondTenant, DE)).thenReturn(secondDto);
    when(tenantAdminControlsService.getControls()).thenReturn(new TenantAdminControls());

    when(tenantPermissionPolicyService.getResolvedPolicies(Set.of(1L, 2L)))
        .thenReturn(Map.of(1L, Map.of(), 2L, Map.of()));
    when(tenantPermissionPolicyService.getResolvedInternalGroupChatPolicies(Set.of(1L, 2L)))
        .thenReturn(
            Map.of(1L, new InternalGroupChatPolicies(), 2L, new InternalGroupChatPolicies()));
    // the calendar policy of tenant 2 could not be read
    when(tenantPermissionPolicyService.getResolvedCalendarPolicies(Set.of(1L, 2L)))
        .thenReturn(Map.of(1L, new com.vi.tenantservice.api.model.CalendarPolicies()));
    when(tenantPermissionPolicyService.getResolvedCaseSharingPolicies(Set.of(1L, 2L)))
        .thenReturn(
            Map.of(
                1L,
                new com.vi.tenantservice.api.model.CaseSharingPolicies(),
                2L,
                new com.vi.tenantservice.api.model.CaseSharingPolicies()));

    var result = tenantServiceFacade.findRestrictedTenantsByIds(Set.of(1L, 2L));

    assertThat(result).containsExactly(firstDto);
  }

  @Test
  void getSingleTenant_Should_shouldThrowIllegalStateException_When_moreTenantsArePresent() {
    // given
    TenantEntity secondTenantEntity = new TenantEntity();
    secondTenantEntity.setId(2L);
    when(tenantService.getAllTenantData()).thenReturn(List.of(tenantEntity, secondTenantEntity));

    // then
    assertThrows(
        IllegalStateException.class,
        () -> {
          // when
          tenantServiceFacade.getSingleTenant();
        });

    verify(tenantService).getAllTenantData();
    verifyNoInteractions(converter);
  }

  @Test
  void
      findTenantBySubdomain_Should_overridePrivacyDataFromDifferentTenant_When_TenantIdProvidedInRequest() {
    // given

    ReflectionTestUtils.setField(tenantServiceFacade, "multitenancyWithSingleDomain", true);
    ReflectionTestUtils.setField(
        tenantServiceFacade,
        "tenantConverter",
        new TenantConverter(
            new TemplateService(),
            templateRenderer,
            new com.vi.tenantservice.api.service.SmtpPasswordEncryptionService(""),
            org.mockito.Mockito.mock(
                com.vi.tenantservice.api.service.legal.PlatformLegalTextTokens.class)));

    Optional<TenantRestrictedData> defaultTenant = getTenantWithPrivacy("{\"de\":\"content1\"}");
    Optional<TenantRestrictedData> accessTokenTenantData =
        getTenantWithPrivacy("{\"de\":\"content2\"}");

    when(tenantService.findRestrictedTenantDataBySubdomain(SINGLE_DOMAIN_SUBDOMAIN_NAME))
        .thenReturn(defaultTenant);
    when(tenantResolverService.tryResolveForNonAuthUsers()).thenReturn(Optional.of(2L));
    when(tenantService.findRestrictedTenantDataById(2L)).thenReturn(accessTokenTenantData);

    RestrictedTenantDTO overriddenDTO =
        new RestrictedTenantDTO().content(new Content().privacy("content2"));
    when(singleDomainTenantOverrideService.overridePrivacyAndCertainSettings(
            defaultTenant.get(), accessTokenTenantData.get()))
        .thenReturn(overriddenDTO);
    // when
    Optional<RestrictedTenantDTO> tenantDTO =
        tenantServiceFacade.findTenantBySubdomain(SINGLE_DOMAIN_SUBDOMAIN_NAME, null);

    // then
    assertThat(tenantDTO.get().getContent().getPrivacy()).contains("content2");
  }

  @Test
  void findTenantBySubdomain_Should_NotOverride_When_ResolvedTenantIsTheTechnicalTenantSentinel() {
    // given: a platform admin's token carries tenantId 0 -- this service's own sentinel for
    // "platform scope, no tenant". It has no row in the tenant table, so treating it as an
    // override made every authenticated platform admin fail (#199).
    ReflectionTestUtils.setField(tenantServiceFacade, "multitenancyWithSingleDomain", true);
    ReflectionTestUtils.setField(
        tenantServiceFacade,
        "tenantConverter",
        new TenantConverter(
            new TemplateService(),
            templateRenderer,
            new com.vi.tenantservice.api.service.SmtpPasswordEncryptionService(""),
            org.mockito.Mockito.mock(
                com.vi.tenantservice.api.service.legal.PlatformLegalTextTokens.class)));

    Optional<TenantRestrictedData> mainTenant = getTenantWithPrivacy("{\"de\":\"content1\"}");
    when(tenantService.findRestrictedTenantDataBySubdomain(SINGLE_DOMAIN_SUBDOMAIN_NAME))
        .thenReturn(mainTenant);
    when(tenantResolverService.tryResolveForNonAuthUsers()).thenReturn(Optional.of(0L));
    when(translationService.getCurrentLanguageContext()).thenReturn("de");

    // when
    Optional<RestrictedTenantDTO> tenantDTO =
        tenantServiceFacade.findTenantBySubdomain(SINGLE_DOMAIN_SUBDOMAIN_NAME, null);

    // then: the subdomain's own public data comes back, and the override path is not entered.
    // The override-path proof is verifyNoInteractions(singleDomainTenantOverrideService) — that
    // service would have been called with the sentinel if the filter had not stripped it. We
    // deliberately do NOT assert on findRestrictedTenantDataById(0L) any more: the
    // platform-branding inheritance feature (05647f6) legitimately calls it from
    // getPlatformTheming to fetch the platform tenant's theming settings.
    assertThat(tenantDTO).isPresent();
    assertThat(tenantDTO.get().getContent().getPrivacy()).contains("content1");
    // Not `verify(tenantService, never()).findRestrictedTenantDataById(0L)`: that was a proxy for
    // "the override path was not entered", and #214 added a second, legitimate reader of tenant 0 —
    // getPlatformTheming, which resolves inherited branding and is null-safe. The proxy broke while
    // the invariant it stood for still holds, so assert the override collaborator directly.
    verifyNoInteractions(singleDomainTenantOverrideService);
  }

  @Test
  void
      getRestrictedTenantDataDeterminingTenantContext_Should_NotOverride_When_ResolvedTenantIsTheTechnicalTenantSentinel() {
    // given: same sentinel hazard as findTenantBySubdomain, on the tenant-context path (#199).
    ReflectionTestUtils.setField(tenantServiceFacade, "multitenancyWithSingleDomain", true);
    ReflectionTestUtils.setField(
        tenantServiceFacade,
        "tenantConverter",
        new TenantConverter(
            new TemplateService(),
            templateRenderer,
            new com.vi.tenantservice.api.service.SmtpPasswordEncryptionService(""),
            org.mockito.Mockito.mock(
                com.vi.tenantservice.api.service.legal.PlatformLegalTextTokens.class)));

    var settings =
        new com.vi.tenantservice.applicationsettingsservice.generated.web.model
            .ApplicationSettingsDTO();
    settings.setMainTenantSubdomainForSingleDomainMultitenancy(
        new com.vi.tenantservice.applicationsettingsservice.generated.web.model.SettingDTO()
            .value(SINGLE_DOMAIN_SUBDOMAIN_NAME));
    when(applicationSettingsService.getApplicationSettings()).thenReturn(settings);
    when(tenantService.findRestrictedTenantDataBySubdomain(SINGLE_DOMAIN_SUBDOMAIN_NAME))
        .thenReturn(getTenantWithPrivacy("{\"de\":\"content1\"}"));
    when(tenantResolverService.tryResolve()).thenReturn(Optional.of(0L));
    when(translationService.getCurrentLanguageContext()).thenReturn("de");

    // when
    RestrictedTenantDTO tenantDTO =
        tenantServiceFacade.getRestrictedTenantDataDeterminingTenantContext();

    // then: same reasoning as findTenantBySubdomain above — verifyNoInteractions on
    // singleDomainTenantOverrideService is the meaningful proof; the platform-branding path
    // legitimately hits findRestrictedTenantDataById(0L) via getPlatformTheming.
    assertThat(tenantDTO.getContent().getPrivacy()).contains("content1");
    // Not `verify(tenantService, never()).findRestrictedTenantDataById(0L)`: that was a proxy for
    // "the override path was not entered", and #214 added a second, legitimate reader of tenant 0 —
    // getPlatformTheming, which resolves inherited branding and is null-safe. The proxy broke while
    // the invariant it stood for still holds, so assert the override collaborator directly.
    verifyNoInteractions(singleDomainTenantOverrideService);
  }

  @Test
  void
      getRestrictedTenantDataDeterminingTenantContext_Should_FallBackToMainTenant_When_NoTenantContextIsResolvable() {
    // given: an anonymous caller without a tenantId cookie on a host whose subdomain matches no
    // tenant -- exactly what a mail client is when it fetches
    // /tenant/public/branding/logo. In single-domain mode such a caller is in platform scope,
    // the same situation as the technical-tenant sentinel above, so the main tenant's public
    // data is the correct answer instead of a NoSuchElementException.
    ReflectionTestUtils.setField(tenantServiceFacade, "multitenancyWithSingleDomain", true);
    ReflectionTestUtils.setField(
        tenantServiceFacade,
        "tenantConverter",
        new TenantConverter(
            new TemplateService(),
            templateRenderer,
            new com.vi.tenantservice.api.service.SmtpPasswordEncryptionService(""),
            org.mockito.Mockito.mock(
                com.vi.tenantservice.api.service.legal.PlatformLegalTextTokens.class)));

    var settings =
        new com.vi.tenantservice.applicationsettingsservice.generated.web.model
            .ApplicationSettingsDTO();
    settings.setMainTenantSubdomainForSingleDomainMultitenancy(
        new com.vi.tenantservice.applicationsettingsservice.generated.web.model.SettingDTO()
            .value(SINGLE_DOMAIN_SUBDOMAIN_NAME));
    when(applicationSettingsService.getApplicationSettings()).thenReturn(settings);
    when(tenantService.findRestrictedTenantDataBySubdomain(SINGLE_DOMAIN_SUBDOMAIN_NAME))
        .thenReturn(getTenantWithPrivacy("{\"de\":\"content1\"}"));
    when(tenantResolverService.tryResolve()).thenReturn(Optional.empty());
    when(translationService.getCurrentLanguageContext()).thenReturn("de");

    // when
    RestrictedTenantDTO tenantDTO =
        tenantServiceFacade.getRestrictedTenantDataDeterminingTenantContext();

    // then: the main tenant's own public data comes back and no override is attempted
    assertThat(tenantDTO.getContent().getPrivacy()).contains("content1");
    verifyNoInteractions(singleDomainTenantOverrideService);
  }

  @Test
  void findTenantBySubdomain_Should_ReturnEmpty_When_MainTenantIsNotFoundInSingleDomainMode() {
    // given
    ReflectionTestUtils.setField(tenantServiceFacade, "multitenancyWithSingleDomain", true);

    when(tenantService.findRestrictedTenantDataBySubdomain(SINGLE_DOMAIN_SUBDOMAIN_NAME))
        .thenReturn(Optional.empty());
    when(tenantResolverService.tryResolveForNonAuthUsers()).thenReturn(Optional.of(2L));

    // when
    Optional<RestrictedTenantDTO> tenantDTO =
        tenantServiceFacade.findTenantBySubdomain(SINGLE_DOMAIN_SUBDOMAIN_NAME, null);

    // then
    assertThat(tenantDTO).isEmpty();
    verify(tenantService, never()).findRestrictedTenantDataById(2L);
    verifyNoInteractions(singleDomainTenantOverrideService);
  }

  @Test
  void canAccessTenant_Should_useTenantIdLookupInsteadOfLoadingTenantEntity() {
    // given
    when(subdomainExtractor.getCurrentSubdomain()).thenReturn(Optional.of("localhost"));
    when(tenantService.findTenantIdBySubdomain("localhost")).thenReturn(Optional.of(3L));
    when(tenantFacadeAuthorisationService.canAccessTenantById(Optional.of(3L))).thenReturn(true);

    // when
    boolean canAccessTenant = tenantServiceFacade.canAccessTenant();

    // then
    assertThat(canAccessTenant).isTrue();
    verify(tenantService).findTenantIdBySubdomain("localhost");
    verify(tenantService, never()).findTenantBySubdomain("localhost");
  }

  @Test
  void
      findTenantBySubdomain_Should_resolveRecipientScopeForTheResolvedTenant_When_OverrideApplies() {
    // given: single-domain mode. The override service hands back the MAIN tenant's DTO (id 1)
    // carrying the resolved tenant's (id 2) settings. The main tenant allows PLATFORM; the
    // resolved tenant is held to AGENCY by an ENFORCED platform requirement. The public payload
    // must carry the resolved tenant's scope, never the wider main-tenant one (#319).
    ReflectionTestUtils.setField(tenantServiceFacade, "multitenancyWithSingleDomain", true);
    Optional<TenantRestrictedData> mainTenant = getTenantWithPrivacy("{\"de\":\"content1\"}");
    Optional<TenantRestrictedData> resolvedTenant = getTenantWithPrivacy("{\"de\":\"content2\"}");
    when(tenantService.findRestrictedTenantDataBySubdomain(SINGLE_DOMAIN_SUBDOMAIN_NAME))
        .thenReturn(mainTenant);
    when(tenantResolverService.tryResolveForNonAuthUsers()).thenReturn(Optional.of(2L));
    when(tenantService.findRestrictedTenantDataById(2L)).thenReturn(resolvedTenant);
    when(singleDomainTenantOverrideService.overridePrivacyAndCertainSettings(
            mainTenant.get(), resolvedTenant.get()))
        .thenReturn(new RestrictedTenantDTO().id(1L));
    lenient()
        .when(tenantPermissionPolicyService.getResolvedInternalGroupChatPolicies(1L))
        .thenReturn(
            recipientScope(
                InternalGroupChatRecipientScope.PLATFORM, PermissionPolicyMode.SUGGESTED));
    lenient()
        .when(tenantPermissionPolicyService.getResolvedInternalGroupChatPolicies(2L))
        .thenReturn(
            recipientScope(InternalGroupChatRecipientScope.AGENCY, PermissionPolicyMode.ENFORCED));
    var resolvedCalendar =
        new com.vi.tenantservice.api.model.CalendarPolicies()
            .visibilityScope(
                new com.vi.tenantservice.api.model.CalendarVisibilityScopePolicy(
                    com.vi.tenantservice.api.model.CalendarVisibilityScope.AGENCY,
                    PermissionPolicyMode.ENFORCED));
    lenient()
        .when(tenantPermissionPolicyService.getResolvedCalendarPolicies(2L))
        .thenReturn(resolvedCalendar);

    // when
    Optional<RestrictedTenantDTO> tenantDTO =
        tenantServiceFacade.findTenantBySubdomain(SINGLE_DOMAIN_SUBDOMAIN_NAME, null);

    // then
    assertThat(tenantDTO).isPresent();
    assertThat(tenantDTO.get().getInternalGroupChat().getRecipientScope())
        .isEqualTo(
            new RecipientScopePermissionPolicy(
                InternalGroupChatRecipientScope.AGENCY, PermissionPolicyMode.ENFORCED));
    verify(tenantPermissionPolicyService, never()).getResolvedInternalGroupChatPolicies(1L);
    // the calendar visibility is the same privacy boundary (#365)
    assertThat(tenantDTO.get().getCalendar()).isEqualTo(resolvedCalendar);
    verify(tenantPermissionPolicyService, never()).getResolvedCalendarPolicies(1L);
  }

  @Test
  void
      getRestrictedTenantDataDeterminingTenantContext_Should_resolveRecipientScopeForTheResolvedTenant_When_SingleDomain() {
    // given: same hazard on the authenticated path -- the override DTO keeps the main tenant's id.
    givenSingleDomainWithMainTenant(SINGLE_DOMAIN_SUBDOMAIN_NAME);
    Optional<TenantRestrictedData> mainTenant = getTenantWithPrivacy("{\"de\":\"content1\"}");
    Optional<TenantRestrictedData> resolvedTenant = getTenantWithPrivacy("{\"de\":\"content2\"}");
    when(tenantService.findRestrictedTenantDataBySubdomain(SINGLE_DOMAIN_SUBDOMAIN_NAME))
        .thenReturn(mainTenant);
    when(tenantResolverService.tryResolve()).thenReturn(Optional.of(2L));
    when(tenantService.findRestrictedTenantDataById(2L)).thenReturn(resolvedTenant);
    // the main tenant's branding images are read for platform theming inheritance
    lenient()
        .when(converter.toRestrictedTenantDTO(any(TenantRestrictedData.class), any()))
        .thenReturn(new RestrictedTenantDTO());
    when(singleDomainTenantOverrideService.overridePrivacyAndCertainSettings(
            mainTenant.get(), resolvedTenant.get()))
        .thenReturn(new RestrictedTenantDTO().id(1L));
    lenient()
        .when(tenantPermissionPolicyService.getResolvedInternalGroupChatPolicies(1L))
        .thenReturn(
            recipientScope(
                InternalGroupChatRecipientScope.PLATFORM, PermissionPolicyMode.SUGGESTED));
    lenient()
        .when(tenantPermissionPolicyService.getResolvedInternalGroupChatPolicies(2L))
        .thenReturn(
            recipientScope(InternalGroupChatRecipientScope.AGENCY, PermissionPolicyMode.ENFORCED));

    // when
    RestrictedTenantDTO tenantDTO =
        tenantServiceFacade.getRestrictedTenantDataDeterminingTenantContext();

    // then
    assertThat(tenantDTO.getInternalGroupChat().getRecipientScope())
        .isEqualTo(
            new RecipientScopePermissionPolicy(
                InternalGroupChatRecipientScope.AGENCY, PermissionPolicyMode.ENFORCED));
    verify(tenantPermissionPolicyService, never()).getResolvedInternalGroupChatPolicies(1L);
  }

  private static InternalGroupChatPolicies recipientScope(
      InternalGroupChatRecipientScope value, PermissionPolicyMode mode) {
    return new InternalGroupChatPolicies()
        .recipientScope(new RecipientScopePermissionPolicy(value, mode));
  }

  private static Optional<TenantRestrictedData> getTenantWithPrivacy(String contentPrivacy) {
    TenantEntity defaultTenantEntity = new TenantEntity();
    defaultTenantEntity.setContentPrivacy(contentPrivacy);
    Optional<TenantRestrictedData> defaultTenant = Optional.of(defaultTenantEntity);
    return defaultTenant;
  }

  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.ValueSource(
      strings = {
        "<svg xmlns='urn:other'/>",
        "<svg xmlns='http://www.w3.org/2000/svg'><g xmlns='urn:other'/></svg>",
        "<svg xmlns='http://www.w3.org/2000/svg'><script>alert(1)</script></svg>",
        "<svg xmlns='http://www.w3.org/2000/svg'><foreignObject/></svg>",
        "<svg xmlns='http://www.w3.org/2000/svg'><path onload='alert(1)'/></svg>",
        "<svg xmlns='http://www.w3.org/2000/svg'><path fill='url(https://example.org)'/></svg>",
        "<!DOCTYPE svg [<!ENTITY x SYSTEM 'file:///etc/passwd'>]><svg>&x;</svg>",
        "<svg xmlns='http://www.w3.org/2000/svg'><use href='https://example.org'/></svg>"
      })
  void updateRejectsActiveAssistantArtworkWithoutSaving(String svg) {
    tenantMultilingualDTO.setTheming(
        new com.vi.tenantservice.api.model.Theming()
            .assistantIcon(
                "data:image/svg+xml;base64,"
                    + java.util.Base64.getEncoder()
                        .encodeToString(svg.getBytes(java.nio.charset.StandardCharsets.UTF_8))));
    assertThrows(
        TenantBadRequestException.class,
        () -> tenantServiceFacade.updateTenant(ID, tenantMultilingualDTO));
    verify(tenantService, never()).update(any(), any());
  }

  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.ValueSource(
      strings = {"data:image/jpeg;base64,", "data:image/png;base64,%%%"})
  void invalidIconEncodingNeverSaves(String icon) {
    if (icon.startsWith("data:image/jpeg")) {
      // Valid passive artwork isolates the unsupported MIME prefix from content validation.
      icon +=
          java.util.Base64.getEncoder()
              .encodeToString(
                  "<svg xmlns='http://www.w3.org/2000/svg'><circle r='1'/></svg>"
                      .getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }
    tenantMultilingualDTO.setTheming(
        new com.vi.tenantservice.api.model.Theming().assistantIcon(icon));
    assertThrows(
        TenantBadRequestException.class,
        () -> tenantServiceFacade.updateTenant(ID, tenantMultilingualDTO));
    verify(tenantService, never()).update(any(), any());
  }

  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.ValueSource(strings = {"<Helper", "Helper>"})
  void markupInAssistantNameNeverSaves(String name) {
    tenantMultilingualDTO.setTheming(
        new com.vi.tenantservice.api.model.Theming().assistantName(name));
    assertThrows(
        TenantBadRequestException.class,
        () -> tenantServiceFacade.updateTenant(ID, tenantMultilingualDTO));
    verify(tenantService, never()).update(any(), any());
  }

  @Test
  void oversizedAssistantNameNeverSaves() {
    tenantMultilingualDTO.setTheming(
        new com.vi.tenantservice.api.model.Theming().assistantName("x".repeat(81)));
    assertThrows(
        TenantBadRequestException.class,
        () -> tenantServiceFacade.updateTenant(ID, tenantMultilingualDTO));
    verify(tenantService, never()).update(any(), any());
  }

  @Test
  void decodedIconBeyondLimitNeverSaves() {
    byte[] bytes = new byte[512 * 1024 + 1];
    byte[] signature = {(byte) 137, 80, 78, 71, 13, 10, 26, 10};
    System.arraycopy(signature, 0, bytes, 0, signature.length);
    String icon = "data:image/png;base64," + java.util.Base64.getEncoder().encodeToString(bytes);
    tenantMultilingualDTO.setTheming(
        new com.vi.tenantservice.api.model.Theming().assistantIcon(icon));
    assertThrows(
        TenantBadRequestException.class,
        () -> tenantServiceFacade.updateTenant(ID, tenantMultilingualDTO));
    verify(tenantService, never()).update(any(), any());
  }

  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.ValueSource(
      strings = {
        "featureAskerEmailCollectionAgencyCounsellingEnabled",
        "featureDisplayNameEditableLiveChatEnabled",
        "featureAskerEmailCollectionSelfHelpEnabled"
      })
  void singlePublicTenantProjectsEachCollectionRequirementWithMatchingMetadata(String key) {
    var publicDto =
        new RestrictedTenantDTO()
            .id(tenantEntity.getId())
            .settings(
                new Settings()
                    .featureAskerEmailEnabled(true)
                    .featureAskerEmailLiveChatEnabled(false));
    when(tenantService.getAllTenantData()).thenReturn(List.of(tenantEntity));
    when(translationService.getCurrentLanguageContext()).thenReturn(DE);
    when(converter.toRestrictedTenantDTO(tenantEntity, DE)).thenReturn(publicDto);
    when(tenantPermissionPolicyService.getResolvedPolicies(tenantEntity.getId()))
        .thenReturn(
            java.util.Map.of(
                key,
                new com.vi.tenantservice.api.policy.ResolvedPolicyValue<>(
                    false, com.vi.tenantservice.api.policy.PermissionPolicyMode.ENFORCED, true)));
    var result = tenantServiceFacade.getSingleTenant().orElseThrow();
    var json = new com.fasterxml.jackson.databind.ObjectMapper().valueToTree(result.getSettings());
    assertThat(json.has(key)).isTrue();
    assertThat(json.path(key).asBoolean()).isFalse();
    assertThat(result.getPermissionPolicies().get(key).getValue()).isFalse();
    assertThat(result.getPermissionPolicies().get(key).getMode())
        .isEqualTo(PermissionPolicyMode.ENFORCED);
    assertThat(result.getPermissionPolicies().get(key).getInherited()).isTrue();
    assertThat(result.getSettings().getFeatureAskerEmailEnabled()).isTrue();
    assertThat(result.getSettings().getFeatureAskerEmailLiveChatEnabled()).isFalse();
  }

  static java.util.stream.Stream<org.junit.jupiter.params.provider.Arguments>
      selectedAccountPrivacyCases() {
    return java.util.stream.Stream.of(
            "featureDisplayNameEditable",
            "featureAskerEmailEnabled",
            "featureAskerEmailCollectionAgencyCounsellingEnabled",
            "featureDisplayNameEditableLiveChatEnabled",
            "featureAskerEmailCollectionSelfHelpEnabled")
        .flatMap(
            key ->
                java.util.stream.Stream.of(true, false)
                    .flatMap(
                        allowed ->
                            java.util.stream.Stream.of(true, false)
                                .map(
                                    authenticated ->
                                        org.junit.jupiter.params.provider.Arguments.of(
                                            key, allowed, authenticated))));
  }

  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.MethodSource("selectedAccountPrivacyCases")
  void singleDomainAccountPolicyUsesSelectedTenantAndKeepsMainBrandingAndLegacyPolicy(
      String key, boolean selectedAllowed, boolean authenticated) {
    ReflectionTestUtils.setField(tenantServiceFacade, "multitenancyWithSingleDomain", true);
    when(translationService.getCurrentLanguageContext()).thenReturn(DE);
    if (authenticated) {
      givenSingleDomainWithMainTenant(SINGLE_DOMAIN_SUBDOMAIN_NAME);
      when(converter.toRestrictedTenantDTO(any(TenantRestrictedData.class), any()))
          .thenReturn(new RestrictedTenantDTO().id(1L).theming(new Theming()));
      when(tenantResolverService.tryResolve()).thenReturn(Optional.of(2L));
    } else {
      when(tenantResolverService.tryResolveForNonAuthUsers()).thenReturn(Optional.of(2L));
    }
    var main = getTenantWithPrivacy("{\"de\":\"main\"}");
    var actual = getTenantWithPrivacy("{\"de\":\"selected\"}");
    when(tenantService.findRestrictedTenantDataBySubdomain(SINGLE_DOMAIN_SUBDOMAIN_NAME))
        .thenReturn(main);
    when(tenantService.findRestrictedTenantDataById(2L)).thenReturn(actual);
    var settings =
        new com.fasterxml.jackson.databind.ObjectMapper()
            .convertValue(
                java.util.Map.of(key, selectedAllowed, "featureVideoCallsEnabled", true),
                Settings.class);
    when(singleDomainTenantOverrideService.overridePrivacyAndCertainSettings(
            main.get(), actual.get()))
        .thenReturn(new RestrictedTenantDTO().id(1L).settings(settings));
    when(tenantPermissionPolicyService.getResolvedPolicies(1L))
        .thenReturn(
            java.util.Map.of(
                key,
                new com.vi.tenantservice.api.policy.ResolvedPolicyValue<>(
                    !selectedAllowed,
                    com.vi.tenantservice.api.policy.PermissionPolicyMode.ENFORCED,
                    true),
                "featureVideoCallsEnabled",
                new com.vi.tenantservice.api.policy.ResolvedPolicyValue<>(
                    true, com.vi.tenantservice.api.policy.PermissionPolicyMode.ENFORCED, true)));
    when(tenantPermissionPolicyService.getResolvedPolicies(2L))
        .thenReturn(
            java.util.Map.of(
                key,
                new com.vi.tenantservice.api.policy.ResolvedPolicyValue<>(
                    selectedAllowed,
                    com.vi.tenantservice.api.policy.PermissionPolicyMode.ENFORCED,
                    true),
                "featureVideoCallsEnabled",
                new com.vi.tenantservice.api.policy.ResolvedPolicyValue<>(
                    false, com.vi.tenantservice.api.policy.PermissionPolicyMode.ENFORCED, true)));
    var result =
        authenticated
            ? tenantServiceFacade.getRestrictedTenantDataDeterminingTenantContext()
            : tenantServiceFacade
                .findTenantBySubdomain(SINGLE_DOMAIN_SUBDOMAIN_NAME, null)
                .orElseThrow();
    assertThat(result.getId()).isEqualTo(1L);
    var json = new com.fasterxml.jackson.databind.ObjectMapper().valueToTree(result.getSettings());
    assertThat(json.path(key).asBoolean()).as(key).isEqualTo(selectedAllowed);
    assertThat(result.getPermissionPolicies().get(key).getValue()).isEqualTo(selectedAllowed);
    assertThat(result.getPermissionPolicies().get("featureVideoCallsEnabled").getValue()).isTrue();
    assertThat(result.getSettings().getFeatureVideoCallsEnabled()).isTrue();
  }

  @Test
  void singleDomainCaseHandoverFollowsTheSelectedTenantsCaseSharingMode() {
    ReflectionTestUtils.setField(tenantServiceFacade, "multitenancyWithSingleDomain", true);
    when(translationService.getCurrentLanguageContext()).thenReturn(DE);
    givenSingleDomainWithMainTenant(SINGLE_DOMAIN_SUBDOMAIN_NAME);
    when(converter.toRestrictedTenantDTO(any(TenantRestrictedData.class), any()))
        .thenReturn(new RestrictedTenantDTO().id(1L).theming(new Theming()));
    when(tenantResolverService.tryResolve()).thenReturn(Optional.of(2L));
    var main = getTenantWithPrivacy("{\"de\":\"main\"}");
    var actual = getTenantWithPrivacy("{\"de\":\"selected\"}");
    when(tenantService.findRestrictedTenantDataBySubdomain(SINGLE_DOMAIN_SUBDOMAIN_NAME))
        .thenReturn(main);
    when(tenantService.findRestrictedTenantDataById(2L)).thenReturn(actual);
    when(singleDomainTenantOverrideService.overridePrivacyAndCertainSettings(
            main.get(), actual.get()))
        .thenReturn(new RestrictedTenantDTO().id(1L).settings(new Settings()));
    when(tenantPermissionPolicyService.getResolvedPolicies(1L))
        .thenReturn(
            java.util.Map.of(
                "caseHandoverEnabled",
                new com.vi.tenantservice.api.policy.ResolvedPolicyValue<>(
                    true, com.vi.tenantservice.api.policy.PermissionPolicyMode.SUGGESTED, true)));
    when(tenantPermissionPolicyService.getResolvedPolicies(2L))
        .thenReturn(
            java.util.Map.of(
                "caseHandoverEnabled",
                new com.vi.tenantservice.api.policy.ResolvedPolicyValue<>(
                    false, com.vi.tenantservice.api.policy.PermissionPolicyMode.SUGGESTED, false)));
    when(tenantPermissionPolicyService.getResolvedCaseSharingPolicies(2L))
        .thenReturn(caseSharingPolicies(com.vi.tenantservice.api.model.CaseSharingMode.NONE));

    var result = tenantServiceFacade.getRestrictedTenantDataDeterminingTenantContext();

    assertThat(result.getCaseSharing().getMode().getValue())
        .isEqualTo(com.vi.tenantservice.api.model.CaseSharingMode.NONE);
    assertThat(result.getPermissionPolicies().get("caseHandoverEnabled").getValue()).isFalse();
  }
}
