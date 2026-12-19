package com.vi.tenantservice.api.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * One line of the session policy audit log (ORISO-TenantService#400): one setting of one user type
 * got a new value. A value applies from {@link #effectiveFrom} until the next line of the same user
 * type and setting. Append-only: rows are never updated or deleted by the service.
 */
@Entity
@Table(name = "session_policy_change")
@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class SessionPolicyChangeEntity {

  @Id
  @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "session_policy_change_id_seq")
  @SequenceGenerator(
      name = "session_policy_change_id_seq",
      sequenceName = "SEQUENCE_SESSION_POLICY_CHANGE",
      allocationSize = 1)
  private Long id;

  /** {@code asker} or {@code consultant}. */
  @Column(name = "user_type", nullable = false, updatable = false, length = 32)
  private String userType;

  /** {@code inactivityMinutes}, {@code staySignedInEnabled} or {@code staySignedInMaxDays}. */
  @Column(name = "setting", nullable = false, updatable = false, length = 64)
  private String setting;

  /** Null for the first recorded value. */
  @Column(name = "old_value", updatable = false, length = 32)
  private String oldValue;

  @Column(name = "new_value", nullable = false, updatable = false, length = 32)
  private String newValue;

  /** Username of the platform admin; null when the system recorded the value. */
  @Column(name = "changed_by_name", updatable = false)
  private String changedByName;

  /** Stable user id of the platform admin for audits; null when the system recorded the value. */
  @Column(name = "changed_by_id", updatable = false)
  private String changedById;

  /** UTC. */
  @Column(
      name = "effective_from",
      nullable = false,
      updatable = false,
      columnDefinition = "DATETIME(3)")
  private LocalDateTime effectiveFrom;
}
