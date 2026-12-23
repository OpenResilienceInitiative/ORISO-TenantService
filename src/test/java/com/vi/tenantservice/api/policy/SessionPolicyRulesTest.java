package com.vi.tenantservice.api.policy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.vi.tenantservice.api.model.SessionPolicy;
import com.vi.tenantservice.api.model.SessionPolicySettings;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

class SessionPolicyRulesTest {

  @Test
  void storedValuesOutsideTheAllowedRangesAreServedAsDefaults() {
    var stored =
        new SessionPolicySettings(
            new SessionPolicy(0, true, 181), new SessionPolicy(40, false, 31), 4L);

    var served = SessionPolicyRules.withDefaults(stored);

    assertThat(served.getAsker()).isEqualTo(new SessionPolicy(30, true, 30));
    assertThat(served.getConsultant()).isEqualTo(new SessionPolicy(30, false, 30));
    assertThat(served.getRevision()).isEqualTo(4L);
  }

  @Test
  void storedValuesInsideTheRangesAreServedUnchanged() {
    var stored =
        new SessionPolicySettings(
            new SessionPolicy(600, true, 180), new SessionPolicy(90, true, 30), 2L);

    assertThat(SessionPolicyRules.withDefaults(stored)).isEqualTo(stored);
  }

  @Test
  void theKdgSignOutOfFifteenMinutesIsServedUnchanged() {
    var stored =
        new SessionPolicySettings(
            new SessionPolicy(15, true, 7), new SessionPolicy(45, false, 30), 1L);

    assertThat(SessionPolicyRules.withDefaults(stored)).isEqualTo(stored);
    SessionPolicyRules.validate(stored);
  }

  @Test
  void aSignOutOffTheFifteenMinuteStepsIsRefusedAndServedAsDefault() {
    var stored =
        new SessionPolicySettings(
            new SessionPolicy(18, false, 30), new SessionPolicy(30, false, 30), 1L);

    assertThat(SessionPolicyRules.withDefaults(stored).getAsker().getInactivityMinutes())
        .isEqualTo(30);
    assertThatThrownBy(() -> SessionPolicyRules.validate(stored))
        .isInstanceOfSatisfying(
            ResponseStatusException.class,
            e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST));
  }
}
