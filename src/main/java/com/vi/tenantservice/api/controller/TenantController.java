package com.vi.tenantservice.api.controller;

import com.vi.tenantservice.api.facade.PlatformDpiaMasterDataFacade;
import com.vi.tenantservice.api.facade.TenantDpaFacade;
import com.vi.tenantservice.api.facade.TenantLegalDraftFacade;
import com.vi.tenantservice.api.facade.TenantLegalProposalFacade;
import com.vi.tenantservice.api.facade.TenantLegalVersionFacade;
import com.vi.tenantservice.api.facade.TenantServiceFacade;
import com.vi.tenantservice.api.facade.TranslationFacade;
import com.vi.tenantservice.api.model.AccountInactivitySettings;
import com.vi.tenantservice.api.model.AdminTenantDTO;
import com.vi.tenantservice.api.model.BasicTenantLicensingDTO;
import com.vi.tenantservice.api.model.ChatRecoverySettings;
import com.vi.tenantservice.api.model.ConsultingSettingsSyncResult;
import com.vi.tenantservice.api.model.DpaAdminSignRequestDTO;
import com.vi.tenantservice.api.model.DpaGateStatusDTO;
import com.vi.tenantservice.api.model.DpaSignInviteDTO;
import com.vi.tenantservice.api.model.DpaSignPreviewDTO;
import com.vi.tenantservice.api.model.DpaSignatureDTO;
import com.vi.tenantservice.api.model.DpaSignatureRequestDTO;
import com.vi.tenantservice.api.model.DpaStatusDTO;
import com.vi.tenantservice.api.model.DpaVersionDTO;
import com.vi.tenantservice.api.model.DpaVersionedAdminSignRequestDTO;
import com.vi.tenantservice.api.model.MultilingualTenantDTO;
import com.vi.tenantservice.api.model.NextFreeTenantIdDTO;
import com.vi.tenantservice.api.model.PlatformDpiaMasterDataDTO;
import com.vi.tenantservice.api.model.PlatformLegalNoteDTO;
import com.vi.tenantservice.api.model.PublicDpaForwardRequestDTO;
import com.vi.tenantservice.api.model.PublicDpiaMasterDataDTO;
import com.vi.tenantservice.api.model.RestrictedTenantDTO;
import com.vi.tenantservice.api.model.SessionPolicyChange;
import com.vi.tenantservice.api.model.SessionPolicySettings;
import com.vi.tenantservice.api.model.TenantAdminControls;
import com.vi.tenantservice.api.model.TenantApprovalDTO;
import com.vi.tenantservice.api.model.TenantApprovalUpdateDTO;
import com.vi.tenantservice.api.model.TenantDTO;
import com.vi.tenantservice.api.model.TenantIdAvailabilityDTO;
import com.vi.tenantservice.api.model.TenantIdReservationDTO;
import com.vi.tenantservice.api.model.TenantIdReservationRequestDTO;
import com.vi.tenantservice.api.model.TenantLegalDraftArchiveDTO;
import com.vi.tenantservice.api.model.TenantLegalDraftDTO;
import com.vi.tenantservice.api.model.TenantLegalDraftUpdateRequest;
import com.vi.tenantservice.api.model.TenantLegalProposalAdoptRequest;
import com.vi.tenantservice.api.model.TenantLegalProposalDTO;
import com.vi.tenantservice.api.model.TenantLegalProposalDismissRequest;
import com.vi.tenantservice.api.model.TenantLegalProposalDistributionDTO;
import com.vi.tenantservice.api.model.TenantLegalProposalDistributionRequest;
import com.vi.tenantservice.api.model.TenantLegalTemplateVersionDTO;
import com.vi.tenantservice.api.model.TenantLegalTextVersionDTO;
import com.vi.tenantservice.api.model.TenantMediaResponseDTO;
import com.vi.tenantservice.api.model.TenantOperationalStatusDTO;
import com.vi.tenantservice.api.model.TenantOperationalStatusUpdateDTO;
import com.vi.tenantservice.api.model.TenantPermissionPolicies;
import com.vi.tenantservice.api.model.TenantStatisticsNameDTO;
import com.vi.tenantservice.api.model.TenantsSearchResultDTO;
import com.vi.tenantservice.api.model.TranslationApiKeyUpdateDTO;
import com.vi.tenantservice.api.model.TranslationApiKeysDTO;
import com.vi.tenantservice.api.model.TranslationErrorDTO;
import com.vi.tenantservice.api.model.TranslationKeyTestResultDTO;
import com.vi.tenantservice.api.model.TranslationRequestDTO;
import com.vi.tenantservice.api.model.TranslationResponseDTO;
import com.vi.tenantservice.api.service.BrandingAssetDecoder.DecodedAsset;
import com.vi.tenantservice.api.service.DpaNotPublishedException;
import com.vi.tenantservice.api.service.DpaSignedNoticeHintService;
import com.vi.tenantservice.api.service.InvalidDpaSignTokenException;
import com.vi.tenantservice.api.service.MediaSizeLimitExceededException;
import com.vi.tenantservice.api.service.PlatformLegalNoteService;
import com.vi.tenantservice.api.service.PublicBrandingAssetService;
import com.vi.tenantservice.api.service.TenantDpaService;
import com.vi.tenantservice.api.service.TenantIdAllocationService;
import com.vi.tenantservice.api.service.TenantMediaService;
import com.vi.tenantservice.api.service.UnsupportedMediaContentException;
import com.vi.tenantservice.api.service.translation.TranslationErrorCode;
import com.vi.tenantservice.api.service.translation.TranslationException;
import com.vi.tenantservice.config.security.AuthorisationService;
import com.vi.tenantservice.generated.api.controller.TenantApi;
import com.vi.tenantservice.generated.api.controller.TenantadminApi;
import com.vi.tenantservice.useradminservice.generated.web.model.TenantDeletionResultDTO;
import io.swagger.annotations.Api;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.util.CollectionUtils;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.server.ResponseStatusException;

/** Controller for tenant API operations. */
@RestController
@RequiredArgsConstructor
@Api(tags = "tenant-controller")
@Slf4j
@Validated
public class TenantController implements TenantApi, TenantadminApi {
  private static final int MAX_TENANTS_PER_PAGE = 10_000;

  @org.springframework.beans.factory.annotation.Autowired
  private com.vi.tenantservice.config.security.TaskServiceIdentity taskServiceIdentity;

  private final @NonNull TenantServiceFacade tenantServiceFacade;
  private final @NonNull TenantLegalDraftFacade tenantLegalDraftFacade;
  private final @NonNull TenantLegalProposalFacade tenantLegalProposalFacade;
  private final @NonNull TenantLegalVersionFacade tenantLegalVersionFacade;
  private final @NonNull PublicBrandingAssetService publicBrandingAssetService;
  private final @NonNull AuthorisationService authorisationService;
  private final @NonNull TenantDtoMapper tenantDtoMapper;
  private final @NonNull TenantDpaService tenantDpaService;
  private final @NonNull TenantDpaFacade tenantDpaFacade;
  private final @NonNull DpaSignedNoticeHintService dpaSignedNoticeHintService;
  private final @NonNull TranslationFacade translationFacade;
  private final @NonNull TenantMediaService tenantMediaService;
  private final @NonNull TenantIdAllocationService tenantIdAllocationService;
  private final @NonNull PlatformDpiaMasterDataFacade platformDpiaMasterDataFacade;
  private final @NonNull PlatformLegalNoteService platformLegalNoteService;

  /**
   * Public read-only preview of the exact DPA version referenced by a valid sign token. Merely
   * viewing the agreement never consumes the token.
   */
  @Override
  public ResponseEntity<DpaSignPreviewDTO> getDataProcessingAgreementPreview(String token) {
    var preview = tenantDpaService.getSignPreview(token);
    return ResponseEntity.ok(
        new DpaSignPreviewDTO()
            .tenantName(preview.tenantName())
            .dpaVersion(preview.dpaVersion().toString())
            .content(preview.content())
            .expiresAt(preview.expiresAt().toString()));
  }

  /**
   * Public DPA confirmation via a single-use sign token. No authentication: the token is the
   * authorisation (an external signer who may not hold a platform account confirms via the link).
   */
  @Override
  public ResponseEntity<DpaSignatureDTO> confirmDataProcessingAgreement(
      String token, @Valid DpaSignatureRequestDTO request) {
    if (!Boolean.TRUE.equals(request.getAccepted())) {
      return ResponseEntity.badRequest().build();
    }
    // forwardedByUserId/source from the request are deliberately ignored (#179): the forwarder
    // identity was stamped when the sign link was created and is not client-assignable.
    var signature =
        tenantDpaService.confirmSignature(
            token,
            request.getSignerName(),
            request.getSignerPosition(),
            request.getSignerEmail(),
            request.getSignerOrganisation(),
            Boolean.TRUE.equals(request.getSignerIsMember()),
            request.getLanguage());
    // Fire-and-forget: tells the UserService a forwarded signature landed so it can notify the
    // forwarding administrator (ORISO-UserService#1005). Never fails the confirm.
    dpaSignedNoticeHintService.notifySignatureRecorded(signature.getTenantId());
    var dto =
        new DpaSignatureDTO()
            .tenantId(signature.getTenantId())
            .status(signature.getStatus() == null ? null : signature.getStatus().name())
            .dpaVersion(
                signature.getDpaVersion() == null ? null : signature.getDpaVersion().toString())
            .signerName(signature.getSignerName())
            .signerPosition(signature.getSignerPosition())
            .signerEmail(signature.getSignerEmail())
            .signerOrganisation(signature.getSignerOrganisation())
            .forwardedByUserId(signature.getForwardedByUserId())
            .source(signature.getSource())
            .language(signature.getLanguage())
            .signedAt(signature.getSignedAt() == null ? null : signature.getSignedAt().toString());
    return ResponseEntity.ok(dto);
  }

  /**
   * Public creation of a DPA sign link from the tenant onboarding wizard (#179). No session — the
   * request is authorised by the invite's tenant-ID reservation pair, validated fail-closed by the
   * facade (410 on anything that does not match the ledger).
   */
  @Override
  public ResponseEntity<DpaSignInviteDTO> createPublicDpaForwardInvite(
      @Valid PublicDpaForwardRequestDTO request) {
    return ResponseEntity.ok(tenantDpaFacade.createPublicForwardSignInvite(request));
  }

  /**
   * Lock contention on the confirm path (#179). The confirmation takes every outstanding link of
   * the tenant before consuming one, so a concurrent confirmation for the same tenant makes the
   * second wait; if that wait times out, nothing was written and the caller should simply retry.
   *
   * <p>503 rather than the mint path's 429: 429 says "you are asking too often", which is a
   * statement about the caller and is what the mint path's link cap genuinely means. Here the
   * caller did nothing wrong and has no budget to stay within — the server was briefly busy with
   * another signer. 503 with Retry-After is the honest description, and it keeps the two situations
   * distinguishable in logs and to the client. What matters most is that it is neither a 500 (the
   * signer has committed nothing and there is no fault to report) nor a 410 (the token is still
   * perfectly valid).
   */
  @ExceptionHandler(PessimisticLockingFailureException.class)
  ResponseEntity<Void> handleLockContention(PessimisticLockingFailureException e) {
    // Shared by every pessimistically locked write on this controller, not only DPA signing:
    // distributing a legal proposal locks the platform draft and the recipients' proposal rows,
    // so two deliveries of different kinds can deadlock in InnoDB. Same answer, so the log line
    // must not claim a signature was involved.
    log.info("A locked tenant write was contended; asking the caller to retry", e);
    return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).header("Retry-After", "2").build();
  }

  @ExceptionHandler(InvalidDpaSignTokenException.class)
  ResponseEntity<Void> handleInvalidDpaSignToken(InvalidDpaSignTokenException e) {
    log.info("Rejected DPA sign attempt: {}", e.getMessage());
    return new ResponseEntity<>(HttpStatus.GONE);
  }

  @Override
  @PreAuthorize(
      "hasAnyAuthority('AUTHORIZATION_GET_TENANT', 'AUTHORIZATION_TECHNICAL_READ_TENANT')"
          + " or @taskServiceIdentity.allows(authentication, 'NOTIFICATION_DISPATCH')")
  public ResponseEntity<List<DpaSignatureDTO>> getDataProcessingAgreementSignatures(Long id) {
    return new ResponseEntity<>(tenantDpaFacade.getSignatures(id), HttpStatus.OK);
  }

  @Override
  @PreAuthorize(
      "hasAnyAuthority('AUTHORIZATION_GET_TENANT', 'AUTHORIZATION_TECHNICAL_READ_TENANT')"
          + " or @taskServiceIdentity.allows(authentication, 'RUNTIME_POLICY')")
  public ResponseEntity<DpaGateStatusDTO> getDataProcessingAgreementGate(Long id) {
    return new ResponseEntity<>(tenantDpaFacade.getGateStatus(id), HttpStatus.OK);
  }

  @Override
  @PreAuthorize(
      "hasAnyAuthority('AUTHORIZATION_GET_TENANT', 'AUTHORIZATION_TECHNICAL_READ_TENANT') or @taskServiceIdentity.allowsOperatorDpa(authentication, #id)")
  public ResponseEntity<List<DpaVersionDTO>> getDataProcessingAgreementVersions(Long id) {
    return new ResponseEntity<>(tenantDpaFacade.getVersions(id), HttpStatus.OK);
  }

  @Override
  @PreAuthorize("hasAuthority('AUTHORIZATION_UPDATE_TENANT')")
  public ResponseEntity<DpaSignInviteDTO> createDataProcessingAgreementSignInvite(Long id) {
    return new ResponseEntity<>(tenantDpaFacade.createSignInvite(id), HttpStatus.OK);
  }

  @Override
  @PreAuthorize("hasAuthority('AUTHORIZATION_UPDATE_TENANT')")
  public ResponseEntity<DpaGateStatusDTO> publishDataProcessingAgreement(
      Long id, Map<String, String> requestBody) {
    return new ResponseEntity<>(tenantDpaFacade.publishLegacyDpa(id, requestBody), HttpStatus.OK);
  }

  @Override
  @PreAuthorize("hasAuthority('AUTHORIZATION_UPDATE_TENANT')")
  public ResponseEntity<DpaGateStatusDTO> publishDataProcessingAgreementV2(
      Long id, @NotNull @Valid String signingDeadlineAt, Map<String, String> requestBody) {
    return new ResponseEntity<>(
        tenantDpaFacade.publishDpa(id, requestBody, signingDeadlineAt), HttpStatus.OK);
  }

  @ExceptionHandler(DpaNotPublishedException.class)
  ResponseEntity<Void> handleDpaNotPublished(DpaNotPublishedException e) {
    log.info("DPA sign invite rejected: {}", e.getMessage());
    return new ResponseEntity<>(HttpStatus.CONFLICT);
  }

  /**
   * Authoritative DPA state of a tenant for its authenticated tenant admins (TEN-INV-U9). The
   * facade guard restricts single-tenant admins to their own tenant.
   */
  @Override
  @PreAuthorize("hasAuthority('AUTHORIZATION_GET_TENANT')")
  public ResponseEntity<DpaStatusDTO> getDataProcessingAgreementStatus(Long id) {
    return new ResponseEntity<>(tenantDpaFacade.getDpaStatus(id), HttpStatus.OK);
  }

  /**
   * In-app signing of the currently published DPA version by an authenticated tenant admin. The
   * signer identity is taken from the access token; the submitted form is persisted append-only.
   */
  @Override
  @PreAuthorize("hasAuthority('AUTHORIZATION_UPDATE_TENANT')")
  public ResponseEntity<DpaStatusDTO> signDataProcessingAgreement(
      Long id, @Valid DpaAdminSignRequestDTO request) {
    if (!Boolean.TRUE.equals(request.getAccepted())) {
      return ResponseEntity.badRequest().build();
    }
    return new ResponseEntity<>(tenantDpaFacade.signLegacyDpa(id, request), HttpStatus.OK);
  }

  @Override
  @PreAuthorize("hasAuthority('AUTHORIZATION_UPDATE_TENANT')")
  public ResponseEntity<DpaStatusDTO> signDataProcessingAgreementV2(
      Long id, @Valid DpaVersionedAdminSignRequestDTO request) {
    if (!Boolean.TRUE.equals(request.getAccepted())) {
      return ResponseEntity.badRequest().build();
    }
    var form =
        new DpaAdminSignRequestDTO()
            .signerName(request.getSignerName())
            .signerPosition(request.getSignerPosition())
            .signerEmail(request.getSignerEmail())
            .signerOrganisation(request.getSignerOrganisation())
            .language(request.getLanguage())
            .accepted(request.getAccepted());
    return new ResponseEntity<>(
        tenantDpaFacade.signDpa(id, form, request.getDpaVersion()), HttpStatus.OK);
  }

  @Override
  @PreAuthorize(
      "hasAnyAuthority('AUTHORIZATION_GET_TENANT', 'AUTHORIZATION_TECHNICAL_READ_TENANT')"
          + " or @taskServiceIdentity.allows(authentication, 'INVITE_RESERVATIONS')")
  public ResponseEntity<TenantDTO> getTenantById(Long id) {

    var tenantById = tenantServiceFacade.findTenantById(id);
    return tenantById.isEmpty()
        ? new ResponseEntity<>(HttpStatus.NOT_FOUND)
        : new ResponseEntity<>(tenantById.get(), HttpStatus.OK);
  }

  @Override
  @PreAuthorize(
      "hasAuthority('AUTHORIZATION_GET_ALL_TENANTS')"
          + " and @tenantFacadeAuthorisationService.mayListEveryTenant()")
  public ResponseEntity<List<BasicTenantLicensingDTO>> getAllTenants() {
    var tenants = tenantServiceFacade.getAllTenants();
    return !CollectionUtils.isEmpty(tenants)
        ? new ResponseEntity<>(tenants, HttpStatus.OK)
        : new ResponseEntity<>(HttpStatus.NO_CONTENT);
  }

  @Override
  @PreAuthorize(
      "hasAuthority('AUTHORIZATION_GET_ALL_TENANTS')"
          + " and @tenantFacadeAuthorisationService.isPlatformAdministrator()")
  public ResponseEntity<ConsultingSettingsSyncResult> syncConsultingSettings() {
    return new ResponseEntity<>(tenantServiceFacade.syncConsultingSettings(), HttpStatus.OK);
  }

  @Override
  @PreAuthorize("hasAuthority('AUTHORIZATION_GET_ALL_TENANTS')")
  public ResponseEntity<TenantAdminControls> getTenantAdminControls() {
    return new ResponseEntity<>(tenantServiceFacade.getTenantAdminControls(), HttpStatus.OK);
  }

  @Override
  @PreAuthorize("hasAuthority('AUTHORIZATION_GET_ALL_TENANTS')")
  public ResponseEntity<TenantAdminControls> updateTenantAdminControls(
      @Valid TenantAdminControls tenantAdminControls) {
    return new ResponseEntity<>(
        tenantServiceFacade.updateTenantAdminControls(tenantAdminControls), HttpStatus.OK);
  }

  @Override
  @PreAuthorize("hasAuthority('AUTHORIZATION_GET_ALL_TENANTS')")
  public ResponseEntity<ChatRecoverySettings> getChatRecoverySettings() {
    return ResponseEntity.ok(tenantServiceFacade.getChatRecoverySettings());
  }

  @Override
  @PreAuthorize("hasAuthority('AUTHORIZATION_GET_ALL_TENANTS')")
  public ResponseEntity<ChatRecoverySettings> updateChatRecoverySettings(
      @Valid ChatRecoverySettings settings) {
    return ResponseEntity.ok(tenantServiceFacade.updateChatRecoverySettings(settings));
  }

  @Override
  @PreAuthorize("hasAuthority('AUTHORIZATION_GET_ALL_TENANTS')")
  public ResponseEntity<AccountInactivitySettings> getAccountInactivitySettings() {
    return ResponseEntity.ok(tenantServiceFacade.getAccountInactivitySettings());
  }

  @Override
  @PreAuthorize("hasAuthority('AUTHORIZATION_GET_ALL_TENANTS')")
  public ResponseEntity<AccountInactivitySettings> updateAccountInactivitySettings(
      @Valid AccountInactivitySettings settings) {
    return ResponseEntity.ok(tenantServiceFacade.updateAccountInactivitySettings(settings));
  }

  @Override
  @PreAuthorize("hasAuthority('AUTHORIZATION_GET_ALL_TENANTS')")
  public ResponseEntity<SessionPolicySettings> getSessionPolicySettings() {
    return ResponseEntity.ok(tenantServiceFacade.getSessionPolicySettings());
  }

  @Override
  @PreAuthorize("hasAuthority('AUTHORIZATION_GET_ALL_TENANTS')")
  public ResponseEntity<SessionPolicySettings> updateSessionPolicySettings(
      @Valid SessionPolicySettings settings) {
    return ResponseEntity.ok(tenantServiceFacade.updateSessionPolicySettings(settings));
  }

  @Override
  @PreAuthorize("hasAuthority('AUTHORIZATION_GET_ALL_TENANTS')")
  public ResponseEntity<List<SessionPolicyChange>> getSessionPolicyHistory() {
    return ResponseEntity.ok(tenantServiceFacade.getSessionPolicyHistory());
  }

  @Override
  @PreAuthorize(
      "hasAnyAuthority('AUTHORIZATION_GET_TENANT', 'AUTHORIZATION_TECHNICAL_READ_TENANT')"
          + " or @taskServiceIdentity.allows(authentication, 'RUNTIME_POLICY')")
  public ResponseEntity<TenantPermissionPolicies> getTenantPermissionPolicies(Long id) {
    return ResponseEntity.ok(tenantServiceFacade.getTenantPermissionPolicies(id));
  }

  @Override
  @PreAuthorize("hasAuthority('AUTHORIZATION_UPDATE_TENANT')")
  public ResponseEntity<TenantPermissionPolicies> updateTenantPermissionPolicies(
      Long id, @Valid TenantPermissionPolicies tenantPermissionPolicies) {
    return ResponseEntity.ok(
        tenantServiceFacade.updateTenantPermissionPolicies(id, tenantPermissionPolicies));
  }

  @Override
  @PreAuthorize("hasAuthority('AUTHORIZATION_GET_ALL_TENANTS')")
  public ResponseEntity<TranslationApiKeysDTO> getTranslationApiKeys() {
    return new ResponseEntity<>(translationFacade.getMaskedApiKeys(), HttpStatus.OK);
  }

  @Override
  @PreAuthorize("hasAuthority('AUTHORIZATION_GET_ALL_TENANTS')")
  public ResponseEntity<TranslationApiKeysDTO> setTranslationApiKey(
      String provider, TranslationApiKeyUpdateDTO translationApiKeyUpdateDTO) {
    log.info(
        "Updating translation API key for provider {} by user {}",
        provider,
        authorisationService.getUsername());
    return new ResponseEntity<>(
        translationFacade.setApiKey(provider, translationApiKeyUpdateDTO), HttpStatus.OK);
  }

  @Override
  @PreAuthorize("hasAuthority('AUTHORIZATION_UPDATE_TENANT')")
  public ResponseEntity<TranslationResponseDTO> translate(
      TranslationRequestDTO translationRequestDTO) {
    return new ResponseEntity<>(translationFacade.translate(translationRequestDTO), HttpStatus.OK);
  }

  @Override
  @PreAuthorize("hasAuthority('AUTHORIZATION_TRANSLATE_GROUP_CHAT_CONTENT')")
  public ResponseEntity<TranslationResponseDTO> translateGroupChatAuthorContent(
      TranslationRequestDTO translationRequestDTO) {
    validateGroupChatAuthorContent(translationRequestDTO);
    return new ResponseEntity<>(translationFacade.translate(translationRequestDTO), HttpStatus.OK);
  }

  private static void validateGroupChatAuthorContent(TranslationRequestDTO request) {
    if (request == null
        || request.getSourceLang() == null
        || request.getSourceLang().isBlank()
        || CollectionUtils.isEmpty(request.getTargetLangs())
        || CollectionUtils.isEmpty(request.getTexts())
        || request.getTexts().size() > 10
        || request.getTargetLangs().size() > 10
        || request.getTargetLangs().stream()
            .anyMatch(language -> language == null || language.isBlank() || language.length() > 10)
        || request.getTexts().entrySet().stream()
            .anyMatch(
                entry ->
                    entry.getKey() == null
                        || entry.getKey().isBlank()
                        || entry.getKey().length() > 64
                        || entry.getValue() == null
                        || entry.getValue().isBlank()
                        || entry.getValue().length() > 120)) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, "Invalid group-chat author content");
    }
  }

  @Override
  @PreAuthorize("hasAuthority('AUTHORIZATION_GET_ALL_TENANTS')")
  public ResponseEntity<TranslationKeyTestResultDTO> testTranslationApiKey(String provider) {
    log.info(
        "Testing translation API key for provider {} by user {}",
        provider,
        authorisationService.getUsername());
    return new ResponseEntity<>(translationFacade.testApiKey(provider), HttpStatus.OK);
  }

  @ExceptionHandler(TranslationException.class)
  ResponseEntity<TranslationErrorDTO> handleTranslationException(TranslationException e) {
    log.warn("Machine translation failed: {} ({})", e.getErrorCode(), e.getMessage());
    var status =
        e.getErrorCode() == TranslationErrorCode.TRANSLATION_NOT_CONFIGURED
                || e.getErrorCode() == TranslationErrorCode.TRANSLATION_ENCRYPTION_NOT_CONFIGURED
            ? HttpStatus.CONFLICT
            : HttpStatus.BAD_GATEWAY;
    var body =
        new TranslationErrorDTO()
            .errorCode(e.getErrorCode().name())
            .provider(e.getProvider())
            .message(e.getMessage());
    return new ResponseEntity<>(body, status);
  }

  @Override
  @PreAuthorize(
      "(hasAuthority('AUTHORIZATION_CREATE_TENANT')"
          + " and @tenantFacadeAuthorisationService.isPlatformAdministrator())"
          + " or @taskServiceIdentity.allows(authentication, 'INVITE_RESERVATIONS')")
  public ResponseEntity<Void> checkTenantIdReservationProof(Long id, String reservationToken) {
    if (reservationToken == null || reservationToken.isBlank()) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Reservation proof is required");
    }
    HttpStatus status =
        tenantIdAllocationService.hasMatchingOpenReservation(id, reservationToken)
            ? HttpStatus.NO_CONTENT
            : HttpStatus.NOT_FOUND;
    return ResponseEntity.status(status).cacheControl(CacheControl.noStore()).build();
  }

  @Override
  @PreAuthorize(
      "(hasAuthority('AUTHORIZATION_CREATE_TENANT')"
          + " and @tenantFacadeAuthorisationService.isPlatformAdministrator())"
          + " or hasAuthority('AUTHORIZATION_TECHNICAL_RELEASE_TENANT_ID_RESERVATION')"
          + " or @taskServiceIdentity.allows(authentication, 'INVITE_RESERVATIONS')")
  public ResponseEntity<Void> releaseTenantIdReservationWithProof(
      Long id, String reservationToken) {
    if (reservationToken == null || reservationToken.isBlank()) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Reservation proof is required");
    }
    tenantIdAllocationService.releaseMatchingReservation(id, reservationToken);
    return ResponseEntity.noContent().build();
  }

  @Override
  @PreAuthorize(
      "hasAnyAuthority('AUTHORIZATION_GET_TENANT', 'AUTHORIZATION_TECHNICAL_READ_TENANT')")
  public ResponseEntity<MultilingualTenantDTO> getMultilingualTenantById(Long id) {
    var tenantById = tenantServiceFacade.findMultilingualTenantById(id);
    return tenantById.isEmpty()
        ? new ResponseEntity<>(HttpStatus.NOT_FOUND)
        : new ResponseEntity<>(tenantById.get(), HttpStatus.OK);
  }

  @Override
  @PreAuthorize(
      "@tenantFacadeAuthorisationService.mayManageTenantIdReservations()"
          + " or @taskServiceIdentity.allows(authentication, 'INVITE_RESERVATIONS')")
  public ResponseEntity<TenantIdAvailabilityDTO> getTenantIdAvailability(Long id) {
    var status = tenantIdAllocationService.getStatus(id);
    return ResponseEntity.ok(
        new TenantIdAvailabilityDTO()
            .id(id)
            .status(TenantIdAvailabilityDTO.StatusEnum.valueOf(status.name())));
  }

  @Override
  @PreAuthorize("@tenantFacadeAuthorisationService.mayManageTenantIdReservations()")
  public ResponseEntity<NextFreeTenantIdDTO> getNextFreeTenantId(Long from, String direction) {
    boolean upwards = "UP".equalsIgnoreCase(direction);
    if (!upwards && !"DOWN".equalsIgnoreCase(direction)) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "direction must be UP or DOWN");
    }
    return tenantIdAllocationService
        .nextFreeId(from, upwards)
        .map(nextFreeId -> ResponseEntity.ok(new NextFreeTenantIdDTO().id(nextFreeId)))
        .orElseGet(() -> ResponseEntity.notFound().build());
  }

  @Override
  @PreAuthorize("@tenantFacadeAuthorisationService.mayManageTenantIdReservations()")
  public ResponseEntity<TenantIdReservationDTO> reserveTenantId(
      TenantIdReservationRequestDTO tenantIdReservationRequestDTO) {
    var requestedId =
        tenantIdReservationRequestDTO == null ? null : tenantIdReservationRequestDTO.getTenantId();
    log.info("Reserving tenant ID {}", requestedId == null ? "AUTO" : requestedId);
    var reservation =
        tenantIdAllocationService.reserve(requestedId, authorisationService.getUsername());
    return ResponseEntity.status(HttpStatus.CREATED)
        .body(
            new TenantIdReservationDTO()
                .tenantId(reservation.getTenantId())
                .token(reservation.getToken()));
  }

  @Override
  @PreAuthorize(
      "@tenantFacadeAuthorisationService.mayManageTenantIdReservations()"
          + " or hasAuthority('AUTHORIZATION_TECHNICAL_RELEASE_TENANT_ID_RESERVATION')"
          + " or @taskServiceIdentity.allows(authentication, 'INVITE_RESERVATIONS')")
  public ResponseEntity<Void> releaseTenantIdReservation(Long id, String reservationToken) {
    log.info("Releasing tenant ID reservation {}", id);
    return (taskServiceIdentity.current("INVITE_RESERVATIONS")
            ? tenantIdAllocationService.releaseWithProof(id, reservationToken)
            : tenantIdAllocationService.release(id))
        ? ResponseEntity.noContent().build()
        : ResponseEntity.notFound().build();
  }

  @Override
  @PreAuthorize(
      "hasAnyAuthority('AUTHORIZATION_CREATE_TENANT',"
          + " 'AUTHORIZATION_TECHNICAL_CREATE_RESERVED_TENANT')"
          + " or @taskServiceIdentity.allows(authentication, 'CONFIG_WIZARD')")
  public ResponseEntity<MultilingualTenantDTO> createTenant(
      @Valid MultilingualTenantDTO tenantMultilingualDTO) {
    var tenant = tenantServiceFacade.createTenant(tenantMultilingualDTO);
    return new ResponseEntity<>(tenant, HttpStatus.OK);
  }

  @Override
  @PreAuthorize(
      "(hasAuthority('AUTHORIZATION_CREATE_TENANT')"
          + " and @tenantFacadeAuthorisationService.isPlatformAdministrator())"
          + " or hasAuthority('AUTHORIZATION_TECHNICAL_READ_TENANT')"
          + " or @taskServiceIdentity.allows(authentication, 'INVITE_RESERVATIONS')"
          + " or @taskServiceIdentity.allows(authentication, 'CONFIG_WIZARD')")
  public ResponseEntity<Void> checkTenantIdAssignmentProof(Long id, String reservationToken) {
    if (reservationToken == null || reservationToken.isBlank()) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Reservation proof is required");
    }
    HttpStatus status =
        tenantIdAllocationService.hasMatchingAssignment(id, reservationToken)
            ? HttpStatus.NO_CONTENT
            : HttpStatus.NOT_FOUND;
    return ResponseEntity.status(status).cacheControl(CacheControl.noStore()).build();
  }

  @Override
  @PreAuthorize("@tenantFacadeAuthorisationService.isPlatformAdministrator()")
  public ResponseEntity<TenantApprovalDTO> updateTenantPlatformApproval(
      @Min(1) Long id, @Valid TenantApprovalUpdateDTO request) {
    return ResponseEntity.ok(tenantServiceFacade.updatePlatformApproval(id, request.getApproved()));
  }

  @Override
  @PreAuthorize("hasAuthority('AUTHORIZATION_UPDATE_TENANT')")
  public ResponseEntity<TenantOperationalStatusDTO> updateTenantOperationalStatus(
      @Min(1) Long id, @Valid TenantOperationalStatusUpdateDTO request) {
    return ResponseEntity.ok(tenantServiceFacade.updateOperationalStatus(id, request.getActive()));
  }

  @Override
  @PreAuthorize("hasAuthority('AUTHORIZATION_UPDATE_TENANT')")
  public ResponseEntity<MultilingualTenantDTO> updateTenant(
      Long id, @Valid MultilingualTenantDTO tenantDTO) {
    var updatedTenantDTO = tenantServiceFacade.updateTenant(id, tenantDTO);
    return new ResponseEntity<>(updatedTenantDTO, HttpStatus.OK);
  }

  @Override
  @PreAuthorize("hasAuthority('AUTHORIZATION_UPDATE_TENANT')")
  public ResponseEntity<TenantLegalDraftDTO> getTenantLegalDraft(Long id, String kind) {
    return tenantLegalDraftFacade
        .get(id, kind)
        .map(draft -> ResponseEntity.ok(draft))
        .orElseGet(() -> ResponseEntity.notFound().build());
  }

  @Override
  @PreAuthorize("hasAuthority('AUTHORIZATION_UPDATE_TENANT')")
  public ResponseEntity<TenantLegalDraftDTO> updateTenantLegalDraft(
      Long id, String kind, TenantLegalDraftUpdateRequest tenantLegalDraftUpdateRequest) {
    return ResponseEntity.ok(tenantLegalDraftFacade.save(id, kind, tenantLegalDraftUpdateRequest));
  }

  @Override
  @PreAuthorize("hasAuthority('AUTHORIZATION_UPDATE_TENANT')")
  public ResponseEntity<Void> deleteTenantLegalDraft(Long id, String kind, String revision) {
    tenantLegalDraftFacade.delete(id, kind, revision);
    return ResponseEntity.noContent().build();
  }

  @Override
  @PreAuthorize("hasAuthority('AUTHORIZATION_UPDATE_TENANT')")
  public ResponseEntity<TenantLegalProposalDistributionDTO> distributeTenantLegalProposal(
      TenantLegalProposalDistributionRequest request) {
    var result = tenantLegalProposalFacade.distribute(request);
    return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK)
        .body(result.body());
  }

  @Override
  @PreAuthorize("hasAuthority('AUTHORIZATION_UPDATE_TENANT')")
  public ResponseEntity<List<TenantLegalTemplateVersionDTO>> getTenantLegalTemplateHistory(
      String kind) {
    return ResponseEntity.ok(tenantLegalProposalFacade.templateHistory(kind));
  }

  @Override
  @PreAuthorize("hasAuthority('AUTHORIZATION_UPDATE_TENANT')")
  public ResponseEntity<List<TenantLegalProposalDTO>> getTenantLegalProposals(
      Long id, String kind) {
    return ResponseEntity.ok(tenantLegalProposalFacade.list(id, kind));
  }

  @Override
  @PreAuthorize("hasAuthority('AUTHORIZATION_UPDATE_TENANT')")
  public ResponseEntity<TenantLegalProposalDTO> getTenantLegalProposal(Long id, Long proposalId) {
    return ResponseEntity.ok(tenantLegalProposalFacade.get(id, proposalId));
  }

  @Override
  @PreAuthorize("hasAuthority('AUTHORIZATION_UPDATE_TENANT')")
  public ResponseEntity<TenantLegalProposalDTO> dismissTenantLegalProposal(
      Long id, Long proposalId, TenantLegalProposalDismissRequest request) {
    return ResponseEntity.ok(tenantLegalProposalFacade.dismiss(id, proposalId, request));
  }

  @Override
  @PreAuthorize("hasAuthority('AUTHORIZATION_UPDATE_TENANT')")
  public ResponseEntity<TenantLegalDraftDTO> adoptTenantLegalProposal(
      Long id, Long proposalId, TenantLegalProposalAdoptRequest request) {
    return ResponseEntity.ok(tenantLegalProposalFacade.adopt(id, proposalId, request));
  }

  @Override
  @PreAuthorize("hasAuthority('AUTHORIZATION_UPDATE_TENANT')")
  public ResponseEntity<List<TenantLegalDraftArchiveDTO>> getTenantLegalDraftArchives(
      Long id, String kind) {
    return ResponseEntity.ok(tenantLegalProposalFacade.archives(id, kind));
  }

  @Override
  @PreAuthorize("hasAuthority('AUTHORIZATION_UPDATE_TENANT')")
  public ResponseEntity<TenantLegalDraftArchiveDTO> getTenantLegalDraftArchive(
      Long id, Long archiveId) {
    return ResponseEntity.ok(tenantLegalProposalFacade.archive(id, archiveId));
  }

  @Override
  @PreAuthorize("hasAuthority('AUTHORIZATION_GET_TENANT')")
  public ResponseEntity<List<TenantLegalTextVersionDTO>> getTenantLegalTextVersions(
      Long id, String kind) {
    return ResponseEntity.ok(tenantLegalVersionFacade.list(id, kind));
  }

  /**
   * Träger names for the platform statistics panel (ORISO-UserService#1666). Ingress exposes it as
   * {@code /service/tenantadmin/statistics/names}.
   */
  @GetMapping("/tenantadmin/statistics/names")
  @PreAuthorize("@tenantFacadeAuthorisationService.mayReadStatisticsNames()")
  public ResponseEntity<List<TenantStatisticsNameDTO>> getTenantStatisticsNames() {
    return ResponseEntity.ok(tenantServiceFacade.getStatisticsNamesExceptTechnical());
  }

  /**
   * Träger in deletion, for UserService's nightly job that finishes them (ORISO-Admin#1525). Only
   * the RUNTIME task actor with the {@code tenant-deletion} role.
   */
  @GetMapping("/tenant/deletions")
  @PreAuthorize("@taskServiceIdentity.allows(authentication, 'TENANT_DELETION')")
  public ResponseEntity<List<Long>> getTenantsMarkedForDeletion() {
    return ResponseEntity.ok(tenantServiceFacade.findTenantIdsMarkedForDeletion());
  }

  /**
   * The last step of a Träger deletion: UserService's nightly job calls it once nothing references
   * the Träger any more (ORISO-Admin#1525). Only a marked Träger; only the RUNTIME task actor.
   */
  @DeleteMapping("/tenant/{id}/deletion")
  @PreAuthorize("@taskServiceIdentity.allows(authentication, 'TENANT_DELETION')")
  public ResponseEntity<Void> purgeTenantMarkedForDeletion(@PathVariable("id") Long id) {
    tenantServiceFacade.purgeTenantMarkedForDeletion(id);
    return ResponseEntity.noContent().build();
  }

  /**
   * Marks the Träger and everything in it for deletion (ORISO-Admin#1525). 202: the nightly jobs
   * remove the rows, the Träger last. The body says what was marked and what could not be.
   */
  @DeleteMapping("/tenant/{id}")
  @PreAuthorize("@tenantFacadeAuthorisationService.isPlatformAdministrator()")
  public ResponseEntity<TenantDeletionResultDTO> deleteTenant(@PathVariable("id") Long id) {
    log.info("Marking tenant {} for deletion by user {}", id, authorisationService.getUsername());
    return new ResponseEntity<>(tenantServiceFacade.deleteTenant(id), HttpStatus.ACCEPTED);
  }

  @Override
  public ResponseEntity<RestrictedTenantDTO> getRestrictedTenantDataBySubdomain(
      String subdomain, @Valid Long tenantId) {
    var tenantById = tenantServiceFacade.findTenantBySubdomain(subdomain, tenantId);
    return tenantById.isEmpty()
        ? new ResponseEntity<>(HttpStatus.NOT_FOUND)
        : new ResponseEntity<>(tenantById.get(), HttpStatus.OK);
  }

  @Override
  public ResponseEntity<RestrictedTenantDTO> getRestrictedTenantDataByTenantId(Long tenantId) {
    var tenantById = tenantServiceFacade.findRestrictedTenantById(tenantId);
    return tenantById.isEmpty()
        ? new ResponseEntity<>(HttpStatus.NOT_FOUND)
        : new ResponseEntity<>(tenantById.get(), HttpStatus.OK);
  }

  @Override
  public ResponseEntity<List<RestrictedTenantDTO>> getRestrictedTenantDataByTenantIds(
      List<Long> tenantIds) {
    if (tenantIds.contains(null)) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tenant ids must not contain null");
    }
    return ResponseEntity.ok(tenantServiceFacade.findRestrictedTenantsByIds(Set.copyOf(tenantIds)));
  }

  @Override
  public ResponseEntity<RestrictedTenantDTO> getRestrictedSingleTenancyTenantData() {
    var singleTenant = tenantServiceFacade.getSingleTenant();
    return singleTenant.isEmpty()
        ? new ResponseEntity<>(HttpStatus.BAD_REQUEST)
        : new ResponseEntity<>(singleTenant.get(), HttpStatus.OK);
  }

  @Override
  public ResponseEntity<RestrictedTenantDTO> getRestrictedTenantData() {
    var tenantData = tenantServiceFacade.getRestrictedTenantDataDeterminingTenantContext();
    return new ResponseEntity<>(tenantData, HttpStatus.OK);
  }

  @Override
  @PreAuthorize(
      "hasAuthority('AUTHORIZATION_GET_ALL_TENANTS')"
          + " and @tenantFacadeAuthorisationService.mayListEveryTenant()")
  public ResponseEntity<PlatformDpiaMasterDataDTO> getPlatformDpiaMasterData() {
    return new ResponseEntity<>(platformDpiaMasterDataFacade.getMasterData(), HttpStatus.OK);
  }

  @Override
  @PreAuthorize(
      "hasAuthority('AUTHORIZATION_GET_ALL_TENANTS')"
          + " and @tenantFacadeAuthorisationService.mayListEveryTenant()")
  public ResponseEntity<PlatformDpiaMasterDataDTO> updatePlatformDpiaMasterData(
      @Valid PlatformDpiaMasterDataDTO platformDpiaMasterDataDTO) {
    return new ResponseEntity<>(
        platformDpiaMasterDataFacade.updateMasterData(platformDpiaMasterDataDTO), HttpStatus.OK);
  }

  @Override
  @PreAuthorize(
      "hasAuthority('AUTHORIZATION_GET_ALL_TENANTS')"
          + " and @tenantFacadeAuthorisationService.mayListEveryTenant()")
  public ResponseEntity<PlatformLegalNoteDTO> getPlatformLegalNote() {
    return ResponseEntity.ok(platformLegalNoteService.getNote());
  }

  @Override
  @PreAuthorize(
      "hasAuthority('AUTHORIZATION_GET_ALL_TENANTS')"
          + " and @tenantFacadeAuthorisationService.mayListEveryTenant()")
  public ResponseEntity<PlatformLegalNoteDTO> updatePlatformLegalNote(
      @Valid PlatformLegalNoteDTO platformLegalNoteDTO) {
    return ResponseEntity.ok(platformLegalNoteService.updateNote(platformLegalNoteDTO));
  }

  @Override
  public ResponseEntity<PlatformLegalNoteDTO> getPublicPlatformLegalNote() {
    return ResponseEntity.ok(platformLegalNoteService.getNote());
  }

  @Override
  public ResponseEntity<PublicDpiaMasterDataDTO> getPublicDpiaMasterData() {
    return new ResponseEntity<>(platformDpiaMasterDataFacade.getPublicMasterData(), HttpStatus.OK);
  }

  @Override
  public ResponseEntity<RestrictedTenantDTO> getPublicPlatformBranding() {
    return tenantServiceFacade
        .getPlatformBrandingTenant()
        .map(ResponseEntity::ok)
        .orElseGet(() -> ResponseEntity.notFound().build());
  }

  @Override
  public ResponseEntity<Resource> getPublicBrandingAsset(String asset) {
    return brandingAssetResponse(publicBrandingAssetService.find(asset));
  }

  @Override
  public ResponseEntity<Resource> getPublicTenantBrandingAsset(Long tenantId, String asset) {
    return brandingAssetResponse(publicBrandingAssetService.find(tenantId, asset));
  }

  private ResponseEntity<Resource> brandingAssetResponse(Optional<DecodedAsset> asset) {
    return asset
        .map(
            image ->
                ResponseEntity.ok()
                    .contentType(MediaType.parseMediaType(image.contentType()))
                    .cacheControl(CacheControl.maxAge(5, TimeUnit.MINUTES).cachePublic())
                    // Strong content ETag: mail clients and image proxies re-fetch the logo for
                    // every open; Spring's conditional-GET processing turns a matching
                    // If-None-Match into a bodyless 304 once the entity carries an ETag.
                    .eTag(contentEtag(image.bytes()))
                    .body((Resource) new ByteArrayResource(image.bytes())))
        .orElseGet(() -> ResponseEntity.notFound().build());
  }

  private static String contentEtag(byte[] bytes) {
    try {
      var digest = MessageDigest.getInstance("SHA-256").digest(bytes);
      return HexFormat.of().formatHex(digest, 0, 16);
    } catch (NoSuchAlgorithmException exception) {
      throw new IllegalStateException("SHA-256 unavailable", exception);
    }
  }

  @Override
  public Optional<NativeWebRequest> getRequest() {
    return Optional.empty();
  }

  @Override
  public ResponseEntity<Void> canAccessTenant() {
    boolean canAccessTenant = tenantServiceFacade.canAccessTenant();
    if (canAccessTenant) {
      return new ResponseEntity<>(HttpStatus.NO_CONTENT);
    } else return new ResponseEntity<>(HttpStatus.UNAUTHORIZED);
  }

  @Override
  @PreAuthorize("hasAuthority('AUTHORIZATION_SEARCH_TENANTS')")
  public ResponseEntity<TenantsSearchResultDTO> searchTenants(
      @NotNull @Valid String query,
      @Min(1) @Valid Integer page,
      @Min(1) @Valid Integer perPage,
      @Pattern(regexp = "^(NAME|ID|SUBDOMAIN|BERATERCOUNT)$") @Valid String field,
      @Pattern(regexp = "^(ASC|DESC)$") @Valid String order) {
    if (perPage > MAX_TENANTS_PER_PAGE) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, "perPage exceeds " + MAX_TENANTS_PER_PAGE);
    }
    var decodedInfix = query.trim();
    var isAscending = order.equalsIgnoreCase("asc");
    var mappedField = tenantDtoMapper.mappedFieldOf(field);
    var resultMap =
        tenantServiceFacade.findTenantsExceptTechnicalByInfix(
            decodedInfix, page - 1, perPage, mappedField, isAscending);

    var result =
        tenantDtoMapper.tenantsSearchResultOf(resultMap, query, page, perPage, field, order);

    return ResponseEntity.ok(result);
  }

  @Override
  @PreAuthorize(
      "hasAuthority('AUTHORIZATION_GET_ALL_TENANTS') AND hasAuthority('AUTHORIZATION_GET_TENANT_ADMIN_DATA')"
          + " and @tenantFacadeAuthorisationService.mayListEveryTenant()")
  public ResponseEntity<List<AdminTenantDTO>> getAllTenantsWithAdminData() {
    var tenants = tenantServiceFacade.getAllAdminTenantsExceptTechnical();
    return !CollectionUtils.isEmpty(tenants)
        ? new ResponseEntity<>(tenants, HttpStatus.OK)
        : new ResponseEntity<>(HttpStatus.NO_CONTENT);
  }

  @Override
  @PreAuthorize("hasAuthority('AUTHORIZATION_UPDATE_TENANT')")
  public ResponseEntity<TenantMediaResponseDTO> uploadTenantMedia(
      org.springframework.web.multipart.MultipartFile file) {
    var tenantId =
        authorisationService
            .findTenantIdInAccessToken()
            .orElseThrow(
                () ->
                    new ResponseStatusException(
                        HttpStatus.FORBIDDEN, "no tenantId claim in access token"));
    try {
      var stored = tenantMediaService.upload(file.getBytes(), file.getOriginalFilename(), tenantId);
      var response =
          new TenantMediaResponseDTO()
              .id(stored.getId())
              .url("/media/" + stored.getId())
              .contentType(stored.getContentType());
      return ResponseEntity.status(HttpStatus.CREATED).body(response);
    } catch (java.io.IOException e) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "could not read upload");
    } catch (MediaSizeLimitExceededException | UnsupportedMediaContentException e) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
    }
  }
}
