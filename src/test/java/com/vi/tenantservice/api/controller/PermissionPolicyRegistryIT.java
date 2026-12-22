package com.vi.tenantservice.api.controller;

import static org.hamcrest.Matchers.is;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.vi.tenantservice.TenantServiceApplication;
import com.vi.tenantservice.api.config.apiclient.ApplicationSettingsApiControllerFactory;
import com.vi.tenantservice.api.config.apiclient.ConsultingTypeServiceApiControllerFactory;
import com.vi.tenantservice.api.model.CaseHandoverConsentValue;
import com.vi.tenantservice.api.model.CaseHandoverExplanationLevel;
import com.vi.tenantservice.api.model.CaseHandoverPolicies;
import com.vi.tenantservice.api.model.PermissionPolicyMode;
import com.vi.tenantservice.api.model.TenantAdminControlsEntity;
import com.vi.tenantservice.api.policy.CaseHandoverPolicyDefaults;
import com.vi.tenantservice.api.policy.PermissionFeature;
import com.vi.tenantservice.api.repository.TenantAdminControlsRepository;
import com.vi.tenantservice.api.repository.TenantPermissionPolicyRepository;
import com.vi.tenantservice.api.service.consultingtype.ApplicationSettingsService;
import com.vi.tenantservice.api.service.consultingtype.ConsultingTypeService;
import com.vi.tenantservice.api.service.consultingtype.UserAdminService;
import com.vi.tenantservice.api.service.httpheader.SecurityHeaderSupplier;
import com.vi.tenantservice.api.tenant.SubdomainExtractor;
import com.vi.tenantservice.api.tenant.TenantResolverService;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * Permission policies (#254) as the Admin and the counselling app read them while the platform row
 * carries a single policy entry, the shape dev has been running since the case handover rollout.
 */
@SpringBootTest(classes = TenantServiceApplication.class)
@TestPropertySource(properties = "spring.profiles.active=testing")
@Sql(scripts = {"/database/TenantServiceDatabase.sql", "/database/MultiTenantData.sql"})
class PermissionPolicyRegistryIT {

  private static final String TENANT_1_POLICIES = "/tenantadmin/1/permission-policies";
  private static final String PUBLIC_TENANT_1 = "/tenant/public/id/1";
  private static final int REGISTRY_SIZE = PermissionFeature.values().length;
  // the platform row exactly as stored on dev: one policy entry, no legacy toggles
  private static final String PLATFORM_ROW_WITH_ONLY_CASE_HANDOVER =
      "{\"permissionsPageEnabled\":true,"
          + "\"permissionPolicies\":{\"caseHandoverEnabled\":{\"value\":true,\"mode\":\"SUGGESTED\"}}}";

  @Autowired WebApplicationContext context;
  @Autowired TenantAdminControlsRepository platformControlsRepository;
  @Autowired TenantPermissionPolicyRepository tenantPolicyRepository;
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
  private MockMvc mvc;

  @BeforeEach
  void setup() {
    platformControlsRepository.deleteAll();
    tenantPolicyRepository.deleteAll();
    platformControlsRepository.saveAndFlush(
        TenantAdminControlsEntity.builder()
            .controls(PLATFORM_ROW_WITH_ONLY_CASE_HANDOVER)
            .updateDate(LocalDateTime.now(ZoneOffset.UTC))
            .build());
    mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    when(consultingTypeServiceApiControllerFactory.createControllerApi())
        .thenReturn(consultingTypeControllerApi);
    when(consultingTypeControllerApi.getApiClient())
        .thenReturn(mock(com.vi.tenantservice.consultingtypeservice.generated.ApiClient.class));
    when(securityHeaderSupplier.getCsrfHttpHeaders()).thenReturn(mock(HttpHeaders.class));
    when(securityHeaderSupplier.getKeycloakAndCsrfHttpHeaders())
        .thenReturn(mock(HttpHeaders.class));
  }

  @AfterEach
  void removePlatformControls() {
    // other ITs share this Spring context and database
    platformControlsRepository.deleteAll();
    tenantPolicyRepository.deleteAll();
  }

  private RequestPostProcessor platformAdmin() {
    return admin(0L);
  }

  private RequestPostProcessor admin(long tenantId) {
    return jwt()
        .jwt(
            token ->
                token
                    .claim("tenantId", tenantId)
                    .claim("realm_access", Map.of("roles", List.of("tenant-admin"))))
        .authorities(
            new SimpleGrantedAuthority("AUTHORIZATION_GET_ALL_TENANTS"),
            new SimpleGrantedAuthority("AUTHORIZATION_UPDATE_TENANT"),
            new SimpleGrantedAuthority("AUTHORIZATION_GET_TENANT"));
  }

  private void tenantEnforcesAudioCalls() throws Exception {
    mvc.perform(
            put(TENANT_1_POLICIES)
                .with(platformAdmin())
                .contentType(APPLICATION_JSON)
                .content(
                    "{\"tenantId\":1,\"policies\":{\"featureAudioCallsEnabled\":"
                        + "{\"value\":true,\"mode\":\"ENFORCED\"}}}"))
        .andExpect(status().isOk());
  }

  @Test
  void permissionPolicies_should_keepATenantRuleForAFeatureThePlatformNeverListed_afterReload()
      throws Exception {
    tenantEnforcesAudioCalls();

    mvc.perform(get(TENANT_1_POLICIES).with(platformAdmin()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.policies.featureAudioCallsEnabled.mode", is("ENFORCED")))
        .andExpect(jsonPath("$.policies.featureAudioCallsEnabled.value", is(true)))
        .andExpect(jsonPath("$.policies.featureAudioCallsEnabled.inherited", is(false)))
        .andExpect(jsonPath("$.policies.caseHandoverEnabled.mode", is("SUGGESTED")))
        .andExpect(jsonPath("$.policies.caseHandoverEnabled.inherited", is(true)))
        .andExpect(jsonPath("$.policies.length()", is(REGISTRY_SIZE)));
  }

  @Test
  void publicTenant_should_listEveryRegistryFeature_whenThePlatformRowHoldsASingleEntry()
      throws Exception {
    tenantEnforcesAudioCalls();

    mvc.perform(get(PUBLIC_TENANT_1))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.permissionPolicies.length()", is(REGISTRY_SIZE)))
        .andExpect(jsonPath("$.permissionPolicies.featureAudioCallsEnabled.mode", is("ENFORCED")))
        .andExpect(jsonPath("$.permissionPolicies.featureAudioCallsEnabled.inherited", is(false)))
        .andExpect(jsonPath("$.permissionPolicies.featureVideoCallsEnabled.mode", is("SUGGESTED")))
        .andExpect(jsonPath("$.permissionPolicies.featureVideoCallsEnabled.value", is(true)))
        .andExpect(jsonPath("$.permissionPolicies.caseHandoverEnabled.value", is(true)));
  }

  private static final String ADVICE = "$.caseHandoverPolicies.reasons.COUNSELLOR_ASKED_FOR_ADVICE";

  private ResultActions platformWrites(Object rules) throws Exception {
    return mvc.perform(
        put("/tenantadmin/controls")
            .with(platformAdmin())
            .contentType(APPLICATION_JSON)
            .content(new ObjectMapper().writeValueAsBytes(Map.of("caseHandoverPolicies", rules))));
  }

  private ResultActions tenantWrites(Object rules) throws Exception {
    return mvc.perform(
        put(TENANT_1_POLICIES)
            .with(admin(1L))
            .contentType(APPLICATION_JSON)
            .content(
                new ObjectMapper()
                    .writeValueAsBytes(
                        Map.of(
                            "tenantId", 1, "policies", Map.of(), "caseHandoverPolicies", rules))));
  }

  @Test
  void changingAnEnforcedRuleRejectsTheWholeTenantWriteEvenIfMarkedInherited() throws Exception {
    var rules = CaseHandoverPolicyDefaults.create();
    var advice = rules.getReasons().get(CaseHandoverPolicyDefaults.ADVICE_NEEDED);
    advice.getMaxAccessDurationMinutes().value(60).mode(PermissionPolicyMode.ENFORCED);
    platformWrites(rules).andExpect(status().isOk());

    advice.getMaxAccessDurationMinutes().value(90).inherited(true);
    advice.getEnabled().value(false).inherited(false);
    tenantWrites(rules).andExpect(status().isBadRequest());

    mvc.perform(get(TENANT_1_POLICIES).with(admin(1L)))
        .andExpect(status().isOk())
        .andExpect(jsonPath(ADVICE + ".enabled.value", is(true)))
        .andExpect(jsonPath(ADVICE + ".maxAccessDurationMinutes.value", is(60)))
        .andExpect(jsonPath(ADVICE + ".maxAccessDurationMinutes.inherited", is(true)));
  }

  @Test
  void tenantWriteWithAnExplicitNullTakeoverDurationIsABadRequestNotAServerError()
      throws Exception {
    // takeover reasons have no platform duration; the request contract rejects a null value
    ObjectNode rules = new ObjectMapper().valueToTree(CaseHandoverPolicyDefaults.create());
    ((ObjectNode) rules.path("reasons").path("COUNSELLOR_ON_HOLIDAY"))
        .putObject("maxAccessDurationMinutes")
        .putNull("value")
        .put("mode", "SUGGESTED");

    tenantWrites(rules).andExpect(status().isBadRequest());

    mvc.perform(get(TENANT_1_POLICIES).with(admin(1L)))
        .andExpect(status().isOk())
        .andExpect(
            jsonPath(
                    "$.caseHandoverPolicies.reasons.COUNSELLOR_ON_HOLIDAY.maxAccessDurationMinutes")
                .doesNotExist());
  }

  @Test
  void resetRemovesOnlyTheSelectedOverrideAndKeepsOtherReasonsAndFeatures() throws Exception {
    var rules = CaseHandoverPolicyDefaults.create();
    var advice = rules.getReasons().get(CaseHandoverPolicyDefaults.ADVICE_NEEDED);
    advice.getMaxAccessDurationMinutes().value(45).inherited(false);
    rules.getReasons().get("COUNSELLOR_LEFT").getEnabled().value(false);
    tenantWrites(rules)
        .andExpect(status().isOk())
        .andExpect(jsonPath(ADVICE + ".maxAccessDurationMinutes.inherited", is(false)));
    tenantEnforcesAudioCalls();

    advice.getMaxAccessDurationMinutes().inherited(true);
    tenantWrites(new CaseHandoverPolicies(Map.of(CaseHandoverPolicyDefaults.ADVICE_NEEDED, advice)))
        .andExpect(status().isOk())
        .andExpect(jsonPath(ADVICE + ".maxAccessDurationMinutes.value", is(180)))
        .andExpect(jsonPath(ADVICE + ".maxAccessDurationMinutes.inherited", is(true)))
        .andExpect(
            jsonPath("$.caseHandoverPolicies.reasons.COUNSELLOR_LEFT.enabled.value", is(false)))
        .andExpect(jsonPath("$.policies.featureAudioCallsEnabled.mode", is("ENFORCED")));

    var platform = CaseHandoverPolicyDefaults.create();
    platform
        .getReasons()
        .get(CaseHandoverPolicyDefaults.ADVICE_NEEDED)
        .getMaxAccessDurationMinutes()
        .value(90);
    platformWrites(platform).andExpect(status().isOk());
    mvc.perform(get(TENANT_1_POLICIES).with(admin(1L)))
        .andExpect(status().isOk())
        .andExpect(jsonPath(ADVICE + ".maxAccessDurationMinutes.value", is(90)))
        .andExpect(jsonPath(ADVICE + ".maxAccessDurationMinutes.inherited", is(true)));
  }

  @Test
  void silentAndInformOnlyRemainDistinctAcrossPlatformTenantAndLegacyMirror() throws Exception {
    ObjectNode rules = new ObjectMapper().valueToTree(CaseHandoverPolicyDefaults.create());
    var advice = rules.path("reasons").path(CaseHandoverPolicyDefaults.ADVICE_NEEDED);
    var consent = (ObjectNode) advice.path("clientConsent");
    var mirror = (ObjectNode) advice.path("clientConsentRequired");
    consent.put("value", "NONE").put("silent", true);
    mirror.put("value", false);
    ((ObjectNode) advice.path("approvalRoles")).putArray("value");
    platformWrites(rules)
        .andExpect(status().isOk())
        .andExpect(jsonPath(ADVICE + ".clientConsent.value", is("NONE")))
        .andExpect(jsonPath(ADVICE + ".clientConsent.silent", is(true)))
        .andExpect(jsonPath(ADVICE + ".clientConsentRequired.value", is(false)));

    mvc.perform(get(TENANT_1_POLICIES).with(admin(1L)))
        .andExpect(status().isOk())
        .andExpect(jsonPath(ADVICE + ".clientConsent.value", is("NONE")))
        .andExpect(jsonPath(ADVICE + ".clientConsent.silent", is(true)))
        .andExpect(jsonPath(ADVICE + ".clientConsent.inherited", is(true)));
    consent.put("value", "NONE").put("silent", false).put("inherited", false);
    mirror.put("inherited", false);
    tenantWrites(rules)
        .andExpect(status().isOk())
        .andExpect(jsonPath(ADVICE + ".clientConsent.value", is("NONE")))
        .andExpect(jsonPath(ADVICE + ".clientConsent.inherited", is(false)))
        .andExpect(jsonPath(ADVICE + ".clientConsent.silent", is(false)))
        .andExpect(jsonPath(ADVICE + ".clientConsentRequired.value", is(false)));

    consent.put("value", "NONE").put("silent", true).put("mode", "ENFORCED");
    mirror.put("mode", "ENFORCED");
    tenantWrites(rules).andExpect(status().isBadRequest());
    platformWrites(rules).andExpect(status().isBadRequest());
  }

  @Test
  void pinnedSilenceCannotAcquireAnInheritedApprovalOnPlatformChange() throws Exception {
    var rules = CaseHandoverPolicyDefaults.create();
    var advice = rules.getReasons().get(CaseHandoverPolicyDefaults.ADVICE_NEEDED);
    advice.getClientConsent().value(CaseHandoverConsentValue.NONE);
    advice.getClientConsentRequired().value(false);
    advice.getApprovalRoles().value(java.util.Set.of());
    platformWrites(rules).andExpect(status().isOk());
    advice.getClientConsent().silent(true).inherited(false);
    advice.getClientConsentRequired().inherited(false);
    advice.getApprovalRoles().inherited(true);
    tenantWrites(rules).andExpect(status().isOk());
    platformWrites(CaseHandoverPolicyDefaults.create()).andExpect(status().isOk());
    mvc.perform(get(TENANT_1_POLICIES).with(admin(1L)))
        .andExpect(status().isOk())
        .andExpect(jsonPath(ADVICE + ".clientConsent.value", is("NONE")))
        .andExpect(jsonPath(ADVICE + ".clientConsent.silent", is(true)))
        .andExpect(jsonPath(ADVICE + ".approvalRoles.value.length()", is(0)));
  }

  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  void approvalLockDoesNotEraseLocalSettingsOnAnUnrelatedEdit(boolean silent) throws Exception {
    var rules = CaseHandoverPolicyDefaults.create();
    var advice = rules.getReasons().get(CaseHandoverPolicyDefaults.ADVICE_NEEDED);
    var choice = silent ? CaseHandoverConsentValue.NONE : CaseHandoverConsentValue.OPT_IN;
    var roles = silent ? java.util.Set.<String>of() : java.util.Set.of("SUPERVISOR");
    advice.getClientConsent().value(choice).silent(silent).inherited(false);
    advice.getLabels().value(java.util.Map.of("de", "Eigene Bezeichnung")).inherited(false);
    advice.getEnabled().value(false).inherited(false);
    advice.getAccessAllowed().value(false).inherited(false);
    advice.getClientConsentRequired().value(!silent).inherited(false);
    advice.getApprovalRoles().value(roles).inherited(false);
    advice.getMaxAccessDurationMinutes().value(45).inherited(false);
    tenantWrites(rules).andExpect(status().isOk());

    var platform = CaseHandoverPolicyDefaults.create();
    var lock = platform.getReasons().get(CaseHandoverPolicyDefaults.ADVICE_NEEDED);
    lock.getLabels().mode(PermissionPolicyMode.ENFORCED);
    lock.getEnabled().mode(PermissionPolicyMode.ENFORCED);
    lock.getAccessAllowed().mode(PermissionPolicyMode.ENFORCED);
    lock.getApprovalRoles().mode(PermissionPolicyMode.ENFORCED);
    lock.getMaxAccessDurationMinutes().mode(PermissionPolicyMode.ENFORCED);
    platformWrites(platform).andExpect(status().isOk());
    var locked =
        mvc.perform(get(TENANT_1_POLICIES).with(admin(1L)))
            .andExpect(status().isOk())
            .andExpect(jsonPath(ADVICE + ".clientConsent.value", is("OPT_IN")))
            .andExpect(jsonPath(ADVICE + ".approvalRoles.value[0]", is("CLIENT")))
            .andExpect(jsonPath(ADVICE + ".maxAccessDurationMinutes.value", is(180)))
            .andReturn()
            .getResponse()
            .getContentAsString();
    var echo = new ObjectMapper().readTree(locked).path("caseHandoverPolicies");
    var template =
        (ObjectNode)
            echo.path("reasons")
                .path(CaseHandoverPolicyDefaults.ADVICE_NEEDED)
                .path("clientNotificationTemplates");
    template.put("inherited", false).putObject("value").put("de", "Lokaler Text");
    tenantWrites(echo).andExpect(status().isOk());
    platformWrites(CaseHandoverPolicyDefaults.create()).andExpect(status().isOk());
    mvc.perform(get(TENANT_1_POLICIES).with(admin(1L)))
        .andExpect(status().isOk())
        .andExpect(jsonPath(ADVICE + ".clientConsent.silent", is(silent)))
        .andExpect(jsonPath(ADVICE + ".approvalRoles.value", is(java.util.List.copyOf(roles))))
        .andExpect(jsonPath(ADVICE + ".labels.value.de", is("Eigene Bezeichnung")))
        .andExpect(jsonPath(ADVICE + ".enabled.value", is(false)))
        .andExpect(jsonPath(ADVICE + ".accessAllowed.value", is(false)))
        .andExpect(jsonPath(ADVICE + ".maxAccessDurationMinutes.value", is(45)))
        .andExpect(jsonPath(ADVICE + ".clientNotificationTemplates.value.de", is("Lokaler Text")));
  }

  @Test
  void inheritedSilenceMasksAnApprovalOverrideOnlyUntilThePlatformReverts() throws Exception {
    var local = CaseHandoverPolicyDefaults.create();
    var advice = local.getReasons().get(CaseHandoverPolicyDefaults.ADVICE_NEEDED);
    advice.getClientConsent().inherited(true);
    advice.getClientConsentRequired().inherited(true);
    advice.getApprovalRoles().value(java.util.Set.of("SUPERVISOR")).inherited(false);
    tenantWrites(local).andExpect(status().isOk());

    var platform = CaseHandoverPolicyDefaults.create();
    var rule = platform.getReasons().get(CaseHandoverPolicyDefaults.ADVICE_NEEDED);
    rule.getClientConsent().value(CaseHandoverConsentValue.NONE).silent(true);
    rule.getClientConsentRequired().value(false);
    rule.getApprovalRoles().value(java.util.Set.of());
    platformWrites(platform).andExpect(status().isOk());
    var silent =
        mvc.perform(get(TENANT_1_POLICIES).with(admin(1L)))
            .andExpect(status().isOk())
            .andExpect(jsonPath(ADVICE + ".clientConsent.silent", is(true)))
            .andExpect(jsonPath(ADVICE + ".approvalRoles.value.length()", is(0)))
            .andReturn()
            .getResponse()
            .getContentAsString();
    var echo = new ObjectMapper().readTree(silent).path("caseHandoverPolicies");
    var template =
        (ObjectNode)
            echo.path("reasons")
                .path(CaseHandoverPolicyDefaults.ADVICE_NEEDED)
                .path("clientNotificationTemplates");
    template.put("inherited", false).putObject("value").put("de", "Angepasst");
    tenantWrites(echo)
        .andExpect(status().isOk())
        .andExpect(jsonPath(ADVICE + ".approvalRoles.value.length()", is(0)));
    platformWrites(CaseHandoverPolicyDefaults.create()).andExpect(status().isOk());
    mvc.perform(get(TENANT_1_POLICIES).with(admin(1L)))
        .andExpect(status().isOk())
        .andExpect(jsonPath(ADVICE + ".approvalRoles.value[0]", is("SUPERVISOR")))
        .andExpect(jsonPath(ADVICE + ".clientNotificationTemplates.value.de", is("Angepasst")));
  }

  @Test
  void silentRejectsAnyApprovalRoleOnBothLevels() throws Exception {
    var rules = CaseHandoverPolicyDefaults.create();
    var advice = rules.getReasons().get(CaseHandoverPolicyDefaults.ADVICE_NEEDED);
    advice.getClientConsent().value(CaseHandoverConsentValue.NONE).silent(true).inherited(false);
    advice.getClientConsentRequired().value(false).inherited(false);
    advice.getApprovalRoles().value(java.util.Set.of("SUPERVISOR")).inherited(false);
    platformWrites(rules).andExpect(status().isBadRequest());
    tenantWrites(rules).andExpect(status().isBadRequest());
    mvc.perform(get(TENANT_1_POLICIES).with(admin(1L)))
        .andExpect(status().isOk())
        .andExpect(jsonPath(ADVICE + ".clientConsent.value", is("OPT_IN")));
  }

  @Test
  void editingTextUnderPlatformLockKeepsTheLocalConsentAndRoleTogether() throws Exception {
    var local = CaseHandoverPolicyDefaults.create();
    var advice = local.getReasons().get(CaseHandoverPolicyDefaults.ADVICE_NEEDED);
    advice.getClientConsent().inherited(false);
    advice.getClientConsentRequired().inherited(false);
    advice.getApprovalRoles().inherited(false);
    tenantWrites(local).andExpect(status().isOk());

    var platform = CaseHandoverPolicyDefaults.create();
    var rule = platform.getReasons().get(CaseHandoverPolicyDefaults.ADVICE_NEEDED);
    rule.getClientConsent()
        .value(CaseHandoverConsentValue.OPT_OUT)
        .mode(PermissionPolicyMode.ENFORCED);
    rule.getClientConsentRequired().value(false).mode(PermissionPolicyMode.ENFORCED);
    rule.getApprovalRoles().value(java.util.Set.of());
    platformWrites(platform).andExpect(status().isOk());
    var locked =
        mvc.perform(get(TENANT_1_POLICIES).with(admin(1L)))
            .andExpect(status().isOk())
            .andExpect(jsonPath(ADVICE + ".approvalRoles.value.length()", is(0)))
            .andReturn()
            .getResponse()
            .getContentAsString();
    var echo = new ObjectMapper().readTree(locked).path("caseHandoverPolicies");
    var template =
        (ObjectNode)
            echo.path("reasons")
                .path(CaseHandoverPolicyDefaults.ADVICE_NEEDED)
                .path("clientNotificationTemplates");
    template.put("inherited", false).putObject("value").put("de", "Lokaler Text");
    tenantWrites(echo).andExpect(status().isOk());
    rule.getClientConsent()
        .value(CaseHandoverConsentValue.NONE)
        .silent(true)
        .mode(PermissionPolicyMode.SUGGESTED);
    rule.getClientConsentRequired().mode(PermissionPolicyMode.SUGGESTED);
    platformWrites(platform).andExpect(status().isOk());
    mvc.perform(get(TENANT_1_POLICIES).with(admin(1L)))
        .andExpect(status().isOk())
        .andExpect(jsonPath(ADVICE + ".clientConsent.value", is("OPT_IN")))
        .andExpect(jsonPath(ADVICE + ".approvalRoles.value[0]", is("CLIENT")))
        .andExpect(jsonPath(ADVICE + ".clientNotificationTemplates.value.de", is("Lokaler Text")));
  }

  @Test
  void silentCannotConflictWithTheConsentMirrorOrInheritedClientApproval() throws Exception {
    var rules = CaseHandoverPolicyDefaults.create();
    var advice = rules.getReasons().get(CaseHandoverPolicyDefaults.ADVICE_NEEDED);
    advice.getClientConsent().value(CaseHandoverConsentValue.NONE).silent(true).inherited(false);
    advice.getApprovalRoles().value(java.util.Set.of());
    platformWrites(rules).andExpect(status().isBadRequest());
    advice.getClientConsentRequired().value(false).inherited(false);
    advice.getApprovalRoles().inherited(true);
    tenantWrites(rules).andExpect(status().isBadRequest());
    advice.getApprovalRoles().inherited(false);

    tenantWrites(rules)
        .andExpect(status().isOk())
        .andExpect(jsonPath(ADVICE + ".clientConsent.value", is("NONE")))
        .andExpect(jsonPath(ADVICE + ".clientConsent.silent", is(true)))
        .andExpect(jsonPath(ADVICE + ".clientConsentRequired.value", is(false)))
        .andExpect(jsonPath(ADVICE + ".approvalRoles.value.length()", is(0)));

    advice.getClientConsent().inherited(true);
    advice.getClientConsentRequired().inherited(true);
    advice.getApprovalRoles().inherited(true);
    tenantWrites(rules)
        .andExpect(status().isOk())
        .andExpect(jsonPath(ADVICE + ".clientConsent.value", is("OPT_IN")))
        .andExpect(jsonPath(ADVICE + ".clientConsent.inherited", is(true)))
        .andExpect(jsonPath(ADVICE + ".clientConsentRequired.value", is(true)))
        .andExpect(jsonPath(ADVICE + ".approvalRoles.value[0]", is("CLIENT")));
  }

  @Test
  void partialPlatformUpdatesKeepExistingReasonsAndLegacyWritesKeepTheExplanationLevel()
      throws Exception {
    var rules = CaseHandoverPolicyDefaults.create();
    var advice = rules.getReasons().get(CaseHandoverPolicyDefaults.ADVICE_NEEDED);
    advice
        .getExplanationLevel()
        .value(CaseHandoverExplanationLevel.REQUIRED)
        .mode(PermissionPolicyMode.ENFORCED);
    rules.getReasons().get("COUNSELLOR_LEFT").getEnabled().value(false);
    platformWrites(rules).andExpect(status().isOk());

    advice.setExplanationLevel(null);
    advice.setClientConsent(null);
    advice.getMaxAccessDurationMinutes().value(75);
    platformWrites(
            new CaseHandoverPolicies(Map.of(CaseHandoverPolicyDefaults.ADVICE_NEEDED, advice)))
        .andExpect(status().isOk())
        .andExpect(
            jsonPath("$.caseHandoverPolicies.reasons.COUNSELLOR_LEFT.enabled.value", is(false)))
        .andExpect(jsonPath(ADVICE + ".explanationLevel.mode", is("ENFORCED")));

    mvc.perform(
            put("/tenantadmin/controls")
                .with(platformAdmin())
                .contentType(APPLICATION_JSON)
                .content("{\"permissionsPageEnabled\":true}"))
        .andExpect(status().isOk());
    mvc.perform(get(TENANT_1_POLICIES).with(admin(1L)))
        .andExpect(status().isOk())
        .andExpect(jsonPath(ADVICE + ".maxAccessDurationMinutes.value", is(75)))
        .andExpect(jsonPath(ADVICE + ".explanationLevel.value", is("REQUIRED")))
        .andExpect(jsonPath(ADVICE + ".explanationLevel.inherited", is(true)))
        .andExpect(jsonPath(ADVICE + ".clientConsent.value", is("OPT_IN")));
  }

  @Test
  void legacyTenantWriteCannotSilentlyReplaceTypedConsentOrExplanation() throws Exception {
    var rules = CaseHandoverPolicyDefaults.create();
    var advice = rules.getReasons().get(CaseHandoverPolicyDefaults.ADVICE_NEEDED);
    advice.getExplanationLevel().value(CaseHandoverExplanationLevel.OPTIONAL).inherited(false);
    advice.getClientConsent().value(CaseHandoverConsentValue.OPT_OUT).inherited(false);
    advice.getClientConsentRequired().value(false).inherited(false);
    tenantWrites(rules).andExpect(status().isOk());

    advice.setExplanationLevel(null);
    advice.setClientConsent(null);
    advice.getClientConsentRequired().inherited(null);
    advice.getMaxAccessDurationMinutes().value(45);
    tenantWrites(rules)
        .andExpect(status().isOk())
        .andExpect(jsonPath(ADVICE + ".clientConsent.value", is("OPT_OUT")))
        .andExpect(jsonPath(ADVICE + ".explanationLevel.value", is("OPTIONAL")))
        .andExpect(jsonPath(ADVICE + ".maxAccessDurationMinutes.value", is(45)));
  }

  @Test
  void onlyExactOldAdviceTemplatesLoseTheClaimThatConsentWasGiven() throws Exception {
    var neutral =
        "{{newAdvisor}} can read this session for {{duration}}. Your current counsellor remains responsible for you.";
    var old = "You agreed to a time-limited review. " + neutral;
    var custom = "You agreed to a time-limited review. Our centre has a custom text.";
    var rules = CaseHandoverPolicyDefaults.create();
    var advice = rules.getReasons().get(CaseHandoverPolicyDefaults.ADVICE_NEEDED);
    var templates = advice.getClientNotificationTemplates();
    templates.value(Map.of("en", old, "de", "Eigener Text"));
    platformWrites(rules)
        .andExpect(status().isOk())
        .andExpect(jsonPath(ADVICE + ".clientNotificationTemplates.value.en", is(neutral)))
        .andExpect(jsonPath(ADVICE + ".clientNotificationTemplates.value.de", is("Eigener Text")));

    templates.value(Map.of("en", old, "de", "Lokaler Text")).inherited(false);
    tenantWrites(rules)
        .andExpect(status().isOk())
        .andExpect(jsonPath(ADVICE + ".clientNotificationTemplates.value.en", is(neutral)))
        .andExpect(jsonPath(ADVICE + ".clientNotificationTemplates.value.de", is("Lokaler Text")));
    templates.value(Map.of("en", custom));
    tenantWrites(rules)
        .andExpect(status().isOk())
        .andExpect(jsonPath(ADVICE + ".clientNotificationTemplates.value.en", is(custom)));
  }

  @Test
  void tenantAdminCannotChangeThePlatformOrAnotherTenantsRules() throws Exception {
    var rules = CaseHandoverPolicyDefaults.create();
    var wire = new ObjectMapper();
    mvc.perform(
            put("/tenantadmin/controls")
                .with(admin(1L))
                .contentType(APPLICATION_JSON)
                .content(wire.writeValueAsBytes(Map.of("caseHandoverPolicies", rules))))
        .andExpect(status().isForbidden());
    mvc.perform(
            put(TENANT_1_POLICIES)
                .with(admin(2L))
                .contentType(APPLICATION_JSON)
                .content(
                    wire.writeValueAsBytes(
                        Map.of(
                            "tenantId", 1, "policies", Map.of(), "caseHandoverPolicies", rules))))
        .andExpect(status().isForbidden());
  }
}
