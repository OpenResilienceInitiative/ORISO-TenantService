package com.vi.tenantservice.api.policy;

import com.vi.tenantservice.api.model.SessionPolicy;
import com.vi.tenantservice.api.model.SessionPolicySettings;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/**
 * Defaults and allowed ranges of the platform session policy (ORISO-TenantService#400,
 * ORISO-Frontend#1071 decision D4). The Admin card (ORISO-Admin#1745, {@code
 * src/types/SessionPolicySettings.ts}) checks the same ranges; the server is the authority.
 */
public final class SessionPolicyRules {

  public static final String ASKER = "asker";
  public static final String CONSULTANT = "consultant";

  public static final String INACTIVITY_MINUTES = "inactivityMinutes";
  public static final String STAY_SIGNED_IN_ENABLED = "staySignedInEnabled";
  public static final String STAY_SIGNED_IN_MAX_DAYS = "staySignedInMaxDays";

  static final int DEFAULT_INACTIVITY_MINUTES = 30;
  static final boolean DEFAULT_STAY_SIGNED_IN_ENABLED = false;
  static final int DEFAULT_STAY_SIGNED_IN_MAX_DAYS = 30;

  static final int INACTIVITY_STEP_MINUTES = 30;

  /**
   * Ten hours: the longest session the Keycloak realm allows today ({@code ssoSessionMaxLifespan}
   * 36000 s in ORISO-Helm {@code charts/keycloak/keycloak-resources/realm.json}).
   */
  static final int INACTIVITY_MAX_MINUTES = 600;

  /** Up to six months for advice seekers, 30 days for counsellors (D4). */
  static final Map<String, Integer> STAY_SIGNED_IN_MAX_DAYS_LIMIT =
      Map.of(ASKER, 180, CONSULTANT, 30);

  private SessionPolicyRules() {}

  public static SessionPolicy defaultPolicy() {
    return new SessionPolicy(
        DEFAULT_INACTIVITY_MINUTES,
        DEFAULT_STAY_SIGNED_IN_ENABLED,
        DEFAULT_STAY_SIGNED_IN_MAX_DAYS);
  }

  /**
   * The served settings: stored values where present and complete, defaults otherwise. A stored
   * blob from a rolled-back or hand-edited row never reaches the app half-filled.
   */
  public static SessionPolicySettings withDefaults(SessionPolicySettings stored) {
    return new SessionPolicySettings(
        policyOrDefault(stored == null ? null : stored.getAsker()),
        policyOrDefault(stored == null ? null : stored.getConsultant()),
        stored == null || stored.getRevision() == null ? 0L : stored.getRevision());
  }

  private static SessionPolicy policyOrDefault(SessionPolicy stored) {
    if (stored == null) {
      return defaultPolicy();
    }
    SessionPolicy fallback = defaultPolicy();
    return new SessionPolicy(
        stored.getInactivityMinutes() == null
            ? fallback.getInactivityMinutes()
            : stored.getInactivityMinutes(),
        stored.getStaySignedInEnabled() == null
            ? fallback.getStaySignedInEnabled()
            : stored.getStaySignedInEnabled(),
        stored.getStaySignedInMaxDays() == null
            ? fallback.getStaySignedInMaxDays()
            : stored.getStaySignedInMaxDays());
  }

  /** Rejects a request with HTTP 400 unless every value is present and inside its range. */
  public static void validate(SessionPolicySettings request) {
    if (request == null || request.getRevision() == null || request.getRevision() < 0) {
      throw badRequest("Both user types and a nonnegative revision are required");
    }
    validate(ASKER, request.getAsker());
    validate(CONSULTANT, request.getConsultant());
  }

  private static void validate(String userType, SessionPolicy policy) {
    if (policy == null
        || policy.getInactivityMinutes() == null
        || policy.getStaySignedInEnabled() == null
        || policy.getStaySignedInMaxDays() == null) {
      throw badRequest("Every value is required for " + userType);
    }
    int minutes = policy.getInactivityMinutes();
    if (minutes < INACTIVITY_STEP_MINUTES
        || minutes > INACTIVITY_MAX_MINUTES
        || minutes % INACTIVITY_STEP_MINUTES != 0) {
      throw badRequest(
          userType
              + ": inactivityMinutes must be between "
              + INACTIVITY_STEP_MINUTES
              + " and "
              + INACTIVITY_MAX_MINUTES
              + " in steps of "
              + INACTIVITY_STEP_MINUTES);
    }
    int maxDays = STAY_SIGNED_IN_MAX_DAYS_LIMIT.get(userType);
    int days = policy.getStaySignedInMaxDays();
    if (days < 1 || days > maxDays) {
      throw badRequest(userType + ": staySignedInMaxDays must be between 1 and " + maxDays);
    }
  }

  /**
   * The values of one user type keyed by setting name, as the audit log writes them (booleans as
   * {@code true}/{@code false}, numbers in decimal).
   */
  public static Map<String, String> auditValues(SessionPolicy policy) {
    Map<String, String> values = new LinkedHashMap<>();
    values.put(INACTIVITY_MINUTES, String.valueOf(policy.getInactivityMinutes()));
    values.put(STAY_SIGNED_IN_ENABLED, String.valueOf(policy.getStaySignedInEnabled()));
    values.put(STAY_SIGNED_IN_MAX_DAYS, String.valueOf(policy.getStaySignedInMaxDays()));
    return values;
  }

  private static ResponseStatusException badRequest(String reason) {
    return new ResponseStatusException(HttpStatus.BAD_REQUEST, reason);
  }
}
