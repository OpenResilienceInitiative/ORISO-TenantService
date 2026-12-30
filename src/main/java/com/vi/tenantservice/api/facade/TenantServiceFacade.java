package com.vi.tenantservice.api.facade;

import static com.vi.tenantservice.api.util.JsonConverter.convertFromJson;
import static com.vi.tenantservice.api.util.JsonConverter.convertToJson;
import static java.util.Objects.nonNull;
import static org.apache.commons.collections4.ListUtils.emptyIfNull;

import com.google.common.base.Suppliers;
import com.google.common.collect.Lists;
import com.vi.tenantservice.api.authorisation.Authority.AuthorityValue;
import com.vi.tenantservice.api.authorisation.UserRole;
import com.vi.tenantservice.api.converter.AvatarSetFields;
import com.vi.tenantservice.api.converter.ConsultingTypePatchDTOConverter;
import com.vi.tenantservice.api.converter.EffectivePermissionSettingsApplier;
import com.vi.tenantservice.api.converter.EffectiveThemingApplier;
import com.vi.tenantservice.api.converter.InheritedBrandingEchoStripper;
import com.vi.tenantservice.api.converter.LegacyMasterSwitches;
import com.vi.tenantservice.api.converter.TenantConverter;
import com.vi.tenantservice.api.exception.ConsultingSettingsOutcomeUnknownException;
import com.vi.tenantservice.api.exception.TenantBadRequestException;
import com.vi.tenantservice.api.exception.TenantIdAllocationConflictException;
import com.vi.tenantservice.api.exception.TenantIdAllocationExhaustedException;
import com.vi.tenantservice.api.exception.TenantNotFoundException;
import com.vi.tenantservice.api.exception.TenantSettingsUnavailableException;
import com.vi.tenantservice.api.exception.TenantValidationException;
import com.vi.tenantservice.api.exception.httpresponse.HttpStatusExceptionReason;
import com.vi.tenantservice.api.model.AccountInactivitySettings;
import com.vi.tenantservice.api.model.AdminTenantDTO;
import com.vi.tenantservice.api.model.BasicTenantLicensingDTO;
import com.vi.tenantservice.api.model.BooleanPermissionPolicy;
import com.vi.tenantservice.api.model.ChatRecoverySettings;
import com.vi.tenantservice.api.model.ConsultingSettingsSyncResult;
import com.vi.tenantservice.api.model.ConsultingTypePatchDTO;
import com.vi.tenantservice.api.model.MultilingualContent;
import com.vi.tenantservice.api.model.MultilingualTenantDTO;
import com.vi.tenantservice.api.model.OnboardingDpaAcceptanceDTO;
import com.vi.tenantservice.api.model.RestrictedTenantDTO;
import com.vi.tenantservice.api.model.SessionPolicyChange;
import com.vi.tenantservice.api.model.SessionPolicySettings;
import com.vi.tenantservice.api.model.Settings;
import com.vi.tenantservice.api.model.TenantAdminControls;
import com.vi.tenantservice.api.model.TenantApprovalDTO;
import com.vi.tenantservice.api.model.TenantDTO;
import com.vi.tenantservice.api.model.TenantData;
import com.vi.tenantservice.api.model.TenantEntity;
import com.vi.tenantservice.api.model.TenantIdAllocationStatus;
import com.vi.tenantservice.api.model.TenantOperationalStatusDTO;
import com.vi.tenantservice.api.model.TenantPermissionPolicies;
import com.vi.tenantservice.api.model.TenantRestrictedData;
import com.vi.tenantservice.api.model.TenantSettings;
import com.vi.tenantservice.api.model.TenantSmtpMode;
import com.vi.tenantservice.api.model.TenantStatisticsNameDTO;
import com.vi.tenantservice.api.model.Theming;
import com.vi.tenantservice.api.service.AssistantIdentityValidator;
import com.vi.tenantservice.api.service.DeletionAuditReporter;
import com.vi.tenantservice.api.service.LegacyMasterSwitchResolver;
import com.vi.tenantservice.api.service.NewTenantPresetService;
import com.vi.tenantservice.api.service.SingleDomainTenantOverrideService;
import com.vi.tenantservice.api.service.TenantAdminControlsService;
import com.vi.tenantservice.api.service.TenantDpaService;
import com.vi.tenantservice.api.service.TenantDpaStatusService;
import com.vi.tenantservice.api.service.TenantDpaStatusService.AdminSignatureForm;
import com.vi.tenantservice.api.service.TenantIdAllocationService;
import com.vi.tenantservice.api.service.TenantLegalProposalService;
import com.vi.tenantservice.api.service.TenantLegalVersionService;
import com.vi.tenantservice.api.service.TenantLegalVersionService.PublishedLegalTexts;
import com.vi.tenantservice.api.service.TenantPermissionPolicyService;
import com.vi.tenantservice.api.service.TenantService;
import com.vi.tenantservice.api.service.TranslationService;
import com.vi.tenantservice.api.service.consultingtype.ApplicationSettingsService;
import com.vi.tenantservice.api.service.consultingtype.ConsultingSettingsTelemetry;
import com.vi.tenantservice.api.service.consultingtype.ConsultingTypeService;
import com.vi.tenantservice.api.service.consultingtype.UserAdminService;
import com.vi.tenantservice.api.service.search.TenantSearchText;
import com.vi.tenantservice.api.tenant.SubdomainExtractor;
import com.vi.tenantservice.api.tenant.TenantResolverService;
import com.vi.tenantservice.api.validation.ErstantwortPublication;
import com.vi.tenantservice.api.validation.SubdomainValidator;
import com.vi.tenantservice.api.validation.TenantInputSanitizer;
import com.vi.tenantservice.config.security.AuthorisationService;
import com.vi.tenantservice.consultingtypeservice.generated.web.model.FullConsultingTypeResponseDTO;
import com.vi.tenantservice.useradminservice.generated.web.model.AdminResponseDTO;
import com.vi.tenantservice.useradminservice.generated.web.model.TenantDeletionResultDTO;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort.Direction;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClientException;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.server.ResponseStatusException;

/** Facade to encapsulate services and logic needed to manage tenants */
@Service
@RequiredArgsConstructor
@Slf4j
public class TenantServiceFacade {
  @org.springframework.beans.factory.annotation.Autowired
  private com.vi.tenantservice.config.security.TaskServiceIdentity taskIdentity;

  @org.springframework.beans.factory.annotation.Autowired
  private com.vi.tenantservice.config.security.TenantCreationContext creationContext;

  private static final int TECHNICAL_TENANT_ID = 0;

  /** AUTO create retries share the allocation service's retry budget (TEN-INV hardening). */
  private static final int MAX_AUTO_ID_CREATE_ATTEMPTS =
      TenantIdAllocationService.MAX_AUTO_ATTEMPTS;

  /** Column widths of tenant_dpa_admin_signature (changeset 0025) and the API contract. */
  private static final int MAX_SIGNER_FIELD_LENGTH = 255;

  private static final int MAX_LANGUAGE_LENGTH = 10;

  private final @NonNull TenantService tenantService;
  private final @NonNull TenantIdAllocationService tenantIdAllocationService;
  private final @NonNull TenantConverter tenantConverter;
  private final @NonNull TenantInputSanitizer tenantInputSanitizer;

  private final @NonNull SubdomainValidator subdomainValidator;
  @jakarta.persistence.PersistenceContext private jakarta.persistence.EntityManager entityManager;

  private final @NonNull TenantFacadeAuthorisationService tenantFacadeAuthorisationService;
  private final @NonNull AuthorisationService authorisationService;
  private final @NonNull TranslationService translationService;
  private final @NonNull ConsultingTypeService consultingTypeService;
  private final @NonNull ConsultingSettingsTelemetry settingsTelemetry;
  private final @NonNull SubdomainExtractor subdomainExtractor;
  private final @NonNull ApplicationSettingsService applicationSettingsService;

  private final @NonNull UserAdminService userAdminService;

  private final @NonNull ConsultingTypePatchDTOConverter consultingTypePatchDTOConverter;

  private final @NonNull TenantAdminControlsService tenantAdminControlsService;

  private final @NonNull TenantPermissionPolicyService tenantPermissionPolicyService;

  private final @NonNull NewTenantPresetService newTenantPresetService;

  private final @NonNull EffectivePermissionSettingsApplier effectivePermissionSettingsApplier;

  private final @NonNull EffectiveThemingApplier effectiveThemingApplier;

  private final @NonNull LegacyMasterSwitchResolver legacyMasterSwitchResolver;

  private final @NonNull InheritedBrandingEchoStripper inheritedBrandingEchoStripper;

  private final @NonNull TenantResolverService tenantResolverService;

  private final @NonNull TenantDpaService tenantDpaService;
  private final @NonNull TenantDpaStatusService tenantDpaStatusService;

  private final @NonNull SingleDomainTenantOverrideService singleDomainTenantOverrideService;

  private final @NonNull TenantLegalVersionService tenantLegalVersionService;

  private final @NonNull TenantLegalProposalService tenantLegalProposalService;

  private final @NonNull DeletionAuditReporter deletionAuditReporter;

  @Value("${feature.multitenancy.with.single.domain.enabled}")
  private boolean multitenancyWithSingleDomain;

  /**
   * How long the main tenant's images are reused, so a public tenant lookup does not call the
   * settings service every time. Short on purpose: a logo the platform admin just uploaded shows up
   * in the next mail within this window. 0 disables the cache.
   */
  @Value("${branding.main-tenant-images.cache-seconds:10}")
  private long mainTenantImagesCacheSeconds;

  private record MainTenantImages(Theming images, long loadedAtNanos) {}

  private final java.util.concurrent.atomic.AtomicReference<MainTenantImages> mainTenantImages =
      new java.util.concurrent.atomic.AtomicReference<>();

  public MultilingualTenantDTO createTenant(MultilingualTenantDTO tenantDTO) {
    log.info("Creating new tenant");
    assertCallerMayCreateThisTenant(tenantDTO);
    if (Boolean.FALSE.equals(tenantDTO.getActive())) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST,
          "New tenants start active; the assigned Träger administrator may pause them after creation");
    }
    MultilingualTenantDTO sanitizedTenantDTO = tenantInputSanitizer.sanitize(tenantDTO);
    validateCreateTenantInput(tenantDTO);
    // The sanitized value is the one that would be stored, so that is the one that is checked.
    subdomainValidator.validateOnCreate(sanitizedTenantDTO.getSubdomain());
    tenantAdminControlsService.stripTenantAdminControlsFromTenantDto(sanitizedTenantDTO);
    var entity = tenantConverter.toEntity(sanitizedTenantDTO);
    ErstantwortPublication.of(entity).requireDisclosureForChangeFrom(ErstantwortPublication.EMPTY);
    populateTenantSettingsAndActivationDates(entity, tenantDTO);
    validateSelectedOwnSmtp(entity, null, sanitizedTenantDTO);
    if (taskIdentity != null && taskIdentity.current("CONFIG_WIZARD")) {
      creationContext.validateConfiguration();
    }
    String reservationToken = tenantDTO.getTenantIdReservationToken();
    // T-W12: a Träger from public onboarding waits for the platform operator's approval.
    entity.setApproved(
        reservationToken == null || tenantFacadeAuthorisationService.isPlatformAdministrator());
    TenantEntity createdTenant = createWithIdAllocationRetry(entity, reservationToken);
    createDefaultConsultingTypeSettings(createdTenant, reservationToken);
    recordOnboardingDpaAcceptance(
        createdTenant, tenantDTO.getOnboardingDpaAcceptance(), reservationToken);
    if (reservationToken != null) {
      tenantIdAllocationService.confirmAssignment(createdTenant.getId(), reservationToken);
    }
    recordInitialLegalState(createdTenant);
    var createdTenantDto = tenantConverter.toMultilingualDTO(createdTenant);
    tenantAdminControlsService.enrichTenantDtoWithTenantAdminControls(createdTenantDto);
    return createdTenantDto;
  }

  /**
   * The tenant exists at this point; a failed history write or template offer must not undo it. A
   * missed offer is recoverable — the platform can send again.
   */
  private void recordInitialLegalState(TenantEntity createdTenant) {
    try {
      tenantLegalVersionService.saveRecordingPublications(
          PublishedLegalTexts.NONE, () -> createdTenant);
    } catch (RuntimeException e) {
      log.error("Could not record the initial legal texts of tenant {}", createdTenant.getId(), e);
    }
    try {
      tenantLegalProposalService.deliverLatestTemplatesTo(createdTenant.getId());
    } catch (RuntimeException e) {
      log.error(
          "Could not offer the latest platform legal templates to tenant {}",
          createdTenant.getId(),
          e);
    }
  }

  /**
   * Runs before anything is written. A Träger admin is refused outright (TenantService#352), so
   * there is no half-created tenant to roll back. A caller without the full create right (the
   * technical service identity) may only complete a public onboarding: the request must name an ID
   * that is currently RESERVED and carry a token. Whether the token matches is decided atomically
   * when the reservation is consumed.
   */
  private void assertCallerMayCreateThisTenant(MultilingualTenantDTO tenantDTO) {
    tenantFacadeAuthorisationService.assertMayCreateTenants();
    if (!tenantFacadeAuthorisationService.mayOnlyCreateReservedTenants()) {
      return;
    }
    Long id = tenantDTO.getId();
    if (id == null
        || isBlank(tenantDTO.getTenantIdReservationToken())
        || tenantIdAllocationService.getStatus(id) != TenantIdAllocationStatus.RESERVED) {
      throw new AccessDeniedException("Tenant creation requires an open ID reservation");
    }
  }

  /**
   * Persists the DPA acceptance a tenant admin gave while onboarding through a public invite link
   * (#569, TEN-INV-U9) as the tenant's append-only admin signature.
   *
   * <p>This runs INSIDE the tenant creation on purpose. The acceptance is the signature that makes
   * the new tenant's DPA status VALID, so a tenant must never exist without it — otherwise the
   * freshly onboarded admin logs in straight into the non-bypassable DPA blocker (U10) with nothing
   * to act on. Recording it from the caller after the creation returned could not be compensated:
   * the caller cannot restore a consumed ID reservation, whereas failing here reuses the very same
   * rollback the consulting-type provisioning uses — tenant row deleted, reservation restored to
   * RESERVED with its original token, so the invite link stays usable for a retry.
   */
  private void recordOnboardingDpaAcceptance(
      TenantEntity createdTenant, OnboardingDpaAcceptanceDTO acceptance, String reservationToken) {
    if (acceptance == null) {
      return;
    }
    try {
      if (!Boolean.TRUE.equals(acceptance.getAccepted())
          || isBlank(acceptance.getSignerUserId())
          || isBlank(acceptance.getSignerName())) {
        throw new TenantBadRequestException(
            "onboardingDpaAcceptance requires accepted=true, signerUserId and signerName");
      }
      tenantDpaStatusService.signOnboarding(
          createdTenant.getId(),
          bounded(acceptance.getSignerUserId(), MAX_SIGNER_FIELD_LENGTH, "signerUserId"),
          bounded(acceptance.getSignerUsername(), MAX_SIGNER_FIELD_LENGTH, "signerUsername"),
          parseDpaVersion(acceptance.getDpaVersion()),
          new AdminSignatureForm(
              bounded(acceptance.getSignerName(), MAX_SIGNER_FIELD_LENGTH, "signerName"),
              bounded(acceptance.getSignerPosition(), MAX_SIGNER_FIELD_LENGTH, "signerPosition"),
              bounded(acceptance.getSignerEmail(), MAX_SIGNER_FIELD_LENGTH, "signerEmail"),
              bounded(
                  acceptance.getSignerOrganisation(),
                  MAX_SIGNER_FIELD_LENGTH,
                  "signerOrganisation"),
              bounded(acceptance.getLanguage(), MAX_LANGUAGE_LENGTH, "language"),
              buildOnboardingFormDataJson(acceptance)));
    } catch (RuntimeException ex) {
      performRollback(createdTenant, reservationToken);
      log.error("Onboarding DPA acceptance failed ({})", ex.getClass().getSimpleName());
      throw ex;
    }
  }

  /** Verbatim JSON snapshot of the submitted onboarding acceptance (audit evidence). */
  private String buildOnboardingFormDataJson(OnboardingDpaAcceptanceDTO acceptance) {
    var formData = new LinkedHashMap<String, Object>();
    formData.put("signerName", acceptance.getSignerName());
    formData.put("signerPosition", acceptance.getSignerPosition());
    formData.put("signerEmail", acceptance.getSignerEmail());
    formData.put("signerOrganisation", acceptance.getSignerOrganisation());
    formData.put("language", acceptance.getLanguage());
    formData.put("accepted", acceptance.getAccepted());
    formData.put("dpaVersion", acceptance.getDpaVersion());
    formData.put("source", "PUBLIC_TENANT_ADMIN_ONBOARDING");
    return convertToJson(formData);
  }

  /**
   * The signer fields are PLAIN TEXT of an append-only legal record, so they are stored exactly as
   * the signer submitted them (#569). Running them through an HTML sanitizer entity-encoded the
   * audit trail — a stored value that no longer matches what was signed. They are never interpreted
   * as markup here; consumers encode them at RENDER time (the admin UI sanitizes its own output).
   *
   * <p>Verbatim is not unbounded: a value longer than its column is rejected rather than silently
   * truncated by the database. The API contract bounds these fields too ({@code maxLength} in
   * tenantservice.yaml); this guard keeps the invariant when the facade is reached directly.
   */
  private static String bounded(String value, int maxLength, String field) {
    if (value != null && value.length() > maxLength) {
      throw new TenantBadRequestException(
          "onboardingDpaAcceptance." + field + " exceeds " + maxLength + " characters");
    }
    return value;
  }

  private static LocalDateTime parseDpaVersion(String dpaVersion) {
    if (isBlank(dpaVersion)) {
      return null;
    }
    try {
      return LocalDateTime.parse(dpaVersion.trim());
    } catch (DateTimeParseException ex) {
      throw new TenantBadRequestException(
          "onboardingDpaAcceptance.dpaVersion is not a valid timestamp");
    }
  }

  private static boolean isBlank(String value) {
    return value == null || value.trim().isEmpty();
  }

  /**
   * Only a race for an automatically selected ID can succeed with a new candidate (TEN-INV-U1). A
   * requested ID or reservation is definitive. Its conflict remains HTTP 409.
   */
  private TenantEntity createWithIdAllocationRetry(TenantEntity entity, String reservationToken) {
    if (entity.getId() != null || reservationToken != null) {
      return tenantService.create(entity, reservationToken);
    }
    for (int attempt = 1; ; attempt++) {
      try {
        return tenantService.create(entity, null);
      } catch (TenantIdAllocationConflictException conflict) {
        if (attempt >= MAX_AUTO_ID_CREATE_ATTEMPTS) {
          tenantIdAllocationService.recordExhausted();
          throw new TenantIdAllocationExhaustedException(
              "Could not allocate an AUTO tenant ID after " + attempt + " attempts", conflict);
        }
        log.info("Lost the race for an AUTO tenant ID (attempt {}), retrying", attempt);
        entity.setId(null);
      }
    }
  }

  /**
   * Compensates a tenant creation whose consulting-type provisioning failed after commit. When the
   * creation consumed an open invite's reservation, the ledger row is restored to RESERVED with its
   * original token (the invite keeps its ID); a row created fresh in the failed creation is
   * deleted. If the tenant row itself cannot be deleted, the ASSIGNED ledger row is deliberately
   * kept: the ID is still occupied by the surviving tenant row, and deleting or restoring the
   * ledger row would let a second allocation hand out the same ID twice.
   */
  private void performRollback(TenantEntity createdTenant, String reservationToken) {
    if (removeIncompleteTenant(createdTenant)) {
      tenantIdAllocationService.rollbackAssignment(createdTenant.getId(), reservationToken);
    }
  }

  private boolean removeIncompleteTenant(TenantEntity createdTenant) {
    try {
      tenantService.delete(createdTenant);
      return true;
    } catch (RuntimeException ex) {
      log.error(
          "Could not remove incomplete tenant, keeping ID assigned ({})",
          ex.getClass().getSimpleName());
      return false;
    }
  }

  /**
   * Do not issue assignment proof for an incomplete registration. The ledger continues to block
   * reuse until an operator has checked the remote record. A matching proof also requires a tenant.
   */
  private void holdAssignmentForReconciliation(TenantEntity createdTenant) {
    if (removeIncompleteTenant(createdTenant)) {
      log.error("Incomplete tenant removed, ID remains assigned pending catalogue reconciliation");
    }
  }

  private void populateTenantSettingsAndActivationDates(
      TenantEntity entity, MultilingualTenantDTO tenantDTO) {
    setContentActivationDates(entity, tenantDTO);
    setDefaultTenantSettings(entity);
  }

  private void setDefaultTenantSettings(TenantEntity tenant) {
    var defaultTenantSettings = tenantService.getDefaultTenantSettings();
    if (defaultTenantSettings == null) {
      defaultTenantSettings = TenantSettings.builder().build();
    }
    // #251: the platform admin's current preset decides the conversation features of a new Träger
    var settings = newTenantPresetService.applyCurrentPlatformPreset(defaultTenantSettings);
    if (settings == null) {
      settings = TenantSettings.builder().build();
    }
    settings.setSmtpMode(TenantSmtpMode.PLATFORM);
    settings.setSmtp(null);
    // Topics are always on, whatever the default file or preset says. Decision:
    // https://github.com/OpenResilienceInitiative/ORISO-Frontend/issues/2926#issuecomment-7620392238
    settings.setFeatureTopicsEnabled(Boolean.TRUE);
    settings.setTopicsInRegistrationEnabled(Boolean.TRUE);
    tenant.setSettings(convertToJson(settings));
  }

  private void createDefaultConsultingTypeSettings(
      TenantEntity createdTenant, String reservationToken) {
    Long id = createdTenant.getId();
    try {
      var proof =
          taskIdentity != null && taskIdentity.current("CONFIG_WIZARD")
              ? creationContext.issue(id)
              : null;
      consultingTypeService.provisionNewTenant(id, proof);
    } catch (ResponseStatusException ex) {
      // Only compensate known refusals. A conflict can mean the catalogue already owns this ID.
      switch (ex.getStatusCode().value()) {
        case 400, 401, 403, 422 -> performRollback(createdTenant, reservationToken);
        default -> holdAssignmentForReconciliation(createdTenant);
      }
      throw ex;
    } catch (ConsultingSettingsOutcomeUnknownException ex) {
      holdAssignmentForReconciliation(createdTenant);
      throw ex;
    } catch (RestClientException ex) {
      // Client setup failed before dispatch. The service wraps failures during the actual POST.
      performRollback(createdTenant, reservationToken);
      throw new TenantBadRequestException(
          "Error while creating consulting types for tenant with id " + id);
    } catch (RuntimeException beforeDispatch) {
      // Signing, reading defaults and setting up authenticated headers can all fail locally.
      performRollback(createdTenant, reservationToken);
      throw beforeDispatch;
    }
  }

  public TenantApprovalDTO updatePlatformApproval(Long id, boolean approved) {
    tenantFacadeAuthorisationService.assertCanApproveTenant();
    var saved = tenantService.updatePlatformApproval(id, approved);
    return new TenantApprovalDTO(saved.getId(), saved.getApproved());
  }

  public TenantOperationalStatusDTO updateOperationalStatus(Long id, boolean active) {
    tenantFacadeAuthorisationService.assertUserCanManageOperationalStatus(id);
    var saved = tenantService.updateOperationalStatus(id, active);
    return new TenantOperationalStatusDTO(saved.getId(), saved.getActive());
  }

  @Transactional
  public MultilingualTenantDTO updateTenant(Long id, MultilingualTenantDTO tenantDTO) {
    tenantFacadeAuthorisationService.assertUserIsAuthorizedToAccessTenant(id);
    validateTenantInput(tenantDTO);
    MultilingualTenantDTO sanitizedTenantDTO = tenantInputSanitizer.sanitize(tenantDTO);

    log.info("Attempting to update tenant with id {}", id);
    return updateWithSanitizedInput(id, sanitizedTenantDTO);
  }

  /**
   * Deletes a Träger the way every deletion works (ORISO-Admin#1525, epic ORISO-Admin#1520): the
   * Träger is marked and switched off at once, and everything that belongs to it is marked in
   * UserService and AgencyService, so logins stop and invite links die now. The rows go with the
   * nightly jobs, and the Träger itself last, so nothing ever points at a Träger that no longer
   * exists.
   *
   * <p>Only the platform administrator in person may do this. The technical tenant and the main
   * tenant of single-domain multitenancy can never be deleted. Calling it again for a Träger
   * already in deletion repeats only the cascade, which picks up what was not marked before.
   *
   * @return what the cascade marked, and what it could not
   */
  public TenantDeletionResultDTO deleteTenant(Long id) {
    tenantFacadeAuthorisationService.assertCanDeleteTenant();

    if (id == TECHNICAL_TENANT_ID) {
      throw new TenantBadRequestException("Technical tenant cannot be deleted.");
    }
    TenantEntity tenant =
        tenantService
            .findTenantById(id)
            .orElseThrow(() -> new TenantNotFoundException("Tenant with id " + id + " not found"));
    assertNotMainTenant(tenant);

    // Committed before UserService is called: a failing cascade leaves the Träger marked and
    // switched off, and the next call (or the nightly run) picks up the rest.
    if (tenantService.markForDeletion(id)) {
      deletionAuditReporter.reportTenantScheduled(id);
    }

    try {
      return userAdminService.markTenantContentsForDeletion(id);
    } catch (RestClientException e) {
      log.error("Träger {} is marked, but its accounts could not be marked yet", id, e);
      throw new ResponseStatusException(
          HttpStatus.SERVICE_UNAVAILABLE,
          "The Träger is marked for deletion; its accounts and agencies could not be marked yet",
          e);
    }
  }

  /** Träger waiting for their final deletion; read by UserService's nightly job (#1525). */
  public List<Long> findTenantIdsMarkedForDeletion() {
    return tenantService.findTenantIdsMarkedForDeletion();
  }

  /**
   * The final step of a Träger deletion (ORISO-Admin#1525): removes the row together with its DPA
   * signature evidence. UserService's nightly job calls it only once nothing references the Träger
   * any more. Refuses a Träger that is not marked, so this route can never delete a Träger in use.
   * Transactional on purpose: the database cascade between the two was dropped (#179), so this
   * boundary is the only thing preventing a surviving Träger without its signature evidence.
   *
   * @throws TenantNotFoundException when the Träger is already gone, which the caller counts as
   *     done
   */
  @Transactional
  public void purgeTenantMarkedForDeletion(Long id) {
    TenantEntity tenant =
        tenantService
            .findTenantById(id)
            .orElseThrow(() -> new TenantNotFoundException("Tenant with id " + id + " not found"));
    if (tenant.getDeleteDate() == null || id == TECHNICAL_TENANT_ID) {
      throw new ResponseStatusException(
          HttpStatus.CONFLICT, "Only a Träger marked for deletion can be purged");
    }
    tenantDpaService.deleteSignaturesForTenant(id);
    tenantService.delete(tenant);
    log.info("Träger {} purged after its deletion was completed", id);
  }

  /**
   * In single-domain multitenancy the platform runs under its main tenant; deleting it would take
   * the platform down. Fails closed: when the setting cannot be read, nothing is deleted.
   */
  private void assertNotMainTenant(TenantEntity tenant) {
    if (!multitenancyWithSingleDomain) {
      return;
    }
    String mainSubdomain;
    try {
      var settings = applicationSettingsService.getApplicationSettings();
      var setting =
          settings == null ? null : settings.getMainTenantSubdomainForSingleDomainMultitenancy();
      mainSubdomain = setting == null ? null : setting.getValue();
    } catch (RuntimeException e) {
      log.error("Main tenant setting unavailable; not deleting tenant {}", tenant.getId(), e);
      throw new ResponseStatusException(
          HttpStatus.SERVICE_UNAVAILABLE, "Could not check whether this is the main tenant", e);
    }
    // A missing or blank setting cannot tell the main tenant apart: fail closed as when it cannot
    // be read at all.
    if (mainSubdomain == null || mainSubdomain.isBlank()) {
      log.error("Main tenant setting is not configured; not deleting tenant {}", tenant.getId());
      throw new ResponseStatusException(
          HttpStatus.SERVICE_UNAVAILABLE, "Could not check whether this is the main tenant");
    }
    if (mainSubdomain.equalsIgnoreCase(tenant.getSubdomain())) {
      throw new TenantValidationException(HttpStatusExceptionReason.MAIN_TENANT_NOT_DELETABLE);
    }
  }

  private void validateTenantInput(MultilingualTenantDTO tenantDTO) {
    var isoCountries = Arrays.stream(Locale.getISOLanguages()).toList();
    validateContent(tenantDTO, isoCountries);
    validateSettings(tenantDTO.getSettings());
    AssistantIdentityValidator.validate(tenantDTO.getTheming());
  }

  private void validateSettings(Settings settings) {
    if (settings != null && settings.getActiveLanguages() != null) {
      validateEachLanguageHasCorrectFormat(settings.getActiveLanguages());
    }
  }

  private void validateEachLanguageHasCorrectFormat(List<String> activeLanguages) {
    List<String> invalidLanguages =
        activeLanguages.stream()
            .filter(language -> language == null || language.length() != 2)
            .toList();
    if (!invalidLanguages.isEmpty()) {
      throw new TenantValidationException(
          HttpStatusExceptionReason.ID_MUST_BE_NULL_WHEN_CREATING_TENANT);
    }
  }

  private void validateCreateTenantInput(MultilingualTenantDTO tenantDTO) {
    // A tenant ID in the request switches the creation to manual allocation mode; it is
    // re-validated against the allocation ledger inside the creating transaction (TEN-INV-U1),
    // so no upfront ID check happens here.
    validateTenantInput(tenantDTO);
  }

  private void validateContent(MultilingualTenantDTO tenantDTO, List<String> isoCountries) {
    if (tenantDTO.getContent() != null) {
      validateTranslationKeys(
          isoCountries, getLanguageLowercaseKeys(tenantDTO.getContent().getImpressum()));
      validateTranslationKeys(
          isoCountries, getLanguageLowercaseKeys(tenantDTO.getContent().getPrivacy()));
      validateTranslationKeys(
          isoCountries, getLanguageLowercaseKeys(tenantDTO.getContent().getTermsAndConditions()));
      validateTranslationKeys(
          isoCountries, getLanguageLowercaseKeys(tenantDTO.getContent().getClaim()));
    }
  }

  private void validateTranslationKeys(List<String> isoCountries, List<String> keys) {
    boolean hasInvalidKey =
        keys.stream().anyMatch(key -> !isValidTranslationKey(isoCountries, key));
    if (hasInvalidKey) {
      throw new TenantValidationException(HttpStatusExceptionReason.LANGUAGE_KEY_NOT_VALID);
    }
  }

  private boolean isValidTranslationKey(List<String> isoCountries, String key) {
    if (isoCountries.contains(key)) {
      return true;
    }

    String metadataSuffix = "__meta";
    return key.endsWith(metadataSuffix)
        && isoCountries.contains(key.substring(0, key.length() - metadataSuffix.length()));
  }

  private static List<String> getLanguageLowercaseKeys(Map<String, String> translatedMap) {
    if (translatedMap == null) {
      return Lists.newArrayList();
    }
    return translatedMap.keySet().stream().map(String::toLowerCase).toList();
  }

  private MultilingualTenantDTO updateWithSanitizedInput(
      Long id, MultilingualTenantDTO sanitizedTenantDTO) {
    var tenantById = tenantService.findTenantById(id);
    if (tenantById.isPresent()) {
      // A request may already hold an old instance. Locking alone does not reread its fields.
      // Refresh before applying metadata so an omitted status keeps the latest committed value.
      entityManager.refresh(tenantById.get(), jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
      settingsTelemetry.trackWriteLockUntilCompletion();
      return updateExistingTenant(sanitizedTenantDTO, tenantById.get());
    } else {
      throw new TenantNotFoundException("Tenant with given id could not be found : " + id);
    }
  }

  private FullConsultingTypeResponseDTO updateExtendedSettingsAsConsultingType(
      Long tenantId, FullConsultingTypeResponseDTO current, ConsultingTypePatchDTO requested) {
    var changes = consultingTypePatchDTOConverter.changes(current, requested);
    if (changes.isEmpty()) {
      // A lookup that returned no type is a complete answer too.
      return current;
    }
    if (current == null) {
      // A-W3: create a missing type only when the request actually supplies settings.
      current = createMissingConsultingType(tenantId);
      if (current == null) {
        current = readAfterUnconfirmedResponse(tenantId);
      }
      ConsultingTypeService.requireMatchingWriteResult(Math.toIntExact(tenantId), current, null);
      changes = consultingTypePatchDTOConverter.changes(current, requested);
      if (changes.isEmpty()) {
        return current;
      }
    }
    // Compare submitted fields only. CTS fills in defaults for absent notifications and welcome
    // messages. Apply the same check to an immediate reply and to a 204 readback.
    Predicate<FullConsultingTypeResponseDTO> confirmsSettings =
        response -> consultingTypePatchDTOConverter.changes(response, requested).isEmpty();
    var saved =
        consultingTypeService.patchConsultingType(
            Math.toIntExact(tenantId), current.getId(), changes.orElseThrow(), confirmsSettings);
    if (saved != null) {
      return saved;
    }

    // Some upstream versions return 204. Reconcile once, never retry a write here.
    var readBack = readAfterUnconfirmedResponse(tenantId);
    ConsultingTypeService.requireMatchingPatchResult(
        Math.toIntExact(tenantId), current.getId(), readBack, confirmsSettings);
    return readBack;
  }

  /**
   * #380: a submitted {@code isVideoCallAllowed} is ignored and the derived value is synced
   * instead. ConsultingTypeService lets only {@code tenant-admin} change this switch, so for any
   * other caller it is left as stored there rather than failing the whole save; {@link
   * #syncConsultingSettings()} catches it up.
   */
  private ConsultingTypePatchDTO withDerivedCalls(
      Long tenantId,
      String settingsJson,
      FullConsultingTypeResponseDTO current,
      ConsultingTypePatchDTO requested) {
    var result = requested == null ? new ConsultingTypePatchDTO() : requested;
    result.setIsVideoCallAllowed(null);
    // Without a consulting type, the derived value alone is no reason to create one.
    boolean reachesConsultingType =
        current != null || consultingTypePatchDTOConverter.changes(null, result).isPresent();
    if (reachesConsultingType && authorisationService.hasRole(UserRole.TENANT_ADMIN.getValue())) {
      result.setIsVideoCallAllowed(
          legacyMasterSwitchResolver.effective(settingsJson, tenantId).getIsVideoCallAllowed());
    }
    return result;
  }

  /**
   * #380: brings the consulting type of every Träger in line with its derived {@code
   * isVideoCallAllowed}. It runs with the platform administrator's token, because
   * ConsultingTypeService accepts no other identity for this write and TenantService holds none of
   * its own. Safe to repeat: a consulting type that already matches is not written.
   */
  public ConsultingSettingsSyncResult syncConsultingSettings() {
    if (!tenantFacadeAuthorisationService.isPlatformAdministrator()) {
      throw new AccessDeniedException(
          "Only the platform administrator may sync consulting settings");
    }
    var result = new ConsultingSettingsSyncResult();
    for (var tenant : tenantService.getAllTenants()) {
      Long tenantId = tenant.getId();
      if (tenantId == TECHNICAL_TENANT_ID) {
        continue;
      }
      switch (syncCallSwitch(tenant)) {
        case UPDATED -> result.addUpdatedItem(tenantId);
        case UNCHANGED -> result.addUnchangedItem(tenantId);
        case MISSING -> result.addMissingItem(tenantId);
        case FAILED -> result.addFailedItem(tenantId);
      }
    }
    return result;
  }

  private enum CallSwitchSync {
    UPDATED,
    UNCHANGED,
    MISSING,
    FAILED
  }

  /** Writes one Träger's derived call switch with the caller's token. Never throws. */
  private CallSwitchSync syncCallSwitch(TenantEntity tenant) {
    Long tenantId = tenant.getId();
    try {
      var current = consultingTypeService.getConsultingTypesByTenantId(Math.toIntExact(tenantId));
      if (current == null) {
        return CallSwitchSync.MISSING;
      }
      var requested =
          new ConsultingTypePatchDTO()
              .isVideoCallAllowed(
                  legacyMasterSwitchResolver
                      .effective(tenant.getSettings(), tenantId)
                      .getIsVideoCallAllowed());
      if (consultingTypePatchDTOConverter.changes(current, requested).isEmpty()) {
        return CallSwitchSync.UNCHANGED;
      }
      updateExtendedSettingsAsConsultingType(tenantId, current, requested);
      return CallSwitchSync.UPDATED;
    } catch (RuntimeException failure) {
      log.warn(
          "Consulting settings sync failed for tenant {} ({})",
          tenantId,
          failure.getClass().getSimpleName());
      return CallSwitchSync.FAILED;
    }
  }

  private FullConsultingTypeResponseDTO readAfterUnconfirmedResponse(Long tenantId) {
    try {
      return consultingTypeService.getConsultingTypesByTenantId(Math.toIntExact(tenantId));
    } catch (RestClientException | ResponseStatusException e) {
      throw new ConsultingSettingsOutcomeUnknownException(e);
    }
  }

  /**
   * Like a PATCH, a create whose answer is lost or failed upstream may still have happened, so the
   * outcome is unknown (502). A refusal (4xx) stays what it is.
   */
  private FullConsultingTypeResponseDTO createMissingConsultingType(Long tenantId) {
    try {
      return consultingTypeService.createDefaultConsultingTypes(tenantId);
    } catch (ResponseStatusException e) {
      if (e.getStatusCode().is5xxServerError()) {
        throw new ConsultingSettingsOutcomeUnknownException(e);
      }
      throw e;
    } catch (RestClientException e) {
      throw new ConsultingSettingsOutcomeUnknownException(e);
    }
  }

  private MultilingualTenantDTO updateExistingTenant(
      MultilingualTenantDTO sanitizedTenantDTO, TenantEntity existingTenantEntity) {
    subdomainValidator.validateOnUpdate(
        sanitizedTenantDTO.getSubdomain(), existingTenantEntity.getSubdomain());
    // One snapshot for this save. The legal permission, inherited branding and subdomain
    // validation must agree, even if application settings change between requests.
    var settings = Suppliers.memoize(applicationSettingsService::getApplicationSettings);
    Supplier<String> mainSubdomain =
        () -> settings.get().getMainTenantSubdomainForSingleDomainMultitenancy().getValue();
    // Before the permission check: branding the form merely echoed from the platform is no change.
    // Only a submitted theme can echo platform branding; metadata-only updates never read tenant 0.
    if (existingTenantEntity.getId() != TECHNICAL_TENANT_ID
        && sanitizedTenantDTO.getTheming() != null) {
      tenantService
          .findTenantById((long) TECHNICAL_TENANT_ID)
          .ifPresent(
              platform ->
                  inheritedBrandingEchoStripper.strip(
                      sanitizedTenantDTO.getTheming(), existingTenantEntity, platform));
      inheritedBrandingEchoStripper.stripInheritedColours(
          sanitizedTenantDTO.getTheming(),
          existingTenantEntity,
          getPlatformTheming(translationService.getCurrentLanguageContext(), mainSubdomain));
    }
    // ORISO-Admin#1527: on every update path, an avatar set the client left out keeps its stored
    // value (an older Admin never sends them). After the echo stripping, so an inherited echo
    // still reads as unset; before the permission check, so a kept value is no change.
    AvatarSetFields.keepOmitted(sanitizedTenantDTO.getTheming(), existingTenantEntity);
    var tenantId = existingTenantEntity.getId();
    // Per save only. Authorization sometimes needs the value first. Guava also memoizes null.
    var current =
        Suppliers.memoize(
            () -> consultingTypeService.getConsultingTypesByTenantId(Math.toIntExact(tenantId)));
    tenantFacadeAuthorisationService.assertUserHasSufficientPermissionsToChangeAttributes(
        sanitizedTenantDTO,
        existingTenantEntity,
        () ->
            Optional.ofNullable(current.get())
                .map(FullConsultingTypeResponseDTO::getLanguageFormal)
                .orElse(null),
        settings);
    settingsTelemetry.recordSave();
    tenantAdminControlsService.stripTenantAdminControlsFromTenantDto(sanitizedTenantDTO);
    // toEntity mutates existingTenantEntity, so capture the stored settings first
    var existingSettingsJson = existingTenantEntity.getSettings();
    var publishedBefore = PublishedLegalTexts.of(existingTenantEntity);
    var firstReplyBefore = ErstantwortPublication.of(existingTenantEntity);
    var updatedEntity = tenantConverter.toEntity(existingTenantEntity, sanitizedTenantDTO);
    ErstantwortPublication.of(updatedEntity).requireDisclosureForChangeFrom(firstReplyBefore);
    if (sanitizedTenantDTO.getSettings() == null) {
      updatedEntity.setSettings(existingSettingsJson);
    }
    preserveStoredSmtpPassword(existingSettingsJson, updatedEntity);
    preserveStoredSmtpMode(existingSettingsJson, updatedEntity, sanitizedTenantDTO);
    validateSelectedOwnSmtp(updatedEntity, existingSettingsJson, sanitizedTenantDTO);
    preserveStoredGroupChatFormatFlags(existingSettingsJson, updatedEntity, sanitizedTenantDTO);
    preserveStoredOptOutFlags(existingSettingsJson, updatedEntity, sanitizedTenantDTO);
    preserveStoredAccountFlags(existingSettingsJson, updatedEntity, sanitizedTenantDTO);
    setContentActivationDates(updatedEntity, sanitizedTenantDTO);
    if (sanitizedTenantDTO.getSettings() != null) {
      updatedEntity.setSettings(
          legacyMasterSwitchResolver.withStoredLegacySwitches(
              updatedEntity.getSettings(), tenantId));
    }
    var entityToSave = updatedEntity;
    updatedEntity =
        tenantLegalVersionService.saveRecordingPublications(
            publishedBefore, () -> tenantService.update(entityToSave, mainSubdomain));
    var confirmedConsultingType =
        updateExtendedSettingsAsConsultingType(
            tenantId,
            current.get(),
            sanitizedTenantDTO.getSettings() == null
                ? null
                : withDerivedCalls(
                    tenantId,
                    updatedEntity.getSettings(),
                    current.get(),
                    sanitizedTenantDTO.getSettings().getExtendedSettings()));
    log.info("Tenant with id {} updated", existingTenantEntity.getId());
    return getConvertedAndEnrichedTenant(updatedEntity, confirmedConsultingType);
  }

  /**
   * The API is write-only for the SMTP password (#182): clients send it blank, absent or masked
   * when it should stay unchanged, so the stored value must survive the settings full-replace.
   */
  private void preserveStoredSmtpPassword(String existingSettingsJson, TenantEntity updatedEntity) {
    if (existingSettingsJson == null || updatedEntity.getSettings() == null) {
      return;
    }
    TenantSettings updatedSettings = convertFromJson(updatedEntity.getSettings());
    TenantSettings existingSettings = convertFromJson(existingSettingsJson);
    if (updatedSettings.getSmtp() == null) {
      if (existingSettings.getSmtpMode() == TenantSmtpMode.OWN
          && updatedSettings.getSmtpMode() != TenantSmtpMode.PLATFORM) {
        updatedSettings.setSmtp(existingSettings.getSmtp());
        updatedEntity.setSettings(convertToJson(updatedSettings));
      }
      return;
    }
    if (nonNull(updatedSettings.getSmtp().getPassword())
        && !updatedSettings.getSmtp().getPassword().isBlank()) {
      return;
    }
    if (existingSettings.getSmtp() == null
        || existingSettings.getSmtp().getPassword() == null
        || existingSettings.getSmtp().getPassword().isBlank()) {
      return;
    }
    updatedSettings.getSmtp().setPassword(existingSettings.getSmtp().getPassword());
    updatedEntity.setSettings(convertToJson(updatedSettings));
  }

  private void preserveStoredSmtpMode(
      String existingSettingsJson, TenantEntity updatedEntity, MultilingualTenantDTO tenantDTO) {
    if (existingSettingsJson == null || updatedEntity.getSettings() == null) {
      return;
    }
    if (tenantDTO.getSettings() != null && tenantDTO.getSettings().getSmtpMode() != null) {
      return;
    }
    TenantSettings updatedSettings = convertFromJson(updatedEntity.getSettings());
    updatedSettings.setSmtpMode(convertFromJson(existingSettingsJson).getSmtpMode());
    updatedEntity.setSettings(convertToJson(updatedSettings));
  }

  private void validateSelectedOwnSmtp(
      TenantEntity updatedEntity, String existingSettingsJson, MultilingualTenantDTO tenantDTO) {
    if (updatedEntity.getSettings() == null) {
      return;
    }
    TenantSettings settings = convertFromJson(updatedEntity.getSettings());
    if (settings.getSmtpMode() != TenantSmtpMode.OWN) {
      return;
    }
    var smtp = settings.getSmtp();
    if (smtp == null
        || !smtp.isEnabled()
        || smtp.getHost() == null
        || smtp.getHost().isBlank()
        || smtp.getFrom() == null
        || smtp.getFrom().isBlank()
        || smtp.getUsername() == null
        || smtp.getUsername().isBlank()
        || smtp.getPassword() == null
        || smtp.getPassword().isBlank()
        || smtp.getPort() == null
        || smtp.getPort() < 1
        || smtp.getPort() > 65535) {
      throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "TENANT_SMTP_INVALID");
    }
    boolean standardTransport =
        (smtp.getPort() == 465 && smtp.isSecure()) || (smtp.getPort() == 587 && !smtp.isSecure());
    if (standardTransport) {
      return;
    }
    boolean unchangedOwnTransport = false;
    if (existingSettingsJson != null) {
      TenantSettings existing = convertFromJson(existingSettingsJson);
      unchangedOwnTransport =
          existing.getSmtpMode() == TenantSmtpMode.OWN
              && existing.getSmtp() != null
              && smtp.getPort().equals(existing.getSmtp().getPort())
              && smtp.isSecure() == existing.getSmtp().isSecure();
    }
    boolean confirmed =
        tenantDTO.getSettings() != null
            && tenantDTO.getSettings().getSmtp() != null
            && Boolean.TRUE.equals(
                tenantDTO.getSettings().getSmtp().getNonstandardTransportConfirmed());
    if (!unchangedOwnTransport && !confirmed) {
      throw new ResponseStatusException(
          HttpStatus.UNPROCESSABLE_ENTITY, "TENANT_SMTP_TRANSPORT_CONFIRMATION_REQUIRED");
    }
  }

  /**
   * The #250 split-format flags ({@code featureInternalGroupChatEnabled}, {@code
   * featureSelfHelpGroupsEnabled}) are explicit stored overrides. Like the SMTP password, they must
   * survive the settings full-replace: a request that omits them (any update from a client that
   * does not carry the fields) would blank them, and {@link TenantSettings#applyDefaults()} would
   * then re-derive them from {@code featureGroupChatV2Enabled} on read, silently flipping a stored
   * override. Retain the stored value whenever the request omits the field; a non-null request
   * value still overrides it.
   */
  private void preserveStoredGroupChatFormatFlags(
      String existingSettingsJson, TenantEntity updatedEntity, MultilingualTenantDTO tenantDTO) {
    if (existingSettingsJson == null || updatedEntity.getSettings() == null) {
      return;
    }
    Settings requestSettings = tenantDTO.getSettings();
    boolean internalOmitted =
        requestSettings == null || requestSettings.getFeatureInternalGroupChatEnabled() == null;
    boolean selfHelpOmitted =
        requestSettings == null || requestSettings.getFeatureSelfHelpGroupsEnabled() == null;
    if (!internalOmitted && !selfHelpOmitted) {
      return;
    }
    TenantSettings existingSettings = convertFromJson(existingSettingsJson);
    TenantSettings updatedSettings = convertFromJson(updatedEntity.getSettings());
    if (internalOmitted) {
      updatedSettings.setFeatureInternalGroupChatEnabled(
          existingSettings.getFeatureInternalGroupChatEnabled());
    }
    if (selfHelpOmitted) {
      updatedSettings.setFeatureSelfHelpGroupsEnabled(
          existingSettings.getFeatureSelfHelpGroupsEnabled());
    }
    updatedEntity.setSettings(convertToJson(updatedSettings));
  }

  /**
   * TS#331 / UserService#1662 / Frontend#1870: the "Direkteinladung erlauben", guest-account-mode
   * and agency-link-label flags are stored opt-outs. A request that omits them (any client that
   * predates the fields) must not blank a stored {@code false}, which {@link
   * TenantSettings#applyDefaults()} would then read back as {@code true}. A non-null request value
   * still overrides the stored one.
   */
  private void preserveStoredOptOutFlags(
      String existingSettingsJson, TenantEntity updatedEntity, MultilingualTenantDTO tenantDTO) {
    if (existingSettingsJson == null || updatedEntity.getSettings() == null) {
      return;
    }
    Settings request = tenantDTO.getSettings();
    List<StoredOptOutFlag> omitted =
        STORED_OPT_OUT_FLAGS.stream()
            .filter(flag -> request == null || flag.requestValue().apply(request) == null)
            .toList();
    if (omitted.isEmpty()) {
      return;
    }
    TenantSettings existingSettings = convertFromJson(existingSettingsJson);
    TenantSettings updatedSettings = convertFromJson(updatedEntity.getSettings());
    omitted.forEach(
        flag -> flag.store().accept(updatedSettings, flag.stored().apply(existingSettings)));
    updatedEntity.setSettings(convertToJson(updatedSettings));
  }

  private record StoredOptOutFlag(
      java.util.function.Function<Settings, Boolean> requestValue,
      java.util.function.Function<TenantSettings, Boolean> stored,
      java.util.function.BiConsumer<TenantSettings, Boolean> store) {}

  private static final List<StoredOptOutFlag> STORED_OPT_OUT_FLAGS =
      List.of(
          new StoredOptOutFlag(
              Settings::getFeatureMultipleSupervisorsEnabled,
              TenantSettings::getFeatureMultipleSupervisorsEnabled,
              TenantSettings::setFeatureMultipleSupervisorsEnabled),
          new StoredOptOutFlag(
              Settings::getFeatureAgencyLinkLabelEnabled,
              TenantSettings::getFeatureAgencyLinkLabelEnabled,
              TenantSettings::setFeatureAgencyLinkLabelEnabled),
          new StoredOptOutFlag(
              Settings::getFeatureDirectInviteChatEnabled,
              TenantSettings::getFeatureDirectInviteChatEnabled,
              TenantSettings::setFeatureDirectInviteChatEnabled),
          new StoredOptOutFlag(
              Settings::getFeatureDirectInviteAudioEnabled,
              TenantSettings::getFeatureDirectInviteAudioEnabled,
              TenantSettings::setFeatureDirectInviteAudioEnabled),
          new StoredOptOutFlag(
              Settings::getFeatureDirectInviteVideoEnabled,
              TenantSettings::getFeatureDirectInviteVideoEnabled,
              TenantSettings::setFeatureDirectInviteVideoEnabled),
          new StoredOptOutFlag(
              Settings::getFeatureGuestAccountTemporaryChatEnabled,
              TenantSettings::getFeatureGuestAccountTemporaryChatEnabled,
              TenantSettings::setFeatureGuestAccountTemporaryChatEnabled),
          new StoredOptOutFlag(
              Settings::getFeatureGuestAccountGuestChoosesChatEnabled,
              TenantSettings::getFeatureGuestAccountGuestChoosesChatEnabled,
              TenantSettings::setFeatureGuestAccountGuestChoosesChatEnabled),
          new StoredOptOutFlag(
              Settings::getFeatureGuestAccountPermanentChatEnabled,
              TenantSettings::getFeatureGuestAccountPermanentChatEnabled,
              TenantSettings::setFeatureGuestAccountPermanentChatEnabled),
          new StoredOptOutFlag(
              Settings::getFeatureGuestAccountTemporaryAudioEnabled,
              TenantSettings::getFeatureGuestAccountTemporaryAudioEnabled,
              TenantSettings::setFeatureGuestAccountTemporaryAudioEnabled),
          new StoredOptOutFlag(
              Settings::getFeatureGuestAccountGuestChoosesAudioEnabled,
              TenantSettings::getFeatureGuestAccountGuestChoosesAudioEnabled,
              TenantSettings::setFeatureGuestAccountGuestChoosesAudioEnabled),
          new StoredOptOutFlag(
              Settings::getFeatureGuestAccountPermanentAudioEnabled,
              TenantSettings::getFeatureGuestAccountPermanentAudioEnabled,
              TenantSettings::setFeatureGuestAccountPermanentAudioEnabled),
          new StoredOptOutFlag(
              Settings::getFeatureGuestAccountTemporaryVideoEnabled,
              TenantSettings::getFeatureGuestAccountTemporaryVideoEnabled,
              TenantSettings::setFeatureGuestAccountTemporaryVideoEnabled),
          new StoredOptOutFlag(
              Settings::getFeatureGuestAccountGuestChoosesVideoEnabled,
              TenantSettings::getFeatureGuestAccountGuestChoosesVideoEnabled,
              TenantSettings::setFeatureGuestAccountGuestChoosesVideoEnabled),
          new StoredOptOutFlag(
              Settings::getFeatureGuestAccountPermanentVideoEnabled,
              TenantSettings::getFeatureGuestAccountPermanentVideoEnabled,
              TenantSettings::setFeatureGuestAccountPermanentVideoEnabled));

  private void preserveStoredAccountFlags(
      String existingSettingsJson, TenantEntity updatedEntity, MultilingualTenantDTO tenantDTO) {
    if (existingSettingsJson == null || updatedEntity.getSettings() == null) return;
    Settings request = tenantDTO.getSettings();
    TenantSettings existingSettings = convertFromJson(existingSettingsJson);
    TenantSettings updatedSettings = convertFromJson(updatedEntity.getSettings());
    if (request == null
        || request.getFeatureAskerEmailCollectionAgencyCounsellingEnabled() == null) {
      updatedSettings.setFeatureAskerEmailCollectionAgencyCounsellingEnabled(
          existingSettings.getFeatureAskerEmailCollectionAgencyCounsellingEnabled());
    }
    if (request == null || request.getFeatureAskerEmailCollectionSelfHelpEnabled() == null) {
      updatedSettings.setFeatureAskerEmailCollectionSelfHelpEnabled(
          existingSettings.getFeatureAskerEmailCollectionSelfHelpEnabled());
    }
    if (request == null
        || request.getFeatureDisplayNameEditableAgencyCounsellingEnabled() == null) {
      updatedSettings.setFeatureDisplayNameEditableAgencyCounsellingEnabled(
          existingSettings.getFeatureDisplayNameEditableAgencyCounsellingEnabled());
    }
    if (request == null || request.getFeatureDisplayNameEditableLiveChatEnabled() == null) {
      updatedSettings.setFeatureDisplayNameEditableLiveChatEnabled(
          existingSettings.getFeatureDisplayNameEditableLiveChatEnabled());
    }
    if (request == null || request.getFeatureDisplayNameEditableSelfHelpEnabled() == null) {
      updatedSettings.setFeatureDisplayNameEditableSelfHelpEnabled(
          existingSettings.getFeatureDisplayNameEditableSelfHelpEnabled());
    }
    updatedEntity.setSettings(convertToJson(updatedSettings));
  }

  private void setContentActivationDates(TenantEntity entity, MultilingualTenantDTO tenantDTO) {
    MultilingualContent content = tenantDTO.getContent();

    if (content == null) {
      return;
    }

    if (content.getConfirmPrivacy() != null && content.getConfirmPrivacy()) {
      entity.setContentPrivacyActivationDate(LocalDateTime.now());
    }

    if (content.getConfirmTermsAndConditions() != null && content.getConfirmTermsAndConditions()) {
      entity.setContentTermsAndConditionsActivationDate(LocalDateTime.now());
    }
  }

  public Optional<TenantDTO> findTenantById(Long id) {
    // The invite flow checks the tenant's licence limit with the setup actor's token.
    tenantFacadeAuthorisationService.assertUserIsAuthorizedToReadTenant(id, "INVITE_RESERVATIONS");
    var tenantById = tenantService.findTenantDataById(id);
    if (tenantById.isEmpty()) {
      return Optional.empty();
    }
    var tenantDTO =
        tenantConverter.toDTO(tenantById.get(), translationService.getCurrentLanguageContext());
    deriveLegacySwitches(tenantDTO.getSettings(), tenantById.get());
    tenantAdminControlsService.enrichTenantDtoWithTenantAdminControls(tenantDTO);
    return Optional.of(tenantDTO);
  }

  public Optional<com.vi.tenantservice.api.model.AccountProvisioningPolicy>
      findAccountProvisioningPolicy(Long id) {
    tenantFacadeAuthorisationService.assertUserIsAuthorizedToReadTenant(id, "CONFIG_WIZARD");
    return tenantService
        .findTenantDataById(id)
        .map(
            tenant ->
                new com.vi.tenantservice.api.model.AccountProvisioningPolicy(
                    tenant.getId(), tenant.getLicensingAllowedNumberOfUsers()));
  }

  public Optional<com.vi.tenantservice.api.model.SystemEmailContext> findSystemEmailContext(
      Long id) {
    tenantFacadeAuthorisationService.assertUserIsAuthorizedToReadTenant(
        id, "NOTIFICATION_DISPATCH");
    return tenantService
        .findTenantDataById(id)
        .map(
            tenant -> {
              TenantSettings settings = convertFromJson(tenant.getSettings());
              TenantDTO dto =
                  tenantConverter.toDTO(tenant, translationService.getCurrentLanguageContext());
              return com.vi.tenantservice.api.model.SystemEmailContext.from(dto, settings);
            });
  }

  private MultilingualTenantDTO getConvertedAndEnrichedTenant(TenantData tenantEntity) {
    return getConvertedAndEnrichedTenant(
        tenantEntity,
        consultingTypeService.getConsultingTypesByTenantId(Math.toIntExact(tenantEntity.getId())));
  }

  private MultilingualTenantDTO getConvertedAndEnrichedTenant(
      TenantData tenantEntity, FullConsultingTypeResponseDTO consultingType) {
    var multilingualTenantDTO = tenantConverter.toMultilingualDTO(tenantEntity);
    tenantAdminControlsService.enrichTenantDtoWithTenantAdminControls(multilingualTenantDTO);
    enrichWithAdminDataIfSuperadmin(multilingualTenantDTO);
    enrichWithConsultingTypeSettings(multilingualTenantDTO, consultingType);
    var settings = multilingualTenantDTO.getSettings();
    deriveLegacySwitches(settings, tenantEntity);
    // extendedSettings stays the consulting type's own values: a drift from the derived switch must
    // stay visible to the administrator, who can then repair it.
    return multilingualTenantDTO;
  }

  public ChatRecoverySettings getChatRecoverySettings() {
    assertSuperAdmin();
    return tenantAdminControlsService.getChatRecoverySettings();
  }

  public ChatRecoverySettings updateChatRecoverySettings(ChatRecoverySettings settings) {
    assertSuperAdmin();
    return tenantAdminControlsService.updateChatRecoverySettings(settings);
  }

  public AccountInactivitySettings getAccountInactivitySettings() {
    assertSuperAdmin();
    return tenantAdminControlsService.getAccountInactivitySettings();
  }

  public AccountInactivitySettings updateAccountInactivitySettings(
      AccountInactivitySettings settings) {
    assertSuperAdmin();
    return tenantAdminControlsService.updateAccountInactivitySettings(settings);
  }

  public SessionPolicySettings getSessionPolicySettings() {
    assertSuperAdmin();
    return tenantAdminControlsService.getSessionPolicySettings();
  }

  public SessionPolicySettings updateSessionPolicySettings(SessionPolicySettings settings) {
    assertSuperAdmin();
    return tenantAdminControlsService.updateSessionPolicySettings(
        settings, authorisationService.getUsername(), authorisationService.getUserId());
  }

  public java.util.List<SessionPolicyChange> getSessionPolicyHistory() {
    assertSuperAdmin();
    return tenantAdminControlsService.getSessionPolicyHistory();
  }

  public TenantAdminControls getTenantAdminControls() {
    assertSuperAdmin();
    return tenantAdminControlsService.getControls();
  }

  public TenantAdminControls updateTenantAdminControls(TenantAdminControls tenantAdminControls) {
    assertSuperAdmin();
    var updated = tenantAdminControlsService.updateControls(tenantAdminControls);
    // #380: a platform rule can change every Träger's derived call switch, and only now is a
    // platform administrator's token at hand. The saved controls stand if the sync fails.
    if (tenantFacadeAuthorisationService.isPlatformAdministrator()) {
      syncConsultingSettings();
    }
    return updated;
  }

  public TenantPermissionPolicies getTenantPermissionPolicies(Long tenantId) {
    tenantFacadeAuthorisationService.assertUserIsAuthorizedToReadTenant(tenantId, "RUNTIME_POLICY");
    return toTenantPermissionPolicies(
        tenantId,
        tenantPermissionPolicyService.getResolvedPolicies(tenantId),
        tenantPermissionPolicyService.getResolvedCaseHandoverPolicies(tenantId),
        tenantPermissionPolicyService.getResolvedInternalGroupChatPolicies(tenantId),
        tenantPermissionPolicyService.getResolvedCalendarPolicies(tenantId),
        tenantPermissionPolicyService.getResolvedCaseSharingPolicies(tenantId));
  }

  public TenantPermissionPolicies updateTenantPermissionPolicies(
      Long tenantId, TenantPermissionPolicies request) {
    tenantFacadeAuthorisationService.assertUserIsAuthorizedToAccessTenant(tenantId);
    if (request == null || !tenantId.equals(request.getTenantId())) {
      throw new TenantBadRequestException("Path tenant id must match request tenant id");
    }
    tenantPermissionPolicyService.saveOverrides(
        tenantId,
        request.getPolicies().entrySet().stream()
            .collect(
                java.util.stream.Collectors.toUnmodifiableMap(
                    Map.Entry::getKey,
                    entry ->
                        new com.vi.tenantservice.api.policy.PolicyValue<>(
                            entry.getValue().getValue(),
                            com.vi.tenantservice.api.policy.PermissionPolicyMode.valueOf(
                                entry.getValue().getMode().name())))),
        request.getCaseHandoverPolicies(),
        request.getInternalGroupChat(),
        request.getCalendar(),
        request.getCaseSharing());
    syncCallSwitchAfterTileChange(tenantId);
    return getTenantPermissionPolicies(tenantId);
  }

  /**
   * #380: ConsultingTypeService refuses this write from a {@code single-tenant-admin}, and
   * TenantService has no identity of its own. Their change leaves the consulting type as it is; the
   * admin read shows that value, and a platform administrator's sync repairs it.
   */
  private void syncCallSwitchAfterTileChange(Long tenantId) {
    if (tenantId == TECHNICAL_TENANT_ID) {
      return;
    }
    if (!authorisationService.hasRole(UserRole.TENANT_ADMIN.getValue())) {
      log.warn("Consulting call switch of tenant {} not synced: caller may not write it", tenantId);
      return;
    }
    tenantService.findTenantById(tenantId).ifPresent(this::syncCallSwitch);
  }

  private TenantPermissionPolicies toTenantPermissionPolicies(
      Long tenantId,
      Map<String, com.vi.tenantservice.api.policy.ResolvedPolicyValue<Boolean>> policies,
      com.vi.tenantservice.api.model.CaseHandoverPolicies caseHandoverPolicies,
      com.vi.tenantservice.api.model.InternalGroupChatPolicies internalGroupChat,
      com.vi.tenantservice.api.model.CalendarPolicies calendar,
      com.vi.tenantservice.api.model.CaseSharingPolicies caseSharing) {
    return new TenantPermissionPolicies(
            tenantId,
            policies.entrySet().stream()
                .collect(
                    java.util.stream.Collectors.toUnmodifiableMap(
                        Map.Entry::getKey,
                        entry ->
                            new BooleanPermissionPolicy(
                                    entry.getValue().value(),
                                    com.vi.tenantservice.api.model.PermissionPolicyMode.valueOf(
                                        entry.getValue().mode().name()))
                                .inherited(entry.getValue().inherited()))))
        .caseHandoverPolicies(caseHandoverPolicies)
        .internalGroupChat(internalGroupChat)
        .calendar(calendar)
        .caseSharing(caseSharing);
  }

  private void assertSuperAdmin() {
    if (!tenantFacadeAuthorisationService.isSuperAdmin()) {
      throw new AccessDeniedException("Only super admin can manage platform tenant admin controls");
    }
  }

  private void enrichWithConsultingTypeSettings(
      MultilingualTenantDTO multilingualTenantDTO, FullConsultingTypeResponseDTO consultingType) {
    if (consultingType != null) {
      multilingualTenantDTO
          .getSettings()
          .setExtendedSettings(
              consultingTypePatchDTOConverter.convertConsultingTypePatchDTO(consultingType));
    }
  }

  private void enrichWithAdminDataIfSuperadmin(MultilingualTenantDTO multilingualTenantDTO) {
    if (authorisationService.hasAuthority(AuthorityValue.GET_TENANT_ADMIN_DATA)) {
      enrichWithAdminData(
          multilingualTenantDTO.getId().intValue(), multilingualTenantDTO::setAdminEmails);
    }
  }

  private void enrichWithAdminData(
      final Integer tenantId, final Consumer<List<String>> setAdminEmailsConsumer) {
    List<AdminResponseDTO> tenantAdmins = new ArrayList<>();
    try {
      tenantAdmins = userAdminService.getTenantAdmins(tenantId);
    } catch (Exception ex) {
      log.warn(
          "Could not resolve tenant-admin emails for tenant {}. Returning tenant without adminEmails.",
          tenantId,
          ex);
    }
    if (tenantAdmins != null && !tenantAdmins.isEmpty()) {
      log.debug("Enriching tenant with admin email data");
      setAdminEmailsConsumer.accept(getAdminEmails(tenantAdmins));
    } else {
      log.debug("No tenant admins found for a given tenant {}", tenantId);
    }
  }

  private List<String> getAdminEmails(List<AdminResponseDTO> tenantAdmins) {
    return tenantAdmins.stream()
        .map(admin -> admin.getEmbedded() != null ? admin.getEmbedded().getEmail() : "")
        .toList();
  }

  public Optional<MultilingualTenantDTO> findMultilingualTenantById(Long id) {
    tenantFacadeAuthorisationService.assertUserIsAuthorizedToReadTenant(id);
    var tenantById = tenantService.findTenantDataById(id);
    return tenantById.isEmpty()
        ? Optional.empty()
        : Optional.of(getConvertedAndEnrichedTenant(tenantById.get()));
  }

  public Optional<RestrictedTenantDTO> findRestrictedTenantById(Long id) {
    var tenantById = tenantService.findRestrictedTenantDataById(id);

    String lang = translationService.getCurrentLanguageContext();
    return tenantById.isEmpty()
        ? Optional.empty()
        : Optional.of(
            withEffectivePermissions(
                tenantConverter.toRestrictedTenantDTO(tenantById.get(), lang)));
  }

  public List<RestrictedTenantDTO> findRestrictedTenantsByIds(Set<Long> ids) {
    String lang = translationService.getCurrentLanguageContext();
    TenantAdminControls controls = tenantAdminControlsService.getControls();
    Theming platformTheming = getPlatformTheming(lang);
    List<RestrictedTenantDTO> tenants =
        tenantService.findRestrictedTenantDataByIds(ids).stream()
            .flatMap(
                tenant -> {
                  try {
                    return java.util.stream.Stream.of(
                        tenantConverter.toRestrictedTenantDTO(tenant, lang));
                  } catch (TenantSettingsUnavailableException unreadable) {
                    log.warn("Omitting tenant {} with unreadable settings", tenant.getId());
                    return java.util.stream.Stream.empty();
                  }
                })
            .toList();
    Set<Long> resolvedTenantIds =
        tenants.stream()
            .map(RestrictedTenantDTO::getId)
            .collect(java.util.stream.Collectors.toSet());
    Map<Long, Map<String, com.vi.tenantservice.api.policy.ResolvedPolicyValue<Boolean>>>
        policiesByTenant = tenantPermissionPolicyService.getResolvedPolicies(resolvedTenantIds);
    Map<Long, com.vi.tenantservice.api.model.InternalGroupChatPolicies> internalGroupChatByTenant =
        tenantPermissionPolicyService.getResolvedInternalGroupChatPolicies(
            policiesByTenant.keySet());
    Map<Long, com.vi.tenantservice.api.model.CalendarPolicies> calendarByTenant =
        tenantPermissionPolicyService.getResolvedCalendarPolicies(policiesByTenant.keySet());
    Map<Long, com.vi.tenantservice.api.model.CaseSharingPolicies> caseSharingByTenant =
        tenantPermissionPolicyService.getResolvedCaseSharingPolicies(policiesByTenant.keySet());
    return tenants.stream()
        .filter(dto -> internalGroupChatByTenant.containsKey(dto.getId()))
        .filter(dto -> calendarByTenant.containsKey(dto.getId()))
        .filter(dto -> caseSharingByTenant.containsKey(dto.getId()))
        .map(
            dto ->
                withEffectiveSettings(
                    dto,
                    controls,
                    platformTheming,
                    policiesByTenant.get(dto.getId()),
                    internalGroupChatByTenant.get(dto.getId()),
                    calendarByTenant.get(dto.getId()),
                    caseSharingByTenant.get(dto.getId())))
        .toList();
  }

  /**
   * Bakes the platform admin controls into the public settings so the counselling app receives
   * effective feature flags (forced-off disabled, enforced-on locked on) without seeing the
   * controls themselves. See ADR-013 P4.
   */
  /** Replaces only the two legacy switches; the other admin settings stay the tenant's own. */
  private void deriveLegacySwitches(Settings settings, TenantData tenant) {
    if (settings == null) {
      return;
    }
    var effective = legacyMasterSwitchResolver.effective(tenant.getSettings(), tenant.getId());
    settings.setIsVideoCallAllowed(effective.getIsVideoCallAllowed());
    settings.setFeatureGroupChatV2Enabled(effective.getFeatureGroupChatV2Enabled());
  }

  private RestrictedTenantDTO withEffectivePermissions(RestrictedTenantDTO dto) {
    return dto == null ? null : withEffectivePermissions(dto, dto.getId());
  }

  /**
   * Same as {@link #withEffectivePermissions(RestrictedTenantDTO)} for the single-domain override
   * paths, where the DTO keeps the main tenant's id although its settings belong to the resolved
   * tenant. The recipient scope of internal group chats and the calendar visibility are privacy
   * boundaries, so they are resolved for {@code resolvedTenantId}, never for the main tenant (#319,
   * #365).
   */
  private RestrictedTenantDTO withEffectivePermissions(
      RestrictedTenantDTO dto, Long resolvedTenantId) {
    if (dto == null) {
      return null;
    }
    String lang = translationService.getCurrentLanguageContext();
    return withEffectiveSettings(
        dto,
        tenantAdminControlsService.getControls(),
        getPlatformTheming(lang),
        publicPoliciesForResolvedTenant(dto, resolvedTenantId),
        tenantPermissionPolicyService.getResolvedInternalGroupChatPolicies(resolvedTenantId),
        tenantPermissionPolicyService.getResolvedCalendarPolicies(resolvedTenantId),
        tenantPermissionPolicyService.getResolvedCaseSharingPolicies(resolvedTenantId));
  }

  /**
   * Keeps selected-Träger account privacy authoritative when shared-domain branding masks its id.
   */
  private Map<String, com.vi.tenantservice.api.policy.ResolvedPolicyValue<Boolean>>
      publicPoliciesForResolvedTenant(RestrictedTenantDTO dto, Long resolvedTenantId) {
    var policies = tenantPermissionPolicyService.getResolvedPolicies(dto.getId());
    if (java.util.Objects.equals(dto.getId(), resolvedTenantId)) return policies;
    var selected = tenantPermissionPolicyService.getResolvedPolicies(resolvedTenantId);
    var combined = new java.util.LinkedHashMap<>(policies);
    for (var feature :
        java.util.List.of(
            com.vi.tenantservice.api.policy.PermissionFeature.ASKER_DISPLAY_NAME,
            com.vi.tenantservice.api.policy.PermissionFeature.ASKER_EMAIL,
            com.vi.tenantservice.api.policy.PermissionFeature
                .ASKER_EMAIL_COLLECTION_AGENCY_COUNSELLING,
            com.vi.tenantservice.api.policy.PermissionFeature.ASKER_DISPLAY_NAME_AGENCY_COUNSELLING,
            com.vi.tenantservice.api.policy.PermissionFeature.ASKER_DISPLAY_NAME_LIVE_CHAT,
            com.vi.tenantservice.api.policy.PermissionFeature.ASKER_DISPLAY_NAME_SELF_HELP,
            com.vi.tenantservice.api.policy.PermissionFeature.ASKER_EMAIL_COLLECTION_SELF_HELP,
            // derived from the selected tenant's case sharing mode (#374)
            com.vi.tenantservice.api.policy.PermissionFeature.CASE_HANDOVER)) {
      // Missing selected authority must never fall back to a permissive main-tenant value.
      var selectedPolicy = selected.get(feature.apiKey());
      if (selectedPolicy == null) combined.remove(feature.apiKey());
      else combined.put(feature.apiKey(), selectedPolicy);
    }
    return combined;
  }

  /**
   * Applies every platform-level effect the public tenant payload owes the counselling app:
   * resolved permission policies, the platform admin controls, and inherited platform branding.
   *
   * <p>Order matters. Policies are applied first and controls last. {@code applyTo} only writes
   * where the platform is non-neutral (allowed==false forces off, enforced==true forces on) and
   * leaves every other flag untouched, so applying it last keeps a platform prohibition
   * authoritative over a per-tenant ENFORCED policy, while a neutral platform still lets the tenant
   * policy stand. The reverse order would let a tenant policy re-enable a feature the platform
   * forbids.
   */
  private RestrictedTenantDTO withEffectiveSettings(
      RestrictedTenantDTO dto,
      TenantAdminControls controls,
      Theming platformTheming,
      Map<String, com.vi.tenantservice.api.policy.ResolvedPolicyValue<Boolean>> resolvedPolicies,
      com.vi.tenantservice.api.model.InternalGroupChatPolicies internalGroupChat,
      com.vi.tenantservice.api.model.CalendarPolicies calendar,
      com.vi.tenantservice.api.model.CaseSharingPolicies caseSharing) {
    if (dto != null) {
      dto.setInternalGroupChat(internalGroupChat);
      dto.setCalendar(calendar);
      dto.setCaseSharing(caseSharing);
      Map<String, BooleanPermissionPolicy> policies =
          EffectivePermissionSettingsApplier.toBooleanPolicies(resolvedPolicies);
      dto.setPermissionPolicies(policies);
      // A tenant without stored settings reads sparse, without any tile.
      boolean hasTiles =
          dto.getSettings() != null && dto.getSettings().getFeatureCallsEnabled() != null;
      effectivePermissionSettingsApplier.applyPolicies(dto.getSettings(), policies);
      effectivePermissionSettingsApplier.applyTo(dto.getSettings(), controls);
      // #380: after every policy and control, so nothing overrides a tile.
      if (hasTiles) {
        LegacyMasterSwitches.derive(dto.getSettings());
      } else if (dto.getSettings() != null) {
        // The signed-in reads derive both switches from the defaults; this read must agree.
        var defaults = legacyMasterSwitchResolver.effective(null, dto.getId());
        dto.getSettings()
            .isVideoCallAllowed(defaults.getIsVideoCallAllowed())
            .featureGroupChatV2Enabled(defaults.getFeatureGroupChatV2Enabled());
      }
      if (dto.getSettings() != null && controls != null) {
        // Account creation needs the current role defaults, never platform secrets or write access.
        dto.getSettings()
            .setTenantAdminControls(
                new TenantAdminControls()
                    .chatRecoverySettings(controls.getChatRecoverySettings())
                    .accountInactivitySettings(controls.getAccountInactivitySettings())
                    // The app reads the sign-out rules for every user type before sign-in
                    // (ORISO-Frontend#2469); none of these values is secret.
                    .sessionPolicySettings(controls.getSessionPolicySettings())
                    .permissionPolicies(null));
      }
      if (dto.getId() == null || dto.getId() != TECHNICAL_TENANT_ID) {
        dto.setTheming(effectiveThemingApplier.effective(dto.getTheming(), platformTheming));
      }
    }
    return dto;
  }

  /**
   * The branding every Träger without its own image or colour inherits (#300, #328). The technical
   * tenant 0 is the source where it carries a value. On a single-domain installation the platform
   * admin edits the platform branding on the <em>main tenant</em> instead, which is what Admin →
   * Appearance shows as inherited; tenant 0 then has no row, no image or no colour. Its image and
   * colour gaps are filled from there. A fresh installation without any colour stays without one,
   * so mail keeps its neutral black default (#328, decision 1).
   */
  private Theming getPlatformTheming(String lang) {
    // Public reads can fall back to technical branding. A single-domain save needs the main
    // subdomain for validation and must not retry a failed lookup under different settings.
    return getPlatformTheming(lang, this::readMainTenantSubdomain);
  }

  private Theming getPlatformTheming(String lang, Supplier<String> mainSubdomain) {
    Theming technical =
        tenantService
            .findRestrictedTenantDataById((long) TECHNICAL_TENANT_ID)
            .map(tenant -> tenantConverter.toRestrictedTenantDTO(tenant, lang).getTheming())
            .orElse(null);
    if (technical != null && hasAllImagesAndColours(technical)) {
      return technical;
    }
    Theming mainTenantBranding = getMainTenantBranding(lang, mainSubdomain);
    if (mainTenantBranding == null) {
      return technical;
    }
    Theming platform = technical == null ? new Theming() : technical;
    effectiveThemingApplier.applyTo(platform, mainTenantBranding);
    return platform;
  }

  private static boolean hasAllImagesAndColours(Theming theming) {
    return !isBlank(theming.getLogo())
        && !isBlank(theming.getAssociationLogo())
        && !isBlank(theming.getFavicon())
        && !isBlank(theming.getPrimaryColor())
        && !isBlank(theming.getAccent())
        && !isBlank(theming.getSignal());
  }

  /**
   * The images and brand colours of the main tenant (primary, accent, signal), never its secondary
   * colour, login effect or assistant: these are what Admin → Appearance shows as platform
   * branding. Best effort -- an unreachable settings service must not break a public tenant lookup.
   */
  private Theming getMainTenantBranding(String lang, Supplier<String> mainSubdomain) {
    if (!multitenancyWithSingleDomain) {
      return null;
    }
    long ttlNanos = java.util.concurrent.TimeUnit.SECONDS.toNanos(mainTenantImagesCacheSeconds);
    MainTenantImages cached = mainTenantImages.get();
    if (ttlNanos > 0 && cached != null && System.nanoTime() - cached.loadedAtNanos() < ttlNanos) {
      return cached.images();
    }
    String mainTenantSubdomain = mainSubdomain.get();
    if (mainTenantSubdomain == SETTINGS_UNAVAILABLE) {
      // Not cached: an outage must not hide the main tenant's branding for a whole TTL, and a
      // Träger save in that window would keep an echoed colour as its own.
      return null;
    }
    Theming loaded = loadMainTenantBranding(mainTenantSubdomain, lang);
    mainTenantImages.set(new MainTenantImages(loaded, System.nanoTime()));
    return loaded;
  }

  private Theming loadMainTenantBranding(String mainTenantSubdomain, String lang) {
    if (isBlank(mainTenantSubdomain)) {
      return null;
    }
    return tenantService
        .findRestrictedTenantDataBySubdomain(mainTenantSubdomain)
        .map(tenant -> tenantConverter.toRestrictedTenantDTO(tenant, lang).getTheming())
        .filter(theming -> theming != null)
        .map(
            theming ->
                new Theming()
                    .logo(theming.getLogo())
                    .associationLogo(theming.getAssociationLogo())
                    .favicon(theming.getFavicon())
                    .primaryColor(theming.getPrimaryColor())
                    .accent(theming.getAccent())
                    .signal(theming.getSignal()))
        .orElse(null);
  }

  /** The only best-effort step: a missing or unreachable setting means "no main tenant". */
  /** Marks an unreachable settings service, compared by identity; never a real subdomain. */
  @SuppressWarnings("java:S2129")
  private static final String SETTINGS_UNAVAILABLE = new String("<settings unavailable>");

  private String readMainTenantSubdomain() {
    try {
      var settings = applicationSettingsService.getApplicationSettings();
      var setting =
          settings == null ? null : settings.getMainTenantSubdomainForSingleDomainMultitenancy();
      return setting == null ? null : setting.getValue();
    } catch (RuntimeException exception) {
      log.warn(
          "Main tenant setting unavailable, platform images are not inherited ({})",
          exception.getClass().getSimpleName());
      return SETTINGS_UNAVAILABLE;
    }
  }

  /**
   * The tenant exactly as stored, without platform inheritance: public image routes must prefer a
   * Träger's own association logo over an inherited platform logo.
   */
  public Optional<RestrictedTenantDTO> findOwnRestrictedTenantById(Long id) {
    String lang = translationService.getCurrentLanguageContext();
    return tenantService
        .findRestrictedTenantDataById(id)
        .map(tenant -> tenantConverter.toRestrictedTenantDTO(tenant, lang));
  }

  /**
   * Platform branding for mail and public image routes, see {@link #getPlatformTheming}. It carries
   * the technical tenant id 0, so consumers treat it as platform branding (platform name, platform
   * footer links, tenant-less logo route) and never as a Träger.
   */
  public Optional<RestrictedTenantDTO> getPlatformBrandingTenant() {
    return Optional.ofNullable(getPlatformTheming(translationService.getCurrentLanguageContext()))
        .map(theming -> new RestrictedTenantDTO().id((long) TECHNICAL_TENANT_ID).theming(theming));
  }

  public Optional<RestrictedTenantDTO> getPlatformTenant() {
    return findRestrictedTenantById((long) TECHNICAL_TENANT_ID);
  }

  public List<BasicTenantLicensingDTO> getAllTenants() {
    var tenantEntities = tenantService.getAllTenantData();
    return tenantEntities.stream().map(tenantConverter::toBasicLicensingTenantDTO).toList();
  }

  public Optional<RestrictedTenantDTO> findTenantBySubdomain(
      String subdomain, Long optionalTenantIdOverride) {
    var tenantBySubdomain = tenantService.findRestrictedTenantDataBySubdomain(subdomain);
    Optional<Long> tenantIdFromRequestOrCookie =
        resolveFromRequestOrCookie(optionalTenantIdOverride);

    if (multitenancyWithSingleDomain && tenantIdFromRequestOrCookie.isPresent()) {
      return getTenantDataWithOverride(tenantBySubdomain, tenantIdFromRequestOrCookie.get());
    }

    String lang = translationService.getCurrentLanguageContext();
    return tenantBySubdomain.isEmpty()
        ? Optional.empty()
        : Optional.of(
            withEffectivePermissions(
                tenantConverter.toRestrictedTenantDTO(tenantBySubdomain.get(), lang)));
  }

  /**
   * Resolves the tenant the caller wants applied as an override, if any.
   *
   * <p>Id {@code 0} is this service's own sentinel for "platform scope, no tenant" ({@link
   * #TECHNICAL_TENANT_ID}): it is guarded against deletion, excluded from every tenant listing, and
   * has no row in the tenant table. A platform admin's token carries it in the {@code tenantId}
   * claim, which the cookie resolver reads back verbatim. Letting it through here made the
   * single-domain override path look up a tenant that cannot exist, so every authenticated platform
   * admin got an error instead of the subdomain's public tenant data (#199).
   */
  private Optional<Long> resolveFromRequestOrCookie(Long optionalTenantIdOverride) {
    return (optionalTenantIdOverride != null
            ? Optional.of(optionalTenantIdOverride)
            : tenantResolverService.tryResolveForNonAuthUsers())
        .filter(tenantId -> tenantId != TECHNICAL_TENANT_ID);
  }

  public RestrictedTenantDTO getRestrictedTenantDataDeterminingTenantContext() {
    if (multitenancyWithSingleDomain) {
      return getRestrictedTenantDataWithOverrideForSingleDomainTenancy();
    } else {
      var tenantId = tenantResolverService.tryResolve().orElseThrow();
      return findRestrictedTenantById(tenantId).orElseThrow();
    }
  }

  private RestrictedTenantDTO getRestrictedTenantDataWithOverrideForSingleDomainTenancy() {
    String mainTenantSubdomain =
        applicationSettingsService
            .getApplicationSettings()
            .getMainTenantSubdomainForSingleDomainMultitenancy()
            .getValue();
    var mainTenant =
        tenantService.findRestrictedTenantDataBySubdomain(mainTenantSubdomain).orElseThrow();
    // No resolvable tenant context (anonymous caller without a tenantId cookie on a host whose
    // subdomain matches no tenant -- e.g. a mail client fetching /tenant/public/branding/logo)
    // is platform scope too: fold it into the technical-tenant sentinel below instead of
    // throwing, so the caller gets the main tenant's public data.
    Long actualTenantId = tenantResolverService.tryResolve().orElse((long) TECHNICAL_TENANT_ID);
    if (actualTenantId == TECHNICAL_TENANT_ID) {
      // Same sentinel hazard as resolveFromRequestOrCookie (#199): a caller in platform scope has
      // no tenant to override with, and id 0 has no row, so orElseThrow would fail here instead of
      // answering. The main tenant's own data is the correct answer for that caller.
      return withEffectivePermissions(
          tenantConverter.toRestrictedTenantDTO(
              mainTenant, translationService.getCurrentLanguageContext()));
    }
    TenantRestrictedData actualTenant =
        tenantService.findRestrictedTenantDataById(actualTenantId).orElseThrow();
    return withEffectivePermissions(
        singleDomainTenantOverrideService.overridePrivacyAndCertainSettings(
            mainTenant, actualTenant),
        actualTenantId);
  }

  public Optional<RestrictedTenantDTO> getTenantDataWithOverride(
      Optional<TenantRestrictedData> mainTenantForSingleDomainMultitenancy, Long resolvedTenantId) {

    if (mainTenantForSingleDomainMultitenancy.isEmpty()) {
      return Optional.empty();
    }

    Optional<TenantRestrictedData> tenantToOverridePrivacy =
        tenantService.findRestrictedTenantDataById(resolvedTenantId);
    if (tenantToOverridePrivacy.isEmpty()) {
      throw new TenantBadRequestException("Tenant not found for id " + resolvedTenantId);
    }
    return Optional.of(
        withEffectivePermissions(
            singleDomainTenantOverrideService.overridePrivacyAndCertainSettings(
                mainTenantForSingleDomainMultitenancy.get(), tenantToOverridePrivacy.get()),
            resolvedTenantId));
  }

  public Optional<RestrictedTenantDTO> getSingleTenant() {
    var tenantEntities = tenantService.getAllTenantData();
    if (tenantEntities != null && tenantEntities.size() == 1) {
      var tenantEntity = tenantEntities.get(0);
      String lang = translationService.getCurrentLanguageContext();
      return Optional.of(
          withEffectivePermissions(tenantConverter.toRestrictedTenantDTO(tenantEntity, lang)));
    } else {
      throw new IllegalStateException("Not exactly one tenant was found.");
    }
  }

  public boolean canAccessTenant() {
    if (multitenancyWithSingleDomain) {
      return true;
    }

    Optional<String> subdomain = subdomainExtractor.getCurrentSubdomain();

    if (subdomain.isEmpty()) {
      // Special case: if subdomain is empty, try to get it from the request server name
      var request =
          ((ServletRequestAttributes) RequestContextHolder.currentRequestAttributes()).getRequest();
      String serverName = request.getServerName();

      if ("localhost".equals(serverName)) {
        subdomain = Optional.of("localhost");
      } else {
        return false;
      }
    }

    var tenantIdBySubdomain = tenantService.findTenantIdBySubdomain(subdomain.get());
    return tenantFacadeAuthorisationService.canAccessTenantById(tenantIdBySubdomain);
  }

  public Map<String, Object> findTenantsExceptTechnicalByInfix(
      String infix, int pageNumber, Integer pageSize, String fieldName, boolean isAscending) {
    var direction = isAscending ? Direction.ASC : Direction.DESC;
    var pageRequest =
        "id".equals(fieldName)
            ? PageRequest.of(pageNumber, pageSize, direction, "id")
            : PageRequest.of(pageNumber, pageSize, direction, fieldName, "id");
    var tokens = TenantSearchText.tokens(infix);
    var tenantRestriction = tenantFacadeAuthorisationService.tenantRestrictionForSearch();
    boolean mayBatchEmails =
        tenantRestriction.isEmpty() && tenantFacadeAuthorisationService.mayBatchTenantAdminEmails();
    if (tokens.isEmpty()) {
      var tenantPage =
          tenantService.searchTenantData(tokens, Map.of(), pageRequest, tenantRestriction);
      Map<Long, List<String>> emailsByTenant =
          mayBatchEmails
              ? lookupAdminEmailsForDisplay(
                  tenantPage.getContent().stream().map(TenantData::getId).toList())
              : Map.of();
      return mapOf(tenantPage, emailsByTenant);
    }
    // Owner lookups are mandatory for matching. Do not hide an outage as an empty result.
    var tenantIds = tenantService.searchableTenantIds(tenantRestriction);
    var emailsByTenant = new HashMap<Long, List<String>>();
    emailsByTenant.putAll(
        mayBatchEmails ? lookupAdminEmailsInBatches(tenantIds) : lookupEachAdminEmails(tenantIds));
    var emailMatches = new HashMap<String, Set<Long>>();
    for (var entry : emailsByTenant.entrySet()) {
      var id = entry.getKey();
      var emails = entry.getValue();
      for (var token : tokens) {
        if (emails.stream()
            .filter(Objects::nonNull)
            .map(TenantSearchText::fold)
            .anyMatch(email -> email.contains(token))) {
          emailMatches.computeIfAbsent(token, ignored -> new HashSet<>()).add(id);
        }
      }
    }
    var tenantPage =
        tenantService.searchTenantData(tokens, emailMatches, pageRequest, tenantRestriction);
    return mapOf(tenantPage, emailsByTenant);
  }

  /** Träger names for the platform statistics panel; never the technical tenant 0. */
  public List<TenantStatisticsNameDTO> getStatisticsNamesExceptTechnical() {
    return tenantService.findStatisticsNamesExceptTechnical();
  }

  public List<AdminTenantDTO> getAllAdminTenantsExceptTechnical() {
    var tenantEntities = new ArrayList<>(tenantService.getAllTenantData());
    excludeTechnicalTenantFrom(tenantEntities);
    List<AdminTenantDTO> adminTenantDTOS =
        tenantEntities.stream().map(tenantConverter::toAdminTenantDTO).toList();
    Map<Long, List<String>> emailsByTenant =
        tenantFacadeAuthorisationService.mayBatchTenantAdminEmails()
            ? lookupAdminEmailsForDisplay(
                adminTenantDTOS.stream().map(AdminTenantDTO::getId).toList())
            : Map.of();
    adminTenantDTOS.forEach(
        tenant -> {
          var emails = emailsByTenant.get(tenant.getId());
          if (emails == null) {
            enrichWithAdminData(tenant.getId().intValue(), tenant::setAdminEmails);
          } else if (!emails.isEmpty()) {
            tenant.setAdminEmails(emails);
          }
        });
    return adminTenantDTOS;
  }

  private void excludeTechnicalTenantFrom(List<? extends TenantData> tenants) {
    emptyIfNull(tenants).removeIf(tenant -> tenant.getId() == TECHNICAL_TENANT_ID);
  }

  /**
   * The batch endpoint is newer than this lookup: a UserService rolled out after TenantService
   * answers 404, a struggling one 5xx. Both fall back to the per-tenant lookup used before the
   * batch existed, so matching stays complete. That fallback still fails loudly if UserService is
   * really down, and a batch answer that breaks the contract (wrong IDs, missing lists) still fails
   * as 502 - neither may turn into a silently incomplete result.
   */
  private Map<Long, List<String>> lookupAdminEmailsInBatches(List<Long> tenantIds) {
    try {
      return userAdminService.getTenantAdminLoginEmails(tenantIds);
    } catch (UserAdminService.InvalidLoginEmailResponseException brokenContract) {
      throw brokenContract;
    } catch (RestClientException | ResponseStatusException batchUnavailable) {
      log.warn(
          "Tenant-admin login-email batch lookup failed ({}); looking up {} tenants one by one."
              + " Roll out a UserService with /useradmin/tenantadmins/login-emails for the"
              + " batched lookup.",
          batchUnavailable.getClass().getSimpleName(),
          tenantIds.size());
      return lookupEachAdminEmails(tenantIds);
    }
  }

  private Map<Long, List<String>> lookupEachAdminEmails(List<Long> tenantIds) {
    var emailsByTenant = new HashMap<Long, List<String>>();
    for (var id : tenantIds) {
      emailsByTenant.put(id, getAdminEmails(userAdminService.getTenantAdmins(Math.toIntExact(id))));
    }
    return emailsByTenant;
  }

  private Map<Long, List<String>> lookupAdminEmailsForDisplay(List<Long> tenantIds) {
    if (tenantIds.isEmpty()) {
      return Map.of();
    }
    try {
      return userAdminService.getTenantAdminLoginEmails(tenantIds);
    } catch (RestClientException | ResponseStatusException ex) {
      // Display enrichment is optional. An empty map lets callers enrich each visible tenant.
      log.warn(
          "Could not resolve tenant-admin emails in a batch. Retrying for each visible tenant.");
      return Map.of();
    }
  }

  private Map<String, Object> mapOf(
      Page<TenantData> tenantPage, Map<Long, List<String>> emailsByTenant) {
    var tenants = new ArrayList<Map<String, Object>>();
    tenantPage.forEach(
        tenantData -> {
          var tenantMap = mapOf(tenantData, emailsByTenant);
          tenants.add(tenantMap);
        });

    return Map.of(
        "totalElements",
        (int) tenantPage.getTotalElements(),
        "isFirstPage",
        tenantPage.isFirst(),
        "isLastPage",
        tenantPage.isLast(),
        "tenants",
        tenants);
  }

  private Map<String, Object> mapOf(TenantData tenantData, Map<Long, List<String>> emailsByTenant) {
    Map<String, Object> map = new HashMap<>();
    map.put("id", tenantData.getId());
    map.put("name", tenantData.getName());
    map.put("active", tenantData.getActive());
    map.put("approved", tenantData.getApproved());
    map.put("subdomain", tenantData.getSubdomain());
    map.put("beraterCount", tenantData.getLicensingAllowedNumberOfUsers());
    List<AdminResponseDTO> tenantAdmins = new ArrayList<>();
    try {
      if (!emailsByTenant.containsKey(tenantData.getId())) {
        tenantAdmins = userAdminService.getTenantAdmins(tenantData.getId().intValue());
      }
    } catch (Exception ex) {
      log.warn(
          "Could not resolve tenant-admin emails for tenant {}. Returning tenant without adminEmails.",
          tenantData.getId(),
          ex);
    }
    map.put(
        "adminEmails",
        emailsByTenant.getOrDefault(tenantData.getId(), getAdminEmails(tenantAdmins)));
    map.put(
        "createDate",
        nonNull(tenantData.getCreateDate()) ? tenantData.getCreateDate().toString() : null);
    map.put(
        "updateDate",
        nonNull(tenantData.getUpdateDate()) ? tenantData.getUpdateDate().toString() : null);
    return map;
  }
}
