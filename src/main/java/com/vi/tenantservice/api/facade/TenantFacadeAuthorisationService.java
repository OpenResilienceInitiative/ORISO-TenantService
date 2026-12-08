package com.vi.tenantservice.api.facade;

import static com.vi.tenantservice.api.exception.httpresponse.HttpStatusExceptionReason.NOT_ALLOWED_TO_CHANGE_LICENSING;
import static com.vi.tenantservice.api.exception.httpresponse.HttpStatusExceptionReason.NOT_ALLOWED_TO_CHANGE_SUBDOMAIN;

import com.vi.tenantservice.api.authorisation.Authority;
import com.vi.tenantservice.api.authorisation.UserRole;
import com.vi.tenantservice.api.exception.TenantAuthorisationException;
import com.vi.tenantservice.api.exception.httpresponse.HttpStatusExceptionReason;
import com.vi.tenantservice.api.model.MultilingualTenantDTO;
import com.vi.tenantservice.api.model.TenantContent;
import com.vi.tenantservice.api.model.TenantEntity;
import com.vi.tenantservice.api.model.TenantSetting;
import com.vi.tenantservice.api.policy.PermissionFeature;
import com.vi.tenantservice.api.policy.ResolvedPolicyValue;
import com.vi.tenantservice.api.service.TenantAdminControlsService;
import com.vi.tenantservice.api.service.TenantPermissionPolicyService;
import com.vi.tenantservice.api.service.consultingtype.ApplicationSettingsService;
import com.vi.tenantservice.api.service.consultingtype.ConsultingTypeService;
import com.vi.tenantservice.applicationsettingsservice.generated.web.model.FeatureToggleDTO;
import com.vi.tenantservice.config.security.AuthorisationService;
import com.vi.tenantservice.config.security.TaskServiceIdentity;
import com.vi.tenantservice.config.security.TechnicalServiceIdentity;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
@Slf4j
@RequiredArgsConstructor
public class TenantFacadeAuthorisationService {

  private final @NonNull AuthorisationService authorisationService;
  private final @NonNull TenantFacadeChangeDetectionService tenantFacadeChangeDetectionService;

  private final @NonNull ApplicationSettingsService applicationSettingsService;

  private final @NonNull ConsultingTypeService consultingTypeService;

  private final @NonNull TenantAdminControlsService tenantAdminControlsService;

  private final @NonNull TenantPermissionPolicyService tenantPermissionPolicyService;

  private final @NonNull TechnicalServiceIdentity technicalServiceIdentity;
  private final @NonNull TaskServiceIdentity taskServiceIdentity;

  @Value("${feature.multitenancy.with.single.domain.enabled}")
  private boolean multitenancyWithSingleDomain;

  @Value("${keycloak.config.app-client-id}")
  private String appClientId;

  private boolean userHasAnyRoleOf(List<UserRole> roles) {
    return roles.stream().anyMatch(userRole -> authorisationService.hasRole(userRole.getValue()));
  }

  private boolean tenantMatching(Long id, Optional<Long> tenantId) {
    return tenantId.isPresent() && tenantId.get().equals(id);
  }

  void assertUserIsAuthorizedToAccessTenant(Long tenantId) {
    log.info("Asserting user is authorized to update tenant with id " + tenantId);
    if (hasSingleTenantAccessAuthority()) {
      log.info(
          "User has single tenant permission. Checking if he has authority to access tenant with id "
              + tenantId);
      var tenantIdFromAccessToken = authorisationService.findTenantIdInAccessToken();
      if (!tenantMatching(tenantId, tenantIdFromAccessToken)) {
        throw new AccessDeniedException(
            "User "
                + authorisationService.getUsername()
                + " not authorized to edit tenant with id: "
                + tenantId);
      }
    }
  }

  /**
   * Read-only variant of {@link #assertUserIsAuthorizedToAccessTenant(Long)}: the technical service
   * identity may read any single tenant (ORISO-Helm#367). Write paths keep the strict check.
   */
  void assertUserIsAuthorizedToReadTenant(Long tenantId) {
    if (authorisationService.hasAuthority(Authority.AuthorityValue.TECHNICAL_READ_TENANT)) {
      return;
    }
    assertUserIsAuthorizedToAccessTenant(tenantId);
  }

  void assertUserIsAuthorizedToReadTenant(Long tenantId, String task) {
    if (taskServiceIdentity.current(task)) return;
    assertUserIsAuthorizedToReadTenant(tenantId);
  }

  /**
   * True for a caller that may create tenants only by consuming an open ID reservation (the
   * technical service identity without the full create right).
   */
  boolean mayOnlyCreateReservedTenants() {
    return !authorisationService.hasAuthority(Authority.AuthorityValue.CREATE_TENANT);
  }

  /**
   * Creating a Träger is the platform administrator's act (TenantService#352). Every Träger admin
   * holds {@code tenant-admin} and with it CREATE_TENANT, so the authority alone does not decide:
   * its holder must also come from the platform tenant 0. Callers without CREATE_TENANT (the
   * technical identity, the config-wizard task) are left to the reservation check in {@link
   * #mayOnlyCreateReservedTenants()}. The technical identity that still carries {@code
   * tenant-admin} at tenant 0 keeps its legacy full create right (ORISO-Helm#367 transition).
   */
  void assertMayCreateTenants() {
    if (authorisationService.hasAuthority(Authority.AuthorityValue.CREATE_TENANT)
        && !isSuperAdmin()) {
      throw new AccessDeniedException("Only the platform administrator may create a Träger");
    }
  }

  private boolean hasSingleTenantAccessAuthority() {
    return !mayAccessEveryTenant();
  }

  /**
   * Every Träger admin holds {@code tenant-admin}, and with it GET_ALL_TENANTS, just like the
   * platform admin. Only the token's tenant (0 = platform) tells them apart, so both must hold.
   */
  public boolean mayAccessEveryTenant() {
    return authorisationService.hasAuthority(Authority.AuthorityValue.GET_ALL_TENANTS)
        && isSuperAdmin();
  }

  /**
   * Platform-wide listings and the platform DPIA are for the platform administrator as a person.
   * The technical identity keeps its tenant-0 access to single tenants (it mints sign invites for
   * reserved ids) but must not list every Träger.
   */
  public boolean mayListEveryTenant() {
    return authorisationService.hasAuthority(Authority.AuthorityValue.GET_ALL_TENANTS)
        && isPlatformAdministrator();
  }

  boolean mayBatchTenantAdminEmails() {
    return mayListEveryTenant()
        && authorisationService.hasRole("agency-admin")
        && authorisationService.isAuthorizedParty(appClientId);
  }

  /** Empty means the human platform administrator may search across organisations. */
  Optional<Long> tenantRestrictionForSearch() {
    if (mayListEveryTenant()) {
      return Optional.empty();
    }
    if (isTechnicalUser()) {
      throw new AccessDeniedException("Technical callers cannot search organisations");
    }
    try {
      var tenantId = authorisationService.findTenantIdInAccessToken().filter(id -> id > 0);
      if (tenantId.isPresent()) {
        return tenantId;
      }
    } catch (NumberFormatException invalidTenantId) {
      throw new AccessDeniedException("Invalid tenant id in access token", invalidTenantId);
    }
    throw new AccessDeniedException("Organisation search requires a concrete tenant");
  }

  /**
   * Träger names for the platform statistics panel (ORISO-UserService#1666): the platform
   * administrator, or the Statistik-Leser whose token names the platform tenant 0. A reader token
   * for any other tenant, and every Träger, agency or consultant admin, is refused.
   */
  public boolean mayReadStatisticsNames() {
    if (isTechnicalUser()) {
      return false;
    }
    return isPlatformAdministrator()
        || (authorisationService.hasAuthority(Authority.AuthorityValue.READ_STATISTICS_NAMES)
            && namesPlatformTenant());
  }

  private boolean namesPlatformTenant() {
    try {
      return authorisationService.findTenantIdInAccessToken().filter(id -> id == 0L).isPresent();
    } catch (Exception e) {
      log.debug("Could not determine tenant id from access token for statistics names", e);
      return false;
    }
  }

  void assertUserHasSufficientPermissionsToChangeAttributes(
      MultilingualTenantDTO sanitizedTenantDTO, TenantEntity existingTenant) {
    assertOperationalStatusChangeAllowed(sanitizedTenantDTO, existingTenant);
    if (hasSingleTenantAccessAuthority()) {
      assertSingleTenantAdminHasPermissionsToChangeAttributes(sanitizedTenantDTO, existingTenant);
    }
    List<TenantSetting> changedSettingTypes =
        tenantFacadeChangeDetectionService.determineChangedSettings(
            sanitizedTenantDTO, existingTenant);
    log.info("Detected the following changes in setting attributes: " + changedSettingTypes);
    assertUserHasPermissionsToChangeSettings(changedSettingTypes);
    List<TenantContent> changedContentTypes =
        tenantFacadeChangeDetectionService.determineChangedContent(
            sanitizedTenantDTO, existingTenant);
    log.info("Detected the following changes in content attributes: " + changedContentTypes);
    assertUserHasPermissionsToChangeContent(changedContentTypes);
  }

  private void assertOperationalStatusChangeAllowed(
      MultilingualTenantDTO submitted, TenantEntity existing) {
    if (submitted.getActive() == null
        || Objects.equals(submitted.getActive(), existing.getActive())) {
      return;
    }
    assertUserCanManageOperationalStatus(existing.getId());
  }

  void assertUserCanManageOperationalStatus(Long tenantId) {
    boolean tenantAdmin =
        authorisationService.hasRole("tenant-admin")
            || authorisationService.hasRole("single-tenant-admin");
    if (!tenantAdmin
        || isTechnicalUser()
        || tenantId == null
        || tenantId <= 0L
        || !tenantMatching(tenantId, authorisationService.findTenantIdInAccessToken())) {
      throw new AccessDeniedException(
          "Only the matching Träger administrator may change operational status");
    }
  }

  private void assertUserHasPermissionsToChangeContent(List<TenantContent> changedContentTypes) {
    if (!changedContentTypes.isEmpty()) {
      changedContentTypes.forEach(this::assertUserHasPermissionsToChangeContent);
    }
  }

  private void assertUserHasPermissionsToChangeSettings(List<TenantSetting> changedSettings) {
    if (!changedSettings.isEmpty()) {
      changedSettings.forEach(this::assertUserHasPermissionsToChangeContent);
    }
  }

  private void assertUserHasPermissionsToChangeContent(TenantContent tenantContent) {
    if (!isAllowedToEditLegalContent()) {
      String msg = "User does not have permissions to change content: " + tenantContent.name();
      logAndThrowTenantAuthorisationException(
          msg, HttpStatusExceptionReason.NOT_ALLOWED_TO_CHANGE_LEGAL_CONTENT);
    }
  }

  private boolean isAllowedToEditLegalContent() {
    return (authorisationService.hasRole("single-tenant-admin")
            && singleTenantAdminCanEditLegalTexts())
        || authorisationService.hasAuthority(Authority.AuthorityValue.CHANGE_LEGAL_CONTENT);
  }

  private boolean singleTenantAdminCanEditLegalTexts() {
    var applicationSettings = applicationSettingsService.getApplicationSettings();

    FeatureToggleDTO legalContentChangesBySingleTenantAdminsAllowed =
        applicationSettings.getLegalContentChangesBySingleTenantAdminsAllowed();

    if (legalContentChangesBySingleTenantAdminsAllowed != null) {
      return legalContentChangesBySingleTenantAdminsAllowed.getValue();
    } else {
      log.warn(
          "No value for setting legalContentChangesBySingleTenantAdminsAllowed found. Setting it to false.");
      return false;
    }
  }

  private void assertUserHasPermissionsToChangeContent(TenantSetting tenantSetting) {
    if (!userHasAnyRoleOf(tenantSetting.getRolesAuthorisedToChange())) {
      String msg = "User does not have permissions to change setting: " + tenantSetting.name();
      logAndThrowTenantAuthorisationException(
          msg, HttpStatusExceptionReason.NOT_ALLOWED_TO_CHANGE_SETTING);
    }
  }

  private void assertSingleTenantAdminHasPermissionsToChangeAttributes(
      MultilingualTenantDTO sanitizedTenantDTO, TenantEntity existingTenant) {

    if (!Objects.equals(sanitizedTenantDTO.getSubdomain(), existingTenant.getSubdomain())) {
      logAndThrowTenantAuthorisationException(
          "Single tenant admin cannot change subdomain", NOT_ALLOWED_TO_CHANGE_SUBDOMAIN);
    }
    assertSingleTenantAdminDoesNotTryToChangeLicensingInformation(
        sanitizedTenantDTO, existingTenant);
    assertSingleTenantAdminMayChangeAppearance(sanitizedTenantDTO, existingTenant);
  }

  /**
   * The platform admin can take editing rights away from Träger admins via {@code
   * allowedPermissionToggles.appearance} (TenantService#174, #345). Until now that switch only
   * greyed out the cards in the admin panel, so the same change still went through over the API.
   * {@link AppearanceLockedFields} is the list of what it locks.
   *
   * <p>Only an explicit {@code false} restricts anything: legacy rows carry no controls at all, and
   * an absent toggle must keep meaning "allowed" rather than silently locking every existing Träger
   * out of its own settings.
   */
  private void assertSingleTenantAdminMayChangeAppearance(
      MultilingualTenantDTO sanitizedTenantDTO, TenantEntity existingTenant) {
    if (appearanceChangesAllowedForTenantAdmins(existingTenant.getId())) {
      return;
    }
    List<String> lockedFields =
        AppearanceLockedFields.changed(
            sanitizedTenantDTO, existingTenant, () -> storedFormOfAddress(existingTenant.getId()));
    if (lockedFields.isEmpty()) {
      return;
    }

    logAndThrowTenantAuthorisationException(
        "Single tenant admin cannot change "
            + lockedFields
            + " for tenant with id: "
            + existingTenant.getId(),
        HttpStatusExceptionReason.NOT_ALLOWED_TO_CHANGE_APPEARANCE);
  }

  private Boolean storedFormOfAddress(Long tenantId) {
    var consultingType = consultingTypeService.getConsultingTypesByTenantId(tenantId.intValue());
    return consultingType == null ? null : consultingType.getLanguageFormal();
  }

  /**
   * Resolves the appearance permission <em>for this tenant</em>, not from the platform row alone.
   *
   * <p>{@code tenant_admin_controls} is a single platform-wide row on purpose - it has no {@code
   * tenant_id} - so reading it directly would apply one global appearance toggle to every tenant
   * and silently ignore a tenant-level override. Tenant scope lives in {@code
   * tenant_permission_policy} (ADR-013 platform -> tenant -> agency), which {@link
   * TenantPermissionPolicyService#getResolvedPolicies(Long)} resolves.
   *
   * <p>The legacy toggle map stays as the fallback for one transition release: a tenant whose
   * canonical policy has not been written yet still gets the platform answer it got before. Unknown
   * tenant or missing policy means allowed, matching the previous fail-open behaviour - this check
   * restricts a Träger admin, it does not grant anything.
   */
  private boolean appearanceChangesAllowedForTenantAdmins(Long tenantId) {
    if (tenantId != null) {
      ResolvedPolicyValue<Boolean> resolved =
          tenantPermissionPolicyService
              .getResolvedPolicies(tenantId)
              .get(PermissionFeature.APPEARANCE.apiKey());
      if (resolved != null) {
        return !Boolean.FALSE.equals(resolved.value());
      }
    }

    var controls = tenantAdminControlsService.getControls();
    if (controls == null || controls.getAllowedPermissionToggles() == null) {
      return true;
    }

    return !Boolean.FALSE.equals(controls.getAllowedPermissionToggles().getAppearance());
  }

  private void assertSingleTenantAdminDoesNotTryToChangeLicensingInformation(
      MultilingualTenantDTO sanitizedTenantDTO, TenantEntity existingTenant) {
    if (isAttemptToDeleteExistingLicensingInformation(sanitizedTenantDTO, existingTenant)) {
      logAndThrowTenantAuthorisationException(
          "Single tenant admin cannot delete licensing", NOT_ALLOWED_TO_CHANGE_LICENSING);
    }

    if (sanitizedTenantDTO.getLicensing() != null
        && licensingChanged(sanitizedTenantDTO, existingTenant)) {
      logAndThrowTenantAuthorisationException(
          "Single tenant admin cannot change allowed number of users",
          NOT_ALLOWED_TO_CHANGE_LICENSING);
    }
  }

  private boolean licensingChanged(
      MultilingualTenantDTO sanitizedTenantDTO, TenantEntity existingTenant) {
    return !Objects.equals(
        sanitizedTenantDTO.getLicensing().getAllowedNumberOfUsers(),
        existingTenant.getLicensingAllowedNumberOfUsers());
  }

  private boolean isAttemptToDeleteExistingLicensingInformation(
      MultilingualTenantDTO sanitizedTenantDTO, TenantEntity existingTenant) {
    return sanitizedTenantDTO.getLicensing() == null
        && existingTenant.getLicensingAllowedNumberOfUsers() != null;
  }

  private void logAndThrowTenantAuthorisationException(
      String msg, HttpStatusExceptionReason reason) {
    log.warn(msg);
    throw new TenantAuthorisationException(msg, reason);
  }

  public boolean canAccessTenant(Optional<TenantEntity> tenant) {
    return canAccessTenantById(tenant.map(TenantEntity::getId));
  }

  public boolean canAccessTenantById(Optional<Long> tenantId) {
    if (multitenancyWithSingleDomain || isSuperAdmin()) {
      return true;
    }

    if (tenantId.isEmpty()) {
      return false;
    }

    try {
      return tenantMatching(tenantId.get(), authorisationService.findTenantIdInAccessToken());
    } catch (Exception e) {
      log.debug("Could not determine tenant access from access token", e);
      return false;
    }
  }

  /**
   * Writing a legal draft follows the same rule as publishing legal content. A Träger admin ({@code
   * single-tenant-admin}) may only change legal texts while the platform allows it ({@code
   * legalContentChangesBySingleTenantAdminsAllowed}); without this check the draft endpoints let
   * them write privacy and imprint drafts the publish path would refuse. Reading a draft is
   * deliberately not covered here — it stays with tenant access.
   */
  public void assertCanWriteLegalDraft() {
    if (!isAllowedToEditLegalContent()) {
      logAndThrowTenantAuthorisationException(
          "User does not have permissions to write legal drafts",
          HttpStatusExceptionReason.NOT_ALLOWED_TO_CHANGE_LEGAL_CONTENT);
    }
  }

  /**
   * The platform administrator as a person. {@link #isSuperAdmin()} alone also accepts the
   * technical user when its token carries tenant 0 and the tenant-admin role; platform legal drafts
   * must not be reachable that way.
   */
  public boolean isPlatformAdministrator() {
    return isSuperAdmin() && !isTechnicalUser();
  }

  /**
   * Deleting a Träger empties it of every agency and account, so it is the platform administrator's
   * act alone (ORISO-Admin#1525). A Träger admin is refused even for their own Träger, and so is
   * the technical identity.
   */
  public void assertCanDeleteTenant() {
    if (!isPlatformAdministrator()) {
      throw new AccessDeniedException("Only the platform administrator may delete a Träger");
    }
  }

  /**
   * Approving a Träger from public onboarding (T-W12) is the platform operator's act alone: the
   * Träger admin must not be able to put its own Beratungsstellen in front of askers.
   */
  public void assertCanApproveTenant() {
    if (!isPlatformAdministrator()) {
      throw new AccessDeniedException("Only the platform administrator may approve a Träger");
    }
  }

  public boolean mayManageTenantIdReservations() {
    return isPlatformAdministrator()
        && authorisationService.hasAuthority(Authority.AuthorityValue.CREATE_TENANT);
  }

  /**
   * Publishing a data processing agreement stamps a version every tenant must sign and sets the
   * deadline after which new counselling stops, so it is the platform administrator's act alone. A
   * Träger admin (tenant-admin or single-tenant-admin with a tenant above 0) and the technical
   * identity are refused, even for their own tenant. Reading and signing stay with tenant access.
   */
  public void assertCanPublishDpa() {
    if (!isPlatformAdministrator()) {
      throw new AccessDeniedException("Only the platform administrator may publish the DPA");
    }
  }

  public boolean isSuperAdmin() {
    try {
      Optional<Long> tenantId = authorisationService.findTenantIdInAccessToken();
      return tenantId.filter(id -> id.equals(0L)).isPresent()
          && authorisationService.hasRole("tenant-admin");
    } catch (Exception e) {
      log.debug("Could not determine tenant id from access token while checking super admin", e);
      return false;
    }
  }

  /**
   * Platform sender and the exact recipient may read incoming proposal history. Reading needs no
   * legal-editor right: a Träger admin who may not change legal texts still has to see that a
   * platform update is waiting. Dismissing and adopting stay with {@link
   * #assertCanManageOwnLegalProposal(Long)}.
   */
  public void assertCanReadLegalProposal(Long recipientTenantId) {
    if (isTechnicalUser()) {
      throw new AccessDeniedException("Technical users cannot read legal proposals");
    }
    if (isSuperAdmin()) return;
    assertExactRecipient(recipientTenantId);
  }

  /**
   * Legal-text history: the platform administrator, or an admin whose token names exactly this
   * tenant. Deliberately not the GET_ALL_TENANTS shortcut of {@link
   * #assertUserIsAuthorizedToAccessTenant}, which the tenant-admin role carries for every Träger
   * admin as well.
   */
  public void assertCanReadLegalVersions(Long tenantId) {
    if (tenantId == null || tenantId < 0) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid tenant id");
    }
    if (isPlatformAdministrator()) return;
    if (isTechnicalUser()
        || tenantId == 0L
        || !tenantMatching(tenantId, authorisationService.findTenantIdInAccessToken())) {
      throw new AccessDeniedException("User may not read this tenant's legal text history");
    }
  }

  public void assertCanDistributeLegalProposals() {
    if (isTechnicalUser() || !isSuperAdmin()) {
      throw new AccessDeniedException("Only the platform administrator may share legal drafts");
    }
  }

  /** Proposal acknowledgement and adoption are actions of the exact recipient legal editor. */
  public void assertCanManageOwnLegalProposal(Long recipientTenantId) {
    assertExactRecipient(recipientTenantId);
    assertLegalProposalPermission();
  }

  private void assertExactRecipient(Long recipientTenantId) {
    if (isTechnicalUser()) {
      throw new AccessDeniedException("Technical users cannot act on legal proposals");
    }
    Optional<Long> tokenTenantId = authorisationService.findTenantIdInAccessToken();
    if (recipientTenantId == null
        || recipientTenantId <= 0
        || !tenantMatching(recipientTenantId, tokenTenantId)) {
      throw new AccessDeniedException("User is not the legal proposal recipient");
    }
  }

  private void assertLegalProposalPermission() {
    if (!isAllowedToEditLegalContent()) {
      throw new AccessDeniedException("User may not manage legal proposals");
    }
  }

  private boolean isTechnicalUser() {
    return technicalServiceIdentity.isCurrentCaller();
  }
}
