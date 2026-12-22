package com.vi.tenantservice.api.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.ColumnDefault;
import org.hibernate.annotations.GenericGenerator;
import org.hibernate.annotations.Parameter;

@Entity
@org.hibernate.annotations.DynamicUpdate
@Table(name = "tenant")
@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
@EqualsAndHashCode
public class TenantEntity implements TenantData {

  @Id
  @GeneratedValue(generator = "id_seq")
  @GenericGenerator(
      name = "id_seq",
      type = AssignedOrSequenceIdGenerator.class,
      parameters = {
        @Parameter(name = "sequence_name", value = "SEQUENCE_TENANT"),
        @Parameter(name = "increment_size", value = "1")
      })
  @Column(name = "id", updatable = false, nullable = false)
  private Long id;

  /** Operational status; legal prerequisites and descendant status remain independent. */
  @Builder.Default
  @ColumnDefault("true")
  @Column(name = "active", nullable = false)
  private Boolean active = true;

  /**
   * Platform approval (T-W12): a Träger from public onboarding starts unapproved and its
   * Beratungsstellen are not offered to askers until the platform administrator approves it.
   * Independent of {@link #active}, which only the Träger's own admin controls.
   */
  @Builder.Default
  @ColumnDefault("true")
  @Column(name = "approved", nullable = false)
  private Boolean approved = true;

  /**
   * Set when the platform administrator deletes the Träger (ORISO-Admin#1525). The row stays until
   * the nightly jobs have removed everything that belongs to it; NULL means not in deletion.
   */
  @Column(name = "delete_date")
  private LocalDateTime deleteDate;

  @Column(name = "name", nullable = false)
  private String name;

  @Column(name = "subdomain", nullable = false)
  private String subdomain;

  @Column(name = "address")
  private String address;

  @Column(name = "description", columnDefinition = "TEXT")
  private String description;

  /* Mail-footer sender block of the Träger (Frank, 2026-09-23). Optional; NULL means "not
  entered", and the platform operator's value applies in its place. */
  @Column(name = "legal_name", length = 255)
  private String legalName;

  @Column(name = "contact_email", length = 255)
  private String contactEmail;

  @Column(name = "contact_phone", length = 64)
  private String contactPhone;

  /* Optional DPO of the Träger as a JSON contact object (Admin#1067); inherited by its
  Beratungsstellen for {{Datenschutzbeauftragte}}. NULL = not entered. */
  @Column(name = "data_protection_officer", columnDefinition = "TEXT")
  private String dataProtectionOfficer;

  @Column(name = "licensing_allowed_users")
  private Integer licensingAllowedNumberOfUsers;

  @Column(name = "theming_logo")
  private String themingLogo;

  @Column(name = "theming_association_logo")
  private String themingAssociationLogo;

  @Column(name = "theming_favicon")
  private String themingFavicon;

  @Column(length = 80)
  private String themingAssistantName;

  @Column(columnDefinition = "LONGTEXT")
  private String themingAssistantIcon;

  @Column(name = "theming_primary_color")
  private String themingPrimaryColor;

  @Column(name = "theming_secondary_color")
  private String themingSecondaryColor;

  /** Light accent ("Helle Akzentfarbe"), the counterpart of {@link #themingPrimaryColor}. */
  @Column(name = "theming_accent")
  private String themingAccent;

  /** Optional signal/attention colour of the tenant seed set. */
  @Column(name = "theming_signal")
  private String themingSignal;

  /**
   * Grautonwärme (ORISO-Frontend#2926 decision C): -12 (cool) to +12 (warm) tint of the grey
   * surfaces. {@code null} means never set and follows the platform tenant like {@link
   * #themingSignal}; unset on the platform too keeps the default palette.
   */
  @Column(name = "theming_grey_warmth")
  private Integer themingGreyWarmth;

  /**
   * Which decorative effect the login stage runs; {@code null} means never configured and is read
   * as NONE. Stored as the enum name rather than an ordinal so the column stays readable and
   * reordering the enum cannot silently repoint existing tenants.
   */
  @Column(name = "theming_login_effect", length = 32)
  private String themingLoginEffect;

  /**
   * Which avatar set advice seekers and guests get (ORISO-Admin#1527): animals, geometry or
   * persons. {@code null} means this tenant never chose one and follows the platform tenant; the
   * platform itself unset reads as animals, which is what every tenant shows today.
   */
  @Column(name = "theming_avatar_set_askers", length = 32)
  private String themingAvatarSetAskers;

  /**
   * Which avatar set counsellors pick their motif from: animals, geometry, persons or initials.
   * {@code null} follows the platform tenant, as for {@link #themingAvatarSetAskers}.
   */
  @Column(name = "theming_avatar_set_counsellors", length = 32)
  private String themingAvatarSetCounsellors;

  @Column(name = "content_impressum")
  private String contentImpressum;

  @Column(name = "content_claim")
  private String contentClaim;

  @Column(name = "content_privacy")
  private String contentPrivacy;

  @Column(name = "privacy_activation_date")
  private LocalDateTime contentPrivacyActivationDate;

  @Column(name = "content_termsandconditions")
  private String contentTermsAndConditions;

  @Column(name = "termsandconditions_activation_date")
  private LocalDateTime contentTermsAndConditionsActivationDate;

  /* ORISO-Admin#601 — the five Bausteine a Träger authors in its own voice
  (ADR-018 §2). Stored as columns beside the legal texts rather than in a new
  table: same lifecycle, same rich-text bodies, and the machine-translation-on-
  publish mechanism is already wired to that shape.

  There is exactly ONE free-notice column on purpose. A collection would have
  turned "a Träger cannot add a second" into a validation rule somebody could
  relax; one column cannot hold two.

  No column exists for the derived Bausteine — the response-deadline wording,
  "send us no personal data", the modality note. What the system knows, the
  system renders; a typed claim can contradict the configuration, a rendered
  one cannot. */
  @Column(name = "content_erstantwort_greeting")
  private String contentErstantwortGreeting;

  @Column(name = "content_erstantwort_who_reads_along")
  private String contentErstantwortWhoReadsAlong;

  @Column(name = "content_erstantwort_emergency_addition")
  private String contentErstantwortEmergencyAddition;

  @Column(name = "content_erstantwort_free_notice")
  private String contentErstantwortFreeNotice;

  @Column(name = "content_erstantwort_closing")
  private String contentErstantwortClosing;

  /**
   * The Antwortfrist in working days — a NUMBER, never prose (ADR-018), so the promise is one value
   * that can be compared against what actually happened, and so the wording can be rendered around
   * it in every locale without anyone retyping it.
   *
   * <p>Deliberately NOT defaulted to the platform's 2 here. A tenant that never chose a number must
   * stay distinguishable from one that chose 2 — the difference matters the day the platform
   * default changes.
   */
  @Column(name = "erstantwort_response_deadline_days")
  private Integer erstantwortResponseDeadlineDays;

  @Column(name = "content_dpa")
  private String contentDataProcessingAgreement;

  @Column(name = "dpa_activation_date")
  private LocalDateTime contentDataProcessingAgreementActivationDate;

  // TEXT on MariaDB since changeset 0022 (media flag families outgrew VARCHAR(4000));
  // the length here only sizes the generated H2 test schema.
  @Column(name = "settings", length = 65535)
  private String settings;

  @Column(name = "create_date", nullable = false)
  private LocalDateTime createDate;

  @Column(name = "update_date")
  private LocalDateTime updateDate;

  @Column(name = "smtp_test_requested_at")
  private LocalDateTime smtpTestRequestedAt;

  public interface TenantBase {

    Long getId();

    String getName();
  }
}
