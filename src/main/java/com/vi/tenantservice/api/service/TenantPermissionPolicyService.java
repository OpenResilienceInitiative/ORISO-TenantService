package com.vi.tenantservice.api.service;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectWriter;
import com.vi.tenantservice.api.exception.SettingsUpdateConflictException;
import com.vi.tenantservice.api.exception.TenantBadRequestException;
import com.vi.tenantservice.api.exception.TenantSettingsUnavailableException;
import com.vi.tenantservice.api.model.BooleanPermissionPolicy;
import com.vi.tenantservice.api.model.CalendarPolicies;
import com.vi.tenantservice.api.model.CalendarVisibilityScope;
import com.vi.tenantservice.api.model.CalendarVisibilityScopePolicy;
import com.vi.tenantservice.api.model.CaseHandoverConsentValue;
import com.vi.tenantservice.api.model.CaseHandoverExplanationLevel;
import com.vi.tenantservice.api.model.CaseHandoverPolicies;
import com.vi.tenantservice.api.model.CaseHandoverReasonPolicy;
import com.vi.tenantservice.api.model.CaseSharingMode;
import com.vi.tenantservice.api.model.CaseSharingPolicies;
import com.vi.tenantservice.api.model.ConsentPermissionPolicy;
import com.vi.tenantservice.api.model.ExplanationLevelPermissionPolicy;
import com.vi.tenantservice.api.model.IntegerPermissionPolicy;
import com.vi.tenantservice.api.model.InternalGroupChatPolicies;
import com.vi.tenantservice.api.model.InternalGroupChatRecipientScope;
import com.vi.tenantservice.api.model.MultilingualTextPermissionPolicy;
import com.vi.tenantservice.api.model.PermissionPolicyMode;
import com.vi.tenantservice.api.model.RecipientScopePermissionPolicy;
import com.vi.tenantservice.api.model.StringListPermissionPolicy;
import com.vi.tenantservice.api.model.TenantAdminControls;
import com.vi.tenantservice.api.model.TenantPermissionPolicyEntity;
import com.vi.tenantservice.api.policy.CalendarPolicyRules;
import com.vi.tenantservice.api.policy.CaseHandoverPolicyDefaults;
import com.vi.tenantservice.api.policy.CaseHandoverPolicyRules;
import com.vi.tenantservice.api.policy.CaseSharingPolicyRules;
import com.vi.tenantservice.api.policy.InternalGroupChatPolicyRules;
import com.vi.tenantservice.api.policy.LegacyPermissionPolicyMapper;
import com.vi.tenantservice.api.policy.PermissionFeature;
import com.vi.tenantservice.api.policy.PermissionPolicyResolver;
import com.vi.tenantservice.api.policy.PolicyValue;
import com.vi.tenantservice.api.policy.ResolvedPolicyValue;
import com.vi.tenantservice.api.repository.TenantPermissionPolicyRepository;
import com.vi.tenantservice.api.repository.TenantRepository;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class TenantPermissionPolicyService {

  private final @NonNull TenantPermissionPolicyRepository repository;
  private final @NonNull TenantAdminControlsService platformControls;
  private final @NonNull TenantRepository tenants;
  private static final String RETIRED_LIVE_CHAT_COLLECTION =
      "featureAskerEmailCollectionLiveChatEnabled";
  private static final Set<String> ACCOUNT_PREFERENCE_FIELDS =
      Set.of(
          "featureAskerEmailCollectionAgencyCounsellingEnabled",
          "featureAskerEmailCollectionSelfHelpEnabled",
          "featureDisplayNameEditableAgencyCounsellingEnabled",
          "featureDisplayNameEditableLiveChatEnabled",
          "featureDisplayNameEditableSelfHelpEnabled");

  /**
   * Plain Träger settings that predate their permission policy (ORISO-Frontend#2491). A stored
   * value, on or off, is the Träger's own choice and reads as its own (SUGGESTED) policy value
   * until the Träger stores a typed policy, so an existing team chat switch keeps its effect.
   */
  private static final Set<String> LEGACY_OWN_VALUE_FIELDS = Set.of("featureTeamDiscussionEnabled");

  private final ObjectMapper objectMapper = new ObjectMapper();
  private static final ObjectWriter HANDOVER_WRITER =
      new ObjectMapper()
          .setSerializationInclusion(JsonInclude.Include.NON_NULL)
          .writerFor(CaseHandoverPolicies.class);

  public Map<String, ResolvedPolicyValue<Boolean>> getResolvedPolicies(Long tenantId) {
    TenantAdminControls platform = platformControls.getControls();
    Map<String, PolicyValue<Boolean>> inherited = platformPolicies(platform);
    var entity = repository.findByTenantId(tenantId);
    Map<String, PolicyValue<Boolean>> overrides = entity.map(this::deserialize).orElse(Map.of());
    var unreadable = new LinkedHashSet<Long>();
    var optOuts = accountOptOuts(Set.of(tenantId), unreadable);
    if (unreadable.contains(tenantId)) throw new TenantSettingsUnavailableException();
    return CaseSharingPolicyRules.withDerivedCaseHandover(
        resolvePolicies(
            inherited, withAccountOptOuts(overrides, optOuts.getOrDefault(tenantId, Map.of()))),
        resolveCaseSharing(platformCaseSharing(platform), localCaseSharing(entity.orElse(null))));
  }

  public Map<Long, Map<String, ResolvedPolicyValue<Boolean>>> getResolvedPolicies(
      Set<Long> tenantIds) {
    if (tenantIds.isEmpty()) {
      return Map.of();
    }
    TenantAdminControls platform = platformControls.getControls();
    Map<String, PolicyValue<Boolean>> inherited = platformPolicies(platform);
    var unreadable = new LinkedHashSet<Long>();
    var storedByTenant =
        deserializeBatch(
            tenantIds,
            unreadable,
            entity -> new StoredOverrides(deserialize(entity), localCaseSharing(entity)));
    var platformCaseSharing = platformCaseSharing(platform);
    var optOutsByTenant = accountOptOuts(tenantIds, unreadable);
    Map<Long, Map<String, ResolvedPolicyValue<Boolean>>> resolvedByTenant = new LinkedHashMap<>();
    tenantIds.stream()
        .filter(id -> !unreadable.contains(id))
        .forEach(
            tenantId ->
                resolvedByTenant.put(
                    tenantId,
                    CaseSharingPolicyRules.withDerivedCaseHandover(
                        resolvePolicies(
                            inherited,
                            withAccountOptOuts(
                                storedByTenant.containsKey(tenantId)
                                    ? storedByTenant.get(tenantId).policies()
                                    : Map.of(),
                                optOutsByTenant.getOrDefault(tenantId, Map.of()))),
                        resolveCaseSharing(
                            platformCaseSharing,
                            storedByTenant.containsKey(tenantId)
                                ? storedByTenant.get(tenantId).caseSharing()
                                : null))));
    return Map.copyOf(resolvedByTenant);
  }

  /** One Traeger row read once: boolean overrides and its own case sharing choice (#374). */
  private record StoredOverrides(
      Map<String, PolicyValue<Boolean>> policies, PolicyValue<CaseSharingMode> caseSharing) {}

  /** Raw FALSE remains a restrictive preference until an explicit typed choice supersedes it. */
  private Map<String, PolicyValue<Boolean>> withAccountOptOuts(
      Map<String, PolicyValue<Boolean>> overrides, Map<String, PolicyValue<Boolean>> optOuts) {
    var combined = new LinkedHashMap<>(optOuts);
    combined.putAll(overrides);
    return combined;
  }

  /** One repository read for the whole page, never one settings lookup per tenant. */
  private Map<Long, Map<String, PolicyValue<Boolean>>> accountOptOuts(
      Set<Long> tenantIds, Set<Long> unreadable) {
    Map<Long, Map<String, PolicyValue<Boolean>>> result = new LinkedHashMap<>();
    for (var tenant : tenants.findSettingsByIdIn(tenantIds)) {
      if (!tenantIds.contains(tenant.getId())) continue;
      String json = tenant.getSettings();
      if (json == null || json.isBlank()) continue;
      try {
        var settings = objectMapper.readTree(json);
        if (settings == null || !settings.isObject())
          throw new TenantSettingsUnavailableException();
        Map<String, PolicyValue<Boolean>> optOuts = new LinkedHashMap<>();
        for (String field : ACCOUNT_PREFERENCE_FIELDS) {
          var value = settings.get(field);
          if (value == null || value.isNull()) continue;
          if (!value.isBoolean()) throw new TenantSettingsUnavailableException();
          if (!value.booleanValue())
            optOuts.put(
                field,
                new PolicyValue<>(
                    false, com.vi.tenantservice.api.policy.PermissionPolicyMode.SUGGESTED));
        }
        for (String field : LEGACY_OWN_VALUE_FIELDS) {
          var value = settings.get(field);
          if (value == null || value.isNull()) continue;
          if (!value.isBoolean()) throw new TenantSettingsUnavailableException();
          optOuts.put(
              field,
              new PolicyValue<>(
                  value.booleanValue(),
                  com.vi.tenantservice.api.policy.PermissionPolicyMode.SUGGESTED));
        }
        result.put(tenant.getId(), optOuts);
      } catch (JsonProcessingException | TenantSettingsUnavailableException invalid) {
        // Tenant settings may contain credentials. Never log parser errors or raw JSON.
        unreadable.add(tenant.getId());
      }
    }
    return result;
  }

  /**
   * The platform rule for every registry feature. The stored platform list may be partial (dev
   * carried only {@code caseHandoverEnabled}, #254); the missing features take the same default the
   * platform read uses: the legacy toggle mapping, else SUGGESTED/on.
   */
  private Map<String, PolicyValue<Boolean>> platformPolicies(TenantAdminControls platform) {
    return LegacyPermissionPolicyMapper.complete(
        toDomain(platform.getPermissionPolicies()),
        platform.getAllowedPermissionToggles(),
        platform.getEnforcedPermissionToggles());
  }

  private Map<String, ResolvedPolicyValue<Boolean>> resolvePolicies(
      Map<String, PolicyValue<Boolean>> inherited, Map<String, PolicyValue<Boolean>> overrides) {
    Map<String, ResolvedPolicyValue<Boolean>> resolved = new LinkedHashMap<>();
    // tenant overrides stored before the group chat formats were split out (#250) still apply
    Map<String, PolicyValue<Boolean>> effectiveOverrides =
        PermissionFeature.withTransitionFallbacks(overrides);
    // resolve over the registry, never over the platform keys: a tenant override for a feature the
    // platform list does not mention must survive the read (#254)
    for (PermissionFeature feature : PermissionFeature.values()) {
      String key = feature.apiKey();
      resolved.put(
          key,
          PermissionPolicyResolver.resolveWithOrigin(
              inherited.get(key), effectiveOverrides.get(key)));
    }
    return Map.copyOf(resolved);
  }

  @Transactional
  public void saveOverrides(Long tenantId, Map<String, PolicyValue<Boolean>> overrides) {
    saveOverrides(tenantId, overrides, null);
  }

  @Transactional
  public void saveOverrides(
      Long tenantId,
      Map<String, PolicyValue<Boolean>> overrides,
      CaseHandoverPolicies caseHandoverOverrides) {
    saveOverrides(tenantId, overrides, caseHandoverOverrides, null);
  }

  @Transactional
  public void saveOverrides(
      Long tenantId,
      Map<String, PolicyValue<Boolean>> overrides,
      CaseHandoverPolicies caseHandoverOverrides,
      InternalGroupChatPolicies internalGroupChatOverrides) {
    saveOverrides(tenantId, overrides, caseHandoverOverrides, internalGroupChatOverrides, null);
  }

  @Transactional
  public void saveOverrides(
      Long tenantId,
      Map<String, PolicyValue<Boolean>> overrides,
      CaseHandoverPolicies caseHandoverOverrides,
      InternalGroupChatPolicies internalGroupChatOverrides,
      CalendarPolicies calendarOverrides) {
    saveOverrides(
        tenantId,
        overrides,
        caseHandoverOverrides,
        internalGroupChatOverrides,
        calendarOverrides,
        null);
  }

  /**
   * Saves the Traeger's overrides. A {@code null} {@code caseHandoverOverrides}, {@code
   * internalGroupChatOverrides}, {@code calendarOverrides} or {@code caseSharingOverrides} leaves
   * what is stored untouched (#319, #365, #374); a platform requirement (ENFORCED) rejects any
   * change and discards an unchanged echo.
   *
   * <p>{@code caseHandoverEnabled} is derived from the case sharing mode (#374). A request with
   * {@code caseSharing} stores the derived value with it; a request without it that changes {@code
   * caseHandoverEnabled} (an Admin build before #374) changes the mode instead, and an unchanged
   * echo of the derived value is ignored.
   */
  @Transactional
  public void saveOverrides(
      Long tenantId,
      Map<String, PolicyValue<Boolean>> overrides,
      CaseHandoverPolicies caseHandoverOverrides,
      InternalGroupChatPolicies internalGroupChatOverrides,
      CalendarPolicies calendarOverrides,
      CaseSharingPolicies caseSharingOverrides) {
    overrides = withoutRetiredPolicy(overrides);
    overrides.keySet().forEach(this::assertKnownFeature);
    CaseHandoverPolicyRules.validateWrite(caseHandoverOverrides);
    TenantAdminControls platform = platformControls.getControls();
    // caseHandoverEnabled follows the mode: with an explicit caseSharing a stale legacy value
    // must not be checked against the platform rule on its own
    Map<String, PolicyValue<Boolean>> booleanOverrides = overrides;
    if (caseSharingOverrides != null) {
      booleanOverrides = new LinkedHashMap<>(overrides);
      booleanOverrides.remove(CaseSharingPolicyRules.CASE_HANDOVER_KEY);
    }
    Map<String, PolicyValue<Boolean>> writableOverrides =
        sanitizeBooleanOverrides(platformPolicies(platform), booleanOverrides);
    CaseHandoverPolicies parentCaseHandover = platform.getCaseHandoverPolicies();
    if (parentCaseHandover == null) {
      parentCaseHandover = CaseHandoverPolicyDefaults.create();
    }
    InternalGroupChatPolicies writableInternalGroupChat =
        sanitizeInternalGroupChatOverrides(
            platformInternalGroupChat(platform), internalGroupChatOverrides);
    CalendarPolicies writableCalendar =
        sanitizeCalendarOverrides(platformCalendar(platform), calendarOverrides);
    TenantPermissionPolicyEntity entity =
        repository.findByTenantId(tenantId).orElseGet(TenantPermissionPolicyEntity::new);
    String writableCaseHandover =
        caseHandoverOverrides == null
            ? null
            : mergeCaseHandover(
                entity.getCaseHandoverPolicies(), parentCaseHandover, caseHandoverOverrides);
    PolicyValue<CaseSharingMode> parentCaseSharing = platformCaseSharing(platform);
    CaseSharingPolicies requestedCaseSharing =
        caseSharingOverrides != null
            ? caseSharingOverrides
            : caseSharingFromLegacyWrite(
                overrides, resolveCaseSharing(parentCaseSharing, localCaseSharing(entity)));
    PolicyValue<CaseSharingMode> writableCaseSharing =
        sanitizeCaseSharing(parentCaseSharing, requestedCaseSharing);
    writableOverrides = new LinkedHashMap<>(writableOverrides);
    // caseHandoverEnabled is never written on its own; it follows the mode
    writableOverrides.remove(CaseSharingPolicyRules.CASE_HANDOVER_KEY);
    entity.setTenantId(tenantId);
    Map<String, PolicyValue<Boolean>> merged =
        entity.getPolicies() == null
            ? new LinkedHashMap<>()
            : new LinkedHashMap<>(deserialize(entity));
    merged.putAll(writableOverrides);
    if (writableCaseSharing != null) {
      // kept in step so a rollback to a build before #374 still reads the same choice
      merged.put(
          CaseSharingPolicyRules.CASE_HANDOVER_KEY,
          CaseSharingPolicyRules.derivedCaseHandover(writableCaseSharing));
      entity.setCaseSharingPolicies(
          serializeCaseSharing(CaseSharingPolicyRules.toApi(writableCaseSharing)));
    } else if (requestedCaseSharing != null) {
      // an unchanged echo of a platform requirement: no own choice remains
      merged.remove(CaseSharingPolicyRules.CASE_HANDOVER_KEY);
      entity.setCaseSharingPolicies(null);
    }
    entity.setPolicies(serialize(merged));
    if (caseHandoverOverrides != null) {
      entity.setCaseHandoverPolicies(writableCaseHandover);
    }
    if (internalGroupChatOverrides != null) {
      entity.setInternalGroupChatPolicies(serializeInternalGroupChat(writableInternalGroupChat));
    }
    if (calendarOverrides != null) {
      entity.setCalendarPolicies(serializeCalendar(writableCalendar));
    }
    entity.setUpdateDate(LocalDateTime.now(ZoneOffset.UTC));
    try {
      repository.saveAndFlush(entity);
    } catch (OptimisticLockingFailureException | DataIntegrityViolationException exception) {
      throw new SettingsUpdateConflictException(exception);
    }
  }

  public CaseHandoverPolicies getResolvedCaseHandoverPolicies(Long tenantId) {
    CaseHandoverPolicies parent = platformControls.getControls().getCaseHandoverPolicies();
    if (parent == null) {
      parent = CaseHandoverPolicyDefaults.create();
    }
    CaseHandoverPolicies local =
        repository
            .findByTenantId(tenantId)
            .map(TenantPermissionPolicyEntity::getCaseHandoverPolicies)
            .filter(value -> value != null && !value.isBlank())
            .map(this::deserializeCaseHandover)
            .orElse(null);
    Map<String, CaseHandoverReasonPolicy> resolved = new LinkedHashMap<>();
    for (var entry : parent.getReasons().entrySet()) {
      CaseHandoverReasonPolicy localReason =
          local == null ? null : local.getReasons().get(entry.getKey());
      resolved.put(entry.getKey(), resolveReason(entry.getValue(), localReason));
    }
    return new CaseHandoverPolicies(Map.copyOf(resolved));
  }

  /** The Traeger's internal group chat policies: platform preset, Traeger override on top. */
  public InternalGroupChatPolicies getResolvedInternalGroupChatPolicies(Long tenantId) {
    InternalGroupChatPolicies parent = platformInternalGroupChat(platformControls.getControls());
    InternalGroupChatPolicies local =
        repository.findByTenantId(tenantId).map(this::deserializeInternalGroupChat).orElse(null);
    return resolveInternalGroupChat(parent, local);
  }

  public Map<Long, InternalGroupChatPolicies> getResolvedInternalGroupChatPolicies(
      Set<Long> tenantIds) {
    if (tenantIds.isEmpty()) {
      return Map.of();
    }
    InternalGroupChatPolicies parent = platformInternalGroupChat(platformControls.getControls());
    var unreadable = new LinkedHashSet<Long>();
    var localByTenant = deserializeBatch(tenantIds, unreadable, this::deserializeInternalGroupChat);
    Map<Long, InternalGroupChatPolicies> resolvedByTenant = new LinkedHashMap<>();
    tenantIds.stream()
        .filter(id -> !unreadable.contains(id))
        .forEach(
            tenantId ->
                resolvedByTenant.put(
                    tenantId, resolveInternalGroupChat(parent, localByTenant.get(tenantId))));
    return Map.copyOf(resolvedByTenant);
  }

  /** The Traeger's case sharing mode (#374): platform preset, Traeger choice on top. */
  public CaseSharingPolicies getResolvedCaseSharingPolicies(Long tenantId) {
    return CaseSharingPolicyRules.toApi(
        resolveCaseSharing(
            platformCaseSharing(platformControls.getControls()),
            localCaseSharing(repository.findByTenantId(tenantId).orElse(null))));
  }

  public Map<Long, CaseSharingPolicies> getResolvedCaseSharingPolicies(Set<Long> tenantIds) {
    if (tenantIds.isEmpty()) {
      return Map.of();
    }
    var parent = platformCaseSharing(platformControls.getControls());
    var unreadable = new LinkedHashSet<Long>();
    var localByTenant = deserializeBatch(tenantIds, unreadable, this::localCaseSharing);
    Map<Long, CaseSharingPolicies> resolvedByTenant = new LinkedHashMap<>();
    tenantIds.stream()
        .filter(id -> !unreadable.contains(id))
        .forEach(
            tenantId ->
                resolvedByTenant.put(
                    tenantId,
                    CaseSharingPolicyRules.toApi(
                        resolveCaseSharing(parent, localByTenant.get(tenantId)))));
    return Map.copyOf(resolvedByTenant);
  }

  private PolicyValue<CaseSharingMode> platformCaseSharing(TenantAdminControls platform) {
    return CaseSharingPolicyRules.platformChoice(
        platform.getCaseSharing(),
        platformPolicies(platform).get(CaseSharingPolicyRules.CASE_HANDOVER_KEY));
  }

  /** The Traeger's own choice: stored mode, else its stored {@code caseHandoverEnabled}. */
  private PolicyValue<CaseSharingMode> localCaseSharing(TenantPermissionPolicyEntity entity) {
    if (entity == null) {
      return null;
    }
    CaseSharingPolicies stored = deserializeCaseSharing(entity);
    PolicyValue<Boolean> legacy =
        entity.getPolicies() == null
            ? null
            : deserialize(entity).get(CaseSharingPolicyRules.CASE_HANDOVER_KEY);
    return CaseSharingPolicyRules.ownChoice(stored, legacy);
  }

  private static ResolvedPolicyValue<CaseSharingMode> resolveCaseSharing(
      PolicyValue<CaseSharingMode> parent, PolicyValue<CaseSharingMode> local) {
    return PermissionPolicyResolver.resolveWithOrigin(parent, local);
  }

  /** The legacy write as a mode change, or null when it leaves the current mode as it is. */
  private static CaseSharingPolicies caseSharingFromLegacyWrite(
      Map<String, PolicyValue<Boolean>> overrides, ResolvedPolicyValue<CaseSharingMode> current) {
    PolicyValue<Boolean> written = overrides.get(CaseSharingPolicyRules.CASE_HANDOVER_KEY);
    if (written == null
        || written.equals(CaseSharingPolicyRules.derivedCaseHandover(current.asPolicyValue()))) {
      return null;
    }
    return CaseSharingPolicyRules.toApi(CaseSharingPolicyRules.fromLegacy(written));
  }

  /** The Traeger's choice to store; null for an unchanged echo of a platform requirement. */
  private static PolicyValue<CaseSharingMode> sanitizeCaseSharing(
      PolicyValue<CaseSharingMode> parent, CaseSharingPolicies requested) {
    if (requested == null) {
      return null;
    }
    PolicyValue<CaseSharingMode> local = CaseSharingPolicyRules.toDomain(requested.getMode());
    if (local == null) {
      throw new TenantBadRequestException("caseSharing.mode needs a value and a mode");
    }
    if (parent.mode() == com.vi.tenantservice.api.policy.PermissionPolicyMode.ENFORCED) {
      if (!Objects.equals(parent, local)) {
        throw new TenantBadRequestException("Cannot override enforced policy: caseSharing.mode");
      }
      return null;
    }
    return local;
  }

  private CaseSharingPolicies deserializeCaseSharing(TenantPermissionPolicyEntity entity) {
    String json = entity.getCaseSharingPolicies();
    if (json == null || json.isBlank()) {
      return null;
    }
    try {
      var stored = objectMapper.readValue(json, CaseSharingPolicies.class);
      if (stored == null
          || (stored.getMode() != null
              && CaseSharingPolicyRules.toDomain(stored.getMode()) == null)) {
        throw new TenantSettingsUnavailableException();
      }
      return stored;
    } catch (JsonProcessingException | IllegalArgumentException exception) {
      throw new TenantSettingsUnavailableException();
    }
  }

  private String serializeCaseSharing(CaseSharingPolicies policies) {
    try {
      return objectMapper.writeValueAsString(policies);
    } catch (JsonProcessingException exception) {
      throw mappingFailure("serialize case sharing policies", exception);
    }
  }

  /** The Traeger's calendar policies (ADR-032): platform preset, Traeger override on top. */
  public CalendarPolicies getResolvedCalendarPolicies(Long tenantId) {
    CalendarPolicies parent = platformCalendar(platformControls.getControls());
    CalendarPolicies local =
        repository.findByTenantId(tenantId).map(this::deserializeCalendar).orElse(null);
    return resolveCalendar(parent, local);
  }

  public Map<Long, CalendarPolicies> getResolvedCalendarPolicies(Set<Long> tenantIds) {
    if (tenantIds.isEmpty()) {
      return Map.of();
    }
    CalendarPolicies parent = platformCalendar(platformControls.getControls());
    var unreadable = new LinkedHashSet<Long>();
    var localByTenant = deserializeBatch(tenantIds, unreadable, this::deserializeCalendar);
    Map<Long, CalendarPolicies> resolvedByTenant = new LinkedHashMap<>();
    tenantIds.stream()
        .filter(id -> !unreadable.contains(id))
        .forEach(
            tenantId ->
                resolvedByTenant.put(
                    tenantId, resolveCalendar(parent, localByTenant.get(tenantId))));
    return Map.copyOf(resolvedByTenant);
  }

  /** Batch reads keep healthy tenants without serving default permissions for corrupt rows. */
  private <T> Map<Long, T> deserializeBatch(
      Set<Long> tenantIds, Set<Long> unreadable, Function<TenantPermissionPolicyEntity, T> reader) {
    Map<Long, T> results = new LinkedHashMap<>();
    for (var entity : repository.findByTenantIdIn(tenantIds)) {
      try {
        results.put(entity.getTenantId(), reader.apply(entity));
      } catch (TenantSettingsUnavailableException invalid) {
        unreadable.add(entity.getTenantId());
      }
    }
    return results;
  }

  private InternalGroupChatPolicies platformInternalGroupChat(TenantAdminControls platform) {
    return InternalGroupChatPolicyRules.normalize(platform.getInternalGroupChat());
  }

  private InternalGroupChatPolicies resolveInternalGroupChat(
      InternalGroupChatPolicies parent, InternalGroupChatPolicies local) {
    ResolvedPolicyValue<InternalGroupChatRecipientScope> scope =
        PermissionPolicyResolver.resolveWithOrigin(
            toDomain(parent.getRecipientScope()),
            local == null ? null : toDomain(local.getRecipientScope()));
    return new InternalGroupChatPolicies()
        .recipientScope(
            new RecipientScopePermissionPolicy(
                    scope.value(), PermissionPolicyMode.valueOf(scope.mode().name()))
                .inherited(scope.inherited()));
  }

  private InternalGroupChatPolicies sanitizeInternalGroupChatOverrides(
      InternalGroupChatPolicies parent, InternalGroupChatPolicies local) {
    if (local == null) {
      return null;
    }
    PolicyValue<InternalGroupChatRecipientScope> parentScope = toDomain(parent.getRecipientScope());
    PolicyValue<InternalGroupChatRecipientScope> localScope = toDomain(local.getRecipientScope());
    if (localScope != null
        && parentScope.mode() == com.vi.tenantservice.api.policy.PermissionPolicyMode.ENFORCED) {
      if (!Objects.equals(parentScope, localScope)) {
        throw new TenantBadRequestException(
            "Cannot override enforced policy: internalGroupChat.recipientScope");
      }
      return new InternalGroupChatPolicies();
    }
    return new InternalGroupChatPolicies()
        .recipientScope(
            localScope == null
                ? null
                : new RecipientScopePermissionPolicy(
                    local.getRecipientScope().getValue(), local.getRecipientScope().getMode()));
  }

  private InternalGroupChatPolicies deserializeInternalGroupChat(
      TenantPermissionPolicyEntity entity) {
    String json = entity.getInternalGroupChatPolicies();
    if (json == null || json.isBlank()) {
      return null;
    }
    try {
      var stored = objectMapper.readValue(json, InternalGroupChatPolicies.class);
      if (stored == null
          || (stored.getRecipientScope() != null && toDomain(stored.getRecipientScope()) == null)) {
        throw new TenantSettingsUnavailableException();
      }
      return stored;
    } catch (JsonProcessingException exception) {
      throw new TenantSettingsUnavailableException();
    }
  }

  private String serializeInternalGroupChat(InternalGroupChatPolicies policies) {
    try {
      return objectMapper.writeValueAsString(policies);
    } catch (JsonProcessingException exception) {
      throw mappingFailure("serialize internal group chat policies", exception);
    }
  }

  private CalendarPolicies platformCalendar(TenantAdminControls platform) {
    return CalendarPolicyRules.normalize(platform.getCalendar());
  }

  private CalendarPolicies resolveCalendar(CalendarPolicies parent, CalendarPolicies local) {
    ResolvedPolicyValue<CalendarVisibilityScope> scope =
        PermissionPolicyResolver.resolveWithOrigin(
            toDomain(parent.getVisibilityScope()),
            local == null ? null : toDomain(local.getVisibilityScope()));
    return new CalendarPolicies()
        .visibilityScope(
            new CalendarVisibilityScopePolicy(
                    scope.value(), PermissionPolicyMode.valueOf(scope.mode().name()))
                .inherited(scope.inherited()))
        .showAskerUsernames(
            resolveBoolean(
                parent.getShowAskerUsernames(),
                local == null ? null : local.getShowAskerUsernames()));
  }

  /**
   * Each calendar policy is checked on its own: a value the platform requires (ENFORCED) cannot be
   * changed (400), an unchanged echo of it is discarded, anything else is kept as the override.
   */
  private CalendarPolicies sanitizeCalendarOverrides(
      CalendarPolicies parent, CalendarPolicies local) {
    if (local == null) {
      return null;
    }
    PolicyValue<CalendarVisibilityScope> localScope = toDomain(local.getVisibilityScope());
    PolicyValue<Boolean> localUsernames = toDomain(local.getShowAskerUsernames());
    return new CalendarPolicies()
        .visibilityScope(
            writableCalendarPolicy(
                    toDomain(parent.getVisibilityScope()), localScope, "calendar.visibilityScope")
                ? new CalendarVisibilityScopePolicy(
                    local.getVisibilityScope().getValue(), local.getVisibilityScope().getMode())
                : null)
        .showAskerUsernames(
            writableCalendarPolicy(
                    toDomain(parent.getShowAskerUsernames()),
                    localUsernames,
                    "calendar.showAskerUsernames")
                ? new BooleanPermissionPolicy(
                    local.getShowAskerUsernames().getValue(),
                    local.getShowAskerUsernames().getMode())
                : null);
  }

  /** Whether {@code local} is stored; throws when it tries to change a platform requirement. */
  private <T> boolean writableCalendarPolicy(
      PolicyValue<T> parent, PolicyValue<T> local, String field) {
    if (local == null) {
      return false;
    }
    if (parent.mode() == com.vi.tenantservice.api.policy.PermissionPolicyMode.ENFORCED) {
      if (!Objects.equals(parent, local)) {
        throw new TenantBadRequestException("Cannot override enforced policy: " + field);
      }
      return false;
    }
    return true;
  }

  private CalendarPolicies deserializeCalendar(TenantPermissionPolicyEntity entity) {
    String json = entity.getCalendarPolicies();
    if (json == null || json.isBlank()) {
      return null;
    }
    try {
      var stored = objectMapper.readValue(json, CalendarPolicies.class);
      if (stored == null
          || (stored.getVisibilityScope() != null && toDomain(stored.getVisibilityScope()) == null)
          || (stored.getShowAskerUsernames() != null
              && toDomain(stored.getShowAskerUsernames()) == null)) {
        throw new TenantSettingsUnavailableException();
      }
      return stored;
    } catch (JsonProcessingException exception) {
      throw new TenantSettingsUnavailableException();
    }
  }

  private String serializeCalendar(CalendarPolicies policies) {
    try {
      return objectMapper.writeValueAsString(policies);
    } catch (JsonProcessingException exception) {
      throw mappingFailure("serialize calendar policies", exception);
    }
  }

  private PolicyValue<CalendarVisibilityScope> toDomain(CalendarVisibilityScopePolicy policy) {
    return policy == null ? null : toDomain(policy.getMode(), policy.getValue());
  }

  private PolicyValue<InternalGroupChatRecipientScope> toDomain(
      RecipientScopePermissionPolicy policy) {
    return policy == null ? null : toDomain(policy.getMode(), policy.getValue());
  }

  private Map<String, PolicyValue<Boolean>> toDomain(
      Map<String, BooleanPermissionPolicy> policies) {
    if (policies == null) {
      return Map.of();
    }
    Map<String, PolicyValue<Boolean>> result = new LinkedHashMap<>();
    policies.forEach(
        (feature, policy) -> {
          if (RETIRED_LIVE_CHAT_COLLECTION.equals(feature)) return;
          assertKnownFeature(feature);
          result.put(
              feature,
              new PolicyValue<>(
                  policy.getValue(),
                  com.vi.tenantservice.api.policy.PermissionPolicyMode.valueOf(
                      policy.getMode().name())));
        });
    return Map.copyOf(result);
  }

  private Map<String, PolicyValue<Boolean>> deserialize(TenantPermissionPolicyEntity entity) {
    try {
      var stored =
          objectMapper.readValue(
              entity.getPolicies(), new TypeReference<Map<String, PolicyValue<Boolean>>>() {});
      if (stored == null) throw new TenantSettingsUnavailableException();
      var policies = withoutRetiredPolicy(stored);
      if (policies.containsValue(null)) throw new TenantSettingsUnavailableException();
      return policies;
    } catch (JsonProcessingException | IllegalArgumentException exception) {
      throw new TenantSettingsUnavailableException();
    }
  }

  private static Map<String, PolicyValue<Boolean>> withoutRetiredPolicy(
      Map<String, PolicyValue<Boolean>> policies) {
    if (!policies.containsKey(RETIRED_LIVE_CHAT_COLLECTION)) return policies;
    var current = new LinkedHashMap<>(policies);
    current.remove(RETIRED_LIVE_CHAT_COLLECTION);
    return current;
  }

  private String serialize(Map<String, PolicyValue<Boolean>> policies) {
    try {
      return objectMapper.writeValueAsString(policies);
    } catch (JsonProcessingException exception) {
      throw mappingFailure("serialize permission policies", exception);
    }
  }

  private CaseHandoverPolicies deserializeCaseHandover(String policies) {
    try {
      return objectMapper.readValue(policies, CaseHandoverPolicies.class);
    } catch (JsonProcessingException exception) {
      throw mappingFailure("deserialize Case Handover policies", exception);
    }
  }

  /** Only submitted reasons change. A reason with no local fields follows the platform again. */
  private String mergeCaseHandover(
      String stored, CaseHandoverPolicies parent, CaseHandoverPolicies overrides) {
    Map<String, CaseHandoverReasonPolicy> merged = new LinkedHashMap<>();
    if (stored != null && !stored.isBlank()) {
      merged.putAll(deserializeCaseHandover(stored).getReasons());
    }
    overrides
        .getReasons()
        .forEach(
            (code, written) -> {
              var platform = parent.getReasons().get(code);
              if (written.getClientConsent() == null
                  || written.getClientConsent().getSilent() == null
                  || written.getExplanationLevel() == null) {
                CaseHandoverPolicyRules.preserveLegacyFields(
                    resolveReason(platform, merged.get(code)), written);
              }
              var reason = sanitizeReason(code, platform, written);
              preserveMaskedSettings(platform, merged.get(code), reason);
              CaseHandoverPolicyRules.validateSilentApproval(resolveReason(platform, reason));
              if (reason.equals(new CaseHandoverReasonPolicy().code(reason.getCode()))) {
                merged.remove(code);
              } else {
                merged.put(code, reason);
              }
            });
    try {
      return merged.isEmpty()
          ? null
          : HANDOVER_WRITER.writeValueAsString(new CaseHandoverPolicies(merged));
    } catch (JsonProcessingException exception) {
      throw mappingFailure("serialize Case Handover policies", exception);
    }
  }

  private IllegalStateException mappingFailure(
      String operation, JsonProcessingException exception) {
    return new IllegalStateException("Could not " + operation, exception);
  }

  private Map<String, PolicyValue<Boolean>> sanitizeBooleanOverrides(
      Map<String, PolicyValue<Boolean>> inherited, Map<String, PolicyValue<Boolean>> overrides) {
    Map<String, PolicyValue<Boolean>> writable = new LinkedHashMap<>();
    overrides.forEach(
        (feature, local) -> {
          PolicyValue<Boolean> parent = inherited.get(feature);
          if (parent == null
              || parent.mode() != com.vi.tenantservice.api.policy.PermissionPolicyMode.ENFORCED) {
            writable.put(feature, local);
          } else {
            assertEnforcedEcho(parent, local, feature);
          }
        });
    return Map.copyOf(writable);
  }

  // The provider edits a resolved reason. A platform requirement hides the old override
  // from that response, so a save of another field cannot reproduce it.
  private void preserveMaskedSettings(
      CaseHandoverReasonPolicy platform,
      CaseHandoverReasonPolicy previous,
      CaseHandoverReasonPolicy next) {
    var required = PermissionPolicyMode.ENFORCED;
    if (CaseHandoverPolicyRules.effectiveConsent(platform).getMode() == required
        || (next.getClientConsent() == null && masksSilentChoice(platform, previous))) {
      next.setClientConsent(previous == null ? null : previous.getClientConsent());
      next.setClientConsentRequired(previous == null ? null : previous.getClientConsentRequired());
      next.setApprovalRoles(previous == null ? null : previous.getApprovalRoles());
    }
    if (previous == null) return;
    // An inherited silent default temporarily hides local roles, just like a role lock.
    // Switching from an explicit local choice to inheritance is a deliberate reset.
    boolean stillInheritingSilence =
        Boolean.TRUE.equals(CaseHandoverPolicyRules.effectiveConsent(platform).getSilent())
            && CaseHandoverPolicyRules.effectiveConsent(previous) == null
            && next.getClientConsent() == null;
    if ((platform.getApprovalRoles().getMode() == required || stillInheritingSilence)
        && next.getApprovalRoles() == null) {
      next.setApprovalRoles(previous.getApprovalRoles());
    }
    if (platform.getLabels().getMode() == required) {
      next.setLabels(previous.getLabels());
    }
    if (platform.getEnabled().getMode() == required) {
      next.setEnabled(previous.getEnabled());
    }
    if (platform.getAccessAllowed().getMode() == required) {
      next.setAccessAllowed(previous.getAccessAllowed());
    }
    if (platform.getMaxAccessDurationMinutes() != null
        && platform.getMaxAccessDurationMinutes().getMode() == required) {
      next.setMaxAccessDurationMinutes(previous.getMaxAccessDurationMinutes());
    }
    if (platform.getClientNotificationTemplates().getMode() == required) {
      next.setClientNotificationTemplates(previous.getClientNotificationTemplates());
    }
    if (CaseHandoverPolicyRules.effectiveExplanationLevel(platform).getMode() == required) {
      next.setExplanationLevel(previous.getExplanationLevel());
    }
  }

  private boolean masksSilentChoice(
      CaseHandoverReasonPolicy parent, CaseHandoverReasonPolicy local) {
    var choice = CaseHandoverPolicyRules.effectiveConsent(local);
    return choice != null && Boolean.TRUE.equals(choice.getSilent()) && requiresApproval(parent);
  }

  private boolean requiresApproval(CaseHandoverReasonPolicy parent) {
    var roles = parent.getApprovalRoles();
    return roles != null
        && roles.getMode() == PermissionPolicyMode.ENFORCED
        && !roles.getValue().isEmpty();
  }

  private CaseHandoverReasonPolicy sanitizeReason(
      String code, CaseHandoverReasonPolicy parentReason, CaseHandoverReasonPolicy localReason) {
    ConsentPermissionPolicy consent =
        sanitizePolicy(
            CaseHandoverPolicyRules.effectiveConsent(parentReason),
            CaseHandoverPolicyRules.effectiveConsent(localReason),
            code + ".clientConsent");
    if (consent != null
        && Boolean.TRUE.equals(consent.getSilent())
        && requiresApproval(parentReason)) {
      throw new TenantBadRequestException("Silent Case Handover cannot override required approval");
    }
    var approvalRoles =
        sanitizePolicy(
            parentReason.getApprovalRoles(),
            localReason.getApprovalRoles(),
            code + ".approvalRoles");
    // A provider can pin silent while the empty approval list still comes from above.
    // Keep that pair intact if the platform later suggests a client approval.
    if (consent != null
        && Boolean.TRUE.equals(consent.getSilent())
        && approvalRoles == null
        && parentReason.getApprovalRoles().getValue().isEmpty()) {
      approvalRoles =
          new StringListPermissionPolicy(Set.of(), PermissionPolicyMode.SUGGESTED).inherited(false);
    }
    return new CaseHandoverReasonPolicy(
            localReason.getCode(),
            sanitizePolicy(parentReason.getLabels(), localReason.getLabels(), code + ".labels"),
            sanitizePolicy(parentReason.getEnabled(), localReason.getEnabled(), code + ".enabled"),
            sanitizePolicy(
                parentReason.getAccessAllowed(),
                localReason.getAccessAllowed(),
                code + ".accessAllowed"),
            CaseHandoverPolicyRules.legacyConsentMirror(consent),
            approvalRoles,
            sanitizePolicy(
                parentReason.getClientNotificationTemplates(),
                CaseHandoverPolicyDefaults.currentTemplates(
                    code, localReason.getClientNotificationTemplates()),
                code + ".clientNotificationTemplates"))
        .clientConsent(consent)
        .maxAccessDurationMinutes(
            sanitizePolicy(
                parentReason.getMaxAccessDurationMinutes(),
                localReason.getMaxAccessDurationMinutes(),
                code + ".maxAccessDurationMinutes"))
        .explanationLevel(
            sanitizePolicy(
                CaseHandoverPolicyRules.effectiveExplanationLevel(parentReason),
                localReason.getExplanationLevel(),
                code + ".explanationLevel"));
  }

  private BooleanPermissionPolicy sanitizePolicy(
      BooleanPermissionPolicy parent, BooleanPermissionPolicy local, String field) {
    return sanitizePolicy(
        parent, local, field, this::toDomain, BooleanPermissionPolicy::getInherited);
  }

  private IntegerPermissionPolicy sanitizePolicy(
      IntegerPermissionPolicy parent, IntegerPermissionPolicy local, String field) {
    return sanitizePolicy(
        parent, local, field, this::toDomain, IntegerPermissionPolicy::getInherited);
  }

  private ConsentPermissionPolicy sanitizePolicy(
      ConsentPermissionPolicy parent, ConsentPermissionPolicy local, String field) {
    return sanitizePolicy(
        parent, local, field, this::toDomain, ConsentPermissionPolicy::getInherited);
  }

  private ExplanationLevelPermissionPolicy sanitizePolicy(
      ExplanationLevelPermissionPolicy parent,
      ExplanationLevelPermissionPolicy local,
      String field) {
    return sanitizePolicy(
        parent, local, field, this::toDomain, ExplanationLevelPermissionPolicy::getInherited);
  }

  private StringListPermissionPolicy sanitizePolicy(
      StringListPermissionPolicy parent, StringListPermissionPolicy local, String field) {
    return sanitizePolicy(
        parent, local, field, this::toDomain, StringListPermissionPolicy::getInherited);
  }

  private MultilingualTextPermissionPolicy sanitizePolicy(
      MultilingualTextPermissionPolicy parent,
      MultilingualTextPermissionPolicy local,
      String field) {
    return sanitizePolicy(
        parent, local, field, this::toDomain, MultilingualTextPermissionPolicy::getInherited);
  }

  private <T, P> P sanitizePolicy(
      P parent,
      P local,
      String field,
      Function<P, PolicyValue<T>> converter,
      Function<P, Boolean> inherited) {
    if (local == null) {
      return null;
    }
    PolicyValue<T> parentPolicy = converter.apply(parent);
    if (parentPolicy == null) {
      // No platform value, e.g. a takeover reason without a duration: a local one never applies.
      return null;
    }
    PolicyValue<T> written = converter.apply(local);
    if (parentPolicy.mode() == com.vi.tenantservice.api.policy.PermissionPolicyMode.ENFORCED) {
      if (!parentPolicy.equals(written)) {
        throw new TenantBadRequestException("Cannot override enforced policy: " + field);
      }
      return null;
    }
    // A GET echo must keep following the platform. Explicit false pins even the same value.
    Boolean inherit = inherited.apply(local);
    return Boolean.TRUE.equals(inherit) || (inherit == null && parentPolicy.equals(written))
        ? null
        : local;
  }

  private <T> void assertEnforcedEcho(PolicyValue<T> parent, PolicyValue<T> local, String field) {
    if (!Objects.equals(parent, local)) {
      throw new IllegalArgumentException("Cannot override enforced policy: " + field);
    }
  }

  private CaseHandoverReasonPolicy resolveReason(
      CaseHandoverReasonPolicy parent, CaseHandoverReasonPolicy local) {
    var parentConsent = CaseHandoverPolicyRules.effectiveConsent(parent);
    var localConsent = CaseHandoverPolicyRules.effectiveConsent(local);
    // A later platform approval requirement must also mask an older silent override.
    if (masksSilentChoice(parent, local)) {
      localConsent = null;
    }
    var consent = resolveConsent(parentConsent, localConsent);
    boolean usePlatformRoles =
        local == null
            || (Boolean.TRUE.equals(consent.getInherited())
                && (consent.getMode() == PermissionPolicyMode.ENFORCED
                    || Boolean.TRUE.equals(consent.getSilent())));
    return new CaseHandoverReasonPolicy(
            parent.getCode(),
            resolveMultilingual(parent.getLabels(), local == null ? null : local.getLabels()),
            resolveBoolean(parent.getEnabled(), local == null ? null : local.getEnabled()),
            resolveBoolean(
                parent.getAccessAllowed(), local == null ? null : local.getAccessAllowed()),
            CaseHandoverPolicyRules.legacyConsentMirror(consent),
            resolveStringList(
                parent.getApprovalRoles(), usePlatformRoles ? null : local.getApprovalRoles()),
            CaseHandoverPolicyDefaults.currentTemplates(
                parent.getCode().getValue(),
                resolveMultilingual(
                    parent.getClientNotificationTemplates(),
                    local == null ? null : local.getClientNotificationTemplates())))
        .clientConsent(consent)
        .maxAccessDurationMinutes(
            parent.getMaxAccessDurationMinutes() == null
                ? null
                : resolveInteger(
                    parent.getMaxAccessDurationMinutes(),
                    local == null ? null : local.getMaxAccessDurationMinutes()))
        .explanationLevel(
            resolveExplanationLevel(
                CaseHandoverPolicyRules.effectiveExplanationLevel(parent),
                local == null ? null : local.getExplanationLevel()));
  }

  private ExplanationLevelPermissionPolicy resolveExplanationLevel(
      ExplanationLevelPermissionPolicy parent, ExplanationLevelPermissionPolicy local) {
    ResolvedPolicyValue<CaseHandoverExplanationLevel> resolved =
        PermissionPolicyResolver.resolveWithOrigin(toDomain(parent), toDomain(local));
    return new ExplanationLevelPermissionPolicy(
            resolved.value(), PermissionPolicyMode.valueOf(resolved.mode().name()))
        .inherited(resolved.inherited());
  }

  private BooleanPermissionPolicy resolveBoolean(
      BooleanPermissionPolicy parent, BooleanPermissionPolicy local) {
    ResolvedPolicyValue<Boolean> resolved =
        PermissionPolicyResolver.resolveWithOrigin(toDomain(parent), toDomain(local));
    return new BooleanPermissionPolicy(
            resolved.value(), PermissionPolicyMode.valueOf(resolved.mode().name()))
        .inherited(resolved.inherited());
  }

  private ConsentPermissionPolicy resolveConsent(
      ConsentPermissionPolicy parent, ConsentPermissionPolicy local) {
    ResolvedPolicyValue<ConsentChoice> resolved =
        PermissionPolicyResolver.resolveWithOrigin(toDomain(parent), toDomain(local));
    return new ConsentPermissionPolicy(
            resolved.value().value(), PermissionPolicyMode.valueOf(resolved.mode().name()))
        .silent(resolved.value().silent())
        .inherited(resolved.inherited());
  }

  private IntegerPermissionPolicy resolveInteger(
      IntegerPermissionPolicy parent, IntegerPermissionPolicy local) {
    ResolvedPolicyValue<Integer> resolved =
        PermissionPolicyResolver.resolveWithOrigin(toDomain(parent), toDomain(local));
    return new IntegerPermissionPolicy(
            resolved.value(), PermissionPolicyMode.valueOf(resolved.mode().name()))
        .inherited(resolved.inherited());
  }

  private StringListPermissionPolicy resolveStringList(
      StringListPermissionPolicy parent, StringListPermissionPolicy local) {
    ResolvedPolicyValue<Set<String>> resolved =
        PermissionPolicyResolver.resolveWithOrigin(toDomain(parent), toDomain(local));
    return new StringListPermissionPolicy(
            resolved.value(), PermissionPolicyMode.valueOf(resolved.mode().name()))
        .inherited(resolved.inherited());
  }

  private MultilingualTextPermissionPolicy resolveMultilingual(
      MultilingualTextPermissionPolicy parent, MultilingualTextPermissionPolicy local) {
    ResolvedPolicyValue<Map<String, String>> resolved =
        PermissionPolicyResolver.resolveWithOrigin(toDomain(parent), toDomain(local));
    return new MultilingualTextPermissionPolicy(
            resolved.value(), PermissionPolicyMode.valueOf(resolved.mode().name()))
        .inherited(resolved.inherited());
  }

  private <T> PolicyValue<T> toDomain(
      com.vi.tenantservice.api.model.PermissionPolicyMode mode, T value) {
    return value == null || mode == null
        ? null
        : new PolicyValue<>(
            value, com.vi.tenantservice.api.policy.PermissionPolicyMode.valueOf(mode.name()));
  }

  private PolicyValue<Boolean> toDomain(BooleanPermissionPolicy policy) {
    return policy == null ? null : toDomain(policy.getMode(), policy.getValue());
  }

  private record ConsentChoice(CaseHandoverConsentValue value, boolean silent) {}

  private PolicyValue<ConsentChoice> toDomain(ConsentPermissionPolicy policy) {
    return policy == null
        ? null
        : toDomain(
            policy.getMode(),
            new ConsentChoice(policy.getValue(), Boolean.TRUE.equals(policy.getSilent())));
  }

  private PolicyValue<CaseHandoverExplanationLevel> toDomain(
      ExplanationLevelPermissionPolicy policy) {
    return policy == null ? null : toDomain(policy.getMode(), policy.getValue());
  }

  private PolicyValue<Integer> toDomain(IntegerPermissionPolicy policy) {
    return policy == null ? null : toDomain(policy.getMode(), policy.getValue());
  }

  private PolicyValue<Set<String>> toDomain(StringListPermissionPolicy policy) {
    return policy == null ? null : toDomain(policy.getMode(), policy.getValue());
  }

  private PolicyValue<Map<String, String>> toDomain(MultilingualTextPermissionPolicy policy) {
    return policy == null ? null : toDomain(policy.getMode(), policy.getValue());
  }

  private void assertKnownFeature(String feature) {
    if (PermissionFeature.byApiKey(feature).isEmpty()) {
      throw new IllegalArgumentException("Unknown permission feature: " + feature);
    }
  }
}
