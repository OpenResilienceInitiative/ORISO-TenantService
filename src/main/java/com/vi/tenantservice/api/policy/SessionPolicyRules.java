package com.vi.tenantservice.api.policy;

import com.vi.tenantservice.api.model.SessionPolicy;
import com.vi.tenantservice.api.model.SessionPolicySettings;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/**
 * Defaults and allowed ranges of the platform session policy (ORISO-TenantService#400,
 * ORISO-Frontend#1071 decision D4). The Admin card (ORISO-Admin#1745, {@code
 * src/types/SessionPolicySettings.ts}) checks the same ranges; the server is the authority.
 */
@Slf4j
public final class SessionPolicyRules {

  public static final String ASKER = "asker";
  public static final String CONSULTANT = "consultant";

  public static final String INACTIVITY_MINUTES = "inactivityMinutes";
  public static final String STAY_SIGNED_IN_ENABLED = "staySignedInEnabled";
  public static final String STAY_SIGNED_IN_MAX_DAYS = "staySignedInMaxDays";

  static final int DEFAULT_INACTIVITY_MINUTES = 30;
  static final boolean DEFAULT_STAY_SIGNED_IN_ENABLED = false;
  static final int DEFAULT_STAY_SIGNED_IN_MAX_DAYS = 30;

  /** Also the minimum: the KDG defaults sign out after 15 minutes (ADR-049 D7). */
  static final int INACTIVITY_STEP_MINUTES = 15;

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
        policyOrDefault(ASKER, stored == null ? null : stored.getAsker()),
        policyOrDefault(CONSULTANT, stored == null ? null : stored.getConsultant()),
        stored == null || stored.getRevision() == null ? 0L : stored.getRevision());
  }

  /**
   * A stored value that is missing or outside today's range (hand-edited row, rollback after a
   * build with wider ranges) is served as the default, so the app never signs people out at once
   * and the admin can still save the echoed values.
   */
  private static SessionPolicy policyOrDefault(String userType, SessionPolicy stored) {
    if (stored == null) {
      return defaultPolicy();
    }
    SessionPolicy fallback = defaultPolicy();
    Integer minutes = stored.getInactivityMinutes();
    Integer days = stored.getStaySignedInMaxDays();
    boolean minutesValid = minutes != null && isValidInactivityMinutes(minutes);
    boolean daysValid = days != null && isValidStaySignedInMaxDays(userType, days);
    if ((minutes != null && !minutesValid) || (days != null && !daysValid)) {
      log.warn(
          "Stored session policy for {} is outside the allowed ranges; serving defaults for the"
              + " affected values until a platform admin saves again",
          userType);
    }
    return new SessionPolicy(
        minutesValid ? minutes : fallback.getInactivityMinutes(),
        stored.getStaySignedInEnabled() == null
            ? fallback.getStaySignedInEnabled()
            : stored.getStaySignedInEnabled(),
        daysValid ? days : fallback.getStaySignedInMaxDays());
  }

  private static boolean isValidInactivityMinutes(int minutes) {
    return minutes >= INACTIVITY_STEP_MINUTES
        && minutes <= INACTIVITY_MAX_MINUTES
        && minutes % INACTIVITY_STEP_MINUTES == 0;
  }

  private static boolean isValidStaySignedInMaxDays(String userType, int days) {
    return days >= 1 && days <= STAY_SIGNED_IN_MAX_DAYS_LIMIT.get(userType);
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
    if (!isValidInactivityMinutes(policy.getInactivityMinutes())) {
      throw badRequest(
          userType
              + ": inactivityMinutes must be between "
              + INACTIVITY_STEP_MINUTES
              + " and "
              + INACTIVITY_MAX_MINUTES
              + " in steps of "
              + INACTIVITY_STEP_MINUTES);
    }
    if (!isValidStaySignedInMaxDays(userType, policy.getStaySignedInMaxDays())) {
      throw badRequest(
          userType
              + ": staySignedInMaxDays must be between 1 and "
              + STAY_SIGNED_IN_MAX_DAYS_LIMIT.get(userType));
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
