package com.vi.tenantservice.api.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.vi.tenantservice.api.converter.TenantConverter;
import com.vi.tenantservice.api.exception.SettingsUpdateConflictException;
import com.vi.tenantservice.api.model.BooleanPermissionPolicy;
import com.vi.tenantservice.api.model.CaseHandoverConsentValue;
import com.vi.tenantservice.api.model.ConsentPermissionPolicy;
import com.vi.tenantservice.api.model.MultilingualTenantDTO;
import com.vi.tenantservice.api.model.Settings;
import com.vi.tenantservice.api.model.TenantAdminAllowedPermissionToggles;
import com.vi.tenantservice.api.model.TenantAdminAllowedPermissionTogglesSettings;
import com.vi.tenantservice.api.model.TenantAdminControls;
import com.vi.tenantservice.api.model.TenantAdminControlsEntity;
import com.vi.tenantservice.api.model.TenantAdminControlsSettings;
import com.vi.tenantservice.api.model.TenantDTO;
import com.vi.tenantservice.api.policy.CaseHandoverPolicyDefaults;
import com.vi.tenantservice.api.policy.PermissionFeature;
import com.vi.tenantservice.api.policy.PermissionPolicyMode;
import com.vi.tenantservice.api.policy.PolicyValue;
import com.vi.tenantservice.api.repository.TenantAdminControlsRepository;
import com.vi.tenantservice.api.service.translation.TranslationApiKeyEncryptionService;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.OptimisticLockingFailureException;

@ExtendWith(MockitoExtension.class)
class TenantAdminControlsServiceTest {

  @Mock private TenantAdminControlsRepository tenantAdminControlsRepository;

  @Mock
  private com.vi.tenantservice.api.repository.SessionPolicyChangeRepository
      sessionPolicyChangeRepository;

  @Mock private TenantConverter tenantConverter;
  @Mock private TranslationApiKeyEncryptionService translationApiKeyEncryptionService;

  @InjectMocks private TenantAdminControlsService tenantAdminControlsService;

  @Test
  void stripTenantAdminControlsFromTenantDto_Should_removeControlsFromSettings() {
    MultilingualTenantDTO tenantDTO =
        new MultilingualTenantDTO()
            .settings(
                new Settings()
                    .tenantAdminControls(
                        new TenantAdminControls()
                            .allowedPermissionToggles(
                                new TenantAdminAllowedPermissionToggles().appearance(false))));

    tenantAdminControlsService.stripTenantAdminControlsFromTenantDto(tenantDTO);

    assertThat(tenantDTO.getSettings().getTenantAdminControls()).isNull();
  }

  @Test
  void enrichTenantDtoWithTenantAdminControls_Should_setControlsFromGlobalStore() {
    TenantAdminControls globalControls =
        new TenantAdminControls()
            .allowedPermissionToggles(new TenantAdminAllowedPermissionToggles().appearance(true));
    when(tenantConverter.toTenantAdminControls(any())).thenReturn(globalControls);
    when(tenantAdminControlsRepository.findTopByOrderByIdAsc())
        .thenReturn(
            Optional.of(
                TenantAdminControlsEntity.builder()
                    .id(1L)
                    .controls("{\"permissionsPageEnabled\":true}")
                    .build()));

    MultilingualTenantDTO tenantDTO = new MultilingualTenantDTO().settings(new Settings());

    tenantAdminControlsService.enrichTenantDtoWithTenantAdminControls(tenantDTO);

    assertThat(tenantDTO.getSettings().getTenantAdminControls()).isEqualTo(globalControls);
  }

  @Test
  void enrichTenantDtoWithTenantAdminControls_Should_setControlsOnTenantDto() {
    TenantAdminControls globalControls =
        new TenantAdminControls()
            .allowedPermissionToggles(new TenantAdminAllowedPermissionToggles().calls(false));
    when(tenantConverter.toTenantAdminControls(any())).thenReturn(globalControls);
    when(tenantAdminControlsRepository.findTopByOrderByIdAsc()).thenReturn(Optional.empty());

    TenantDTO tenantDTO = new TenantDTO(1L, "tenant", "subdomain").settings(new Settings());

    tenantAdminControlsService.enrichTenantDtoWithTenantAdminControls(tenantDTO);

    assertThat(tenantDTO.getSettings().getTenantAdminControls()).isEqualTo(globalControls);
  }

  @Test
  void updateControls_Should_persistSerializedControls() {
    TenantAdminControls request =
        new TenantAdminControls()
            .allowedPermissionToggles(new TenantAdminAllowedPermissionToggles().groupChat(false));
    TenantAdminControlsSettings settings =
        TenantAdminControlsSettings.builder()
            .permissionsPageEnabled(true)
            .allowedPermissionToggles(
                TenantAdminAllowedPermissionTogglesSettings.builder().groupChat(false).build())
            .build();

    when(tenantConverter.toTenantAdminControlsSettings(request)).thenReturn(settings);
    when(tenantConverter.toTenantAdminControls(settings)).thenReturn(request);
    when(tenantAdminControlsRepository.findTopByOrderByIdAsc()).thenReturn(Optional.empty());

    tenantAdminControlsService.updateControls(request);

    ArgumentCaptor<TenantAdminControlsEntity> captor =
        ArgumentCaptor.forClass(TenantAdminControlsEntity.class);
    verify(tenantAdminControlsRepository).saveAndFlush(captor.capture());
    assertThat(captor.getValue().getControls()).contains("groupChat");
  }

  @Test
  void updateControls_Should_loadExistingRowOnceAndRejectAStaleWriter() {
    TenantAdminControlsEntity existing =
        TenantAdminControlsEntity.builder()
            .id(1L)
            .version(3L)
            .controls("{\"permissionsPageEnabled\":true}")
            .build();
    TenantAdminControls request = new TenantAdminControls().permissionsPageEnabled(false);
    when(tenantAdminControlsRepository.findTopByOrderByIdAsc()).thenReturn(Optional.of(existing));
    when(tenantConverter.toTenantAdminControlsSettings(request))
        .thenReturn(TenantAdminControlsSettings.builder().permissionsPageEnabled(false).build());
    when(tenantAdminControlsRepository.saveAndFlush(existing))
        .thenThrow(new OptimisticLockingFailureException("stale platform settings"));

    assertThatThrownBy(() -> tenantAdminControlsService.updateControls(request))
        .isInstanceOf(SettingsUpdateConflictException.class)
        .hasMessageContaining("changed while saving");

    verify(tenantAdminControlsRepository, times(1)).findTopByOrderByIdAsc();
  }

  // --- machine-translation provider API keys (stored in the same controls JSON blob) ---

  private void givenStoredControlsJson(String controlsJson) {
    when(tenantAdminControlsRepository.findTopByOrderByIdAsc())
        .thenReturn(
            Optional.of(TenantAdminControlsEntity.builder().id(1L).controls(controlsJson).build()));
  }

  private String capturedSavedControls() {
    ArgumentCaptor<TenantAdminControlsEntity> captor =
        ArgumentCaptor.forClass(TenantAdminControlsEntity.class);
    verify(tenantAdminControlsRepository).saveAndFlush(captor.capture());
    return captor.getValue().getControls();
  }

  @Test
  void getControls_Should_ignoreUnknownFields_When_storedBlobWasWrittenByANewerVersion() {
    // A newer build writes additional keys into the same tenant_admin_controls blob. Rolling that
    // build back must not take the service down: this blob feeds getControls() ->
    // withEffectivePermissions() -> GET /tenant/public/id/{id}, which is what the app bootstraps
    // from, so a parse failure here is a 500 on the first request of every session.
    // Observed on Pre-Dev 2026-08-18: "Unrecognized field \"permissionPolicies\"".
    givenStoredControlsJson(
        "{\"permissionsPageEnabled\":true,"
            + "\"permissionPolicies\":{\"featureVideoCall\":{\"value\":true,\"mode\":\"ENFORCED\"}},"
            + "\"allowedPermissionToggles\":{\"videoCalls\":false,\"futureToggle\":true},"
            + "\"someBrandNewTopLevelField\":\"future-value\"}");

    tenantAdminControlsService.getControls();

    // The converter is mocked, so assert on what the parser handed it: the blob was read, the
    // known field survived, and the unknown ones were dropped instead of throwing.
    ArgumentCaptor<TenantAdminControlsSettings> captor =
        ArgumentCaptor.forClass(TenantAdminControlsSettings.class);
    verify(tenantConverter).toTenantAdminControls(captor.capture());
    assertThat(captor.getValue().isPermissionsPageEnabled()).isTrue();
    assertThat(captor.getValue().getAllowedPermissionToggles().getVideoCalls()).isFalse();
  }

  @Test
  void getControls_Should_useDefaults_When_storedRootIsAnArray() {
    givenStoredControlsJson("[]");
    TenantAdminControlsSettings defaults =
        TenantAdminControlsSettings.builder().permissionsPageEnabled(true).build();
    when(tenantConverter.toTenantAdminControlsSettings(any(TenantAdminControls.class)))
        .thenReturn(defaults);

    tenantAdminControlsService.getControls();

    verify(tenantConverter).toTenantAdminControls(defaults);
    assertThat(defaults.getCaseHandoverPolicies()).isNotNull();
  }

  @Test
  void updateControls_Should_replaceArrayRootWithRequestedControls() {
    givenStoredControlsJson("[]");
    when(tenantConverter.toTenantAdminControlsSettings(any(TenantAdminControls.class)))
        .thenAnswer(
            call -> TenantAdminControlsSettings.builder().permissionsPageEnabled(false).build());

    tenantAdminControlsService.updateControls(
        new TenantAdminControls().permissionsPageEnabled(false));

    assertThat(capturedSavedControls())
        .startsWith("{")
        .contains("\"permissionsPageEnabled\":false");
  }

  @Test
  void setTranslationApiKey_Should_storeEncryptedKey_When_storedRootIsAnArray() {
    givenStoredControlsJson("[]");
    givenEncryptingCipher();
    when(tenantConverter.toTenantAdminControlsSettings(any(TenantAdminControls.class)))
        .thenReturn(TenantAdminControlsSettings.builder().permissionsPageEnabled(true).build());

    tenantAdminControlsService.setTranslationApiKey("openrouter", "new-key");

    assertThat(capturedSavedControls())
        .startsWith("{")
        .contains("\"openrouter\":\"ENC(new-key)\"")
        .contains("\"permissionsPageEnabled\":true");
  }

  @Test
  void getControls_Should_applyRestrictiveDefault_When_enforcedPolicyEntryIsUnreadable() {
    // The stored ENFORCED entry carries a mode this build does not know. Dropping it would let the
    // legacy toggles (all on, SUGGESTED) fill the gap and silently lift the platform restriction.
    givenStoredControlsJson(
        "{\"permissionPolicies\":{"
            + "\"featureCallsEnabled\":{\"value\":false,\"mode\":\"MANDATORY_IN_A_LATER_BUILD\"}}}");

    tenantAdminControlsService.getControls();

    ArgumentCaptor<TenantAdminControlsSettings> captor =
        ArgumentCaptor.forClass(TenantAdminControlsSettings.class);
    verify(tenantConverter).toTenantAdminControls(captor.capture());
    assertThat(captor.getValue().getPermissionPolicies().get("featureCallsEnabled"))
        .isEqualTo(new PolicyValue<>(false, PermissionPolicyMode.ENFORCED));
  }

  /** What the platform serves for the AI image check of one chat type (ORISO-Frontend#2976). */
  private PolicyValue<Boolean> servedAiImageCheck(String controlsJson) {
    givenStoredControlsJson(controlsJson);

    tenantAdminControlsService.getControls();

    ArgumentCaptor<TenantAdminControlsSettings> captor =
        ArgumentCaptor.forClass(TenantAdminControlsSettings.class);
    verify(tenantConverter).toTenantAdminControls(captor.capture());
    return captor.getValue().getPermissionPolicies().get("featureMediaAiScanOneOnOneChatsEnabled");
  }

  @Test
  void getControls_Should_serveTheAiImageCheckAsOff_When_theOldDefaultWasOnlyEchoedBack() {
    // The Admin panel PUTs the whole map on every click, so the former default "on" is stored.
    assertThat(
            servedAiImageCheck(
                "{\"explicitPermissionPolicyKeys\":[\"featureVideoCallsEnabled\"],"
                    + "\"permissionPolicies\":{\"featureMediaAiScanOneOnOneChatsEnabled\":"
                    + "{\"value\":true,\"mode\":\"SUGGESTED\"}}}"))
        .isEqualTo(new PolicyValue<>(false, PermissionPolicyMode.SUGGESTED));
  }

  @Test
  void getControls_Should_keepTheAiImageCheckOn_When_thePlatformAdminSwitchedItOn() {
    assertThat(
            servedAiImageCheck(
                "{\"explicitPermissionPolicyKeys\":[\"featureMediaAiScanOneOnOneChatsEnabled\"],"
                    + "\"permissionPolicies\":{\"featureMediaAiScanOneOnOneChatsEnabled\":"
                    + "{\"value\":true,\"mode\":\"SUGGESTED\"}}}"))
        .isEqualTo(new PolicyValue<>(true, PermissionPolicyMode.SUGGESTED));
  }

  @Test
  void getControls_Should_serveTheAiImageCheckAsOff_When_anOldPageStoredTheFamilyAsExplicit() {
    assertThat(
            servedAiImageCheck(
                "{\"explicitPermissionPolicyKeys\":[\"featureMediaAiScanEnabled\","
                    + "\"featureMediaAiScanOneOnOneChatsEnabled\"],"
                    + "\"permissionPolicies\":{\"featureMediaAiScanEnabled\":"
                    + "{\"value\":true,\"mode\":\"SUGGESTED\"},"
                    + "\"featureMediaAiScanOneOnOneChatsEnabled\":"
                    + "{\"value\":true,\"mode\":\"SUGGESTED\"}}}"))
        .isEqualTo(new PolicyValue<>(false, PermissionPolicyMode.SUGGESTED));
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "\"enforcedPermissionToggles\":{\"mediaAiScanOneOnOneChats\":true}",
        "\"allowedPermissionToggles\":{\"mediaAiScanOneOnOneChats\":false}"
      })
  void getControls_Should_notRefillAnUndecidedAiImageCheckFromTheLegacyToggles(String toggles) {
    String on = ":{\"value\":true,\"mode\":\"SUGGESTED\"}";
    String oneOnOne = "\"featureMediaAiScanOneOnOneChatsEnabled\"" + on;
    var off = new PolicyValue<>(false, PermissionPolicyMode.SUGGESTED);

    // the whole family from an old page, marked explicit
    assertThat(
            servedAiImageCheck(
                "{\"explicitPermissionPolicyKeys\":[\"featureMediaAiScanEnabled\","
                    + "\"featureMediaAiScanOneOnOneChatsEnabled\"],"
                    + toggles
                    + ",\"permissionPolicies\":{\"featureMediaAiScanEnabled\""
                    + on
                    + ","
                    + oneOnOne
                    + "}}"))
        .isEqualTo(off);
    clearInvocations(tenantConverter);
    // a single echo that nobody marked
    assertThat(servedAiImageCheck("{" + toggles + ",\"permissionPolicies\":{" + oneOnOne + "}}"))
        .isEqualTo(off);
  }

  @Test
  void getControls_Should_keepARequiredAiImageCheck_When_theRowPredatesTheExplicitMarker() {
    assertThat(
            servedAiImageCheck(
                "{\"permissionPolicies\":{\"featureMediaAiScanOneOnOneChatsEnabled\":"
                    + "{\"value\":true,\"mode\":\"ENFORCED\"}}}"))
        .isEqualTo(new PolicyValue<>(true, PermissionPolicyMode.ENFORCED));
  }

  @Test
  void getTranslationApiKeys_Should_returnEmptyMap_When_noKeysStored() {
    givenStoredControlsJson("{\"permissionsPageEnabled\":true}");

    assertThat(tenantAdminControlsService.getTranslationApiKeys()).isEmpty();
  }

  /** Stub cipher: makes it visible in the assertions that stored values pass through it. */
  private void givenReversibleCipher() {
    when(translationApiKeyEncryptionService.decrypt(anyString()))
        .thenAnswer(call -> unwrap(call.getArgument(0)));
  }

  private void givenEncryptingCipher() {
    when(translationApiKeyEncryptionService.isEnabled()).thenReturn(true);
    when(translationApiKeyEncryptionService.encryptNewApiKey(anyString()))
        .thenAnswer(call -> "ENC(" + call.getArgument(0) + ")");
  }

  private static String unwrap(String value) {
    return value.startsWith("ENC(") ? value.substring(4, value.length() - 1) : value;
  }

  @Test
  void getTranslationApiKeys_Should_returnStoredKeys() {
    givenReversibleCipher();
    givenStoredControlsJson(
        "{\"permissionsPageEnabled\":true,"
            + "\"translationApiKeys\":{\"openrouter\":\"sk-or-key\",\"mistral\":\"mi-key\"}}");

    assertThat(tenantAdminControlsService.getTranslationApiKeys())
        .containsEntry("openrouter", "sk-or-key")
        .containsEntry("mistral", "mi-key");
  }

  @Test
  void setTranslationApiKey_Should_persistKeyInControlsJson() {
    givenEncryptingCipher();
    givenStoredControlsJson("{\"permissionsPageEnabled\":true}");

    tenantAdminControlsService.setTranslationApiKey("openrouter", "sk-or-new-key");

    // stored through the cipher, never as the raw key
    assertThat(capturedSavedControls())
        .contains("\"openrouter\":\"ENC(sk-or-new-key)\"")
        .doesNotContain("\"openrouter\":\"sk-or-new-key\"")
        .contains("\"permissionsPageEnabled\":true");
  }

  @Test
  void setTranslationApiKey_Should_keepOtherProviderKey() {
    givenEncryptingCipher();
    givenStoredControlsJson(
        "{\"permissionsPageEnabled\":true,\"translationApiKeys\":{\"mistral\":\"mi-key\"}}");

    tenantAdminControlsService.setTranslationApiKey("openrouter", "sk-or-new-key");

    // the untouched provider keeps its stored value verbatim - no decrypt/re-encrypt round trip
    assertThat(capturedSavedControls())
        .contains("\"mistral\":\"mi-key\"")
        .contains("\"openrouter\":\"ENC(sk-or-new-key)\"");
  }

  @Test
  void updateControls_Should_preserveStoredTranslationApiKeys() {
    givenStoredControlsJson(
        "{\"permissionsPageEnabled\":true,\"translationApiKeys\":{\"openrouter\":\"sk-or-key\"}}");
    TenantAdminControls request = new TenantAdminControls().permissionsPageEnabled(false);
    when(tenantConverter.toTenantAdminControlsSettings(request))
        .thenReturn(TenantAdminControlsSettings.builder().permissionsPageEnabled(false).build());
    when(tenantConverter.toTenantAdminControls(any(TenantAdminControlsSettings.class)))
        .thenReturn(request);

    tenantAdminControlsService.updateControls(request);

    assertThat(capturedSavedControls()).contains("\"openrouter\":\"sk-or-key\"");
  }

  // --- version skew: the controls blob is shared with builds that know more fields than this one
  // ---

  /**
   * A top-level key no build in this tree knows. {@code permissionPolicies} and {@code
   * caseHandoverPolicies} are deliberately NOT used here any more: since #192 landed they are
   * fields this build owns, so they are rewritten on purpose and prove nothing about preservation.
   */
  private static final String BLOB_FROM_A_NEWER_BUILD =
      "{\"permissionsPageEnabled\":true,"
          + "\"aFieldOnlyANewerBuildKnows\":{\"nested\":true},"
          + "\"anotherFutureTopLevelField\":\"kept\"}";

  /**
   * The blob is read leniently on purpose (see {@link TenantAdminControlsSettings}) because a
   * strict read turns version skew into HTTP 500 on every session bootstrap - that is what took
   * Pre-Dev down on 2026-08-18. Writing the narrower type back is the same skew from the other
   * side: it deletes whatever a newer build wrote. Unlike the read failure this one is silent, and
   * it happens on the ordinary admin path, not only at startup.
   */
  @Test
  void updateControls_Should_keepFieldsWrittenByANewerBuild() {
    givenStoredControlsJson(BLOB_FROM_A_NEWER_BUILD);
    TenantAdminControls request = new TenantAdminControls().permissionsPageEnabled(false);
    when(tenantConverter.toTenantAdminControlsSettings(request))
        .thenReturn(TenantAdminControlsSettings.builder().permissionsPageEnabled(false).build());
    when(tenantConverter.toTenantAdminControls(any(TenantAdminControlsSettings.class)))
        .thenReturn(request);

    tenantAdminControlsService.updateControls(request);

    assertThat(capturedSavedControls())
        .contains("\"aFieldOnlyANewerBuildKnows\"")
        .contains("\"nested\":true")
        .contains("\"anotherFutureTopLevelField\":\"kept\"")
        // and the field this build does own is still the one it just wrote
        .contains("\"permissionsPageEnabled\":false");
  }

  /** Same defect, reached through the other write on the ordinary admin path. */
  @Test
  void setTranslationApiKey_Should_keepFieldsWrittenByANewerBuild() {
    givenEncryptingCipher();
    givenStoredControlsJson(BLOB_FROM_A_NEWER_BUILD);

    tenantAdminControlsService.setTranslationApiKey("openrouter", "sk-or-new-key");

    assertThat(capturedSavedControls())
        .contains("\"aFieldOnlyANewerBuildKnows\"")
        .contains("\"anotherFutureTopLevelField\":\"kept\"")
        .contains("\"openrouter\":\"ENC(sk-or-new-key)\"")
        .contains("\"permissionsPageEnabled\":true");
  }

  /**
   * The merge is top-level only, and that is a decision, not an omission: a stale key nested inside
   * an object this build owns must NOT survive, otherwise a value an admin just cleared would keep
   * being merged back in from the stored document. A recursive merge would pass the two tests above
   * and fail this one.
   */
  @Test
  void updateControls_Should_replaceOwnedObjectsWholesale_NotMergeThemRecursively() {
    givenStoredControlsJson(
        "{\"permissionsPageEnabled\":true,"
            + "\"aFieldOnlyANewerBuildKnows\":{\"nested\":true},"
            + "\"allowedPermissionToggles\":{\"staleNestedKey\":true}}");
    TenantAdminControls request = new TenantAdminControls().permissionsPageEnabled(false);
    when(tenantConverter.toTenantAdminControlsSettings(request))
        .thenReturn(
            TenantAdminControlsSettings.builder()
                .permissionsPageEnabled(false)
                .allowedPermissionToggles(
                    TenantAdminAllowedPermissionTogglesSettings.builder().videoCalls(false).build())
                .build());
    when(tenantConverter.toTenantAdminControls(any(TenantAdminControlsSettings.class)))
        .thenReturn(request);

    tenantAdminControlsService.updateControls(request);

    assertThat(capturedSavedControls())
        // the object this build owns is replaced, not deep-merged
        .doesNotContain("staleNestedKey")
        .contains("\"videoCalls\":false")
        // while the top-level key it does not own is still untouched
        .contains("\"aFieldOnlyANewerBuildKnows\"");
  }

  @Test
  void updateControls_Should_keepDecimalValuesOfUnknownFieldsExact() throws Exception {
    givenStoredControlsJson("{\"permissionsPageEnabled\":true,\"futureLimit\":9007199254740993.0}");
    TenantAdminControls request = new TenantAdminControls().permissionsPageEnabled(false);
    when(tenantConverter.toTenantAdminControlsSettings(request))
        .thenReturn(TenantAdminControlsSettings.builder().permissionsPageEnabled(false).build());
    when(tenantConverter.toTenantAdminControls(any(TenantAdminControlsSettings.class)))
        .thenReturn(request);

    tenantAdminControlsService.updateControls(request);

    // a double would round this to 9007199254740992.0
    var saved =
        new com.fasterxml.jackson.databind.ObjectMapper()
            .reader()
            .with(com.fasterxml.jackson.databind.DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
            .readTree(capturedSavedControls());
    assertThat(saved.get("futureLimit").decimalValue())
        .isEqualByComparingTo(new java.math.BigDecimal("9007199254740993.0"));
  }

  @Test
  void updateControls_Should_overwriteOwnedObjectWithNull_AndKeepUnknownFields() throws Exception {
    givenStoredControlsJson(
        "{\"permissionsPageEnabled\":true,"
            + "\"aFieldOnlyANewerBuildKnows\":{\"nested\":true},"
            + "\"allowedPermissionToggles\":{\"videoCalls\":false}}");
    TenantAdminControls request = new TenantAdminControls().permissionsPageEnabled(false);
    when(tenantConverter.toTenantAdminControlsSettings(request))
        .thenReturn(
            TenantAdminControlsSettings.builder()
                .permissionsPageEnabled(false)
                .allowedPermissionToggles(null)
                .build());
    when(tenantConverter.toTenantAdminControls(any(TenantAdminControlsSettings.class)))
        .thenReturn(request);

    tenantAdminControlsService.updateControls(request);

    var saved = new com.fasterxml.jackson.databind.ObjectMapper().readTree(capturedSavedControls());
    assertThat(saved.has("allowedPermissionToggles")).isTrue();
    assertThat(saved.get("allowedPermissionToggles").isNull()).isTrue();
    assertThat(saved.has("aFieldOnlyANewerBuildKnows")).isTrue();
  }

  @Test
  void updateControls_Should_preserveCanonicalPoliciesOmittedByAPartialRequest() {
    givenStoredControlsJson(
        "{\"permissionsPageEnabled\":true,"
            + "\"permissionPolicies\":{\"featureVideoCallsEnabled\":{\"value\":false,\"mode\":\"ENFORCED\"}},"
            + "\"caseHandoverPolicies\":{\"reasons\":{}}}");
    TenantAdminControls request = new TenantAdminControls().permissionsPageEnabled(false);
    when(tenantConverter.toTenantAdminControlsSettings(request))
        .thenReturn(TenantAdminControlsSettings.builder().permissionsPageEnabled(false).build());
    when(tenantConverter.toTenantAdminControls(any(TenantAdminControlsSettings.class)))
        .thenReturn(request);

    tenantAdminControlsService.updateControls(request);

    assertThat(capturedSavedControls())
        .contains("\"featureVideoCallsEnabled\":{\"value\":false,\"mode\":\"ENFORCED\"")
        .contains("\"caseHandoverPolicies\":{\"reasons\":{}}");
  }

  @Test
  void getControls_shouldDualReadLegacyMapsAsCanonicalPolicies() {
    givenStoredControlsJson(
        "{\"permissionsPageEnabled\":true,"
            + "\"allowedPermissionToggles\":{\"videoCalls\":false},"
            + "\"enforcedPermissionToggles\":{\"supervision\":true}}");
    when(tenantConverter.toTenantAdminControls(any())).thenReturn(new TenantAdminControls());

    tenantAdminControlsService.getControls();

    ArgumentCaptor<TenantAdminControlsSettings> settings =
        ArgumentCaptor.forClass(TenantAdminControlsSettings.class);
    verify(tenantConverter).toTenantAdminControls(settings.capture());
    assertThat(settings.getValue().getPermissionPolicies().get("featureVideoCallsEnabled").value())
        .isFalse();
    assertThat(settings.getValue().getPermissionPolicies().get("featureSupervisionEnabled").mode())
        .isEqualTo(PermissionPolicyMode.ENFORCED);
  }

  @Test
  void getControls_shouldCompleteAPartialPolicyList_onEveryRead() {
    // dev, 2026-09-16 (#254): the stored list holds a single entry and never healed, because the
    // legacy toggles were only consulted while the list was completely empty
    givenStoredControlsJson(
        "{\"permissionsPageEnabled\":true,"
            + "\"allowedPermissionToggles\":{\"videoCalls\":false},"
            + "\"permissionPolicies\":{\"caseHandoverEnabled\":{\"value\":true,\"mode\":\"SUGGESTED\"}}}");
    when(tenantConverter.toTenantAdminControls(any())).thenReturn(new TenantAdminControls());

    tenantAdminControlsService.getControls();

    ArgumentCaptor<TenantAdminControlsSettings> settings =
        ArgumentCaptor.forClass(TenantAdminControlsSettings.class);
    verify(tenantConverter).toTenantAdminControls(settings.capture());
    Map<String, PolicyValue<Boolean>> policies = settings.getValue().getPermissionPolicies();
    assertThat(policies)
        .containsOnlyKeys(
            java.util.Arrays.stream(PermissionFeature.values())
                .map(PermissionFeature::apiKey)
                .toArray(String[]::new));
    assertThat(policies.get("caseHandoverEnabled"))
        .isEqualTo(new PolicyValue<>(true, PermissionPolicyMode.SUGGESTED));
    assertThat(policies.get("featureVideoCallsEnabled"))
        .isEqualTo(new PolicyValue<>(false, PermissionPolicyMode.ENFORCED));
    assertThat(policies.get("featureAudioCallsEnabled"))
        .isEqualTo(new PolicyValue<>(true, PermissionPolicyMode.SUGGESTED));
  }

  @Test
  void getControls_shouldLetAStoredGroupChatRuleGovernTheFormats_beforeFallingBackToLegacy() {
    givenStoredControlsJson(
        "{\"permissionPolicies\":{\"featureGroupChatV2Enabled\":{\"value\":false,\"mode\":\"ENFORCED\"}}}");
    when(tenantConverter.toTenantAdminControls(any())).thenReturn(new TenantAdminControls());

    tenantAdminControlsService.getControls();

    ArgumentCaptor<TenantAdminControlsSettings> settings =
        ArgumentCaptor.forClass(TenantAdminControlsSettings.class);
    verify(tenantConverter).toTenantAdminControls(settings.capture());
    assertThat(settings.getValue().getPermissionPolicies().get("featureInternalGroupChatEnabled"))
        .isEqualTo(new PolicyValue<>(false, PermissionPolicyMode.ENFORCED));
    assertThat(settings.getValue().getPermissionPolicies().get("featureSelfHelpGroupsEnabled"))
        .isEqualTo(new PolicyValue<>(false, PermissionPolicyMode.ENFORCED));
  }

  @Test
  void getControls_shouldNormalizeLegacyEnforcedOptOutAsTypedConsent() {
    givenStoredControlsJson(
        "{\"caseHandoverPolicies\":{\"reasons\":{\"COUNSELLOR_ON_HOLIDAY\":{"
            + "\"code\":\"COUNSELLOR_ON_HOLIDAY\","
            + "\"clientConsentRequired\":{\"value\":false,\"mode\":\"ENFORCED\"}}}}}");
    when(tenantConverter.toTenantAdminControls(any())).thenReturn(new TenantAdminControls());

    tenantAdminControlsService.getControls();

    ArgumentCaptor<TenantAdminControlsSettings> settings =
        ArgumentCaptor.forClass(TenantAdminControlsSettings.class);
    verify(tenantConverter).toTenantAdminControls(settings.capture());
    var consent =
        settings
            .getValue()
            .getCaseHandoverPolicies()
            .getReasons()
            .get("COUNSELLOR_ON_HOLIDAY")
            .getClientConsent();
    assertThat(consent.getValue()).isEqualTo(CaseHandoverConsentValue.OPT_OUT);
    assertThat(consent.getMode())
        .isEqualTo(com.vi.tenantservice.api.model.PermissionPolicyMode.ENFORCED);
  }

  @Test
  void updateControls_shouldRejectInvalidPlatformConsentPolicy() {
    var policies = CaseHandoverPolicyDefaults.create();
    var advice = policies.getReasons().get(CaseHandoverPolicyDefaults.ADVICE_NEEDED);
    advice.setClientConsent(
        new ConsentPermissionPolicy(
            CaseHandoverConsentValue.NONE,
            com.vi.tenantservice.api.model.PermissionPolicyMode.ENFORCED));
    advice.setClientConsentRequired(
        new BooleanPermissionPolicy(
            false, com.vi.tenantservice.api.model.PermissionPolicyMode.SUGGESTED));
    when(tenantConverter.toTenantAdminControlsSettings(any()))
        .thenReturn(TenantAdminControlsSettings.builder().caseHandoverPolicies(policies).build());
    when(tenantAdminControlsRepository.findTopByOrderByIdAsc()).thenReturn(Optional.empty());

    assertThatThrownBy(() -> tenantAdminControlsService.updateControls(new TenantAdminControls()))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("NONE consent");
  }

  @Test
  void getControls_shouldCompletePartialCanonicalPoliciesWithoutOverwritingStoredEntries() {
    givenStoredControlsJson(
        "{\"permissionsPageEnabled\":true,"
            + "\"allowedPermissionToggles\":{\"groupChat\":true},"
            + "\"permissionPolicies\":{"
            + "\"featureMediaUploadOneOnOneChatsEnabled\":{\"value\":false,\"mode\":\"ENFORCED\"},"
            + "\"someFutureFeatureEnabled\":{\"value\":true,\"mode\":\"ENFORCED\"}}}");

    tenantAdminControlsService.getControls();

    ArgumentCaptor<TenantAdminControlsSettings> settings =
        ArgumentCaptor.forClass(TenantAdminControlsSettings.class);
    verify(tenantConverter).toTenantAdminControls(settings.capture());
    assertThat(settings.getValue().getPermissionPolicies())
        .containsEntry(
            "featureMediaUploadOneOnOneChatsEnabled",
            new PolicyValue<>(false, PermissionPolicyMode.ENFORCED))
        .containsEntry(
            "featureGroupChatV2Enabled", new PolicyValue<>(true, PermissionPolicyMode.SUGGESTED))
        .containsEntry(
            "featureCallsEnabled", new PolicyValue<>(true, PermissionPolicyMode.SUGGESTED))
        .doesNotContainKey("someFutureFeatureEnabled");
  }

  // --- #386: unreadable stored policy entries survive unrelated writes ---

  private static final String UNREADABLE_CALLS_ENTRY =
      "\"featureCallsEnabled\":{\"value\":false,\"mode\":\"MANDATORY_IN_A_LATER_BUILD\"}";
  private static final String VALID_VIDEO_ENTRY =
      "\"featureVideoCallsEnabled\":{\"value\":true,\"mode\":\"SUGGESTED\"}";
  private static final String BLOB_WITH_UNREADABLE_ENTRY =
      "{\"permissionsPageEnabled\":true,\"permissionPolicies\":{"
          + UNREADABLE_CALLS_ENTRY
          + ","
          + VALID_VIDEO_ENTRY
          + "}}";

  private void givenUpdateRequestCarrying(Map<String, PolicyValue<Boolean>> policies) {
    TenantAdminControls request = new TenantAdminControls().permissionsPageEnabled(false);
    when(tenantConverter.toTenantAdminControlsSettings(request))
        .thenReturn(
            TenantAdminControlsSettings.builder()
                .permissionsPageEnabled(false)
                .permissionPolicies(policies == null ? null : new java.util.HashMap<>(policies))
                .build());
    when(tenantConverter.toTenantAdminControls(any(TenantAdminControlsSettings.class)))
        .thenReturn(request);
    tenantAdminControlsService.updateControls(request);
  }

  @Test
  void updateAccountInactivitySettings_Should_keepUnreadablePolicyEntryVerbatim() {
    givenStoredControlsJson(BLOB_WITH_UNREADABLE_ENTRY);

    tenantAdminControlsService.updateAccountInactivitySettings(
        new com.vi.tenantservice.api.model.AccountInactivitySettings(12, 12, 12, 0L));

    assertThat(capturedSavedControls())
        .contains(UNREADABLE_CALLS_ENTRY)
        .contains(VALID_VIDEO_ENTRY)
        .contains("\"askerMonths\":12");
  }

  @Test
  void updateControls_Should_keepUnreadablePolicyEntryVerbatim_When_requestOmitsPolicies() {
    givenStoredControlsJson(BLOB_WITH_UNREADABLE_ENTRY);

    givenUpdateRequestCarrying(null);

    assertThat(capturedSavedControls())
        .contains(UNREADABLE_CALLS_ENTRY)
        .contains(VALID_VIDEO_ENTRY);
  }

  @Test
  void updateControls_Should_keepUnreadableEntry_When_requestEchoesServedValue() {
    // The admin UI sends the whole map back. For the unreadable feature it echoes what it was
    // served: the restrictive default. That is not a decision about this feature.
    givenStoredControlsJson(BLOB_WITH_UNREADABLE_ENTRY);

    givenUpdateRequestCarrying(
        Map.of(
            "featureCallsEnabled", new PolicyValue<>(false, PermissionPolicyMode.ENFORCED),
            "featureVideoCallsEnabled", new PolicyValue<>(false, PermissionPolicyMode.SUGGESTED)));

    assertThat(capturedSavedControls())
        .contains(UNREADABLE_CALLS_ENTRY)
        .contains("\"featureVideoCallsEnabled\":{\"value\":false,\"mode\":\"SUGGESTED\"}");
  }

  @Test
  void updateControls_Should_replaceUnreadablePolicyEntry_When_thatFeatureIsSavedExplicitly() {
    givenStoredControlsJson(BLOB_WITH_UNREADABLE_ENTRY);

    givenUpdateRequestCarrying(
        Map.of("featureCallsEnabled", new PolicyValue<>(true, PermissionPolicyMode.SUGGESTED)));

    assertThat(capturedSavedControls())
        .doesNotContain("MANDATORY_IN_A_LATER_BUILD")
        .contains("\"featureCallsEnabled\":{\"value\":true,\"mode\":\"SUGGESTED\"}");
  }

  @Test
  void updateControls_Should_keepStoredEntryOfAFeatureUnknownToThisBuild() {
    String futureEntry = "\"featureFromALaterBuild\":{\"value\":true,\"mode\":\"SUGGESTED\"}";
    givenStoredControlsJson(
        "{\"permissionPolicies\":{" + futureEntry + "," + VALID_VIDEO_ENTRY + "}}");

    givenUpdateRequestCarrying(null);

    assertThat(capturedSavedControls()).contains(futureEntry);
  }

  @Test
  void getControls_Should_stayRestrictiveAndNeverExposeTheRawEntry_afterAnUnrelatedWrite()
      throws Exception {
    givenStoredControlsJson(BLOB_WITH_UNREADABLE_ENTRY);
    tenantAdminControlsService.updateAccountInactivitySettings(
        new com.vi.tenantservice.api.model.AccountInactivitySettings(12, 12, 12, 0L));
    givenStoredControlsJson(capturedSavedControls());

    tenantAdminControlsService.getControls();

    ArgumentCaptor<TenantAdminControlsSettings> captor =
        ArgumentCaptor.forClass(TenantAdminControlsSettings.class);
    verify(tenantConverter).toTenantAdminControls(captor.capture());
    TenantAdminControlsSettings served = captor.getValue();
    assertThat(served.getPermissionPolicies().get("featureCallsEnabled"))
        .isEqualTo(new PolicyValue<>(false, PermissionPolicyMode.ENFORCED));
    // anything that serializes the settings object (tenant settings JSON, logs) sees no raw blob
    assertThat(new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(served))
        .doesNotContain("MANDATORY_IN_A_LATER_BUILD");
    assertThat(served.toString()).doesNotContain("MANDATORY_IN_A_LATER_BUILD");
  }
}
