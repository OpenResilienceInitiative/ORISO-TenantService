package com.vi.tenantservice.api.converter;

import static com.vi.tenantservice.api.converter.ConverterUtils.nullAsFalse;
import static com.vi.tenantservice.api.converter.ConverterUtils.nullAsGerman;
import static com.vi.tenantservice.api.converter.ConverterUtils.nullAsTrue;
import static com.vi.tenantservice.api.model.DataProtectionPlaceHolderType.DATA_PROTECTION_OFFICER;
import static com.vi.tenantservice.api.model.DataProtectionPlaceHolderType.DATA_PROTECTION_RESPONSIBLE;
import static com.vi.tenantservice.api.util.JsonConverter.convertMapFromJson;
import static com.vi.tenantservice.api.util.JsonConverter.convertToJson;

import com.fasterxml.jackson.databind.RuntimeJsonMappingException;
import com.google.common.collect.Maps;
import com.vi.tenantservice.api.exception.TenantSettingsUnavailableException;
import com.vi.tenantservice.api.exception.TenantValidationException;
import com.vi.tenantservice.api.exception.httpresponse.HttpStatusExceptionReason;
import com.vi.tenantservice.api.model.AdminTenantDTO;
import com.vi.tenantservice.api.model.BasicTenantLicensingDTO;
import com.vi.tenantservice.api.model.BooleanPermissionPolicy;
import com.vi.tenantservice.api.model.Content;
import com.vi.tenantservice.api.model.DataProtectionContactTemplateDTO;
import com.vi.tenantservice.api.model.Licensing;
import com.vi.tenantservice.api.model.MultilingualContent;
import com.vi.tenantservice.api.model.MultilingualTenantDTO;
import com.vi.tenantservice.api.model.NoAgencyContextDTO;
import com.vi.tenantservice.api.model.PermissionPolicyMode;
import com.vi.tenantservice.api.model.RestrictedTenantDTO;
import com.vi.tenantservice.api.model.Settings;
import com.vi.tenantservice.api.model.SmtpConfig;
import com.vi.tenantservice.api.model.SystemEmailContext;
import com.vi.tenantservice.api.model.TenantAdminAllowedPermissionToggles;
import com.vi.tenantservice.api.model.TenantAdminAllowedPermissionTogglesSettings;
import com.vi.tenantservice.api.model.TenantAdminControls;
import com.vi.tenantservice.api.model.TenantAdminControlsSettings;
import com.vi.tenantservice.api.model.TenantDTO;
import com.vi.tenantservice.api.model.TenantData;
import com.vi.tenantservice.api.model.TenantDataProtectionOfficerDTO;
import com.vi.tenantservice.api.model.TenantEntity;
import com.vi.tenantservice.api.model.TenantEntity.TenantEntityBuilder;
import com.vi.tenantservice.api.model.TenantRestrictedData;
import com.vi.tenantservice.api.model.TenantSettings;
import com.vi.tenantservice.api.model.TenantSmtpMode;
import com.vi.tenantservice.api.model.TenantSmtpSettings;
import com.vi.tenantservice.api.model.Theming;
import com.vi.tenantservice.api.policy.PolicyValue;
import com.vi.tenantservice.api.service.SmtpPasswordEncryptionService;
import com.vi.tenantservice.api.service.TemplateDescriptionServiceException;
import com.vi.tenantservice.api.service.TemplateRenderer;
import com.vi.tenantservice.api.service.TemplateService;
import com.vi.tenantservice.api.service.legal.PlatformLegalTextTokens;
import com.vi.tenantservice.api.util.JsonConverter;
import com.vi.tenantservice.api.validation.ErstantwortPublication;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Component;

@Component
@Slf4j
@RequiredArgsConstructor
public class TenantConverter {

  public static final String DE = "de";

  private final @NonNull TemplateService templateService;

  private final @NonNull TemplateRenderer templateRenderer;

  private final @NonNull SmtpPasswordEncryptionService smtpPasswordEncryptionService;

  private final @NonNull PlatformLegalTextTokens platformLegalTextTokens;

  public TenantEntity toEntity(MultilingualTenantDTO tenantDTO) {
    var builder =
        TenantEntity.builder()
            .id(tenantDTO.getId())
            .name(tenantDTO.getName())
            .subdomain(tenantDTO.getSubdomain())
            .address(tenantDTO.getAddress())
            .description(tenantDTO.getDescription())
            .legalName(blankToNull(tenantDTO.getLegalName()))
            .contactEmail(blankToNull(tenantDTO.getContactEmail()))
            .contactPhone(blankToNull(tenantDTO.getContactPhone()))
            .dataProtectionOfficer(
                dataProtectionOfficerToJson(tenantDTO.getDataProtectionOfficer()));
    contentToEntity(tenantDTO, builder);
    licensingToEntity(tenantDTO, builder);
    themingToEntity(tenantDTO, builder);
    settingsToEntity(tenantDTO, builder);
    return builder.build();
  }

  private void settingsToEntity(MultilingualTenantDTO tenantDTO, TenantEntityBuilder builder) {
    if (tenantDTO.getSettings() != null) {
      TenantSettings tenantSettings = toEntitySettings(tenantDTO.getSettings());
      builder.settings(convertToJson(tenantSettings)).build();
    }
  }

  private TenantSettings toEntitySettings(Settings settings) {
    return TenantSettings.builder()
        // Topics are always on; a write of these switches is ignored.
        // Decision:
        // https://github.com/OpenResilienceInitiative/ORISO-Frontend/issues/2926#issuecomment-7620392238
        .topicsInRegistrationEnabled(Boolean.TRUE)
        .featureDemographicsEnabled(settings.getFeatureDemographicsEnabled())
        .featureTopicsEnabled(Boolean.TRUE)
        .featureAppointmentsEnabled(settings.getFeatureAppointmentsEnabled())
        .featureStatisticsEnabled(settings.getFeatureStatisticsEnabled())
        .featureGroupChatV2Enabled(settings.getFeatureGroupChatV2Enabled())
        .featureInternalGroupChatEnabled(settings.getFeatureInternalGroupChatEnabled())
        .featureSelfHelpGroupsEnabled(settings.getFeatureSelfHelpGroupsEnabled())
        .featureTeamDiscussionEnabled(settings.getFeatureTeamDiscussionEnabled())
        .featureToolsEnabled(settings.getFeatureToolsEnabled())
        .featureAgencyLinkLabelEnabled(settings.getFeatureAgencyLinkLabelEnabled())
        .featureAnonymousChatEnabled(settings.getFeatureAnonymousChatEnabled())
        .featureDisplayNameEditable(settings.getFeatureDisplayNameEditable())
        .featureAskerEmailEnabled(settings.getFeatureAskerEmailEnabled())
        .featureAskerEmailCollectionAgencyCounsellingEnabled(
            settings.getFeatureAskerEmailCollectionAgencyCounsellingEnabled())
        .featureDisplayNameEditableAgencyCounsellingEnabled(
            settings.getFeatureDisplayNameEditableAgencyCounsellingEnabled())
        .featureDisplayNameEditableLiveChatEnabled(
            settings.getFeatureDisplayNameEditableLiveChatEnabled())
        .featureDisplayNameEditableSelfHelpEnabled(
            settings.getFeatureDisplayNameEditableSelfHelpEnabled())
        .featureAskerEmailCollectionSelfHelpEnabled(
            settings.getFeatureAskerEmailCollectionSelfHelpEnabled())
        .featureAskerEmailAgencyCounsellingEnabled(
            settings.getFeatureAskerEmailAgencyCounsellingEnabled())
        .featureAskerEmailLiveChatEnabled(settings.getFeatureAskerEmailLiveChatEnabled())
        .featureAskerEmailSelfHelpEnabled(settings.getFeatureAskerEmailSelfHelpEnabled())
        .featureAskerBrowserAgencyCounsellingEnabled(
            settings.getFeatureAskerBrowserAgencyCounsellingEnabled())
        .featureAskerBrowserLiveChatEnabled(settings.getFeatureAskerBrowserLiveChatEnabled())
        .featureAskerBrowserSelfHelpEnabled(settings.getFeatureAskerBrowserSelfHelpEnabled())
        .featureConsultantEmailInternalGroupEnabled(
            settings.getFeatureConsultantEmailInternalGroupEnabled())
        .featureConsultantBrowserInternalGroupEnabled(
            settings.getFeatureConsultantBrowserInternalGroupEnabled())
        .featureDirectInviteChatEnabled(settings.getFeatureDirectInviteChatEnabled())
        .featureDirectInviteAudioEnabled(settings.getFeatureDirectInviteAudioEnabled())
        .featureDirectInviteVideoEnabled(settings.getFeatureDirectInviteVideoEnabled())
        .featureGuestAccountTemporaryChatEnabled(
            settings.getFeatureGuestAccountTemporaryChatEnabled())
        .featureGuestAccountGuestChoosesChatEnabled(
            settings.getFeatureGuestAccountGuestChoosesChatEnabled())
        .featureGuestAccountPermanentChatEnabled(
            settings.getFeatureGuestAccountPermanentChatEnabled())
        .featureGuestAccountTemporaryAudioEnabled(
            settings.getFeatureGuestAccountTemporaryAudioEnabled())
        .featureGuestAccountGuestChoosesAudioEnabled(
            settings.getFeatureGuestAccountGuestChoosesAudioEnabled())
        .featureGuestAccountPermanentAudioEnabled(
            settings.getFeatureGuestAccountPermanentAudioEnabled())
        .featureGuestAccountTemporaryVideoEnabled(
            settings.getFeatureGuestAccountTemporaryVideoEnabled())
        .featureGuestAccountGuestChoosesVideoEnabled(
            settings.getFeatureGuestAccountGuestChoosesVideoEnabled())
        .featureGuestAccountPermanentVideoEnabled(
            settings.getFeatureGuestAccountPermanentVideoEnabled())
        .featureCallsEnabled(settings.getFeatureCallsEnabled())
        .featureSupervisionEnabled(settings.getFeatureSupervisionEnabled())
        .featureSupervisionAnonymousChatsEnabled(
            settings.getFeatureSupervisionAnonymousChatsEnabled())
        .featureSupervisionOneOnOneChatsEnabled(
            settings.getFeatureSupervisionOneOnOneChatsEnabled())
        .featureAudioCallsEnabled(settings.getFeatureAudioCallsEnabled())
        .featureAudioCallsAnonymousChatsEnabled(
            settings.getFeatureAudioCallsAnonymousChatsEnabled())
        .featureAudioCallsOneOnOneChatsEnabled(settings.getFeatureAudioCallsOneOnOneChatsEnabled())
        .featureAudioCallsGroupChatsEnabled(settings.getFeatureAudioCallsGroupChatsEnabled())
        .featureAudioCallsSupervisionChatsEnabled(
            settings.getFeatureAudioCallsSupervisionChatsEnabled())
        .featureVideoCallsEnabled(settings.getFeatureVideoCallsEnabled())
        .featureVideoCallsAnonymousChatsEnabled(
            settings.getFeatureVideoCallsAnonymousChatsEnabled())
        .featureVideoCallsOneOnOneChatsEnabled(settings.getFeatureVideoCallsOneOnOneChatsEnabled())
        .featureVideoCallsGroupChatsEnabled(settings.getFeatureVideoCallsGroupChatsEnabled())
        .featureVideoCallsSupervisionChatsEnabled(
            settings.getFeatureVideoCallsSupervisionChatsEnabled())
        .featureThreadsEnabled(settings.getFeatureThreadsEnabled())
        .featureThreadsAnonymousChatsEnabled(settings.getFeatureThreadsAnonymousChatsEnabled())
        .featureThreadsGroupChatsEnabled(settings.getFeatureThreadsGroupChatsEnabled())
        .featureThreadsOneOnOneEnabled(settings.getFeatureThreadsOneOnOneEnabled())
        .featureThreadsSupervisionChatsEnabled(settings.getFeatureThreadsSupervisionChatsEnabled())
        .featureVoiceMessagesEnabled(settings.getFeatureVoiceMessagesEnabled())
        .featureVoiceMessagesAnonymousChatsEnabled(
            settings.getFeatureVoiceMessagesAnonymousChatsEnabled())
        .featureVoiceMessagesOneOnOneChatsEnabled(
            settings.getFeatureVoiceMessagesOneOnOneChatsEnabled())
        .featureVoiceMessagesGroupChatsEnabled(settings.getFeatureVoiceMessagesGroupChatsEnabled())
        .featureVoiceMessagesSupervisionChatsEnabled(
            settings.getFeatureVoiceMessagesSupervisionChatsEnabled())
        .featureSystemNotificationEmailsEnabled(
            settings.getFeatureSystemNotificationEmailsEnabled())
        .smtpMode(
            settings.getSmtpMode() == null
                ? null
                : TenantSmtpMode.valueOf(settings.getSmtpMode().getValue()))
        .smtp(toTenantSmtpSettings(settings.getSmtp()))
        .featureToolsOIDCToken(settings.getFeatureToolsOICDToken())
        .featureMediaUploadEnabled(settings.getFeatureMediaUploadEnabled())
        .featureMediaUploadAnonymousChatsEnabled(
            settings.getFeatureMediaUploadAnonymousChatsEnabled())
        .featureMediaUploadOneOnOneChatsEnabled(
            settings.getFeatureMediaUploadOneOnOneChatsEnabled())
        .featureMediaUploadGroupChatsEnabled(settings.getFeatureMediaUploadGroupChatsEnabled())
        .featureMediaUploadSupervisionChatsEnabled(
            settings.getFeatureMediaUploadSupervisionChatsEnabled())
        .featureMediaInlineDisplayEnabled(settings.getFeatureMediaInlineDisplayEnabled())
        .featureMediaInlineDisplayAnonymousChatsEnabled(
            settings.getFeatureMediaInlineDisplayAnonymousChatsEnabled())
        .featureMediaInlineDisplayOneOnOneChatsEnabled(
            settings.getFeatureMediaInlineDisplayOneOnOneChatsEnabled())
        .featureMediaInlineDisplayGroupChatsEnabled(
            settings.getFeatureMediaInlineDisplayGroupChatsEnabled())
        .featureMediaInlineDisplaySupervisionChatsEnabled(
            settings.getFeatureMediaInlineDisplaySupervisionChatsEnabled())
        .featureMediaAiScanEnabled(settings.getFeatureMediaAiScanEnabled())
        .featureMediaAiScanAnonymousChatsEnabled(
            settings.getFeatureMediaAiScanAnonymousChatsEnabled())
        .featureMediaAiScanOneOnOneChatsEnabled(
            settings.getFeatureMediaAiScanOneOnOneChatsEnabled())
        .featureMediaAiScanGroupChatsEnabled(settings.getFeatureMediaAiScanGroupChatsEnabled())
        .featureMediaAiScanSupervisionChatsEnabled(
            settings.getFeatureMediaAiScanSupervisionChatsEnabled())
        .featureMultipleSupervisorsEnabled(settings.getFeatureMultipleSupervisorsEnabled())
        .featureTeamDiscussionAfterAcceptEnabled(
            settings.getFeatureTeamDiscussionAfterAcceptEnabled())
        .featureVideoCallsTeamDiscussionsEnabled(
            settings.getFeatureVideoCallsTeamDiscussionsEnabled())
        .featureAudioCallsTeamDiscussionsEnabled(
            settings.getFeatureAudioCallsTeamDiscussionsEnabled())
        .featureVoiceMessagesTeamDiscussionsEnabled(
            settings.getFeatureVoiceMessagesTeamDiscussionsEnabled())
        .featureThreadsTeamDiscussionsEnabled(settings.getFeatureThreadsTeamDiscussionsEnabled())
        .featureMediaUploadTeamDiscussionsEnabled(
            settings.getFeatureMediaUploadTeamDiscussionsEnabled())
        .featureMediaInlineDisplayTeamDiscussionsEnabled(
            settings.getFeatureMediaInlineDisplayTeamDiscussionsEnabled())
        .featureMediaAiScanTeamDiscussionsEnabled(
            settings.getFeatureMediaAiScanTeamDiscussionsEnabled())
        .activeLanguages(nullAsGerman(settings.getActiveLanguages()))
        .isVideoCallAllowed(settings.getIsVideoCallAllowed())
        .showAskerProfile(settings.getShowAskerProfile())
        .emailVisible(settings.getEmailVisible())
        .emailRequired(settings.getEmailRequired())
        .featureCentralDataProtectionTemplateEnabled(
            settings.getFeatureCentralDataProtectionTemplateEnabled())
        .tenantAdminControls(toTenantAdminControlsSettings(settings.getTenantAdminControls()))
        .build();
  }

  /** Explicit "no Antwortfrist" signal for erstantwortResponseDeadlineDays (valid range 0-30). */
  private static final int ERSTANTWORT_DEADLINE_CLEAR = 0;

  public TenantEntity toEntity(TenantEntity targetEntity, MultilingualTenantDTO tenantDTO) {
    var sourceEntity = toEntity(tenantDTO);
    BeanUtils.copyProperties(
        sourceEntity,
        targetEntity,
        "id",
        "createDate",
        "updateDate",
        "contentPrivacyActivationDate",
        "contentTermsAndConditionsActivationDate",
        "contentDataProcessingAgreement",
        "contentDataProcessingAgreementActivationDate",
        "legalName",
        "contactEmail",
        "contactPhone",
        "dataProtectionOfficer",
        "contentErstantwortGreeting",
        "contentErstantwortWhoReadsAlong",
        "contentErstantwortEmergencyAddition",
        "contentErstantwortFreeNotice",
        "contentErstantwortClosing",
        "erstantwortResponseDeadlineDays",
        "active",
        // T-W12: only the platform approval command changes it, never a tenant update
        "approved");
    if (tenantDTO.getActive() != null) {
      targetEntity.setActive(tenantDTO.getActive());
    }
    applyLegalNameAndContact(targetEntity, tenantDTO);
    applyErstantwort(targetEntity, tenantDTO);
    return targetEntity;
  }

  /**
   * Absent keeps: a DTO without Erstantwort data (older client) must not wipe stored Bausteine.
   * Clearing is explicit: a language whose value is blank is removed together with its {@code
   * <lang>__meta} key (meta survives only for retained languages), so {"de":""} clears German and
   * an all-blank map stores "{}". An empty or null map keeps. Deadline 0 clears the Antwortfrist;
   * null keeps.
   */
  private void applyErstantwort(TenantEntity target, MultilingualTenantDTO tenantDTO) {
    var content = tenantDTO.getContent();
    if (content == null) {
      return;
    }
    target.setContentErstantwortGreeting(
        applyBaustein(target.getContentErstantwortGreeting(), content.getErstantwortGreeting()));
    target.setContentErstantwortWhoReadsAlong(
        applyBaustein(
            target.getContentErstantwortWhoReadsAlong(), content.getErstantwortWhoReadsAlong()));
    target.setContentErstantwortEmergencyAddition(
        applyBaustein(
            target.getContentErstantwortEmergencyAddition(),
            content.getErstantwortEmergencyAddition()));
    target.setContentErstantwortFreeNotice(
        applyBaustein(
            target.getContentErstantwortFreeNotice(), content.getErstantwortFreeNotice()));
    target.setContentErstantwortClosing(
        applyBaustein(target.getContentErstantwortClosing(), content.getErstantwortClosing()));
    var deadline = content.getErstantwortResponseDeadlineDays();
    if (deadline != null) {
      target.setErstantwortResponseDeadlineDays(normalizeDeadline(deadline));
    }
  }

  /** 0 (or below) is the clear signal and is stored as null; null stays null. */
  private static Integer normalizeDeadline(Integer deadline) {
    return deadline == null || deadline <= ERSTANTWORT_DEADLINE_CLEAR ? null : deadline;
  }

  private String applyBaustein(String stored, Map<String, String> incoming) {
    if (incoming == null || incoming.isEmpty()) {
      return stored;
    }
    return convertToJson(ErstantwortPublication.retainedTranslations(incoming));
  }

  private static boolean hasJson(String json) {
    return json != null
        && !json.isBlank()
        && !"{}".equals(json.trim())
        && !"null".equals(json.trim());
  }

  /**
   * Absent keeps, blank clears. Every other tenant field is replaced wholesale on update, but these
   * arrived after the Admin panel and UserService already sent full tenants without them; treating
   * "absent" as "empty" would let any older client wipe a Träger's sender block by saving the rest.
   */
  private void applyLegalNameAndContact(TenantEntity target, MultilingualTenantDTO tenantDTO) {
    if (tenantDTO.getLegalName() != null) {
      target.setLegalName(blankToNull(tenantDTO.getLegalName()));
    }
    if (tenantDTO.getContactEmail() != null) {
      target.setContactEmail(blankToNull(tenantDTO.getContactEmail()));
    }
    if (tenantDTO.getContactPhone() != null) {
      target.setContactPhone(blankToNull(tenantDTO.getContactPhone()));
    }
    if (tenantDTO.getDataProtectionOfficer() != null) {
      target.setDataProtectionOfficer(
          dataProtectionOfficerToJson(tenantDTO.getDataProtectionOfficer()));
    }
  }

  /** Blank fields are dropped; an object without any value is stored as NULL ("not entered"). */
  static String dataProtectionOfficerToJson(TenantDataProtectionOfficerDTO dpo) {
    if (dpo == null) {
      return null;
    }
    var fields = new LinkedHashMap<String, String>();
    putIfPresent(fields, "nameAndLegalForm", dpo.getNameAndLegalForm());
    putIfPresent(fields, "street", dpo.getStreet());
    putIfPresent(fields, "postcode", dpo.getPostcode());
    putIfPresent(fields, "city", dpo.getCity());
    putIfPresent(fields, "phoneNumber", dpo.getPhoneNumber());
    putIfPresent(fields, "email", dpo.getEmail());
    return fields.isEmpty() ? null : convertToJson(fields);
  }

  private static void putIfPresent(Map<String, String> fields, String key, String value) {
    var trimmed = blankToNull(value);
    if (trimmed != null) {
      fields.put(key, trimmed);
    }
  }

  /** A damaged stored value must not break the public tenant read; it reads as "not entered". */
  static TenantDataProtectionOfficerDTO dataProtectionOfficerFromJson(String json) {
    if (json == null || json.isBlank()) {
      return null;
    }
    try {
      var fields = convertMapFromJson(json);
      if (fields.isEmpty()) {
        return null;
      }
      return new TenantDataProtectionOfficerDTO()
          .nameAndLegalForm(fields.get("nameAndLegalForm"))
          .street(fields.get("street"))
          .postcode(fields.get("postcode"))
          .city(fields.get("city"))
          .phoneNumber(fields.get("phoneNumber"))
          .email(fields.get("email"));
    } catch (RuntimeException e) {
      log.warn("Stored data protection officer is not readable JSON; treating it as not entered");
      return null;
    }
  }

  private static String blankToNull(String value) {
    return value == null || value.isBlank() ? null : value.trim();
  }

  private void contentToEntity(
      MultilingualTenantDTO tenantDTO, TenantEntity.TenantEntityBuilder builder) {
    if (tenantDTO.getContent() != null) {
      builder
          .contentClaim(convertToJson(tenantDTO.getContent().getClaim()))
          .contentImpressum(convertToJson(tenantDTO.getContent().getImpressum()))
          .contentPrivacy(convertToJson(tenantDTO.getContent().getPrivacy()))
          .contentTermsAndConditions(convertToJson(tenantDTO.getContent().getTermsAndConditions()))
          /* ORISO-Admin#601: the five Träger-authored Erstantwort Bausteine, stored
          as the same language map the legal texts use so the existing
          machine-translation-on-publish mechanism applies unchanged. */
          .contentErstantwortGreeting(
              convertToJson(tenantDTO.getContent().getErstantwortGreeting()))
          .contentErstantwortWhoReadsAlong(
              convertToJson(tenantDTO.getContent().getErstantwortWhoReadsAlong()))
          .contentErstantwortEmergencyAddition(
              convertToJson(tenantDTO.getContent().getErstantwortEmergencyAddition()))
          .contentErstantwortFreeNotice(
              convertToJson(tenantDTO.getContent().getErstantwortFreeNotice()))
          .contentErstantwortClosing(convertToJson(tenantDTO.getContent().getErstantwortClosing()))
          .erstantwortResponseDeadlineDays(
              normalizeDeadline(tenantDTO.getContent().getErstantwortResponseDeadlineDays()));
    }
  }

  private void licensingToEntity(
      MultilingualTenantDTO tenantDTO, TenantEntity.TenantEntityBuilder builder) {
    if (tenantDTO.getLicensing() != null) {
      builder.licensingAllowedNumberOfUsers(tenantDTO.getLicensing().getAllowedNumberOfUsers());
    }
  }

  private void themingToEntity(
      MultilingualTenantDTO tenantDTO, TenantEntity.TenantEntityBuilder builder) {
    if (tenantDTO.getTheming() != null) {
      builder
          .themingFavicon(tenantDTO.getTheming().getFavicon())
          .themingAssistantName(tenantDTO.getTheming().getAssistantName())
          .themingAssistantIcon(tenantDTO.getTheming().getAssistantIcon())
          .themingLogo(tenantDTO.getTheming().getLogo())
          .themingAssociationLogo(tenantDTO.getTheming().getAssociationLogo())
          .themingPrimaryColor(tenantDTO.getTheming().getPrimaryColor())
          .themingSecondaryColor(tenantDTO.getTheming().getSecondaryColor())
          .themingAccent(tenantDTO.getTheming().getAccent())
          .themingSignal(tenantDTO.getTheming().getSignal())
          // Stored as the enum name; null stays null and reads back as NONE.
          .themingLoginEffect(
              tenantDTO.getTheming().getLoginEffect() == null
                  ? null
                  : tenantDTO.getTheming().getLoginEffect().getValue())
          // Stored as the set name; null stays null and follows the platform choice.
          .themingAvatarSetAskers(
              tenantDTO.getTheming().getAvatarSetAskers() == null
                  ? null
                  : tenantDTO.getTheming().getAvatarSetAskers().getValue())
          .themingAvatarSetCounsellors(
              tenantDTO.getTheming().getAvatarSetCounsellors() == null
                  ? null
                  : tenantDTO.getTheming().getAvatarSetCounsellors().getValue());
    }
  }

  public MultilingualTenantDTO toMultilingualDTO(TenantData tenant) {
    var tenantDTO =
        new MultilingualTenantDTO(tenant.getName())
            .id(tenant.getId())
            .subdomain(tenant.getSubdomain())
            .active(tenant.getActive())
            .approved(tenant.getApproved())
            .address(tenant.getAddress())
            .description(tenant.getDescription())
            .legalName(tenant.getLegalName())
            .contactEmail(tenant.getContactEmail())
            .contactPhone(tenant.getContactPhone())
            .dataProtectionOfficer(dataProtectionOfficerFromJson(tenant.getDataProtectionOfficer()))
            .content(toMultilingualContentDTO(tenant))
            .theming(toThemingDTO(tenant))
            .licensing(toLicensingDTO(tenant))
            .settings(getSettings(tenant));
    if (tenant.getCreateDate() != null) {
      tenantDTO.setCreateDate(tenant.getCreateDate().toString());
    }
    if (tenant.getUpdateDate() != null) {
      tenantDTO.setUpdateDate(tenant.getUpdateDate().toString());
    }
    return tenantDTO;
  }

  public TenantDTO toDTO(TenantData tenant, String lang) {
    var tenantDTO =
        new TenantDTO(tenant.getId(), tenant.getName(), tenant.getSubdomain())
            .active(tenant.getActive())
            .approved(tenant.getApproved())
            .address(tenant.getAddress())
            .description(tenant.getDescription())
            .legalName(tenant.getLegalName())
            .contactEmail(tenant.getContactEmail())
            .contactPhone(tenant.getContactPhone())
            .dataProtectionOfficer(dataProtectionOfficerFromJson(tenant.getDataProtectionOfficer()))
            .content(toContentDTO(tenant, lang))
            .theming(toThemingDTO(tenant))
            .licensing(toLicensingDTO(tenant))
            .settings(getSettings(tenant));
    if (tenant.getCreateDate() != null) {
      tenantDTO.setCreateDate(tenant.getCreateDate().toString());
    }
    if (tenant.getUpdateDate() != null) {
      tenantDTO.setUpdateDate(tenant.getUpdateDate().toString());
    }
    return tenantDTO;
  }

  private Settings getSettings(TenantRestrictedData tenant) {
    return getSettings(tenant, false);
  }

  /** The tenant's own settings with defaults filled, before any platform or Träger policy. */
  public Settings toSettings(String settingsJson) {
    return getSettings(TenantEntity.builder().settings(settingsJson).build());
  }

  private Settings getSettings(TenantRestrictedData tenant, boolean publicRead) {
    if (tenant.getSettings() == null) {
      // Topics are always on, even for a tenant without stored settings.
      // Decision:
      // https://github.com/OpenResilienceInitiative/ORISO-Frontend/issues/2926#issuecomment-7620392238
      return new Settings().featureTopicsEnabled(true).topicsInRegistrationEnabled(true);
    }
    TenantSettings tenantSettings;
    try {
      tenantSettings = JsonConverter.convertFromJson(tenant.getSettings());
      if (tenantSettings == null) throw new TenantSettingsUnavailableException();
      if (publicRead) {
        // The public client needs the dispatch decision before editor defaults fill older rows.
        tenantSettings.setFeatureSystemNotificationEmailsEnabled(
            SystemEmailContext.notificationEmailsEnabled(tenantSettings));
      }
      tenantSettings.applyDefaults();
    } catch (RuntimeJsonMappingException unreadable) {
      throw new TenantSettingsUnavailableException();
    }
    var settings =
        new Settings()
            .topicsInRegistrationEnabled(tenantSettings.getTopicsInRegistrationEnabled())
            .featureDemographicsEnabled(tenantSettings.getFeatureDemographicsEnabled())
            .featureTopicsEnabled(tenantSettings.getFeatureTopicsEnabled())
            .featureAppointmentsEnabled(tenantSettings.getFeatureAppointmentsEnabled())
            .featureStatisticsEnabled(tenantSettings.getFeatureStatisticsEnabled())
            .featureGroupChatV2Enabled(tenantSettings.getFeatureGroupChatV2Enabled())
            .featureInternalGroupChatEnabled(tenantSettings.getFeatureInternalGroupChatEnabled())
            .featureSelfHelpGroupsEnabled(tenantSettings.getFeatureSelfHelpGroupsEnabled())
            .featureTeamDiscussionEnabled(tenantSettings.getFeatureTeamDiscussionEnabled())
            .featureToolsOICDToken(tenantSettings.getFeatureToolsOIDCToken())
            .featureToolsEnabled(tenantSettings.getFeatureToolsEnabled())
            .featureAgencyLinkLabelEnabled(tenantSettings.getFeatureAgencyLinkLabelEnabled())
            .featureAnonymousChatEnabled(tenantSettings.getFeatureAnonymousChatEnabled())
            .featureDisplayNameEditable(tenantSettings.getFeatureDisplayNameEditable())
            .featureAskerEmailEnabled(tenantSettings.getFeatureAskerEmailEnabled())
            .featureAskerEmailCollectionAgencyCounsellingEnabled(
                tenantSettings.getFeatureAskerEmailCollectionAgencyCounsellingEnabled())
            .featureDisplayNameEditableAgencyCounsellingEnabled(
                tenantSettings.getFeatureDisplayNameEditableAgencyCounsellingEnabled())
            .featureDisplayNameEditableLiveChatEnabled(
                tenantSettings.getFeatureDisplayNameEditableLiveChatEnabled())
            .featureDisplayNameEditableSelfHelpEnabled(
                tenantSettings.getFeatureDisplayNameEditableSelfHelpEnabled())
            .featureAskerEmailCollectionSelfHelpEnabled(
                tenantSettings.getFeatureAskerEmailCollectionSelfHelpEnabled())
            .featureAskerEmailAgencyCounsellingEnabled(
                tenantSettings.getFeatureAskerEmailAgencyCounsellingEnabled())
            .featureAskerEmailLiveChatEnabled(tenantSettings.getFeatureAskerEmailLiveChatEnabled())
            .featureAskerEmailSelfHelpEnabled(tenantSettings.getFeatureAskerEmailSelfHelpEnabled())
            .featureAskerBrowserAgencyCounsellingEnabled(
                tenantSettings.getFeatureAskerBrowserAgencyCounsellingEnabled())
            .featureAskerBrowserLiveChatEnabled(
                tenantSettings.getFeatureAskerBrowserLiveChatEnabled())
            .featureAskerBrowserSelfHelpEnabled(
                tenantSettings.getFeatureAskerBrowserSelfHelpEnabled())
            .featureConsultantEmailInternalGroupEnabled(
                tenantSettings.getFeatureConsultantEmailInternalGroupEnabled())
            .featureConsultantBrowserInternalGroupEnabled(
                tenantSettings.getFeatureConsultantBrowserInternalGroupEnabled())
            .featureDirectInviteChatEnabled(tenantSettings.getFeatureDirectInviteChatEnabled())
            .featureDirectInviteAudioEnabled(tenantSettings.getFeatureDirectInviteAudioEnabled())
            .featureDirectInviteVideoEnabled(tenantSettings.getFeatureDirectInviteVideoEnabled())
            .featureGuestAccountTemporaryChatEnabled(
                tenantSettings.getFeatureGuestAccountTemporaryChatEnabled())
            .featureGuestAccountGuestChoosesChatEnabled(
                tenantSettings.getFeatureGuestAccountGuestChoosesChatEnabled())
            .featureGuestAccountPermanentChatEnabled(
                tenantSettings.getFeatureGuestAccountPermanentChatEnabled())
            .featureGuestAccountTemporaryAudioEnabled(
                tenantSettings.getFeatureGuestAccountTemporaryAudioEnabled())
            .featureGuestAccountGuestChoosesAudioEnabled(
                tenantSettings.getFeatureGuestAccountGuestChoosesAudioEnabled())
            .featureGuestAccountPermanentAudioEnabled(
                tenantSettings.getFeatureGuestAccountPermanentAudioEnabled())
            .featureGuestAccountTemporaryVideoEnabled(
                tenantSettings.getFeatureGuestAccountTemporaryVideoEnabled())
            .featureGuestAccountGuestChoosesVideoEnabled(
                tenantSettings.getFeatureGuestAccountGuestChoosesVideoEnabled())
            .featureGuestAccountPermanentVideoEnabled(
                tenantSettings.getFeatureGuestAccountPermanentVideoEnabled())
            .featureCallsEnabled(tenantSettings.getFeatureCallsEnabled())
            .featureSupervisionEnabled(tenantSettings.getFeatureSupervisionEnabled())
            .featureSupervisionAnonymousChatsEnabled(
                tenantSettings.getFeatureSupervisionAnonymousChatsEnabled())
            .featureSupervisionOneOnOneChatsEnabled(
                tenantSettings.getFeatureSupervisionOneOnOneChatsEnabled())
            .featureAudioCallsEnabled(tenantSettings.getFeatureAudioCallsEnabled())
            .featureAudioCallsAnonymousChatsEnabled(
                tenantSettings.getFeatureAudioCallsAnonymousChatsEnabled())
            .featureAudioCallsOneOnOneChatsEnabled(
                tenantSettings.getFeatureAudioCallsOneOnOneChatsEnabled())
            .featureAudioCallsGroupChatsEnabled(
                tenantSettings.getFeatureAudioCallsGroupChatsEnabled())
            .featureAudioCallsSupervisionChatsEnabled(
                tenantSettings.getFeatureAudioCallsSupervisionChatsEnabled())
            .featureVideoCallsEnabled(tenantSettings.getFeatureVideoCallsEnabled())
            .featureVideoCallsAnonymousChatsEnabled(
                tenantSettings.getFeatureVideoCallsAnonymousChatsEnabled())
            .featureVideoCallsOneOnOneChatsEnabled(
                tenantSettings.getFeatureVideoCallsOneOnOneChatsEnabled())
            .featureVideoCallsGroupChatsEnabled(
                tenantSettings.getFeatureVideoCallsGroupChatsEnabled())
            .featureVideoCallsSupervisionChatsEnabled(
                tenantSettings.getFeatureVideoCallsSupervisionChatsEnabled())
            .featureThreadsEnabled(tenantSettings.getFeatureThreadsEnabled())
            .featureThreadsAnonymousChatsEnabled(
                tenantSettings.getFeatureThreadsAnonymousChatsEnabled())
            .featureThreadsGroupChatsEnabled(tenantSettings.getFeatureThreadsGroupChatsEnabled())
            .featureThreadsOneOnOneEnabled(tenantSettings.getFeatureThreadsOneOnOneEnabled())
            .featureThreadsSupervisionChatsEnabled(
                tenantSettings.getFeatureThreadsSupervisionChatsEnabled())
            .featureVoiceMessagesEnabled(tenantSettings.getFeatureVoiceMessagesEnabled())
            .featureVoiceMessagesAnonymousChatsEnabled(
                tenantSettings.getFeatureVoiceMessagesAnonymousChatsEnabled())
            .featureVoiceMessagesOneOnOneChatsEnabled(
                tenantSettings.getFeatureVoiceMessagesOneOnOneChatsEnabled())
            .featureVoiceMessagesGroupChatsEnabled(
                tenantSettings.getFeatureVoiceMessagesGroupChatsEnabled())
            .featureVoiceMessagesSupervisionChatsEnabled(
                tenantSettings.getFeatureVoiceMessagesSupervisionChatsEnabled())
            .featureSystemNotificationEmailsEnabled(
                tenantSettings.getFeatureSystemNotificationEmailsEnabled())
            .smtpMode(
                tenantSettings.getSmtpMode() == null
                    ? null
                    : Settings.SmtpModeEnum.fromValue(tenantSettings.getSmtpMode().name()))
            .smtp(toSmtpConfig(tenantSettings.getSmtp()))
            .featureMediaUploadEnabled(tenantSettings.getFeatureMediaUploadEnabled())
            .featureMediaUploadAnonymousChatsEnabled(
                tenantSettings.getFeatureMediaUploadAnonymousChatsEnabled())
            .featureMediaUploadOneOnOneChatsEnabled(
                tenantSettings.getFeatureMediaUploadOneOnOneChatsEnabled())
            .featureMediaUploadGroupChatsEnabled(
                tenantSettings.getFeatureMediaUploadGroupChatsEnabled())
            .featureMediaUploadSupervisionChatsEnabled(
                tenantSettings.getFeatureMediaUploadSupervisionChatsEnabled())
            .featureMediaInlineDisplayEnabled(tenantSettings.getFeatureMediaInlineDisplayEnabled())
            .featureMediaInlineDisplayAnonymousChatsEnabled(
                tenantSettings.getFeatureMediaInlineDisplayAnonymousChatsEnabled())
            .featureMediaInlineDisplayOneOnOneChatsEnabled(
                tenantSettings.getFeatureMediaInlineDisplayOneOnOneChatsEnabled())
            .featureMediaInlineDisplayGroupChatsEnabled(
                tenantSettings.getFeatureMediaInlineDisplayGroupChatsEnabled())
            .featureMediaInlineDisplaySupervisionChatsEnabled(
                tenantSettings.getFeatureMediaInlineDisplaySupervisionChatsEnabled())
            .featureMediaAiScanEnabled(tenantSettings.getFeatureMediaAiScanEnabled())
            .featureMediaAiScanAnonymousChatsEnabled(
                tenantSettings.getFeatureMediaAiScanAnonymousChatsEnabled())
            .featureMediaAiScanOneOnOneChatsEnabled(
                tenantSettings.getFeatureMediaAiScanOneOnOneChatsEnabled())
            .featureMediaAiScanGroupChatsEnabled(
                tenantSettings.getFeatureMediaAiScanGroupChatsEnabled())
            .featureMediaAiScanSupervisionChatsEnabled(
                tenantSettings.getFeatureMediaAiScanSupervisionChatsEnabled())
            .featureMultipleSupervisorsEnabled(
                tenantSettings.getFeatureMultipleSupervisorsEnabled())
            .featureTeamDiscussionAfterAcceptEnabled(
                tenantSettings.getFeatureTeamDiscussionAfterAcceptEnabled())
            .featureVideoCallsTeamDiscussionsEnabled(
                tenantSettings.getFeatureVideoCallsTeamDiscussionsEnabled())
            .featureAudioCallsTeamDiscussionsEnabled(
                tenantSettings.getFeatureAudioCallsTeamDiscussionsEnabled())
            .featureVoiceMessagesTeamDiscussionsEnabled(
                tenantSettings.getFeatureVoiceMessagesTeamDiscussionsEnabled())
            .featureThreadsTeamDiscussionsEnabled(
                tenantSettings.getFeatureThreadsTeamDiscussionsEnabled())
            .featureMediaUploadTeamDiscussionsEnabled(
                tenantSettings.getFeatureMediaUploadTeamDiscussionsEnabled())
            .featureMediaInlineDisplayTeamDiscussionsEnabled(
                tenantSettings.getFeatureMediaInlineDisplayTeamDiscussionsEnabled())
            .featureMediaAiScanTeamDiscussionsEnabled(
                tenantSettings.getFeatureMediaAiScanTeamDiscussionsEnabled())
            .isVideoCallAllowed(tenantSettings.getIsVideoCallAllowed())
            .showAskerProfile(tenantSettings.getShowAskerProfile())
            .emailVisible(tenantSettings.getEmailVisible())
            .emailRequired(tenantSettings.getEmailRequired())
            .featureCentralDataProtectionTemplateEnabled(
                tenantSettings.getFeatureCentralDataProtectionTemplateEnabled())
            .tenantAdminControls(toTenantAdminControls(tenantSettings.getTenantAdminControls()))
            .activeLanguages(nullAsGerman(tenantSettings.getActiveLanguages()));
    LegacyMasterSwitches.derive(settings);
    return settings;
  }

  public TenantAdminControlsSettings toTenantAdminControlsSettings(
      TenantAdminControls tenantAdminControls) {
    if (tenantAdminControls == null) {
      return null;
    }
    return TenantAdminControlsSettings.builder()
        .permissionsPageEnabled(nullAsTrue(tenantAdminControls.getPermissionsPageEnabled()))
        .allowedPermissionToggles(
            toTenantAdminAllowedPermissionTogglesSettings(
                tenantAdminControls.getAllowedPermissionToggles()))
        .enforcedPermissionToggles(
            toEnforcedPermissionTogglesSettings(tenantAdminControls.getEnforcedPermissionToggles()))
        .permissionPolicies(toPermissionPolicySettings(tenantAdminControls.getPermissionPolicies()))
        .caseHandoverPolicies(tenantAdminControls.getCaseHandoverPolicies())
        .internalGroupChat(tenantAdminControls.getInternalGroupChat())
        .calendar(tenantAdminControls.getCalendar())
        .caseSharing(tenantAdminControls.getCaseSharing())
        .chatRecoverySettings(tenantAdminControls.getChatRecoverySettings())
        .accountInactivitySettings(tenantAdminControls.getAccountInactivitySettings())
        .sessionPolicySettings(tenantAdminControls.getSessionPolicySettings())
        .build();
  }

  private TenantAdminAllowedPermissionTogglesSettings toTenantAdminAllowedPermissionTogglesSettings(
      TenantAdminAllowedPermissionToggles allowedPermissionToggles) {
    if (allowedPermissionToggles == null) {
      return null;
    }
    return TenantAdminAllowedPermissionTogglesSettings.builder()
        .appearance(nullAsTrue(allowedPermissionToggles.getAppearance()))
        .anonymousChat(nullAsTrue(allowedPermissionToggles.getAnonymousChat()))
        .calls(nullAsTrue(allowedPermissionToggles.getCalls()))
        .groupChat(nullAsTrue(allowedPermissionToggles.getGroupChat()))
        .internalGroupChat(allowedPermissionToggles.getInternalGroupChat())
        .selfHelpGroups(allowedPermissionToggles.getSelfHelpGroups())
        .supervision(nullAsTrue(allowedPermissionToggles.getSupervision()))
        .supervisionAnonymousChats(
            nullAsTrue(allowedPermissionToggles.getSupervisionAnonymousChats()))
        .supervisionOneOnOneChats(
            nullAsTrue(allowedPermissionToggles.getSupervisionOneOnOneChats()))
        .audioCalls(nullAsTrue(allowedPermissionToggles.getAudioCalls()))
        .audioCallsAnonymousChats(
            nullAsTrue(allowedPermissionToggles.getAudioCallsAnonymousChats()))
        .audioCallsOneOnOneChats(nullAsTrue(allowedPermissionToggles.getAudioCallsOneOnOneChats()))
        .audioCallsGroupChats(nullAsTrue(allowedPermissionToggles.getAudioCallsGroupChats()))
        .audioCallsSupervisionChats(
            nullAsTrue(allowedPermissionToggles.getAudioCallsSupervisionChats()))
        .videoCalls(nullAsTrue(allowedPermissionToggles.getVideoCalls()))
        .videoCallsAnonymousChats(
            nullAsTrue(allowedPermissionToggles.getVideoCallsAnonymousChats()))
        .videoCallsOneOnOneChats(nullAsTrue(allowedPermissionToggles.getVideoCallsOneOnOneChats()))
        .videoCallsGroupChats(nullAsTrue(allowedPermissionToggles.getVideoCallsGroupChats()))
        .videoCallsSupervisionChats(
            nullAsTrue(allowedPermissionToggles.getVideoCallsSupervisionChats()))
        .threads(nullAsTrue(allowedPermissionToggles.getThreads()))
        .threadsAnonymousChats(nullAsTrue(allowedPermissionToggles.getThreadsAnonymousChats()))
        .threadsOneOnOneChats(nullAsTrue(allowedPermissionToggles.getThreadsOneOnOneChats()))
        .threadsGroupChats(nullAsTrue(allowedPermissionToggles.getThreadsGroupChats()))
        .threadsSupervisionChats(nullAsTrue(allowedPermissionToggles.getThreadsSupervisionChats()))
        .voiceMessages(nullAsTrue(allowedPermissionToggles.getVoiceMessages()))
        .voiceMessagesAnonymousChats(
            nullAsTrue(allowedPermissionToggles.getVoiceMessagesAnonymousChats()))
        .voiceMessagesOneOnOneChats(
            nullAsTrue(allowedPermissionToggles.getVoiceMessagesOneOnOneChats()))
        .voiceMessagesGroupChats(nullAsTrue(allowedPermissionToggles.getVoiceMessagesGroupChats()))
        .voiceMessagesSupervisionChats(
            nullAsTrue(allowedPermissionToggles.getVoiceMessagesSupervisionChats()))
        .mediaUpload(nullAsTrue(allowedPermissionToggles.getMediaUpload()))
        .mediaUploadAnonymousChats(
            nullAsTrue(allowedPermissionToggles.getMediaUploadAnonymousChats()))
        .mediaUploadOneOnOneChats(
            nullAsTrue(allowedPermissionToggles.getMediaUploadOneOnOneChats()))
        .mediaUploadGroupChats(nullAsTrue(allowedPermissionToggles.getMediaUploadGroupChats()))
        .mediaUploadSupervisionChats(
            nullAsTrue(allowedPermissionToggles.getMediaUploadSupervisionChats()))
        .mediaInlineDisplay(nullAsTrue(allowedPermissionToggles.getMediaInlineDisplay()))
        .mediaInlineDisplayAnonymousChats(
            nullAsTrue(allowedPermissionToggles.getMediaInlineDisplayAnonymousChats()))
        .mediaInlineDisplayOneOnOneChats(
            nullAsTrue(allowedPermissionToggles.getMediaInlineDisplayOneOnOneChats()))
        .mediaInlineDisplayGroupChats(
            nullAsTrue(allowedPermissionToggles.getMediaInlineDisplayGroupChats()))
        .mediaInlineDisplaySupervisionChats(
            nullAsTrue(allowedPermissionToggles.getMediaInlineDisplaySupervisionChats()))
        .mediaAiScan(nullAsTrue(allowedPermissionToggles.getMediaAiScan()))
        .mediaAiScanAnonymousChats(
            nullAsTrue(allowedPermissionToggles.getMediaAiScanAnonymousChats()))
        .mediaAiScanOneOnOneChats(
            nullAsTrue(allowedPermissionToggles.getMediaAiScanOneOnOneChats()))
        .mediaAiScanGroupChats(nullAsTrue(allowedPermissionToggles.getMediaAiScanGroupChats()))
        .mediaAiScanSupervisionChats(
            nullAsTrue(allowedPermissionToggles.getMediaAiScanSupervisionChats()))
        .multipleSupervisors(nullAsTrue(allowedPermissionToggles.getMultipleSupervisors()))
        .teamDiscussionAfterAccept(
            nullAsTrue(allowedPermissionToggles.getTeamDiscussionAfterAccept()))
        .teamDiscussion(nullAsTrue(allowedPermissionToggles.getTeamDiscussion()))
        .videoCallsTeamDiscussions(
            nullAsTrue(allowedPermissionToggles.getVideoCallsTeamDiscussions()))
        .audioCallsTeamDiscussions(
            nullAsTrue(allowedPermissionToggles.getAudioCallsTeamDiscussions()))
        .voiceMessagesTeamDiscussions(
            nullAsTrue(allowedPermissionToggles.getVoiceMessagesTeamDiscussions()))
        .threadsTeamDiscussions(nullAsTrue(allowedPermissionToggles.getThreadsTeamDiscussions()))
        .mediaUploadTeamDiscussions(
            nullAsTrue(allowedPermissionToggles.getMediaUploadTeamDiscussions()))
        .mediaInlineDisplayTeamDiscussions(
            nullAsTrue(allowedPermissionToggles.getMediaInlineDisplayTeamDiscussions()))
        .mediaAiScanTeamDiscussions(
            nullAsTrue(allowedPermissionToggles.getMediaAiScanTeamDiscussions()))
        .build();
  }

  public TenantAdminControls toTenantAdminControls(
      TenantAdminControlsSettings tenantAdminControlsSettings) {
    if (tenantAdminControlsSettings == null) {
      return null;
    }
    return new TenantAdminControls()
        .permissionsPageEnabled(tenantAdminControlsSettings.isPermissionsPageEnabled())
        .allowedPermissionToggles(
            toTenantAdminAllowedPermissionToggles(
                tenantAdminControlsSettings.getAllowedPermissionToggles()))
        .enforcedPermissionToggles(
            toEnforcedPermissionToggles(tenantAdminControlsSettings.getEnforcedPermissionToggles()))
        .permissionPolicies(
            toBooleanPermissionPolicies(tenantAdminControlsSettings.getPermissionPolicies()))
        .caseHandoverPolicies(tenantAdminControlsSettings.getCaseHandoverPolicies())
        .internalGroupChat(tenantAdminControlsSettings.getInternalGroupChat())
        .calendar(tenantAdminControlsSettings.getCalendar())
        .caseSharing(tenantAdminControlsSettings.getCaseSharing())
        .chatRecoverySettings(tenantAdminControlsSettings.getChatRecoverySettings())
        .accountInactivitySettings(tenantAdminControlsSettings.getAccountInactivitySettings())
        .sessionPolicySettings(tenantAdminControlsSettings.getSessionPolicySettings());
  }

  private Map<String, PolicyValue<Boolean>> toPermissionPolicySettings(
      Map<String, BooleanPermissionPolicy> permissionPolicies) {
    if (permissionPolicies == null) {
      return null;
    }
    return permissionPolicies.entrySet().stream()
        .collect(
            java.util.stream.Collectors.toUnmodifiableMap(
                Map.Entry::getKey,
                entry ->
                    new PolicyValue<>(
                        entry.getValue().getValue(),
                        com.vi.tenantservice.api.policy.PermissionPolicyMode.valueOf(
                            entry.getValue().getMode().name()))));
  }

  private Map<String, BooleanPermissionPolicy> toBooleanPermissionPolicies(
      Map<String, PolicyValue<Boolean>> permissionPolicies) {
    if (permissionPolicies == null) {
      return null;
    }
    return permissionPolicies.entrySet().stream()
        .collect(
            java.util.stream.Collectors.toUnmodifiableMap(
                Map.Entry::getKey,
                entry ->
                    new BooleanPermissionPolicy(
                        entry.getValue().value(),
                        PermissionPolicyMode.valueOf(entry.getValue().mode().name()))));
  }

  private TenantAdminAllowedPermissionToggles toTenantAdminAllowedPermissionToggles(
      TenantAdminAllowedPermissionTogglesSettings allowedPermissionTogglesSettings) {
    if (allowedPermissionTogglesSettings == null) {
      return null;
    }
    return new TenantAdminAllowedPermissionToggles()
        .appearance(nullAsTrue(allowedPermissionTogglesSettings.getAppearance()))
        .anonymousChat(nullAsTrue(allowedPermissionTogglesSettings.getAnonymousChat()))
        .calls(nullAsTrue(allowedPermissionTogglesSettings.getCalls()))
        .groupChat(nullAsTrue(allowedPermissionTogglesSettings.getGroupChat()))
        .internalGroupChat(
            nullAsTrue(
                orGroupChat(
                    allowedPermissionTogglesSettings.getInternalGroupChat(),
                    allowedPermissionTogglesSettings)))
        .selfHelpGroups(
            nullAsTrue(
                orGroupChat(
                    allowedPermissionTogglesSettings.getSelfHelpGroups(),
                    allowedPermissionTogglesSettings)))
        .supervision(nullAsTrue(allowedPermissionTogglesSettings.getSupervision()))
        .supervisionAnonymousChats(
            nullAsTrue(allowedPermissionTogglesSettings.getSupervisionAnonymousChats()))
        .supervisionOneOnOneChats(
            nullAsTrue(allowedPermissionTogglesSettings.getSupervisionOneOnOneChats()))
        .audioCalls(nullAsTrue(allowedPermissionTogglesSettings.getAudioCalls()))
        .audioCallsAnonymousChats(
            nullAsTrue(allowedPermissionTogglesSettings.getAudioCallsAnonymousChats()))
        .audioCallsOneOnOneChats(
            nullAsTrue(allowedPermissionTogglesSettings.getAudioCallsOneOnOneChats()))
        .audioCallsGroupChats(
            nullAsTrue(allowedPermissionTogglesSettings.getAudioCallsGroupChats()))
        .audioCallsSupervisionChats(
            nullAsTrue(allowedPermissionTogglesSettings.getAudioCallsSupervisionChats()))
        .videoCalls(nullAsTrue(allowedPermissionTogglesSettings.getVideoCalls()))
        .videoCallsAnonymousChats(
            nullAsTrue(allowedPermissionTogglesSettings.getVideoCallsAnonymousChats()))
        .videoCallsOneOnOneChats(
            nullAsTrue(allowedPermissionTogglesSettings.getVideoCallsOneOnOneChats()))
        .videoCallsGroupChats(
            nullAsTrue(allowedPermissionTogglesSettings.getVideoCallsGroupChats()))
        .videoCallsSupervisionChats(
            nullAsTrue(allowedPermissionTogglesSettings.getVideoCallsSupervisionChats()))
        .threads(nullAsTrue(allowedPermissionTogglesSettings.getThreads()))
        .threadsAnonymousChats(
            nullAsTrue(allowedPermissionTogglesSettings.getThreadsAnonymousChats()))
        .threadsOneOnOneChats(
            nullAsTrue(allowedPermissionTogglesSettings.getThreadsOneOnOneChats()))
        .threadsGroupChats(nullAsTrue(allowedPermissionTogglesSettings.getThreadsGroupChats()))
        .threadsSupervisionChats(
            nullAsTrue(allowedPermissionTogglesSettings.getThreadsSupervisionChats()))
        .voiceMessages(nullAsTrue(allowedPermissionTogglesSettings.getVoiceMessages()))
        .voiceMessagesAnonymousChats(
            nullAsTrue(allowedPermissionTogglesSettings.getVoiceMessagesAnonymousChats()))
        .voiceMessagesOneOnOneChats(
            nullAsTrue(allowedPermissionTogglesSettings.getVoiceMessagesOneOnOneChats()))
        .voiceMessagesGroupChats(
            nullAsTrue(allowedPermissionTogglesSettings.getVoiceMessagesGroupChats()))
        .voiceMessagesSupervisionChats(
            nullAsTrue(allowedPermissionTogglesSettings.getVoiceMessagesSupervisionChats()))
        .mediaUpload(nullAsTrue(allowedPermissionTogglesSettings.getMediaUpload()))
        .mediaUploadAnonymousChats(
            nullAsTrue(allowedPermissionTogglesSettings.getMediaUploadAnonymousChats()))
        .mediaUploadOneOnOneChats(
            nullAsTrue(allowedPermissionTogglesSettings.getMediaUploadOneOnOneChats()))
        .mediaUploadGroupChats(
            nullAsTrue(allowedPermissionTogglesSettings.getMediaUploadGroupChats()))
        .mediaUploadSupervisionChats(
            nullAsTrue(allowedPermissionTogglesSettings.getMediaUploadSupervisionChats()))
        .mediaInlineDisplay(nullAsTrue(allowedPermissionTogglesSettings.getMediaInlineDisplay()))
        .mediaInlineDisplayAnonymousChats(
            nullAsTrue(allowedPermissionTogglesSettings.getMediaInlineDisplayAnonymousChats()))
        .mediaInlineDisplayOneOnOneChats(
            nullAsTrue(allowedPermissionTogglesSettings.getMediaInlineDisplayOneOnOneChats()))
        .mediaInlineDisplayGroupChats(
            nullAsTrue(allowedPermissionTogglesSettings.getMediaInlineDisplayGroupChats()))
        .mediaInlineDisplaySupervisionChats(
            nullAsTrue(allowedPermissionTogglesSettings.getMediaInlineDisplaySupervisionChats()))
        .mediaAiScan(nullAsTrue(allowedPermissionTogglesSettings.getMediaAiScan()))
        .mediaAiScanAnonymousChats(
            nullAsTrue(allowedPermissionTogglesSettings.getMediaAiScanAnonymousChats()))
        .mediaAiScanOneOnOneChats(
            nullAsTrue(allowedPermissionTogglesSettings.getMediaAiScanOneOnOneChats()))
        .mediaAiScanGroupChats(
            nullAsTrue(allowedPermissionTogglesSettings.getMediaAiScanGroupChats()))
        .mediaAiScanSupervisionChats(
            nullAsTrue(allowedPermissionTogglesSettings.getMediaAiScanSupervisionChats()))
        .multipleSupervisors(nullAsTrue(allowedPermissionTogglesSettings.getMultipleSupervisors()))
        .teamDiscussionAfterAccept(
            nullAsTrue(allowedPermissionTogglesSettings.getTeamDiscussionAfterAccept()))
        .teamDiscussion(nullAsTrue(allowedPermissionTogglesSettings.getTeamDiscussion()))
        .videoCallsTeamDiscussions(
            nullAsTrue(allowedPermissionTogglesSettings.getVideoCallsTeamDiscussions()))
        .audioCallsTeamDiscussions(
            nullAsTrue(allowedPermissionTogglesSettings.getAudioCallsTeamDiscussions()))
        .voiceMessagesTeamDiscussions(
            nullAsTrue(allowedPermissionTogglesSettings.getVoiceMessagesTeamDiscussions()))
        .threadsTeamDiscussions(
            nullAsTrue(allowedPermissionTogglesSettings.getThreadsTeamDiscussions()))
        .mediaUploadTeamDiscussions(
            nullAsTrue(allowedPermissionTogglesSettings.getMediaUploadTeamDiscussions()))
        .mediaInlineDisplayTeamDiscussions(
            nullAsTrue(allowedPermissionTogglesSettings.getMediaInlineDisplayTeamDiscussions()))
        .mediaAiScanTeamDiscussions(
            nullAsTrue(allowedPermissionTogglesSettings.getMediaAiScanTeamDiscussions()));
  }

  private TenantAdminAllowedPermissionTogglesSettings toEnforcedPermissionTogglesSettings(
      TenantAdminAllowedPermissionToggles allowedPermissionToggles) {
    if (allowedPermissionToggles == null) {
      return null;
    }
    return TenantAdminAllowedPermissionTogglesSettings.builder()
        .appearance(nullAsFalse(allowedPermissionToggles.getAppearance()))
        .anonymousChat(nullAsFalse(allowedPermissionToggles.getAnonymousChat()))
        .calls(nullAsFalse(allowedPermissionToggles.getCalls()))
        .groupChat(nullAsFalse(allowedPermissionToggles.getGroupChat()))
        .internalGroupChat(allowedPermissionToggles.getInternalGroupChat())
        .selfHelpGroups(allowedPermissionToggles.getSelfHelpGroups())
        .supervision(nullAsFalse(allowedPermissionToggles.getSupervision()))
        .supervisionAnonymousChats(
            nullAsFalse(allowedPermissionToggles.getSupervisionAnonymousChats()))
        .supervisionOneOnOneChats(
            nullAsFalse(allowedPermissionToggles.getSupervisionOneOnOneChats()))
        .audioCalls(nullAsFalse(allowedPermissionToggles.getAudioCalls()))
        .audioCallsAnonymousChats(
            nullAsFalse(allowedPermissionToggles.getAudioCallsAnonymousChats()))
        .audioCallsOneOnOneChats(nullAsFalse(allowedPermissionToggles.getAudioCallsOneOnOneChats()))
        .audioCallsGroupChats(nullAsFalse(allowedPermissionToggles.getAudioCallsGroupChats()))
        .audioCallsSupervisionChats(
            nullAsFalse(allowedPermissionToggles.getAudioCallsSupervisionChats()))
        .videoCalls(nullAsFalse(allowedPermissionToggles.getVideoCalls()))
        .videoCallsAnonymousChats(
            nullAsFalse(allowedPermissionToggles.getVideoCallsAnonymousChats()))
        .videoCallsOneOnOneChats(nullAsFalse(allowedPermissionToggles.getVideoCallsOneOnOneChats()))
        .videoCallsGroupChats(nullAsFalse(allowedPermissionToggles.getVideoCallsGroupChats()))
        .videoCallsSupervisionChats(
            nullAsFalse(allowedPermissionToggles.getVideoCallsSupervisionChats()))
        .threads(nullAsFalse(allowedPermissionToggles.getThreads()))
        .threadsAnonymousChats(nullAsFalse(allowedPermissionToggles.getThreadsAnonymousChats()))
        .threadsOneOnOneChats(nullAsFalse(allowedPermissionToggles.getThreadsOneOnOneChats()))
        .threadsGroupChats(nullAsFalse(allowedPermissionToggles.getThreadsGroupChats()))
        .threadsSupervisionChats(nullAsFalse(allowedPermissionToggles.getThreadsSupervisionChats()))
        .voiceMessages(nullAsFalse(allowedPermissionToggles.getVoiceMessages()))
        .voiceMessagesAnonymousChats(
            nullAsFalse(allowedPermissionToggles.getVoiceMessagesAnonymousChats()))
        .voiceMessagesOneOnOneChats(
            nullAsFalse(allowedPermissionToggles.getVoiceMessagesOneOnOneChats()))
        .voiceMessagesGroupChats(nullAsFalse(allowedPermissionToggles.getVoiceMessagesGroupChats()))
        .voiceMessagesSupervisionChats(
            nullAsFalse(allowedPermissionToggles.getVoiceMessagesSupervisionChats()))
        .mediaUpload(nullAsFalse(allowedPermissionToggles.getMediaUpload()))
        .mediaUploadAnonymousChats(
            nullAsFalse(allowedPermissionToggles.getMediaUploadAnonymousChats()))
        .mediaUploadOneOnOneChats(
            nullAsFalse(allowedPermissionToggles.getMediaUploadOneOnOneChats()))
        .mediaUploadGroupChats(nullAsFalse(allowedPermissionToggles.getMediaUploadGroupChats()))
        .mediaUploadSupervisionChats(
            nullAsFalse(allowedPermissionToggles.getMediaUploadSupervisionChats()))
        .mediaInlineDisplay(nullAsFalse(allowedPermissionToggles.getMediaInlineDisplay()))
        .mediaInlineDisplayAnonymousChats(
            nullAsFalse(allowedPermissionToggles.getMediaInlineDisplayAnonymousChats()))
        .mediaInlineDisplayOneOnOneChats(
            nullAsFalse(allowedPermissionToggles.getMediaInlineDisplayOneOnOneChats()))
        .mediaInlineDisplayGroupChats(
            nullAsFalse(allowedPermissionToggles.getMediaInlineDisplayGroupChats()))
        .mediaInlineDisplaySupervisionChats(
            nullAsFalse(allowedPermissionToggles.getMediaInlineDisplaySupervisionChats()))
        .mediaAiScan(nullAsFalse(allowedPermissionToggles.getMediaAiScan()))
        .mediaAiScanAnonymousChats(
            nullAsFalse(allowedPermissionToggles.getMediaAiScanAnonymousChats()))
        .mediaAiScanOneOnOneChats(
            nullAsFalse(allowedPermissionToggles.getMediaAiScanOneOnOneChats()))
        .mediaAiScanGroupChats(nullAsFalse(allowedPermissionToggles.getMediaAiScanGroupChats()))
        .mediaAiScanSupervisionChats(
            nullAsFalse(allowedPermissionToggles.getMediaAiScanSupervisionChats()))
        .multipleSupervisors(nullAsFalse(allowedPermissionToggles.getMultipleSupervisors()))
        .teamDiscussionAfterAccept(
            nullAsFalse(allowedPermissionToggles.getTeamDiscussionAfterAccept()))
        .teamDiscussion(nullAsFalse(allowedPermissionToggles.getTeamDiscussion()))
        .videoCallsTeamDiscussions(
            nullAsFalse(allowedPermissionToggles.getVideoCallsTeamDiscussions()))
        .audioCallsTeamDiscussions(
            nullAsFalse(allowedPermissionToggles.getAudioCallsTeamDiscussions()))
        .voiceMessagesTeamDiscussions(
            nullAsFalse(allowedPermissionToggles.getVoiceMessagesTeamDiscussions()))
        .threadsTeamDiscussions(nullAsFalse(allowedPermissionToggles.getThreadsTeamDiscussions()))
        .mediaUploadTeamDiscussions(
            nullAsFalse(allowedPermissionToggles.getMediaUploadTeamDiscussions()))
        .mediaInlineDisplayTeamDiscussions(
            nullAsFalse(allowedPermissionToggles.getMediaInlineDisplayTeamDiscussions()))
        .mediaAiScanTeamDiscussions(
            nullAsFalse(allowedPermissionToggles.getMediaAiScanTeamDiscussions()))
        .build();
  }

  /**
   * #250 transition: a group chat format toggle that was never stored follows the stored legacy
   * {@code groupChat} toggle, so a platform rule written before the split still covers both
   * formats.
   */
  private static Boolean orGroupChat(
      Boolean formatToggle, TenantAdminAllowedPermissionTogglesSettings toggles) {
    return formatToggle != null ? formatToggle : toggles.getGroupChat();
  }

  private TenantAdminAllowedPermissionToggles toEnforcedPermissionToggles(
      TenantAdminAllowedPermissionTogglesSettings allowedPermissionTogglesSettings) {
    if (allowedPermissionTogglesSettings == null) {
      return null;
    }
    return new TenantAdminAllowedPermissionToggles()
        .appearance(nullAsFalse(allowedPermissionTogglesSettings.getAppearance()))
        .anonymousChat(nullAsFalse(allowedPermissionTogglesSettings.getAnonymousChat()))
        .calls(nullAsFalse(allowedPermissionTogglesSettings.getCalls()))
        .groupChat(nullAsFalse(allowedPermissionTogglesSettings.getGroupChat()))
        .internalGroupChat(
            nullAsFalse(
                orGroupChat(
                    allowedPermissionTogglesSettings.getInternalGroupChat(),
                    allowedPermissionTogglesSettings)))
        .selfHelpGroups(
            nullAsFalse(
                orGroupChat(
                    allowedPermissionTogglesSettings.getSelfHelpGroups(),
                    allowedPermissionTogglesSettings)))
        .supervision(nullAsFalse(allowedPermissionTogglesSettings.getSupervision()))
        .supervisionAnonymousChats(
            nullAsFalse(allowedPermissionTogglesSettings.getSupervisionAnonymousChats()))
        .supervisionOneOnOneChats(
            nullAsFalse(allowedPermissionTogglesSettings.getSupervisionOneOnOneChats()))
        .audioCalls(nullAsFalse(allowedPermissionTogglesSettings.getAudioCalls()))
        .audioCallsAnonymousChats(
            nullAsFalse(allowedPermissionTogglesSettings.getAudioCallsAnonymousChats()))
        .audioCallsOneOnOneChats(
            nullAsFalse(allowedPermissionTogglesSettings.getAudioCallsOneOnOneChats()))
        .audioCallsGroupChats(
            nullAsFalse(allowedPermissionTogglesSettings.getAudioCallsGroupChats()))
        .audioCallsSupervisionChats(
            nullAsFalse(allowedPermissionTogglesSettings.getAudioCallsSupervisionChats()))
        .videoCalls(nullAsFalse(allowedPermissionTogglesSettings.getVideoCalls()))
        .videoCallsAnonymousChats(
            nullAsFalse(allowedPermissionTogglesSettings.getVideoCallsAnonymousChats()))
        .videoCallsOneOnOneChats(
            nullAsFalse(allowedPermissionTogglesSettings.getVideoCallsOneOnOneChats()))
        .videoCallsGroupChats(
            nullAsFalse(allowedPermissionTogglesSettings.getVideoCallsGroupChats()))
        .videoCallsSupervisionChats(
            nullAsFalse(allowedPermissionTogglesSettings.getVideoCallsSupervisionChats()))
        .threads(nullAsFalse(allowedPermissionTogglesSettings.getThreads()))
        .threadsAnonymousChats(
            nullAsFalse(allowedPermissionTogglesSettings.getThreadsAnonymousChats()))
        .threadsOneOnOneChats(
            nullAsFalse(allowedPermissionTogglesSettings.getThreadsOneOnOneChats()))
        .threadsGroupChats(nullAsFalse(allowedPermissionTogglesSettings.getThreadsGroupChats()))
        .threadsSupervisionChats(
            nullAsFalse(allowedPermissionTogglesSettings.getThreadsSupervisionChats()))
        .voiceMessages(nullAsFalse(allowedPermissionTogglesSettings.getVoiceMessages()))
        .voiceMessagesAnonymousChats(
            nullAsFalse(allowedPermissionTogglesSettings.getVoiceMessagesAnonymousChats()))
        .voiceMessagesOneOnOneChats(
            nullAsFalse(allowedPermissionTogglesSettings.getVoiceMessagesOneOnOneChats()))
        .voiceMessagesGroupChats(
            nullAsFalse(allowedPermissionTogglesSettings.getVoiceMessagesGroupChats()))
        .voiceMessagesSupervisionChats(
            nullAsFalse(allowedPermissionTogglesSettings.getVoiceMessagesSupervisionChats()))
        .mediaUpload(nullAsFalse(allowedPermissionTogglesSettings.getMediaUpload()))
        .mediaUploadAnonymousChats(
            nullAsFalse(allowedPermissionTogglesSettings.getMediaUploadAnonymousChats()))
        .mediaUploadOneOnOneChats(
            nullAsFalse(allowedPermissionTogglesSettings.getMediaUploadOneOnOneChats()))
        .mediaUploadGroupChats(
            nullAsFalse(allowedPermissionTogglesSettings.getMediaUploadGroupChats()))
        .mediaUploadSupervisionChats(
            nullAsFalse(allowedPermissionTogglesSettings.getMediaUploadSupervisionChats()))
        .mediaInlineDisplay(nullAsFalse(allowedPermissionTogglesSettings.getMediaInlineDisplay()))
        .mediaInlineDisplayAnonymousChats(
            nullAsFalse(allowedPermissionTogglesSettings.getMediaInlineDisplayAnonymousChats()))
        .mediaInlineDisplayOneOnOneChats(
            nullAsFalse(allowedPermissionTogglesSettings.getMediaInlineDisplayOneOnOneChats()))
        .mediaInlineDisplayGroupChats(
            nullAsFalse(allowedPermissionTogglesSettings.getMediaInlineDisplayGroupChats()))
        .mediaInlineDisplaySupervisionChats(
            nullAsFalse(allowedPermissionTogglesSettings.getMediaInlineDisplaySupervisionChats()))
        .mediaAiScan(nullAsFalse(allowedPermissionTogglesSettings.getMediaAiScan()))
        .mediaAiScanAnonymousChats(
            nullAsFalse(allowedPermissionTogglesSettings.getMediaAiScanAnonymousChats()))
        .mediaAiScanOneOnOneChats(
            nullAsFalse(allowedPermissionTogglesSettings.getMediaAiScanOneOnOneChats()))
        .mediaAiScanGroupChats(
            nullAsFalse(allowedPermissionTogglesSettings.getMediaAiScanGroupChats()))
        .mediaAiScanSupervisionChats(
            nullAsFalse(allowedPermissionTogglesSettings.getMediaAiScanSupervisionChats()))
        .multipleSupervisors(nullAsFalse(allowedPermissionTogglesSettings.getMultipleSupervisors()))
        .teamDiscussionAfterAccept(
            nullAsFalse(allowedPermissionTogglesSettings.getTeamDiscussionAfterAccept()))
        .teamDiscussion(nullAsFalse(allowedPermissionTogglesSettings.getTeamDiscussion()))
        .videoCallsTeamDiscussions(
            nullAsFalse(allowedPermissionTogglesSettings.getVideoCallsTeamDiscussions()))
        .audioCallsTeamDiscussions(
            nullAsFalse(allowedPermissionTogglesSettings.getAudioCallsTeamDiscussions()))
        .voiceMessagesTeamDiscussions(
            nullAsFalse(allowedPermissionTogglesSettings.getVoiceMessagesTeamDiscussions()))
        .threadsTeamDiscussions(
            nullAsFalse(allowedPermissionTogglesSettings.getThreadsTeamDiscussions()))
        .mediaUploadTeamDiscussions(
            nullAsFalse(allowedPermissionTogglesSettings.getMediaUploadTeamDiscussions()))
        .mediaInlineDisplayTeamDiscussions(
            nullAsFalse(allowedPermissionTogglesSettings.getMediaInlineDisplayTeamDiscussions()))
        .mediaAiScanTeamDiscussions(
            nullAsFalse(allowedPermissionTogglesSettings.getMediaAiScanTeamDiscussions()));
  }

  /** Placeholder some clients send back instead of a real password; never a stored value. */
  public static final String SMTP_PASSWORD_MASK = "********";

  private TenantSmtpSettings toTenantSmtpSettings(SmtpConfig smtpConfig) {
    if (smtpConfig == null) {
      return null;
    }
    // A new password without a secret would be stored in plain text (#346). "Unchanged" (blank or
    // masked) needs no encryption and stays allowed.
    if (normalizeIncomingSmtpPassword(smtpConfig.getPassword()) != null
        && !smtpPasswordEncryptionService.isEnabled()) {
      throw new TenantValidationException(
          HttpStatusExceptionReason.SMTP_PASSWORD_ENCRYPTION_NOT_CONFIGURED);
    }
    return TenantSmtpSettings.builder()
        .enabled(nullAsFalse(smtpConfig.getEnabled()))
        .host(smtpConfig.getHost())
        .port(smtpConfig.getPort())
        .secure(nullAsFalse(smtpConfig.getSecure()))
        .username(smtpConfig.getUsername())
        .password(
            smtpPasswordEncryptionService.encryptNewPassword(
                normalizeIncomingSmtpPassword(smtpConfig.getPassword())))
        .from(smtpConfig.getFrom())
        .build();
  }

  /** Blank or masked passwords mean "unchanged" (write-only contract, #182). */
  private static String normalizeIncomingSmtpPassword(String password) {
    if (password == null || password.isBlank() || SMTP_PASSWORD_MASK.equals(password)) {
      return null;
    }
    return password;
  }

  private SmtpConfig toSmtpConfig(TenantSmtpSettings smtpSettings) {
    if (smtpSettings == null) {
      return null;
    }
    // write-only contract (#182): the stored password never leaves the service
    return new SmtpConfig()
        .enabled(smtpSettings.isEnabled())
        .host(smtpSettings.getHost())
        .port(smtpSettings.getPort())
        .secure(smtpSettings.isSecure())
        .username(smtpSettings.getUsername())
        .passwordSet(smtpSettings.getPassword() != null && !smtpSettings.getPassword().isBlank())
        .from(smtpSettings.getFrom());
  }

  public RestrictedTenantDTO toRestrictedTenantDTO(TenantRestrictedData tenant, String lang) {
    var content = toContentDTO(tenant, lang);
    // Public reads only: the Admin editor loads /tenant/{id} and must keep the raw token.
    platformLegalTextTokens.fill(content);
    return new RestrictedTenantDTO(tenant.getId(), tenant.getName())
        .dataProtectionOfficer(dataProtectionOfficerFromJson(tenant.getDataProtectionOfficer()))
        .content(content)
        .theming(toThemingDTO(tenant))
        .subdomain(tenant.getSubdomain())
        .active(tenant.getActive())
        .approved(tenant.getApproved())
        .settings(getRestrictedPublicSettings(tenant));
  }

  private Settings getRestrictedPublicSettings(TenantRestrictedData tenant) {
    Settings settings = getSettings(tenant, true);
    settings.setFeatureToolsOICDToken(null);
    settings.setSmtpMode(null);
    // No public reader needs the Träger's own mail server (ORISO-Frontend#2926): host, port and
    // sender stay off the unauthenticated endpoint.
    settings.setSmtp(null);
    return settings;
  }

  public BasicTenantLicensingDTO toBasicLicensingTenantDTO(TenantData tenant) {
    var basicTenantLicensingDTO =
        new BasicTenantLicensingDTO(tenant.getId(), tenant.getName(), tenant.getSubdomain())
            .licensing(toLicensingDTO(tenant));

    if (tenant.getCreateDate() != null) {
      basicTenantLicensingDTO.setCreateDate(tenant.getCreateDate().toString());
    }
    if (tenant.getUpdateDate() != null) {
      basicTenantLicensingDTO.setUpdateDate(tenant.getUpdateDate().toString());
    }
    if (tenant.getDeleteDate() != null) {
      basicTenantLicensingDTO.setDeleteDate(tenant.getDeleteDate().toString());
    }
    return basicTenantLicensingDTO;
  }

  public Licensing toLicensingDTO(TenantData tenant) {
    return new Licensing().allowedNumberOfUsers(tenant.getLicensingAllowedNumberOfUsers());
  }

  private Theming toThemingDTO(TenantRestrictedData tenant) {
    return new Theming()
        .favicon(tenant.getThemingFavicon())
        .assistantName(tenant.getThemingAssistantName())
        .assistantIcon(tenant.getThemingAssistantIcon())
        .logo(tenant.getThemingLogo())
        .associationLogo(tenant.getThemingAssociationLogo())
        .primaryColor(tenant.getThemingPrimaryColor())
        .secondaryColor(tenant.getThemingSecondaryColor())
        .accent(tenant.getThemingAccent())
        .signal(tenant.getThemingSignal())
        .loginEffect(toLoginEffect(tenant.getThemingLoginEffect()))
        .avatarSetAskers(AvatarSetFields.askers(tenant.getThemingAvatarSetAskers()))
        .avatarSetCounsellors(AvatarSetFields.counsellors(tenant.getThemingAvatarSetCounsellors()));
  }

  // Unlike the login effect, an unset avatar set stays null in the API: null is what lets a Träger
  // follow the platform choice (EffectiveThemingApplier). AvatarSetFields reads an unknown stored
  // name as unset too, so a hand-edited row never breaks a profile picture.

  /**
   * A stored value that no longer maps to a known effect must not break the login screen: an
   * unknown or absent name reads as NONE, which is the plain stage.
   *
   * <p>Absent means NONE <em>to a reader</em> only. The column stays NULL, because "never
   * configured" and "an administrator chose the plain stage" are different facts and changeset 0029
   * deliberately does not backfill. Returning null here leaked that distinction into the API, where
   * it is not a meaningful answer to "which effect does this tenant run".
   */
  private Theming.LoginEffectEnum toLoginEffect(String stored) {
    if (stored == null) {
      return Theming.LoginEffectEnum.NONE;
    }
    try {
      return Theming.LoginEffectEnum.fromValue(stored);
    } catch (IllegalArgumentException e) {
      log.warn("Unknown theming.loginEffect '{}' stored; falling back to NONE", stored);
      return Theming.LoginEffectEnum.NONE;
    }
  }

  private Content toContentDTO(TenantRestrictedData tenant, String lang) {
    String privacyPotentiallyWithPlaceholders =
        getTranslatedStringFromMap(tenant.getContentPrivacy(), lang);
    DataProtectionContactTemplateDTO dataProtectionContactTemplate =
        getDataProtectionContactTemplate(lang);
    return new Content(getTranslatedStringFromMap(tenant.getContentImpressum(), lang))
        // Raw stored language maps (incl. the <lang>__meta machine-translation metadata keys)
        // alongside the resolved strings, so public clients can show a "machine translated"
        // notice. Kept lean on purpose: only for the legal contents impressum and privacy.
        .impressumLanguages(convertMapFromJson(tenant.getContentImpressum()))
        .privacyLanguages(convertMapFromJson(tenant.getContentPrivacy()))
        .claim(getTranslatedStringFromMap(tenant.getContentClaim(), lang))
        .privacy(privacyPotentiallyWithPlaceholders)
        .termsAndConditions(getTranslatedStringFromMap(tenant.getContentTermsAndConditions(), lang))
        .dataPrivacyConfirmation(tenant.getContentPrivacyActivationDate())
        .termsAndConditionsConfirmation(tenant.getContentTermsAndConditionsActivationDate())
        .dataProtectionContactTemplate(dataProtectionContactTemplate)
        .renderedPrivacy(
            renderPrivacyForNoAgencyContext(
                privacyPotentiallyWithPlaceholders, dataProtectionContactTemplate));
  }

  private String renderPrivacyForNoAgencyContext(
      String privacyPotentiallyWithPlaceholders,
      DataProtectionContactTemplateDTO dataProtectionContactTemplate) {
    if (dataProtectionContactTemplate == null
        || dataProtectionContactTemplate.getNoAgencyContext() == null) {
      log.info("No data protection contact template found. Skipping privacy rendering.");
      return privacyPotentiallyWithPlaceholders;
    }
    return templateRenderer.renderTemplate(
        privacyPotentiallyWithPlaceholders,
        contactPlaceholders(dataProtectionContactTemplate.getNoAgencyContext()));
  }

  private Map<String, String> contactPlaceholders(NoAgencyContextDTO noAgencyContext) {
    Map<String, String> dataModel = Maps.newHashMap();
    dataModel.put(
        DATA_PROTECTION_OFFICER.getPlaceholderVariable(),
        noAgencyContext.getDataProtectionOfficerContact());
    dataModel.put(
        DATA_PROTECTION_RESPONSIBLE.getPlaceholderVariable(),
        noAgencyContext.getResponsibleContact());
    return dataModel;
  }

  private DataProtectionContactTemplateDTO getDataProtectionContactTemplate(String lang) {
    var map = getMultilingualDataProtectionTemplate();
    if (map.containsKey(lang)) {
      return map.get(lang);
    }
    return null;
  }

  private Map<String, DataProtectionContactTemplateDTO> getMultilingualDataProtectionTemplate() {
    try {
      return templateService.getMultilingualDataProtectionTemplate();
    } catch (TemplateDescriptionServiceException e) {
      log.error("Error while loading data protection contact template", e);
    }
    return Maps.newHashMap();
  }

  private static String getTranslatedStringFromMap(String jsonValue, String lang) {
    Map<String, String> translations = convertMapFromJson(jsonValue);
    if (lang == null || !translations.containsKey(lang)) {
      if (translations.containsKey(DE)) {
        return translations.get(DE);
      } else {
        log.warn("Default translation for value not available");
        return "";
      }
    } else {
      return translations.get(lang);
    }
  }

  private MultilingualContent toMultilingualContentDTO(TenantData tenant) {
    return new MultilingualContent(convertMapFromJson(tenant.getContentImpressum()))
        .claim(convertMapFromJson(tenant.getContentClaim()))
        .privacy(convertMapFromJson(tenant.getContentPrivacy()))
        .termsAndConditions(convertMapFromJson(tenant.getContentTermsAndConditions()))
        /* ORISO-Admin#601: read back what the editor wrote. `convertMapFromJson`
        yields null for an unset column, which is the point — the Admin form has
        to be able to tell "never authored" from "authored empty", because only
        the first falls through to the platform text. */
        .erstantwortGreeting(convertMapFromJson(tenant.getContentErstantwortGreeting()))
        .erstantwortWhoReadsAlong(convertMapFromJson(tenant.getContentErstantwortWhoReadsAlong()))
        .erstantwortEmergencyAddition(
            convertMapFromJson(tenant.getContentErstantwortEmergencyAddition()))
        .erstantwortFreeNotice(convertMapFromJson(tenant.getContentErstantwortFreeNotice()))
        .erstantwortClosing(convertMapFromJson(tenant.getContentErstantwortClosing()))
        .erstantwortResponseDeadlineDays(tenant.getErstantwortResponseDeadlineDays())
        .dataProtectionContactTemplate(getMultilingualDataProtectionTemplate());
  }

  public AdminTenantDTO toAdminTenantDTO(TenantData tenant) {
    var adminTenantDTO =
        new AdminTenantDTO(tenant.getId(), tenant.getName(), tenant.getSubdomain())
            .active(tenant.getActive())
            .approved(tenant.getApproved())
            .address(tenant.getAddress())
            .description(tenant.getDescription())
            .beraterCount(tenant.getLicensingAllowedNumberOfUsers());
    if (tenant.getCreateDate() != null) {
      adminTenantDTO.setCreateDate(tenant.getCreateDate().toString());
    }
    if (tenant.getUpdateDate() != null) {
      adminTenantDTO.setUpdateDate(tenant.getUpdateDate().toString());
    }
    return adminTenantDTO;
  }
}
