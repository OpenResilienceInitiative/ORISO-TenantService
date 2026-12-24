package com.vi.tenantservice.api.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.vi.tenantservice.api.converter.EffectivePermissionSettingsApplier;
import com.vi.tenantservice.api.converter.LegacyMasterSwitches;
import com.vi.tenantservice.api.converter.TenantConverter;
import com.vi.tenantservice.api.model.Settings;
import com.vi.tenantservice.api.util.JsonConverter;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * ORISO-TenantService#380: resolves the legacy switches with the same platform and Träger
 * inheritance as the public settings, and writes them into a tenant's stored settings.
 */
@Component
@RequiredArgsConstructor
public class LegacyMasterSwitchResolver {

  private final @NonNull TenantConverter tenantConverter;
  private final @NonNull TenantPermissionPolicyService tenantPermissionPolicyService;
  private final @NonNull EffectivePermissionSettingsApplier effectivePermissionSettingsApplier;
  private final @NonNull TenantAdminControlsService tenantAdminControlsService;

  /** The effective settings of one tenant, with both legacy switches derived. */
  public Settings effective(String settingsJson, Long tenantId) {
    // A tenant without stored settings behaves like one with all defaults.
    var settings = tenantConverter.toSettings(settingsJson == null ? "{}" : settingsJson);
    effectivePermissionSettingsApplier.applyPolicies(
        settings,
        EffectivePermissionSettingsApplier.toBooleanPolicies(
            tenantPermissionPolicyService.getResolvedPolicies(tenantId)));
    effectivePermissionSettingsApplier.applyTo(settings, tenantAdminControlsService.getControls());
    LegacyMasterSwitches.derive(settings);
    return settings;
  }

  /**
   * Returns the stored settings with both legacy switches set to their derived values. A group tile
   * master that was never stored is written first, with the value it has had so far (the old group
   * chat switch), so no tile changes. All other keys stay as stored, including retired ones that
   * the settings model would drop. Returns the input itself when nothing changes.
   */
  public String withStoredLegacySwitches(String settingsJson, Long tenantId) {
    if (settingsJson == null) {
      return null;
    }
    try {
      var mapper = new ObjectMapper();
      if (!(mapper.readTree(settingsJson) instanceof ObjectNode stored)) {
        return settingsJson;
      }
      var tiles = JsonConverter.convertFromJson(settingsJson).applyDefaults();
      boolean changed =
          putIfAbsent(
              stored,
              "featureInternalGroupChatEnabled",
              tiles.getFeatureInternalGroupChatEnabled());
      changed |=
          putIfAbsent(
              stored, "featureSelfHelpGroupsEnabled", tiles.getFeatureSelfHelpGroupsEnabled());
      var derived = effective(mapper.writeValueAsString(stored), tenantId);
      changed |= put(stored, "isVideoCallAllowed", derived.getIsVideoCallAllowed());
      changed |= put(stored, "featureGroupChatV2Enabled", derived.getFeatureGroupChatV2Enabled());
      return changed ? mapper.writeValueAsString(stored) : settingsJson;
    } catch (JsonProcessingException unreadable) {
      throw new IllegalStateException("Stored tenant settings are not readable");
    }
  }

  private static boolean putIfAbsent(ObjectNode node, String key, Boolean value) {
    return !node.hasNonNull(key) && put(node, key, value);
  }

  private static boolean put(ObjectNode node, String key, Boolean value) {
    if (node.hasNonNull(key) && node.get(key).asText().equals(String.valueOf(value))) {
      return false;
    }
    node.put(key, value);
    return true;
  }
}
