package com.vi.tenantservice.api.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.vi.tenantservice.api.policy.LenientPolicyValueMapDeserializer;
import com.vi.tenantservice.api.policy.PolicyValue;
import java.util.Map;
import java.util.Set;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.ToString;

/**
 * Deserialized from the single {@code tenant_admin_controls.controls} JSON blob.
 *
 * <p>Unknown fields are ignored on purpose. The blob is shared: a newer build may add keys this
 * version has never heard of, and rolling that build back must not take the service down. This type
 * is read on the bootstrap path — {@code getControls()} -> {@code withEffectivePermissions()} ->
 * {@code GET /tenant/public/id/{id}} — so a parse failure is not a degraded feature, it is HTTP 500
 * on the first request of every session. That happened on Pre-Dev on 2026-08-18, when a build
 * without {@code permissionPolicies} and {@code caseHandoverPolicies} met a blob written by a build
 * that had them.
 *
 * <p>Tolerance here is deliberate and one-way: reading leniently costs nothing, while a strict read
 * turns any version skew into an outage. {@code JsonConverter} and {@code CookieTenantResolver}
 * take the same position for the same reason.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class TenantAdminControlsSettings {
  /** Creation defaults only; existing accounts retain their enrollment policy. */
  ChatRecoverySettings chatRecoverySettings;

  AccountInactivitySettings accountInactivitySettings;

  /**
   * Inactivity sign-out and "stay signed in" per user type (ORISO-TenantService#400). Written only
   * through the session-policy subresource, which also writes the audit log.
   */
  SessionPolicySettings sessionPolicySettings;

  boolean permissionsPageEnabled;
  TenantAdminAllowedPermissionTogglesSettings allowedPermissionToggles;

  /**
   * Per-feature flags an upper role locks <em>on</em> for every lower role (Platform -> Träger ->
   * Beratungsstelle). {@code true} = enforced-on (lower roles cannot hide it); absent/{@code false}
   * = not enforced. Same shape as {@link #allowedPermissionToggles}. Stored in the same JSON blob;
   * absent on legacy rows (backward compatible).
   */
  TenantAdminAllowedPermissionTogglesSettings enforcedPermissionToggles;

  /**
   * Canonical four-state policies. Legacy boolean maps remain readable during migration.
   *
   * <p>Read through {@link LenientPolicyValueMapDeserializer}: an entry a newer build wrote and
   * this one cannot parse is dropped to the platform default rather than failing the whole blob.
   */
  @JsonDeserialize(using = LenientPolicyValueMapDeserializer.class)
  Map<String, PolicyValue<Boolean>> permissionPolicies;

  /**
   * The stored {@code permissionPolicies} entries this build could not read, as raw JSON. Filled on
   * read, never serialized with this object: the controls writer puts each one back unchanged
   * unless that feature was saved with a new value, so an unrelated save does not destroy it
   * (#386). Kept out of {@code toString} and equality because it is opaque stored data, not a
   * setting.
   */
  @JsonIgnore @ToString.Exclude @EqualsAndHashCode.Exclude
  Map<String, JsonNode> unreadablePermissionPolicies;

  /**
   * #251 — the policy keys the platform admin set <em>explicitly</em>, as opposed to entries that
   * were derived from the legacy toggles or echoed back unchanged by the Admin panel (it PUTs the
   * whole map on every click). Only these form the preset a new Träger starts from. Sticky: once a
   * key was changed it stays explicit. Absent on rows written before this field existed.
   */
  Set<String> explicitPermissionPolicyKeys;

  /** Platform defaults for reason-specific Case Handover policies. */
  CaseHandoverPolicies caseHandoverPolicies;

  /** Platform preset for the internal group chat policies (#319), e.g. the recipient scope. */
  InternalGroupChatPolicies internalGroupChat;

  /** Platform preset for the calendar policies (ADR-032, #365): visibility scope, usernames. */
  CalendarPolicies calendar;

  /** Platform preset for the case sharing mode (ORISO-TenantService#374). */
  CaseSharingPolicies caseSharing;

  /**
   * Platform-global machine-translation provider API keys (provider id -> raw key), e.g.
   * "openrouter"/"mistral". Stored in the same tenant_admin_controls JSON blob as the other
   * platform-global admin settings. Never exposed through the TenantAdminControls DTO - dedicated
   * endpoints return them masked only.
   */
  Map<String, String> translationApiKeys;
}
