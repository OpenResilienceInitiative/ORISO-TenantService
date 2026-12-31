package com.vi.tenantservice.api.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import com.fasterxml.jackson.databind.RuntimeJsonMappingException;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.vi.tenantservice.api.converter.TenantConverter;
import com.vi.tenantservice.api.exception.SettingsUpdateConflictException;
import com.vi.tenantservice.api.model.AccountInactivitySettings;
import com.vi.tenantservice.api.model.CaseSharingPolicies;
import com.vi.tenantservice.api.model.ChatRecoveryMode;
import com.vi.tenantservice.api.model.ChatRecoverySettings;
import com.vi.tenantservice.api.model.MultilingualTenantDTO;
import com.vi.tenantservice.api.model.SessionPolicy;
import com.vi.tenantservice.api.model.SessionPolicyChange;
import com.vi.tenantservice.api.model.SessionPolicyChangeEntity;
import com.vi.tenantservice.api.model.SessionPolicySettings;
import com.vi.tenantservice.api.model.Settings;
import com.vi.tenantservice.api.model.TenantAdminControls;
import com.vi.tenantservice.api.model.TenantAdminControlsEntity;
import com.vi.tenantservice.api.model.TenantAdminControlsSettings;
import com.vi.tenantservice.api.model.TenantDTO;
import com.vi.tenantservice.api.policy.CalendarPolicyRules;
import com.vi.tenantservice.api.policy.CaseHandoverPolicyDefaults;
import com.vi.tenantservice.api.policy.CaseHandoverPolicyRules;
import com.vi.tenantservice.api.policy.CaseSharingPolicyRules;
import com.vi.tenantservice.api.policy.InternalGroupChatPolicyRules;
import com.vi.tenantservice.api.policy.LegacyPermissionPolicyMapper;
import com.vi.tenantservice.api.policy.LenientPolicyValueMapDeserializer;
import com.vi.tenantservice.api.policy.PermissionFeature;
import com.vi.tenantservice.api.policy.PolicyValue;
import com.vi.tenantservice.api.policy.SessionPolicyRules;
import com.vi.tenantservice.api.repository.SessionPolicyChangeRepository;
import com.vi.tenantservice.api.repository.TenantAdminControlsRepository;
import com.vi.tenantservice.api.service.translation.TranslationApiKeyEncryptionService;
import com.vi.tenantservice.api.service.translation.TranslationErrorCode;
import com.vi.tenantservice.api.service.translation.TranslationException;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Slf4j
@Service
@RequiredArgsConstructor
public class TenantAdminControlsService {

  /**
   * Lenient at every depth, not only at the top level. {@code TenantAdminControlsSettings} carries
   * {@code @JsonIgnoreProperties(ignoreUnknown = true)}, but the objects nested inside it do not -
   * so a key a newer build wrote inside, say, {@code allowedPermissionToggles} still threw and
   * turned into HTTP 500 on every session bootstrap, exactly like the top-level field did on
   * 2026-08-18. The write path is unaffected: this flag only governs deserialization.
   */
  private static final ObjectMapper OBJECT_MAPPER =
      new ObjectMapper().disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);

  private static final ObjectReader STORED_TREE_READER =
      new ObjectMapper().reader().with(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS);

  /** The Admin change log shows at most this many lines, newest first. */
  static final int SESSION_POLICY_HISTORY_LIMIT = 500;

  private final @NonNull TenantAdminControlsRepository tenantAdminControlsRepository;
  private final @NonNull SessionPolicyChangeRepository sessionPolicyChangeRepository;
  private final @NonNull TenantConverter tenantConverter;
  private final @NonNull TranslationApiKeyEncryptionService translationApiKeyEncryptionService;

  public TenantAdminControls getControls() {
    return tenantConverter.toTenantAdminControls(getControlsSettings());
  }

  @Transactional
  public TenantAdminControls updateControls(TenantAdminControls tenantAdminControls) {
    Optional<TenantAdminControlsEntity> existingEntity = findExistingControls();
    TenantAdminControlsSettings controlsSettings =
        tenantConverter.toTenantAdminControlsSettings(tenantAdminControls);
    TenantAdminControlsSettings existingSettings =
        existingEntity
            .map(entity -> parseControlsSettings(entity.getControls()))
            .orElseGet(this::createDefaultControlsSettings);
    // before the explicit keys are computed: a page opened before the default changed sends the old
    // "on" for the AI image check, and that is no decision
    resetUndecidedMediaAiScanFamily(controlsSettings);
    keepMediaAiScanChatTypesFromStaleSave(existingSettings, controlsSettings);
    if (existingSettings != null) {
      controlsSettings.setExplicitPermissionPolicyKeys(
          explicitPolicyKeys(existingSettings, controlsSettings.getPermissionPolicies()));
      if (controlsSettings.getPermissionPolicies() == null
          || controlsSettings.getPermissionPolicies().isEmpty()) {
        controlsSettings.setPermissionPolicies(existingSettings.getPermissionPolicies());
      }
      if (controlsSettings.getCaseHandoverPolicies() == null) {
        controlsSettings.setCaseHandoverPolicies(existingSettings.getCaseHandoverPolicies());
      }
      if (controlsSettings.getInternalGroupChat() == null) {
        controlsSettings.setInternalGroupChat(existingSettings.getInternalGroupChat());
      }
      if (controlsSettings.getCalendar() == null) {
        controlsSettings.setCalendar(existingSettings.getCalendar());
      }
      if (controlsSettings.getCaseSharing() == null) {
        controlsSettings.setCaseSharing(
            caseSharingFromLegacyWrite(existingSettings, controlsSettings.getPermissionPolicies()));
      }
      // the DTO never carries the translation API keys - carry the stored values over verbatim,
      // still encrypted, so this path never decrypts and re-encrypts them for nothing
      controlsSettings.setTranslationApiKeys(existingSettings.getTranslationApiKeys());
      // unreadable stored policy entries ride along until their feature is saved (#386)
      controlsSettings.setUnreadablePermissionPolicies(
          existingSettings.getUnreadablePermissionPolicies());
      // Only versioned subresources can change account creation defaults.
      controlsSettings.setChatRecoverySettings(existingSettings.getChatRecoverySettings());
      controlsSettings.setAccountInactivitySettings(
          existingSettings.getAccountInactivitySettings());
      // Only the session-policy subresource may change it, so every change reaches the audit log.
      controlsSettings.setSessionPolicySettings(existingSettings.getSessionPolicySettings());
    }
    hydrateCanonicalPolicies(controlsSettings);
    saveControlsSettings(
        controlsSettings, existingEntity.orElseGet(TenantAdminControlsEntity::new));
    return tenantConverter.toTenantAdminControls(controlsSettings);
  }

  public AccountInactivitySettings getAccountInactivitySettings() {
    return inactivitySettings(getControlsSettings());
  }

  @Transactional
  public AccountInactivitySettings updateAccountInactivitySettings(
      AccountInactivitySettings request) {
    Optional<TenantAdminControlsEntity> existing = findExistingControls();
    TenantAdminControlsSettings settings =
        existing
            .map(entity -> parseControlsSettings(entity.getControls()))
            .orElseGet(this::createDefaultControlsSettings);
    AccountInactivitySettings current = inactivitySettings(settings);
    if (!current.getRevision().equals(request.getRevision())) {
      throw new SettingsUpdateConflictException(current.getRevision(), request.getRevision());
    }
    AccountInactivitySettings updated =
        new AccountInactivitySettings(
            request.getAskerMonths(),
            request.getConsultantMonths(),
            request.getOtherMonths(),
            Math.addExact(current.getRevision(), 1L));
    settings.setAccountInactivitySettings(updated);
    saveControlsSettings(settings, existing.orElseGet(TenantAdminControlsEntity::new));
    return updated;
  }

  public SessionPolicySettings getSessionPolicySettings() {
    return SessionPolicyRules.withDefaults(getControlsSettings().getSessionPolicySettings());
  }

  /**
   * Saves the session policy and writes one audit line per value that changed, in the same
   * transaction (ORISO-TenantService#400). A save that changes nothing keeps the revision and
   * writes no line.
   *
   * @param changedByName username of the platform admin, shown in the Admin change log
   * @param changedById stable user id of the platform admin, kept for audits
   */
  @Transactional
  public SessionPolicySettings updateSessionPolicySettings(
      SessionPolicySettings request, String changedByName, String changedById) {
    SessionPolicyRules.validate(request);
    Optional<TenantAdminControlsEntity> existing = findExistingControls();
    TenantAdminControlsSettings settings =
        existing
            .map(entity -> parseControlsSettings(entity.getControls()))
            .orElseGet(this::createDefaultControlsSettings);
    SessionPolicySettings current =
        SessionPolicyRules.withDefaults(settings.getSessionPolicySettings());
    if (!current.getRevision().equals(request.getRevision())) {
      throw new SettingsUpdateConflictException(current.getRevision(), request.getRevision());
    }
    LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC).truncatedTo(ChronoUnit.MILLIS);
    List<SessionPolicyChangeEntity> changes = new java.util.ArrayList<>();
    collectChanges(SessionPolicyRules.ASKER, current.getAsker(), request.getAsker(), changes);
    collectChanges(
        SessionPolicyRules.CONSULTANT, current.getConsultant(), request.getConsultant(), changes);
    if (changes.isEmpty()) {
      return current;
    }
    SessionPolicySettings updated =
        new SessionPolicySettings(
            copy(request.getAsker()),
            copy(request.getConsultant()),
            Math.addExact(current.getRevision(), 1L));
    settings.setSessionPolicySettings(updated);
    saveControlsSettings(
        settings, existing.orElseGet(TenantAdminControlsEntity::new), WRITES_SESSION_POLICY);
    changes.forEach(
        change -> {
          // Never let an admin's change read as a system line (null name) in the log.
          change.setChangedByName(changedByName != null ? changedByName : changedById);
          change.setChangedById(changedById);
          change.setEffectiveFrom(now);
        });
    sessionPolicyChangeRepository.saveAll(changes);
    return updated;
  }

  /**
   * The audit log, newest first; the lines of one save in form order. Capped at the newest {@value
   * #SESSION_POLICY_HISTORY_LIMIT} lines. A line this build cannot read (a user type or setting
   * from a newer build) is skipped with a warning instead of failing the whole log.
   */
  public List<SessionPolicyChange> getSessionPolicyHistory() {
    return sessionPolicyChangeRepository.findTop500ByOrderByEffectiveFromDescIdAsc().stream()
        .map(TenantAdminControlsService::toSessionPolicyChange)
        .flatMap(Optional::stream)
        .toList();
  }

  private static void collectChanges(
      String userType,
      SessionPolicy current,
      SessionPolicy requested,
      List<SessionPolicyChangeEntity> changes) {
    Map<String, String> before = SessionPolicyRules.auditValues(current);
    SessionPolicyRules.auditValues(requested)
        .forEach(
            (setting, newValue) -> {
              String oldValue = before.get(setting);
              if (!newValue.equals(oldValue)) {
                changes.add(
                    SessionPolicyChangeEntity.builder()
                        .userType(userType)
                        .setting(setting)
                        .oldValue(oldValue)
                        .newValue(newValue)
                        .build());
              }
            });
  }

  private static SessionPolicy copy(SessionPolicy policy) {
    return new SessionPolicy(
        policy.getInactivityMinutes(),
        policy.getStaySignedInEnabled(),
        policy.getStaySignedInMaxDays());
  }

  private static Optional<SessionPolicyChange> toSessionPolicyChange(
      SessionPolicyChangeEntity entity) {
    SessionPolicyChange.UserTypeEnum userType;
    SessionPolicyChange.SettingEnum setting;
    try {
      userType = SessionPolicyChange.UserTypeEnum.fromValue(entity.getUserType());
      setting = SessionPolicyChange.SettingEnum.fromValue(entity.getSetting());
    } catch (IllegalArgumentException unknown) {
      log.warn(
          "Skipped session policy log line {} with a user type or setting this build does not know",
          entity.getId());
      return Optional.empty();
    }
    return Optional.of(
        new SessionPolicyChange(
                userType,
                setting,
                entity.getNewValue(),
                entity.getEffectiveFrom().toInstant(ZoneOffset.UTC).toString())
            .oldValue(entity.getOldValue())
            .changedByName(entity.getChangedByName()));
  }

  private AccountInactivitySettings inactivitySettings(TenantAdminControlsSettings settings) {
    AccountInactivitySettings stored =
        settings == null ? null : settings.getAccountInactivitySettings();
    return new AccountInactivitySettings(
        stored == null || stored.getAskerMonths() == null ? 24 : stored.getAskerMonths(),
        stored == null || stored.getConsultantMonths() == null ? 24 : stored.getConsultantMonths(),
        stored == null || stored.getOtherMonths() == null ? 24 : stored.getOtherMonths(),
        stored == null || stored.getRevision() == null ? 0L : stored.getRevision());
  }

  /**
   * #251 — the platform admin's preset for new Träger: only the policies the admin set explicitly
   * (see {@link TenantAdminControlsSettings#getExplicitPermissionPolicyKeys()}). A group chat
   * format whose own policy was never set follows an explicit {@code featureGroupChatV2Enabled}
   * policy (#250 transition).
   */
  public Map<String, PolicyValue<Boolean>> getExplicitPlatformPolicies() {
    TenantAdminControlsSettings settings = getControlsSettings();
    Set<String> explicitKeys =
        settings.getExplicitPermissionPolicyKeys() == null
            ? Set.of()
            : settings.getExplicitPermissionPolicyKeys();
    Map<String, PolicyValue<Boolean>> policies =
        settings.getPermissionPolicies() == null ? Map.of() : settings.getPermissionPolicies();
    Map<String, PolicyValue<Boolean>> explicit = new LinkedHashMap<>();
    for (PermissionFeature feature : PermissionFeature.values()) {
      boolean ownExplicit = explicitKeys.contains(feature.apiKey());
      PermissionFeature fallback = feature.transitionFallback().orElse(null);
      boolean fallbackExplicit =
          !ownExplicit && fallback != null && explicitKeys.contains(fallback.apiKey());
      PolicyValue<Boolean> policy =
          ownExplicit
              ? policies.get(feature.apiKey())
              : fallbackExplicit ? policies.get(fallback.apiKey()) : null;
      if (policy != null) {
        explicit.put(feature.apiKey(), policy);
      }
    }
    return Map.copyOf(explicit);
  }

  /**
   * A requested policy counts as explicitly set when it differs from what the platform currently
   * serves for that key (value or mode). Keys marked earlier stay marked.
   */
  private static Set<String> explicitPolicyKeys(
      TenantAdminControlsSettings existing, Map<String, PolicyValue<Boolean>> requested) {
    Set<String> keys = new LinkedHashSet<>();
    if (existing.getExplicitPermissionPolicyKeys() != null) {
      keys.addAll(existing.getExplicitPermissionPolicyKeys());
    }
    if (requested == null) {
      return keys;
    }
    Map<String, PolicyValue<Boolean>> served =
        existing.getPermissionPolicies() == null ? Map.of() : existing.getPermissionPolicies();
    requested.forEach(
        (key, policy) -> {
          if (policy != null && !policy.equals(served.get(key))) {
            keys.add(key);
          }
        });
    return keys;
  }

  public ChatRecoverySettings getChatRecoverySettings() {
    return recoverySettings(getControlsSettings());
  }

  @Transactional
  public ChatRecoverySettings updateChatRecoverySettings(ChatRecoverySettings request) {
    if (request == null
        || request.getAsker() == null
        || request.getConsultant() == null
        || request.getRevision() == null
        || request.getRevision() < 0) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, "Both recovery modes and a nonnegative revision are required");
    }
    Optional<TenantAdminControlsEntity> existing = findExistingControls();
    TenantAdminControlsSettings settings =
        existing
            .map(entity -> parseControlsSettings(entity.getControls()))
            .orElseGet(this::createDefaultControlsSettings);
    ChatRecoverySettings current = recoverySettings(settings);
    if (!current.getRevision().equals(request.getRevision())) {
      throw new SettingsUpdateConflictException(current.getRevision(), request.getRevision());
    }
    if (current.getAsker() == request.getAsker()
        && current.getConsultant() == request.getConsultant()) {
      return current;
    }
    ChatRecoverySettings updated =
        new ChatRecoverySettings(
            request.getAsker(), request.getConsultant(), Math.addExact(current.getRevision(), 1L));
    settings.setChatRecoverySettings(updated);
    saveControlsSettings(settings, existing.orElseGet(TenantAdminControlsEntity::new));
    return updated;
  }

  private ChatRecoverySettings recoverySettings(TenantAdminControlsSettings settings) {
    ChatRecoverySettings stored = settings == null ? null : settings.getChatRecoverySettings();
    return new ChatRecoverySettings(
        stored == null || stored.getAsker() == null
            ? ChatRecoveryMode.LOGIN_PASSWORD
            : stored.getAsker(),
        stored == null || stored.getConsultant() == null
            ? ChatRecoveryMode.LOGIN_PASSWORD
            : stored.getConsultant(),
        stored == null || stored.getRevision() == null ? 0L : stored.getRevision());
  }

  /**
   * Usable machine-translation provider API keys (provider id -> key) from the platform-global
   * admin controls, decrypted for use. Internal use only - admin endpoints must expose keys masked.
   *
   * <p>Values stored before the keys were encrypted carry no {@code ENC:} prefix and are returned
   * unchanged, so a row that the startup migration has not reached yet still works.
   */
  public Map<String, String> getTranslationApiKeys() {
    TenantAdminControlsSettings controlsSettings = getControlsSettings();
    if (controlsSettings == null || controlsSettings.getTranslationApiKeys() == null) {
      return Map.of();
    }
    Map<String, String> decrypted = new HashMap<>();
    controlsSettings
        .getTranslationApiKeys()
        .forEach(
            (provider, storedValue) ->
                decrypted.put(provider, translationApiKeyEncryptionService.decrypt(storedValue)));
    return decrypted;
  }

  /**
   * Stores the machine-translation API key for a provider in the platform-global controls,
   * encrypted at rest. The masked read path is unaffected: {@link #getTranslationApiKeys()}
   * decrypts, and the callers mask what they return.
   */
  @Transactional
  public void setTranslationApiKey(String provider, String apiKey) {
    // Without a secret the cipher is a pass-through and the key would land in the database as plain
    // text. Refuse before reading or writing anything (#346).
    if (!translationApiKeyEncryptionService.isEnabled()) {
      throw new TranslationException(
          TranslationErrorCode.TRANSLATION_ENCRYPTION_NOT_CONFIGURED,
          provider,
          "Translation API keys cannot be saved: no encryption secret is configured on the server");
    }
    Optional<TenantAdminControlsEntity> existingEntity = findExistingControls();
    TenantAdminControlsSettings controlsSettings =
        existingEntity
            .map(entity -> parseControlsSettings(entity.getControls()))
            .orElseGet(this::createDefaultControlsSettings);
    Map<String, String> keys = new HashMap<>();
    if (controlsSettings.getTranslationApiKeys() != null) {
      keys.putAll(controlsSettings.getTranslationApiKeys());
    }
    keys.put(provider, translationApiKeyEncryptionService.encryptNewApiKey(apiKey));
    controlsSettings.setTranslationApiKeys(keys);
    saveControlsSettings(
        controlsSettings, existingEntity.orElseGet(TenantAdminControlsEntity::new));
  }

  public void stripTenantAdminControlsFromTenantDto(MultilingualTenantDTO tenantDTO) {
    if (tenantDTO == null || tenantDTO.getSettings() == null) {
      return;
    }
    tenantDTO.getSettings().setTenantAdminControls(null);
  }

  public void enrichTenantDtoWithTenantAdminControls(MultilingualTenantDTO tenantDTO) {
    if (tenantDTO == null) {
      return;
    }
    tenantDTO.setSettings(enrichSettingsWithTenantAdminControls(tenantDTO.getSettings()));
  }

  public void enrichTenantDtoWithTenantAdminControls(TenantDTO tenantDTO) {
    if (tenantDTO == null) {
      return;
    }
    tenantDTO.setSettings(enrichSettingsWithTenantAdminControls(tenantDTO.getSettings()));
  }

  private Settings enrichSettingsWithTenantAdminControls(Settings settings) {
    Settings enrichedSettings = settings != null ? settings : new Settings();
    enrichedSettings.setTenantAdminControls(getControls());
    return enrichedSettings;
  }

  private TenantAdminControlsSettings getControlsSettings() {
    return findExistingControls()
        .map(entity -> parseControlsSettings(entity.getControls()))
        .orElseGet(this::createDefaultControlsSettings);
  }

  /**
   * Writes the settings back into the stored blob <b>without dropping fields this build does not
   * know</b>.
   *
   * <p>{@link TenantAdminControlsSettings} ignores unknown fields on purpose (see its javadoc):
   * reading leniently is what keeps a rollback from turning into HTTP 500 on every session
   * bootstrap. Serializing that narrower type back over the column is the same version skew from
   * the other side - every key a newer build wrote would be silently deleted by the next ordinary
   * admin save. So the stored document is edited as a JSON tree: the fields this build owns are
   * overwritten, every other byte is left alone. Same reasoning as {@code
   * TranslationApiKeyEncryptionMigration}.
   *
   * <p>The merge is deliberately top-level only. Going deeper would preserve unknown nested keys
   * but would also make clearing a known nested field impossible, because a value this build
   * intentionally removed would keep being merged back in from the stored document.
   *
   * <p><b>Known, accepted loss (decision 2026-11-20):</b> a field that a newer build added
   * <i>inside an object this build owns</i> (for example {@code
   * allowedPermissionToggles.futureToggle}) is replaced together with that object on the next save
   * by a rolled-back build. Only unknown top-level fields survive. Pinned by {@code
   * updateControls_Should_replaceOwnedObjectsWholesale_NotMergeThemRecursively}.
   */
  private void saveControlsSettings(
      TenantAdminControlsSettings controlsSettings, TenantAdminControlsEntity entity) {
    saveControlsSettings(controlsSettings, entity, !WRITES_SESSION_POLICY);
  }

  private static final boolean WRITES_SESSION_POLICY = true;

  /**
   * @param writesSessionPolicy only the session-policy save writes {@code sessionPolicySettings},
   *     so every change reaches its audit log (ORISO-TenantService#400). Every other save keeps the
   *     stored subtree byte for byte, including values this build could not read and served as
   *     defaults, and never writes the defaults where nothing was stored.
   */
  private void saveControlsSettings(
      TenantAdminControlsSettings controlsSettings,
      TenantAdminControlsEntity entity,
      boolean writesSessionPolicy) {
    entity.setControls(
        mergeIntoStoredControls(entity.getControls(), controlsSettings, writesSessionPolicy));
    entity.setUpdateDate(LocalDateTime.now(ZoneOffset.UTC));
    try {
      tenantAdminControlsRepository.saveAndFlush(entity);
    } catch (OptimisticLockingFailureException | DataIntegrityViolationException exception) {
      throw new SettingsUpdateConflictException(exception);
    }
  }

  private String mergeIntoStoredControls(
      String storedControlsJson,
      TenantAdminControlsSettings controlsSettings,
      boolean writesSessionPolicy) {
    ObjectNode controls = readControlsTree(storedControlsJson);
    JsonNode storedSessionPolicy = controls.get(SESSION_POLICY_KEY);
    controls.setAll(serializeControlsSettingsToTree(controlsSettings));
    if (!writesSessionPolicy) {
      if (storedSessionPolicy == null) {
        controls.remove(SESSION_POLICY_KEY);
      } else {
        controls.set(SESSION_POLICY_KEY, storedSessionPolicy);
      }
    }
    return controls.toString();
  }

  private ObjectNode readControlsTree(String controlsJson) {
    if (StringUtils.isBlank(controlsJson)) {
      return OBJECT_MAPPER.createObjectNode();
    }
    try {
      // Decimals stay exact: a double would round the value of an unknown field on the way through.
      JsonNode tree = STORED_TREE_READER.readTree(controlsJson);
      // A blob that is not a JSON object is not something this service wrote, and there is nothing
      // in it to preserve. The read path uses defaults for these roots as well.
      return tree.isObject() ? (ObjectNode) tree : OBJECT_MAPPER.createObjectNode();
    } catch (JsonProcessingException unreadableBlob) {
      return OBJECT_MAPPER.createObjectNode();
    }
  }

  private ObjectNode serializeControlsSettingsToTree(TenantAdminControlsSettings controlsSettings) {
    ObjectNode serialized = OBJECT_MAPPER.valueToTree(controlsSettings);
    restoreUnreadablePolicyEntries(controlsSettings, serialized);
    return serialized;
  }

  private Optional<TenantAdminControlsEntity> findExistingControls() {
    return tenantAdminControlsRepository.findTopByOrderByIdAsc();
  }

  private TenantAdminControlsSettings parseControlsSettings(String controlsJson) {
    if (StringUtils.isBlank(controlsJson) || "{}".equals(controlsJson.trim())) {
      return createDefaultControlsSettings();
    }
    try {
      JsonNode tree = OBJECT_MAPPER.readTree(controlsJson);
      if (!tree.isObject()) {
        return createDefaultControlsSettings();
      }
      keepReadableSessionPolicyValues((ObjectNode) tree);
      TenantAdminControlsSettings settings =
          OBJECT_MAPPER.treeToValue(tree, TenantAdminControlsSettings.class);
      // kept raw with exact decimals, like the rest of the stored document (#225, #386)
      settings.setUnreadablePermissionPolicies(
          LenientPolicyValueMapDeserializer.unreadableEntries(
              STORED_TREE_READER.readTree(controlsJson).get("permissionPolicies")));
      resetUndecidedMediaAiScanFamily(settings);
      resetEchoedMediaAiScanDefaults(settings);
      hydrateCanonicalPolicies(settings);
      return settings;
    } catch (JsonProcessingException exception) {
      throw new RuntimeJsonMappingException(exception.getMessage());
    }
  }

  private static final PolicyValue<Boolean> FORMER_MEDIA_AI_SCAN_DEFAULT =
      new PolicyValue<>(true, com.vi.tenantservice.api.policy.PermissionPolicyMode.SUGGESTED);

  /**
   * What an undecided entry becomes. It is replaced, never removed: a missing entry is refilled
   * from the legacy toggles, which could make the check mandatory or lock it off.
   */
  private static final PolicyValue<Boolean> UNDECIDED_MEDIA_AI_SCAN =
      new PolicyValue<>(false, com.vi.tenantservice.api.policy.PermissionPolicyMode.SUGGESTED);

  /**
   * The rule of migration 0055 for the platform row. The Admin panel has no control for the family
   * switch, so "on, suggested" there proves that the whole map carries the former default. Then
   * every "on, suggested" of the family becomes "off, suggested", also where it is marked explicit:
   * a page opened before the default changed saves exactly that. Never reset only the family
   * switch, or the chat types would read as chosen. Off and required (ENFORCED) values stay.
   */
  private static void resetUndecidedMediaAiScanFamily(TenantAdminControlsSettings settings) {
    Map<String, PolicyValue<Boolean>> policies = settings.getPermissionPolicies();
    if (policies == null
        || !FORMER_MEDIA_AI_SCAN_DEFAULT.equals(
            policies.get(PermissionFeature.MEDIA_AI_SCAN.apiKey()))) {
      return;
    }
    var chosen = new LinkedHashMap<>(policies);
    Set<String> explicitKeys =
        settings.getExplicitPermissionPolicyKeys() == null
            ? null
            : new LinkedHashSet<>(settings.getExplicitPermissionPolicyKeys());
    for (PermissionFeature feature : PermissionFeature.values()) {
      if (feature.isMediaAiScan()
          && chosen.replace(feature.apiKey(), FORMER_MEDIA_AI_SCAN_DEFAULT, UNDECIDED_MEDIA_AI_SCAN)
          && explicitKeys != null) {
        explicitKeys.remove(feature.apiKey());
      }
    }
    settings.setPermissionPolicies(chosen);
    settings.setExplicitPermissionPolicyKeys(explicitKeys);
  }

  /**
   * The same stale page where the family switch is off or missing: it sends the chat types with the
   * former default "on, suggested" although the server serves them as off. The Admin panel saves
   * one switch per click, so a save that turns on more than one chat type at once is such an echo:
   * those keep the value the server has. One newly switched on chat type is a decision. The
   * trade-off: a client that switches on several chat types on purpose must save them one by one.
   */
  private static void keepMediaAiScanChatTypesFromStaleSave(
      TenantAdminControlsSettings existing, TenantAdminControlsSettings requested) {
    Map<String, PolicyValue<Boolean>> policies = requested.getPermissionPolicies();
    if (policies == null) {
      return;
    }
    Map<String, PolicyValue<Boolean>> served =
        existing == null || existing.getPermissionPolicies() == null
            ? Map.of()
            : existing.getPermissionPolicies();
    Map<String, PolicyValue<Boolean>> kept = new LinkedHashMap<>();
    for (PermissionFeature feature : PermissionFeature.values()) {
      String key = feature.apiKey();
      PolicyValue<Boolean> current = served.getOrDefault(key, UNDECIDED_MEDIA_AI_SCAN);
      if (feature.isMediaAiScan()
          && feature != PermissionFeature.MEDIA_AI_SCAN
          && FORMER_MEDIA_AI_SCAN_DEFAULT.equals(policies.get(key))
          && !Boolean.TRUE.equals(current.value())) {
        kept.put(key, current);
      }
    }
    if (kept.size() > 1) {
      var chosen = new LinkedHashMap<>(policies);
      chosen.putAll(kept);
      requested.setPermissionPolicies(chosen);
    }
  }

  /**
   * The AI image check used to default to on, and the Admin panel PUTs the whole policy map on
   * every click. So any platform save stored "on, suggested" for the check without anybody choosing
   * it. Such an entry is read as "off, suggested". An entry the platform admin really changed is
   * marked in {@code explicitPermissionPolicyKeys} and stays, and so does a requirement (ENFORCED),
   * which was never a default (ORISO-Frontend#2976, ADR-019).
   */
  private static void resetEchoedMediaAiScanDefaults(TenantAdminControlsSettings settings) {
    Map<String, PolicyValue<Boolean>> stored = settings.getPermissionPolicies();
    if (stored == null) {
      return;
    }
    Set<String> explicitKeys =
        settings.getExplicitPermissionPolicyKeys() == null
            ? Set.of()
            : settings.getExplicitPermissionPolicyKeys();
    var chosen = new LinkedHashMap<>(stored);
    for (PermissionFeature feature : PermissionFeature.values()) {
      if (feature.isMediaAiScan() && !explicitKeys.contains(feature.apiKey())) {
        chosen.replace(feature.apiKey(), FORMER_MEDIA_AI_SCAN_DEFAULT, UNDECIDED_MEDIA_AI_SCAN);
      }
    }
    settings.setPermissionPolicies(chosen);
  }

  private static final String SESSION_POLICY_KEY = "sessionPolicySettings";

  /**
   * The stored session policy is read leniently, value by value (ORISO-TenantService#400): a value
   * that does not fit its type (a number beyond {@code int}, a fraction, a string, an array, a
   * non-object user type) or a revision outside {@code 0 .. Long.MAX_VALUE - 1} is dropped here and
   * served as its default by {@link SessionPolicyRules#withDefaults}. Binding it as is would fail
   * the whole controls blob, and with it every public tenant lookup. Deliberately strict: the only
   * writer is the validated session-policy endpoint, which stores plain integers and booleans, so a
   * coercible value such as {@code "60"} or {@code 60.0} was never written by this service. Only
   * the in-memory tree changes; the stored document is rewritten by the next session-policy save.
   */
  private static void keepReadableSessionPolicyValues(ObjectNode controls) {
    JsonNode stored = controls.get(SESSION_POLICY_KEY);
    if (stored == null || stored.isNull()) {
      return;
    }
    if (!stored.isObject()) {
      log.warn("Stored session policy is not an object; serving defaults");
      controls.remove(SESSION_POLICY_KEY);
      return;
    }
    ObjectNode readable = OBJECT_MAPPER.createObjectNode();
    List<String> dropped = new java.util.ArrayList<>();
    JsonNode revision = stored.get("revision");
    if (revision != null && !revision.isNull()) {
      if (revision.isIntegralNumber()
          && revision.canConvertToLong()
          && revision.longValue() >= 0
          && revision.longValue() < Long.MAX_VALUE) {
        readable.set("revision", revision);
      } else {
        dropped.add("revision");
      }
    }
    for (String userType : List.of(SessionPolicyRules.ASKER, SessionPolicyRules.CONSULTANT)) {
      JsonNode policy = stored.get(userType);
      if (policy == null || policy.isNull()) {
        continue;
      }
      if (!policy.isObject()) {
        dropped.add(userType);
        continue;
      }
      ObjectNode kept = readable.putObject(userType);
      for (String field :
          List.of(
              SessionPolicyRules.INACTIVITY_MINUTES,
              SessionPolicyRules.STAY_SIGNED_IN_ENABLED,
              SessionPolicyRules.STAY_SIGNED_IN_MAX_DAYS)) {
        JsonNode value = policy.get(field);
        if (value == null || value.isNull()) {
          continue;
        }
        boolean fits =
            SessionPolicyRules.STAY_SIGNED_IN_ENABLED.equals(field)
                ? value.isBoolean()
                : value.isIntegralNumber() && value.canConvertToInt();
        if (fits) {
          kept.set(field, value);
        } else {
          dropped.add(userType + "." + field);
        }
      }
    }
    if (!dropped.isEmpty()) {
      log.warn(
          "Stored session policy values {} are unreadable; serving defaults for them", dropped);
    }
    controls.set(SESSION_POLICY_KEY, readable);
  }

  /**
   * Writes each stored policy entry this build could not read back verbatim, unless its feature is
   * being saved with a value other than the one it was served ({@link
   * LenientPolicyValueMapDeserializer#UNREADABLE_ENTRY_POLICY}, or nothing for an unknown feature).
   * Echoing the served value is how the admin UI sends untouched features, so it counts as no
   * decision — the same rule {@link #explicitPolicyKeys} applies (#386).
   */
  private static void restoreUnreadablePolicyEntries(
      TenantAdminControlsSettings settings, ObjectNode serialized) {
    Map<String, JsonNode> unreadable = settings.getUnreadablePermissionPolicies();
    if (unreadable == null || unreadable.isEmpty()) {
      return;
    }
    Map<String, PolicyValue<Boolean>> written =
        settings.getPermissionPolicies() == null ? Map.of() : settings.getPermissionPolicies();
    JsonNode existing = serialized.get("permissionPolicies");
    ObjectNode policies =
        existing instanceof ObjectNode object ? object : serialized.putObject("permissionPolicies");
    Set<String> kept = new LinkedHashSet<>();
    unreadable.forEach(
        (feature, raw) -> {
          PolicyValue<Boolean> policy = written.get(feature);
          if (policy == null
              || policy.equals(LenientPolicyValueMapDeserializer.UNREADABLE_ENTRY_POLICY)) {
            policies.set(feature, raw);
            kept.add(feature);
          }
        });
    if (!kept.isEmpty()) {
      log.warn(
          "Kept unreadable stored permission policies {} unchanged in the platform controls. They"
              + " read as off and enforced until a platform admin saves them again.",
          kept);
    }
  }

  private TenantAdminControlsSettings createDefaultControlsSettings() {
    TenantAdminControlsSettings settings =
        tenantConverter.toTenantAdminControlsSettings(new TenantAdminControls());
    hydrateCanonicalPolicies(settings);
    return settings;
  }

  private void hydrateCanonicalPolicies(TenantAdminControlsSettings settings) {
    if (settings == null) {
      return;
    }
    settings.setChatRecoverySettings(recoverySettings(settings));
    settings.setAccountInactivitySettings(inactivitySettings(settings));
    settings.setSessionPolicySettings(
        SessionPolicyRules.withDefaults(settings.getSessionPolicySettings()));
    // stored entries win; split-out formats read their pre-#250 rule; every other feature reads
    // the legacy toggles - on every read, so a partial list (#254) never hides a feature
    settings.setPermissionPolicies(
        LegacyPermissionPolicyMapper.complete(
            settings.getPermissionPolicies(),
            settings.getAllowedPermissionToggles(),
            settings.getEnforcedPermissionToggles()));
    if (settings.getCaseHandoverPolicies() == null) {
      settings.setCaseHandoverPolicies(CaseHandoverPolicyDefaults.create());
    } else {
      settings.setCaseHandoverPolicies(
          CaseHandoverPolicyRules.normalize(settings.getCaseHandoverPolicies()));
    }
    CaseHandoverPolicyRules.validate(settings.getCaseHandoverPolicies());
    settings.setInternalGroupChat(
        InternalGroupChatPolicyRules.normalize(settings.getInternalGroupChat()));
    settings.setCalendar(CalendarPolicyRules.normalize(settings.getCalendar()));
    // #374: the case sharing mode is the source; caseHandoverEnabled is derived from it
    var caseSharing =
        CaseSharingPolicyRules.platformChoice(
            settings.getCaseSharing(),
            settings.getPermissionPolicies().get(CaseSharingPolicyRules.CASE_HANDOVER_KEY));
    settings.setCaseSharing(CaseSharingPolicyRules.toApi(caseSharing));
    var policies = new java.util.LinkedHashMap<>(settings.getPermissionPolicies());
    policies.put(
        CaseSharingPolicyRules.CASE_HANDOVER_KEY,
        CaseSharingPolicyRules.derivedCaseHandover(caseSharing));
    settings.setPermissionPolicies(policies);
  }

  /**
   * A write without {@code caseSharing} keeps the stored mode, unless it changes {@code
   * caseHandoverEnabled} (an Admin build before #374): then that change becomes the mode.
   */
  private static CaseSharingPolicies caseSharingFromLegacyWrite(
      TenantAdminControlsSettings existing,
      java.util.Map<String, com.vi.tenantservice.api.policy.PolicyValue<Boolean>> requested) {
    var existingPolicies =
        existing.getPermissionPolicies() == null
            ? java.util.Map.<String, com.vi.tenantservice.api.policy.PolicyValue<Boolean>>of()
            : existing.getPermissionPolicies();
    var stored =
        CaseSharingPolicyRules.platformChoice(
            existing.getCaseSharing(),
            existingPolicies.get(CaseSharingPolicyRules.CASE_HANDOVER_KEY));
    var written =
        requested == null ? null : requested.get(CaseSharingPolicyRules.CASE_HANDOVER_KEY);
    if (written == null || written.equals(CaseSharingPolicyRules.derivedCaseHandover(stored))) {
      return existing.getCaseSharing();
    }
    return CaseSharingPolicyRules.toApi(CaseSharingPolicyRules.fromLegacy(written));
  }
}
