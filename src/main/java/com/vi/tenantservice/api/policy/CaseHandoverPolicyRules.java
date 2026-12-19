package com.vi.tenantservice.api.policy;

import com.vi.tenantservice.api.exception.TenantBadRequestException;
import com.vi.tenantservice.api.model.BooleanPermissionPolicy;
import com.vi.tenantservice.api.model.CaseHandoverConsentValue;
import com.vi.tenantservice.api.model.CaseHandoverExplanationLevel;
import com.vi.tenantservice.api.model.CaseHandoverPolicies;
import com.vi.tenantservice.api.model.CaseHandoverReasonPolicy;
import com.vi.tenantservice.api.model.ConsentPermissionPolicy;
import com.vi.tenantservice.api.model.ExplanationLevelPermissionPolicy;
import com.vi.tenantservice.api.model.IntegerPermissionPolicy;
import com.vi.tenantservice.api.model.PermissionPolicyMode;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Shared compatibility and validation rules for platform and tenant Case Handover policies. */
public final class CaseHandoverPolicyRules {

  private CaseHandoverPolicyRules() {}

  /**
   * Removes retired reason codes and ensures both consent representations are present on reads.
   * Enforced legacy {@code false} means an explicit opt-out, while suggested {@code false} means
   * that no consent choice is required.
   */
  public static CaseHandoverPolicies normalize(CaseHandoverPolicies policies) {
    if (policies == null || policies.getReasons() == null) {
      return CaseHandoverPolicyDefaults.create();
    }
    var defaults = CaseHandoverPolicyDefaults.create().getReasons();
    Map<String, CaseHandoverReasonPolicy> normalized = new LinkedHashMap<>();
    policies
        .getReasons()
        .forEach(
            (code, reason) -> {
              var fallback = defaults.get(code);
              if (fallback == null || reason == null) {
                return;
              }
              ConsentPermissionPolicy consent =
                  Objects.requireNonNullElse(effectiveConsent(reason), fallback.getClientConsent());
              validateConsent(consent);
              consent.setSilent(Boolean.TRUE.equals(consent.getSilent()));
              normalized.put(
                  code,
                  new CaseHandoverReasonPolicy(
                          Objects.requireNonNullElse(reason.getCode(), fallback.getCode()),
                          Objects.requireNonNullElse(reason.getLabels(), fallback.getLabels()),
                          Objects.requireNonNullElse(reason.getEnabled(), fallback.getEnabled()),
                          Objects.requireNonNullElse(
                              reason.getAccessAllowed(), fallback.getAccessAllowed()),
                          legacyConsentMirror(consent),
                          Objects.requireNonNullElse(
                              reason.getApprovalRoles(), fallback.getApprovalRoles()),
                          CaseHandoverPolicyDefaults.currentTemplates(
                              code,
                              Objects.requireNonNullElse(
                                  reason.getClientNotificationTemplates(),
                                  fallback.getClientNotificationTemplates())))
                      .clientConsent(consent)
                      .explanationLevel(effectiveExplanationLevel(reason))
                      .maxAccessDurationMinutes(
                          reason.getMaxAccessDurationMinutes() == null
                              ? fallback.getMaxAccessDurationMinutes()
                              : reason.getMaxAccessDurationMinutes()));
            });
    return new CaseHandoverPolicies(Map.copyOf(normalized));
  }

  /** A platform write replaces only supplied reasons. Older clients omit the newer fields. */
  public static CaseHandoverPolicies mergePlatform(
      CaseHandoverPolicies existing, CaseHandoverPolicies updates) {
    if (updates == null) {
      return existing;
    }
    Map<String, CaseHandoverReasonPolicy> merged = new LinkedHashMap<>(existing.getReasons());
    updates
        .getReasons()
        .forEach(
            (code, written) -> {
              preserveLegacyFields(merged.get(code), written);
              validateSilentApproval(written);
              merged.put(code, written);
            });
    return new CaseHandoverPolicies(Map.copyOf(merged));
  }

  /** An unchanged legacy false cannot express the difference between OPT_OUT, NONE and SILENT. */
  public static void preserveLegacyFields(
      CaseHandoverReasonPolicy previous, CaseHandoverReasonPolicy written) {
    if (previous == null) {
      return;
    }
    if (written.getExplanationLevel() == null) {
      written.setExplanationLevel(previous.getExplanationLevel());
    }
    var typed = written.getClientConsent();
    if (typed != null
        && typed.getSilent() == null
        && typed.getValue() == CaseHandoverConsentValue.NONE
        && previous.getClientConsent() != null
        && Boolean.TRUE.equals(previous.getClientConsent().getSilent())) {
      typed.setSilent(true);
    }
    var mirror = written.getClientConsentRequired();
    var before = previous.getClientConsentRequired();
    if (written.getClientConsent() == null
        && mirror != null
        && before != null
        && mirror.getMode() == before.getMode()
        && Objects.equals(mirror.getValue(), before.getValue())
        && (mirror.getInherited() == null || mirror.getInherited().equals(before.getInherited()))) {
      written.setClientConsent(previous.getClientConsent());
    }
  }

  /** Platform default for every reason: no explanation field (Frank, 25 Nov 2026, FE#2040). */
  public static ExplanationLevelPermissionPolicy defaultExplanationLevel() {
    return new ExplanationLevelPermissionPolicy(
        CaseHandoverExplanationLevel.OFF, PermissionPolicyMode.SUGGESTED);
  }

  /** Policies stored before FE#2040 carry no level; they read as the default OFF. */
  public static ExplanationLevelPermissionPolicy effectiveExplanationLevel(
      CaseHandoverReasonPolicy reason) {
    ExplanationLevelPermissionPolicy level = reason == null ? null : reason.getExplanationLevel();
    return level == null || level.getValue() == null || level.getMode() == null
        ? defaultExplanationLevel()
        : level;
  }

  /** Validate the incoming typed choice before an enforced legacy mirror could hide it. */
  public static void validateWrite(CaseHandoverPolicies policies) {
    try {
      validate(policies);
      if (policies == null) {
        return;
      }
      for (CaseHandoverReasonPolicy reason : policies.getReasons().values()) {
        ConsentPermissionPolicy typed = reason.getClientConsent();
        if (typed == null) {
          continue;
        }
        validateConsent(typed);
        validateSilentApproval(reason);
        BooleanPermissionPolicy legacy = reason.getClientConsentRequired();
        if (legacy != null
            && (Boolean.TRUE.equals(typed.getSilent())
                || legacy.getMode() == PermissionPolicyMode.ENFORCED)
            && (legacy.getMode() != typed.getMode()
                || !legacyConsentMirror(typed).getValue().equals(legacy.getValue()))) {
          throw new IllegalArgumentException(
              "Case Handover client consent conflicts with its mirror");
        }
      }
    } catch (IllegalArgumentException invalid) {
      throw new TenantBadRequestException(invalid.getMessage(), invalid);
    }
  }

  /** Check resolved roles too: an inherited approval cannot be hidden by a local empty list. */
  public static void validateSilentApproval(CaseHandoverReasonPolicy reason) {
    if (reason.getClientConsent() != null
        && Boolean.TRUE.equals(reason.getClientConsent().getSilent())
        && (reason.getApprovalRoles() == null
            || reason.getApprovalRoles().getValue() == null
            || !reason.getApprovalRoles().getValue().isEmpty())) {
      throw new TenantBadRequestException("Silent Case Handover cannot require approval");
    }
  }

  public static void validate(CaseHandoverPolicies policies) {
    if (policies == null) {
      return;
    }
    if (policies.getReasons() == null) {
      throw new IllegalArgumentException("Case Handover reasons must not be null");
    }
    Set<String> knownReasons = CaseHandoverPolicyDefaults.create().getReasons().keySet();
    for (var entry : policies.getReasons().entrySet()) {
      if (!knownReasons.contains(entry.getKey()) || entry.getValue() == null) {
        throw new IllegalArgumentException("Unknown Case Handover reason: " + entry.getKey());
      }
      CaseHandoverReasonPolicy reason = entry.getValue();
      if (reason.getCode() == null || !entry.getKey().equals(reason.getCode().getValue())) {
        throw new IllegalArgumentException("Case Handover reason key must match its code");
      }
      ConsentPermissionPolicy consent = effectiveConsent(reason);
      if (consent == null) {
        throw new IllegalArgumentException("Case Handover client consent must not be null");
      }
      validateConsent(consent);
      if (CaseHandoverPolicyDefaults.ADVICE_NEEDED.equals(entry.getKey())) {
        IntegerPermissionPolicy duration = reason.getMaxAccessDurationMinutes();
        CaseHandoverDurationPolicy.validateAdviceNeeded(
            duration == null ? null : duration.getValue());
      } else {
        CaseHandoverDurationPolicy.validateTakeover(
            reason.getMaxAccessDurationMinutes() == null
                ? null
                : reason.getMaxAccessDurationMinutes().getValue());
      }
    }
  }

  public static ConsentPermissionPolicy effectiveConsent(CaseHandoverReasonPolicy reason) {
    if (reason == null) {
      return null;
    }
    BooleanPermissionPolicy legacy = reason.getClientConsentRequired();
    if (legacy != null && legacy.getMode() == PermissionPolicyMode.ENFORCED) {
      return new ConsentPermissionPolicy(
              Boolean.TRUE.equals(legacy.getValue())
                  ? CaseHandoverConsentValue.OPT_IN
                  : CaseHandoverConsentValue.OPT_OUT,
              legacy.getMode())
          .inherited(legacy.getInherited());
    }
    if (reason.getClientConsent() != null) {
      return reason.getClientConsent();
    }
    if (legacy == null) {
      return null;
    }
    return new ConsentPermissionPolicy(
            Boolean.TRUE.equals(legacy.getValue())
                ? CaseHandoverConsentValue.OPT_IN
                : CaseHandoverConsentValue.NONE,
            legacy.getMode())
        .inherited(legacy.getInherited());
  }

  public static BooleanPermissionPolicy legacyConsentMirror(ConsentPermissionPolicy consent) {
    if (consent == null) {
      return null;
    }
    return new BooleanPermissionPolicy(
            consent.getValue() == CaseHandoverConsentValue.OPT_IN, consent.getMode())
        .inherited(consent.getInherited());
  }

  private static void validateConsent(ConsentPermissionPolicy consent) {
    if (Boolean.TRUE.equals(consent.getSilent())
        && consent.getValue() != CaseHandoverConsentValue.NONE) {
      throw new IllegalArgumentException("Only a handover without a consent request can be silent");
    }
    if (consent.getValue() == CaseHandoverConsentValue.NONE
        && consent.getMode() == PermissionPolicyMode.ENFORCED) {
      throw new IllegalArgumentException(
          "Case Handover " + consent.getValue() + " consent requires SUGGESTED mode");
    }
  }
}
