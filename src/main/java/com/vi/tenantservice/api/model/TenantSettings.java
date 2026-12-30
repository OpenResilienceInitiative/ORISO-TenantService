package com.vi.tenantservice.api.model;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class TenantSettings {

  Boolean featureStatisticsEnabled;

  /**
   * Topics and the registration topic filter are always on platform-wide (decision:
   * https://github.com/OpenResilienceInitiative/ORISO-Frontend/issues/2926#issuecomment-7620392238).
   *
   * <p>The served value is always {@code true}: {@link #applyDefaults()} overrides whatever is
   * stored. The stored value is forced to {@code true} when a tenant is created and when an update
   * carries settings. An update without settings keeps the stored JSON as it is, so an old stored
   * {@code false} can remain in the database, but it is never served. The keys stay in the API and
   * in the stored JSON so older clients keep working.
   */
  Boolean featureTopicsEnabled;

  /** Always {@code true}, see {@link #featureTopicsEnabled}. */
  Boolean topicsInRegistrationEnabled;

  Boolean featureDemographicsEnabled;
  Boolean featureAppointmentsEnabled;
  Boolean featureGroupChatV2Enabled;

  /**
   * #250 — internal group chats (counsellors only). Switched separately from {@link
   * #featureSelfHelpGroupsEnabled}. Deliberately absent from {@link #BOOLEAN_FIELD_DEFAULTS}: a
   * tenant that never stored it reads its own {@link #featureGroupChatV2Enabled}, so existing
   * tenants keep today's behaviour.
   */
  Boolean featureInternalGroupChatEnabled;

  /**
   * #250 — conversation circles / self-help groups (advice seekers take part). Same transition rule
   * as {@link #featureInternalGroupChatEnabled}.
   */
  Boolean featureSelfHelpGroupsEnabled;

  Boolean featureTeamDiscussionEnabled;
  Boolean featureToolsEnabled;

  /** ORISO-Frontend#1870: label on Erstanfragen that came through the agency link. Opt-out. */
  Boolean featureAgencyLinkLabelEnabled;

  Boolean featureAnonymousChatEnabled;

  /**
   * ORISO-Admin#602 switch 1 — may an advice seeker <b>type</b> their own <b>Anzeigename</b>
   * ({@code displayName}), or only re-roll the generated one?
   *
   * <p>Never the <b>Anmeldename</b> ({@code userName}): that is immutable at every layer and no
   * setting can change it. Forbidding free entry raises anonymity without patronising anyone,
   * because a self-typed nickname is the most common way anonymity is lost — people reuse a handle
   * that is searchable elsewhere. The dice can be re-rolled without limit.
   *
   * <p>Effective at the moment of assignment. Consumed by ORISO-Frontend#259 (registration) and
   * ORISO-Frontend#825 (post-dispatch Baustein and profile).
   */
  Boolean featureDisplayNameEditable;

  /**
   * ORISO-Admin#602 switch 2 — may an advice seeker leave an e-mail address at all?
   *
   * <p>Switching it off must silence <b>both</b> the in-chat Erstantwort Baustein and the profile
   * e-mail field. Silencing only one produces the contradiction this switch exists to remove: the
   * chat saying nothing while the profile still invites input. U25 is the reference case.
   */
  Boolean featureAskerEmailEnabled;

  Boolean featureAskerEmailCollectionAgencyCounsellingEnabled;
  Boolean featureDisplayNameEditableAgencyCounsellingEnabled;
  Boolean featureDisplayNameEditableLiveChatEnabled;
  Boolean featureDisplayNameEditableSelfHelpEnabled;
  Boolean featureAskerEmailCollectionSelfHelpEnabled;

  Boolean featureAskerEmailAgencyCounsellingEnabled;
  Boolean featureAskerEmailLiveChatEnabled;
  Boolean featureAskerEmailSelfHelpEnabled;
  Boolean featureAskerBrowserAgencyCounsellingEnabled;
  Boolean featureAskerBrowserLiveChatEnabled;
  Boolean featureAskerBrowserSelfHelpEnabled;
  // ORISO-Frontend#2798: live-chat guests may keep their account, opt-in.
  Boolean featureLiveChatAccountConversionEnabled;
  // FE#1725 story 40: counsellor channels for internal group chats, opt-out.
  Boolean featureConsultantEmailInternalGroupEnabled;
  Boolean featureConsultantBrowserInternalGroupEnabled;
  // TS#331 / ADR-029 §6: counsellors may create direct links per conversation type, opt-out.
  Boolean featureDirectInviteChatEnabled;
  Boolean featureDirectInviteAudioEnabled;
  Boolean featureDirectInviteVideoEnabled;
  // UserService#1662: guest account modes a counsellor may offer per conversation type, opt-out.
  Boolean featureGuestAccountTemporaryChatEnabled;
  Boolean featureGuestAccountGuestChoosesChatEnabled;
  Boolean featureGuestAccountPermanentChatEnabled;
  Boolean featureGuestAccountTemporaryAudioEnabled;
  Boolean featureGuestAccountGuestChoosesAudioEnabled;
  Boolean featureGuestAccountPermanentAudioEnabled;
  Boolean featureGuestAccountTemporaryVideoEnabled;
  Boolean featureGuestAccountGuestChoosesVideoEnabled;
  Boolean featureGuestAccountPermanentVideoEnabled;

  Boolean featureCallsEnabled;
  Boolean featureSupervisionEnabled;
  Boolean featureSupervisionAnonymousChatsEnabled;
  Boolean featureSupervisionOneOnOneChatsEnabled;
  Boolean featureAudioCallsEnabled;
  Boolean featureAudioCallsAnonymousChatsEnabled;
  Boolean featureAudioCallsOneOnOneChatsEnabled;
  Boolean featureAudioCallsGroupChatsEnabled;
  Boolean featureAudioCallsSupervisionChatsEnabled;
  Boolean featureVideoCallsEnabled;
  Boolean featureVideoCallsAnonymousChatsEnabled;
  Boolean featureVideoCallsOneOnOneChatsEnabled;
  Boolean featureVideoCallsGroupChatsEnabled;
  Boolean featureVideoCallsSupervisionChatsEnabled;
  Boolean featureThreadsEnabled;
  Boolean featureThreadsAnonymousChatsEnabled;
  Boolean featureThreadsGroupChatsEnabled;
  Boolean featureThreadsOneOnOneEnabled;
  Boolean featureThreadsSupervisionChatsEnabled;
  Boolean featureVoiceMessagesEnabled;
  Boolean featureVoiceMessagesAnonymousChatsEnabled;
  Boolean featureVoiceMessagesOneOnOneChatsEnabled;
  Boolean featureVoiceMessagesGroupChatsEnabled;
  Boolean featureVoiceMessagesSupervisionChatsEnabled;
  Boolean featureSystemNotificationEmailsEnabled;
  TenantSmtpMode smtpMode;
  TenantSmtpSettings smtp;
  Boolean featureMediaUploadEnabled;
  Boolean featureMediaUploadAnonymousChatsEnabled;
  Boolean featureMediaUploadOneOnOneChatsEnabled;
  Boolean featureMediaUploadGroupChatsEnabled;
  Boolean featureMediaUploadSupervisionChatsEnabled;
  Boolean featureMediaInlineDisplayEnabled;
  Boolean featureMediaInlineDisplayAnonymousChatsEnabled;
  Boolean featureMediaInlineDisplayOneOnOneChatsEnabled;
  Boolean featureMediaInlineDisplayGroupChatsEnabled;
  Boolean featureMediaInlineDisplaySupervisionChatsEnabled;
  Boolean featureMediaAiScanEnabled;
  Boolean featureMediaAiScanAnonymousChatsEnabled;
  Boolean featureMediaAiScanOneOnOneChatsEnabled;
  Boolean featureMediaAiScanGroupChatsEnabled;
  Boolean featureMediaAiScanSupervisionChatsEnabled;
  Boolean featureMultipleSupervisorsEnabled;
  Boolean featureTeamDiscussionAfterAcceptEnabled;
  Boolean featureVideoCallsTeamDiscussionsEnabled;
  Boolean featureAudioCallsTeamDiscussionsEnabled;
  Boolean featureVoiceMessagesTeamDiscussionsEnabled;
  Boolean featureThreadsTeamDiscussionsEnabled;
  Boolean featureMediaUploadTeamDiscussionsEnabled;
  Boolean featureMediaInlineDisplayTeamDiscussionsEnabled;
  Boolean featureMediaAiScanTeamDiscussionsEnabled;

  /**
   * Retired key, superseded by the featureMediaUpload* family (ADR-015). Still read from stored
   * JSON so {@link #applyDefaults()} can translate it once, but never serialized back and no longer
   * part of the API surface.
   */
  @JsonProperty(value = "featureAttachmentUploadDisabled", access = JsonProperty.Access.WRITE_ONLY)
  Boolean legacyFeatureAttachmentUploadDisabled;

  Boolean isVideoCallAllowed;
  Boolean showAskerProfile;

  /** Whether the registration flow shows an email field at all. */
  Boolean emailVisible;

  /** Whether the email field, when shown, must be filled in. */
  Boolean emailRequired;

  String featureToolsOIDCToken;
  List<String> activeLanguages;

  Boolean featureCentralDataProtectionEnabled;

  Boolean featureCentralDataProtectionTemplateEnabled;

  TenantAdminControlsSettings tenantAdminControls;

  /**
   * Documented defaults for boolean feature flags when a key is absent from stored JSON. Keyed by
   * Jackson property / field name. Excludes {@code featureCentralDataProtectionEnabled} (orphan
   * field, out of scope).
   */
  private static final Map<String, Boolean> BOOLEAN_FIELD_DEFAULTS =
      Collections.unmodifiableMap(
          Map.ofEntries(
              Map.entry("featureStatisticsEnabled", false),
              // Always on; applyDefaults() also overrides a stored false (see
              // featureTopicsEnabled).
              Map.entry("featureTopicsEnabled", true),
              Map.entry("topicsInRegistrationEnabled", true),
              Map.entry("featureDemographicsEnabled", false),
              Map.entry("featureAppointmentsEnabled", false),
              Map.entry("featureGroupChatV2Enabled", false),
              // ORISO-Admin#1561: the team chat is on unless a level switched it off, the same
              // default as PermissionFeature.TEAM_DISCUSSION and the UserService gate. A stored
              // value (true or false) is kept as it is.
              Map.entry("featureTeamDiscussionEnabled", true),
              Map.entry("featureToolsEnabled", false),
              Map.entry("featureAgencyLinkLabelEnabled", true),
              Map.entry("featureAnonymousChatEnabled", true),
              // ORISO-Admin#602: opt-out, so every existing tenant keeps today's behaviour.
              Map.entry("featureDisplayNameEditable", true),
              Map.entry("featureAskerEmailEnabled", true),
              Map.entry("featureAskerEmailCollectionAgencyCounsellingEnabled", true),
              Map.entry("featureDisplayNameEditableAgencyCounsellingEnabled", true),
              Map.entry("featureDisplayNameEditableLiveChatEnabled", false),
              Map.entry("featureDisplayNameEditableSelfHelpEnabled", true),
              Map.entry("featureAskerEmailCollectionSelfHelpEnabled", true),
              Map.entry("featureAskerEmailAgencyCounsellingEnabled", true),
              Map.entry("featureAskerEmailLiveChatEnabled", false),
              Map.entry("featureAskerEmailSelfHelpEnabled", true),
              Map.entry("featureAskerBrowserAgencyCounsellingEnabled", true),
              Map.entry("featureAskerBrowserLiveChatEnabled", true),
              Map.entry("featureAskerBrowserSelfHelpEnabled", true),
              Map.entry("featureLiveChatAccountConversionEnabled", false),
              Map.entry("featureConsultantEmailInternalGroupEnabled", true),
              Map.entry("featureConsultantBrowserInternalGroupEnabled", true),
              Map.entry("featureDirectInviteChatEnabled", true),
              Map.entry("featureDirectInviteAudioEnabled", true),
              Map.entry("featureDirectInviteVideoEnabled", true),
              Map.entry("featureGuestAccountTemporaryChatEnabled", true),
              Map.entry("featureGuestAccountGuestChoosesChatEnabled", true),
              Map.entry("featureGuestAccountPermanentChatEnabled", true),
              Map.entry("featureGuestAccountTemporaryAudioEnabled", true),
              Map.entry("featureGuestAccountGuestChoosesAudioEnabled", true),
              Map.entry("featureGuestAccountPermanentAudioEnabled", true),
              Map.entry("featureGuestAccountTemporaryVideoEnabled", true),
              Map.entry("featureGuestAccountGuestChoosesVideoEnabled", true),
              Map.entry("featureGuestAccountPermanentVideoEnabled", true),
              Map.entry("featureCallsEnabled", true),
              Map.entry("featureSupervisionEnabled", true),
              Map.entry("featureSupervisionAnonymousChatsEnabled", true),
              Map.entry("featureSupervisionOneOnOneChatsEnabled", true),
              Map.entry("featureAudioCallsEnabled", true),
              Map.entry("featureAudioCallsAnonymousChatsEnabled", true),
              Map.entry("featureAudioCallsOneOnOneChatsEnabled", true),
              Map.entry("featureAudioCallsGroupChatsEnabled", true),
              Map.entry("featureAudioCallsSupervisionChatsEnabled", true),
              Map.entry("featureVideoCallsEnabled", true),
              Map.entry("featureVideoCallsAnonymousChatsEnabled", true),
              Map.entry("featureVideoCallsOneOnOneChatsEnabled", true),
              Map.entry("featureVideoCallsGroupChatsEnabled", true),
              Map.entry("featureVideoCallsSupervisionChatsEnabled", true),
              Map.entry("featureThreadsEnabled", true),
              Map.entry("featureThreadsAnonymousChatsEnabled", true),
              Map.entry("featureThreadsGroupChatsEnabled", true),
              Map.entry("featureThreadsOneOnOneEnabled", true),
              Map.entry("featureThreadsSupervisionChatsEnabled", true),
              Map.entry("featureVoiceMessagesEnabled", true),
              Map.entry("featureVoiceMessagesAnonymousChatsEnabled", true),
              Map.entry("featureVoiceMessagesOneOnOneChatsEnabled", true),
              Map.entry("featureVoiceMessagesGroupChatsEnabled", true),
              Map.entry("featureVoiceMessagesSupervisionChatsEnabled", true),
              Map.entry("featureSystemNotificationEmailsEnabled", false),
              Map.entry("featureMediaUploadEnabled", true),
              Map.entry("featureMediaUploadAnonymousChatsEnabled", true),
              Map.entry("featureMediaUploadOneOnOneChatsEnabled", true),
              Map.entry("featureMediaUploadGroupChatsEnabled", true),
              Map.entry("featureMediaUploadSupervisionChatsEnabled", true),
              Map.entry("featureMediaInlineDisplayEnabled", true),
              Map.entry("featureMediaInlineDisplayAnonymousChatsEnabled", true),
              Map.entry("featureMediaInlineDisplayOneOnOneChatsEnabled", true),
              Map.entry("featureMediaInlineDisplayGroupChatsEnabled", true),
              Map.entry("featureMediaInlineDisplaySupervisionChatsEnabled", true),
              Map.entry("featureMediaAiScanEnabled", false),
              Map.entry("featureMediaAiScanAnonymousChatsEnabled", false),
              Map.entry("featureMediaAiScanOneOnOneChatsEnabled", false),
              Map.entry("featureMediaAiScanGroupChatsEnabled", false),
              Map.entry("featureMediaAiScanSupervisionChatsEnabled", false),
              Map.entry("featureMultipleSupervisorsEnabled", false),
              Map.entry("featureTeamDiscussionAfterAcceptEnabled", false),
              Map.entry("featureVideoCallsTeamDiscussionsEnabled", true),
              Map.entry("featureAudioCallsTeamDiscussionsEnabled", true),
              Map.entry("featureVoiceMessagesTeamDiscussionsEnabled", true),
              Map.entry("featureThreadsTeamDiscussionsEnabled", true),
              Map.entry("featureMediaUploadTeamDiscussionsEnabled", true),
              Map.entry("featureMediaInlineDisplayTeamDiscussionsEnabled", true),
              Map.entry("featureMediaAiScanTeamDiscussionsEnabled", false),
              Map.entry("isVideoCallAllowed", false),
              Map.entry("showAskerProfile", false),
              Map.entry("featureCentralDataProtectionTemplateEnabled", false),
              Map.entry("emailVisible", false),
              Map.entry("emailRequired", false)));

  public static Map<String, Boolean> getBooleanFieldDefaults() {
    return BOOLEAN_FIELD_DEFAULTS;
  }

  /**
   * Fills any null boolean wrapper field with its documented default. Does not touch non-boolean
   * fields or {@code featureCentralDataProtectionEnabled}. Call after Jackson deserialization when
   * absent keys must be distinguished from explicit {@code false}.
   */
  public TenantSettings applyDefaults() {
    if (featureStatisticsEnabled == null) {
      featureStatisticsEnabled = BOOLEAN_FIELD_DEFAULTS.get("featureStatisticsEnabled");
    }
    // Not a default but a fixed value: a stored false is read as on, too (see
    // featureTopicsEnabled).
    featureTopicsEnabled = Boolean.TRUE;
    topicsInRegistrationEnabled = Boolean.TRUE;
    if (featureDemographicsEnabled == null) {
      featureDemographicsEnabled = BOOLEAN_FIELD_DEFAULTS.get("featureDemographicsEnabled");
    }
    if (featureAppointmentsEnabled == null) {
      featureAppointmentsEnabled = BOOLEAN_FIELD_DEFAULTS.get("featureAppointmentsEnabled");
    }
    if (featureGroupChatV2Enabled == null) {
      featureGroupChatV2Enabled = BOOLEAN_FIELD_DEFAULTS.get("featureGroupChatV2Enabled");
    }
    // #250 transition: the format flags follow the tenant's own legacy group chat switch until
    // they are stored explicitly (must run after featureGroupChatV2Enabled got its default).
    if (featureInternalGroupChatEnabled == null) {
      featureInternalGroupChatEnabled = featureGroupChatV2Enabled;
    }
    if (featureSelfHelpGroupsEnabled == null) {
      featureSelfHelpGroupsEnabled = featureGroupChatV2Enabled;
    }
    if (featureTeamDiscussionEnabled == null) {
      featureTeamDiscussionEnabled = BOOLEAN_FIELD_DEFAULTS.get("featureTeamDiscussionEnabled");
    }
    if (featureToolsEnabled == null) {
      featureToolsEnabled = BOOLEAN_FIELD_DEFAULTS.get("featureToolsEnabled");
    }
    if (featureAgencyLinkLabelEnabled == null) {
      featureAgencyLinkLabelEnabled = BOOLEAN_FIELD_DEFAULTS.get("featureAgencyLinkLabelEnabled");
    }
    if (featureAnonymousChatEnabled == null) {
      featureAnonymousChatEnabled = BOOLEAN_FIELD_DEFAULTS.get("featureAnonymousChatEnabled");
    }
    if (featureCallsEnabled == null) {
      featureCallsEnabled = BOOLEAN_FIELD_DEFAULTS.get("featureCallsEnabled");
    }
    if (featureSupervisionEnabled == null) {
      featureSupervisionEnabled = BOOLEAN_FIELD_DEFAULTS.get("featureSupervisionEnabled");
    }
    if (featureSupervisionAnonymousChatsEnabled == null) {
      featureSupervisionAnonymousChatsEnabled =
          BOOLEAN_FIELD_DEFAULTS.get("featureSupervisionAnonymousChatsEnabled");
    }
    if (featureSupervisionOneOnOneChatsEnabled == null) {
      featureSupervisionOneOnOneChatsEnabled =
          BOOLEAN_FIELD_DEFAULTS.get("featureSupervisionOneOnOneChatsEnabled");
    }
    if (featureAudioCallsEnabled == null) {
      featureAudioCallsEnabled = BOOLEAN_FIELD_DEFAULTS.get("featureAudioCallsEnabled");
    }
    if (featureAudioCallsAnonymousChatsEnabled == null) {
      featureAudioCallsAnonymousChatsEnabled =
          BOOLEAN_FIELD_DEFAULTS.get("featureAudioCallsAnonymousChatsEnabled");
    }
    if (featureAudioCallsOneOnOneChatsEnabled == null) {
      featureAudioCallsOneOnOneChatsEnabled =
          BOOLEAN_FIELD_DEFAULTS.get("featureAudioCallsOneOnOneChatsEnabled");
    }
    if (featureAudioCallsGroupChatsEnabled == null) {
      featureAudioCallsGroupChatsEnabled =
          BOOLEAN_FIELD_DEFAULTS.get("featureAudioCallsGroupChatsEnabled");
    }
    if (featureAudioCallsSupervisionChatsEnabled == null) {
      featureAudioCallsSupervisionChatsEnabled =
          BOOLEAN_FIELD_DEFAULTS.get("featureAudioCallsSupervisionChatsEnabled");
    }
    if (featureVideoCallsEnabled == null) {
      featureVideoCallsEnabled = BOOLEAN_FIELD_DEFAULTS.get("featureVideoCallsEnabled");
    }
    if (featureVideoCallsAnonymousChatsEnabled == null) {
      featureVideoCallsAnonymousChatsEnabled =
          BOOLEAN_FIELD_DEFAULTS.get("featureVideoCallsAnonymousChatsEnabled");
    }
    if (featureVideoCallsOneOnOneChatsEnabled == null) {
      featureVideoCallsOneOnOneChatsEnabled =
          BOOLEAN_FIELD_DEFAULTS.get("featureVideoCallsOneOnOneChatsEnabled");
    }
    if (featureVideoCallsGroupChatsEnabled == null) {
      featureVideoCallsGroupChatsEnabled =
          BOOLEAN_FIELD_DEFAULTS.get("featureVideoCallsGroupChatsEnabled");
    }
    if (featureVideoCallsSupervisionChatsEnabled == null) {
      featureVideoCallsSupervisionChatsEnabled =
          BOOLEAN_FIELD_DEFAULTS.get("featureVideoCallsSupervisionChatsEnabled");
    }
    if (featureThreadsEnabled == null) {
      featureThreadsEnabled = BOOLEAN_FIELD_DEFAULTS.get("featureThreadsEnabled");
    }
    if (featureThreadsAnonymousChatsEnabled == null) {
      featureThreadsAnonymousChatsEnabled =
          BOOLEAN_FIELD_DEFAULTS.get("featureThreadsAnonymousChatsEnabled");
    }
    if (featureThreadsGroupChatsEnabled == null) {
      featureThreadsGroupChatsEnabled =
          BOOLEAN_FIELD_DEFAULTS.get("featureThreadsGroupChatsEnabled");
    }
    if (featureThreadsOneOnOneEnabled == null) {
      featureThreadsOneOnOneEnabled = BOOLEAN_FIELD_DEFAULTS.get("featureThreadsOneOnOneEnabled");
    }
    if (featureThreadsSupervisionChatsEnabled == null) {
      featureThreadsSupervisionChatsEnabled =
          BOOLEAN_FIELD_DEFAULTS.get("featureThreadsSupervisionChatsEnabled");
    }
    if (featureVoiceMessagesEnabled == null) {
      featureVoiceMessagesEnabled = BOOLEAN_FIELD_DEFAULTS.get("featureVoiceMessagesEnabled");
    }
    if (featureVoiceMessagesAnonymousChatsEnabled == null) {
      featureVoiceMessagesAnonymousChatsEnabled =
          BOOLEAN_FIELD_DEFAULTS.get("featureVoiceMessagesAnonymousChatsEnabled");
    }
    if (featureVoiceMessagesOneOnOneChatsEnabled == null) {
      featureVoiceMessagesOneOnOneChatsEnabled =
          BOOLEAN_FIELD_DEFAULTS.get("featureVoiceMessagesOneOnOneChatsEnabled");
    }
    if (featureVoiceMessagesGroupChatsEnabled == null) {
      featureVoiceMessagesGroupChatsEnabled =
          BOOLEAN_FIELD_DEFAULTS.get("featureVoiceMessagesGroupChatsEnabled");
    }
    if (featureVoiceMessagesSupervisionChatsEnabled == null) {
      featureVoiceMessagesSupervisionChatsEnabled =
          BOOLEAN_FIELD_DEFAULTS.get("featureVoiceMessagesSupervisionChatsEnabled");
    }
    if (featureSystemNotificationEmailsEnabled == null) {
      featureSystemNotificationEmailsEnabled =
          BOOLEAN_FIELD_DEFAULTS.get("featureSystemNotificationEmailsEnabled");
    }
    if (featureDisplayNameEditable == null) {
      featureDisplayNameEditable = BOOLEAN_FIELD_DEFAULTS.get("featureDisplayNameEditable");
    }
    if (featureAskerEmailEnabled == null) {
      featureAskerEmailEnabled = BOOLEAN_FIELD_DEFAULTS.get("featureAskerEmailEnabled");
    }
    if (featureAskerEmailCollectionAgencyCounsellingEnabled == null) {
      featureAskerEmailCollectionAgencyCounsellingEnabled =
          BOOLEAN_FIELD_DEFAULTS.get("featureAskerEmailCollectionAgencyCounsellingEnabled");
    }
    if (featureDisplayNameEditableAgencyCounsellingEnabled == null) {
      featureDisplayNameEditableAgencyCounsellingEnabled =
          BOOLEAN_FIELD_DEFAULTS.get("featureDisplayNameEditableAgencyCounsellingEnabled");
    }
    if (featureDisplayNameEditableLiveChatEnabled == null) {
      featureDisplayNameEditableLiveChatEnabled =
          BOOLEAN_FIELD_DEFAULTS.get("featureDisplayNameEditableLiveChatEnabled");
    }
    if (featureDisplayNameEditableSelfHelpEnabled == null) {
      featureDisplayNameEditableSelfHelpEnabled =
          BOOLEAN_FIELD_DEFAULTS.get("featureDisplayNameEditableSelfHelpEnabled");
    }
    if (featureAskerEmailCollectionSelfHelpEnabled == null) {
      featureAskerEmailCollectionSelfHelpEnabled =
          BOOLEAN_FIELD_DEFAULTS.get("featureAskerEmailCollectionSelfHelpEnabled");
    }
    if (featureAskerEmailAgencyCounsellingEnabled == null) {
      featureAskerEmailAgencyCounsellingEnabled =
          BOOLEAN_FIELD_DEFAULTS.get("featureAskerEmailAgencyCounsellingEnabled");
    }
    if (featureAskerEmailLiveChatEnabled == null) {
      featureAskerEmailLiveChatEnabled =
          BOOLEAN_FIELD_DEFAULTS.get("featureAskerEmailLiveChatEnabled");
    }
    if (featureAskerEmailSelfHelpEnabled == null) {
      featureAskerEmailSelfHelpEnabled =
          BOOLEAN_FIELD_DEFAULTS.get("featureAskerEmailSelfHelpEnabled");
    }
    if (featureAskerBrowserAgencyCounsellingEnabled == null) {
      featureAskerBrowserAgencyCounsellingEnabled =
          BOOLEAN_FIELD_DEFAULTS.get("featureAskerBrowserAgencyCounsellingEnabled");
    }
    if (featureAskerBrowserLiveChatEnabled == null) {
      featureAskerBrowserLiveChatEnabled =
          BOOLEAN_FIELD_DEFAULTS.get("featureAskerBrowserLiveChatEnabled");
    }
    if (featureLiveChatAccountConversionEnabled == null) {
      featureLiveChatAccountConversionEnabled =
          BOOLEAN_FIELD_DEFAULTS.get("featureLiveChatAccountConversionEnabled");
    }
    if (featureAskerBrowserSelfHelpEnabled == null) {
      featureAskerBrowserSelfHelpEnabled =
          BOOLEAN_FIELD_DEFAULTS.get("featureAskerBrowserSelfHelpEnabled");
    }
    if (featureConsultantEmailInternalGroupEnabled == null) {
      featureConsultantEmailInternalGroupEnabled =
          BOOLEAN_FIELD_DEFAULTS.get("featureConsultantEmailInternalGroupEnabled");
    }
    if (featureConsultantBrowserInternalGroupEnabled == null) {
      featureConsultantBrowserInternalGroupEnabled =
          BOOLEAN_FIELD_DEFAULTS.get("featureConsultantBrowserInternalGroupEnabled");
    }
    if (featureDirectInviteChatEnabled == null) {
      featureDirectInviteChatEnabled = BOOLEAN_FIELD_DEFAULTS.get("featureDirectInviteChatEnabled");
    }
    if (featureDirectInviteAudioEnabled == null) {
      featureDirectInviteAudioEnabled =
          BOOLEAN_FIELD_DEFAULTS.get("featureDirectInviteAudioEnabled");
    }
    if (featureDirectInviteVideoEnabled == null) {
      featureDirectInviteVideoEnabled =
          BOOLEAN_FIELD_DEFAULTS.get("featureDirectInviteVideoEnabled");
    }
    if (featureGuestAccountTemporaryChatEnabled == null) {
      featureGuestAccountTemporaryChatEnabled =
          BOOLEAN_FIELD_DEFAULTS.get("featureGuestAccountTemporaryChatEnabled");
    }
    if (featureGuestAccountGuestChoosesChatEnabled == null) {
      featureGuestAccountGuestChoosesChatEnabled =
          BOOLEAN_FIELD_DEFAULTS.get("featureGuestAccountGuestChoosesChatEnabled");
    }
    if (featureGuestAccountPermanentChatEnabled == null) {
      featureGuestAccountPermanentChatEnabled =
          BOOLEAN_FIELD_DEFAULTS.get("featureGuestAccountPermanentChatEnabled");
    }
    if (featureGuestAccountTemporaryAudioEnabled == null) {
      featureGuestAccountTemporaryAudioEnabled =
          BOOLEAN_FIELD_DEFAULTS.get("featureGuestAccountTemporaryAudioEnabled");
    }
    if (featureGuestAccountGuestChoosesAudioEnabled == null) {
      featureGuestAccountGuestChoosesAudioEnabled =
          BOOLEAN_FIELD_DEFAULTS.get("featureGuestAccountGuestChoosesAudioEnabled");
    }
    if (featureGuestAccountPermanentAudioEnabled == null) {
      featureGuestAccountPermanentAudioEnabled =
          BOOLEAN_FIELD_DEFAULTS.get("featureGuestAccountPermanentAudioEnabled");
    }
    if (featureGuestAccountTemporaryVideoEnabled == null) {
      featureGuestAccountTemporaryVideoEnabled =
          BOOLEAN_FIELD_DEFAULTS.get("featureGuestAccountTemporaryVideoEnabled");
    }
    if (featureGuestAccountGuestChoosesVideoEnabled == null) {
      featureGuestAccountGuestChoosesVideoEnabled =
          BOOLEAN_FIELD_DEFAULTS.get("featureGuestAccountGuestChoosesVideoEnabled");
    }
    if (featureGuestAccountPermanentVideoEnabled == null) {
      featureGuestAccountPermanentVideoEnabled =
          BOOLEAN_FIELD_DEFAULTS.get("featureGuestAccountPermanentVideoEnabled");
    }
    applyMediaDefaults();
    if (isVideoCallAllowed == null) {
      isVideoCallAllowed = BOOLEAN_FIELD_DEFAULTS.get("isVideoCallAllowed");
    }
    if (showAskerProfile == null) {
      showAskerProfile = BOOLEAN_FIELD_DEFAULTS.get("showAskerProfile");
    }
    if (featureCentralDataProtectionTemplateEnabled == null) {
      featureCentralDataProtectionTemplateEnabled =
          BOOLEAN_FIELD_DEFAULTS.get("featureCentralDataProtectionTemplateEnabled");
    }
    if (emailVisible == null) {
      emailVisible = BOOLEAN_FIELD_DEFAULTS.get("emailVisible");
    }
    if (emailRequired == null) {
      emailRequired = BOOLEAN_FIELD_DEFAULTS.get("emailRequired");
    }
    return this;
  }

  /**
   * Defaults for the media flag families. The upload family additionally translates the retired
   * {@code featureAttachmentUploadDisabled} key once (ADR-015): a stored {@code true} means the
   * tenant had switched uploads off, so absent upload keys default to {@code false} instead of the
   * documented {@code true}. Explicitly stored media keys always win over the legacy translation.
   */
  private void applyMediaDefaults() {
    boolean legacyUploadDisabled = Boolean.TRUE.equals(legacyFeatureAttachmentUploadDisabled);
    if (featureMediaUploadEnabled == null) {
      featureMediaUploadEnabled =
          !legacyUploadDisabled && BOOLEAN_FIELD_DEFAULTS.get("featureMediaUploadEnabled");
    }
    if (featureMediaUploadAnonymousChatsEnabled == null) {
      featureMediaUploadAnonymousChatsEnabled =
          !legacyUploadDisabled
              && BOOLEAN_FIELD_DEFAULTS.get("featureMediaUploadAnonymousChatsEnabled");
    }
    if (featureMediaUploadOneOnOneChatsEnabled == null) {
      featureMediaUploadOneOnOneChatsEnabled =
          !legacyUploadDisabled
              && BOOLEAN_FIELD_DEFAULTS.get("featureMediaUploadOneOnOneChatsEnabled");
    }
    if (featureMediaUploadGroupChatsEnabled == null) {
      featureMediaUploadGroupChatsEnabled =
          !legacyUploadDisabled
              && BOOLEAN_FIELD_DEFAULTS.get("featureMediaUploadGroupChatsEnabled");
    }
    if (featureMediaUploadSupervisionChatsEnabled == null) {
      featureMediaUploadSupervisionChatsEnabled =
          !legacyUploadDisabled
              && BOOLEAN_FIELD_DEFAULTS.get("featureMediaUploadSupervisionChatsEnabled");
    }
    if (featureMediaInlineDisplayEnabled == null) {
      featureMediaInlineDisplayEnabled =
          BOOLEAN_FIELD_DEFAULTS.get("featureMediaInlineDisplayEnabled");
    }
    if (featureMediaInlineDisplayAnonymousChatsEnabled == null) {
      featureMediaInlineDisplayAnonymousChatsEnabled =
          BOOLEAN_FIELD_DEFAULTS.get("featureMediaInlineDisplayAnonymousChatsEnabled");
    }
    if (featureMediaInlineDisplayOneOnOneChatsEnabled == null) {
      featureMediaInlineDisplayOneOnOneChatsEnabled =
          BOOLEAN_FIELD_DEFAULTS.get("featureMediaInlineDisplayOneOnOneChatsEnabled");
    }
    if (featureMediaInlineDisplayGroupChatsEnabled == null) {
      featureMediaInlineDisplayGroupChatsEnabled =
          BOOLEAN_FIELD_DEFAULTS.get("featureMediaInlineDisplayGroupChatsEnabled");
    }
    if (featureMediaInlineDisplaySupervisionChatsEnabled == null) {
      featureMediaInlineDisplaySupervisionChatsEnabled =
          BOOLEAN_FIELD_DEFAULTS.get("featureMediaInlineDisplaySupervisionChatsEnabled");
    }
    if (featureMediaAiScanEnabled == null) {
      featureMediaAiScanEnabled = BOOLEAN_FIELD_DEFAULTS.get("featureMediaAiScanEnabled");
    }
    if (featureMediaAiScanAnonymousChatsEnabled == null) {
      featureMediaAiScanAnonymousChatsEnabled =
          BOOLEAN_FIELD_DEFAULTS.get("featureMediaAiScanAnonymousChatsEnabled");
    }
    if (featureMediaAiScanOneOnOneChatsEnabled == null) {
      featureMediaAiScanOneOnOneChatsEnabled =
          BOOLEAN_FIELD_DEFAULTS.get("featureMediaAiScanOneOnOneChatsEnabled");
    }
    if (featureMediaAiScanGroupChatsEnabled == null) {
      featureMediaAiScanGroupChatsEnabled =
          BOOLEAN_FIELD_DEFAULTS.get("featureMediaAiScanGroupChatsEnabled");
    }
    if (featureMediaAiScanSupervisionChatsEnabled == null) {
      featureMediaAiScanSupervisionChatsEnabled =
          BOOLEAN_FIELD_DEFAULTS.get("featureMediaAiScanSupervisionChatsEnabled");
    }
    if (featureMultipleSupervisorsEnabled == null) {
      featureMultipleSupervisorsEnabled =
          BOOLEAN_FIELD_DEFAULTS.get("featureMultipleSupervisorsEnabled");
    }
    if (featureTeamDiscussionAfterAcceptEnabled == null) {
      featureTeamDiscussionAfterAcceptEnabled =
          BOOLEAN_FIELD_DEFAULTS.get("featureTeamDiscussionAfterAcceptEnabled");
    }
    if (featureVideoCallsTeamDiscussionsEnabled == null) {
      featureVideoCallsTeamDiscussionsEnabled =
          BOOLEAN_FIELD_DEFAULTS.get("featureVideoCallsTeamDiscussionsEnabled");
    }
    if (featureAudioCallsTeamDiscussionsEnabled == null) {
      featureAudioCallsTeamDiscussionsEnabled =
          BOOLEAN_FIELD_DEFAULTS.get("featureAudioCallsTeamDiscussionsEnabled");
    }
    if (featureVoiceMessagesTeamDiscussionsEnabled == null) {
      featureVoiceMessagesTeamDiscussionsEnabled =
          BOOLEAN_FIELD_DEFAULTS.get("featureVoiceMessagesTeamDiscussionsEnabled");
    }
    if (featureThreadsTeamDiscussionsEnabled == null) {
      featureThreadsTeamDiscussionsEnabled =
          BOOLEAN_FIELD_DEFAULTS.get("featureThreadsTeamDiscussionsEnabled");
    }
    if (featureMediaUploadTeamDiscussionsEnabled == null) {
      featureMediaUploadTeamDiscussionsEnabled =
          !legacyUploadDisabled
              && BOOLEAN_FIELD_DEFAULTS.get("featureMediaUploadTeamDiscussionsEnabled");
    }
    if (featureMediaInlineDisplayTeamDiscussionsEnabled == null) {
      featureMediaInlineDisplayTeamDiscussionsEnabled =
          BOOLEAN_FIELD_DEFAULTS.get("featureMediaInlineDisplayTeamDiscussionsEnabled");
    }
    if (featureMediaAiScanTeamDiscussionsEnabled == null) {
      featureMediaAiScanTeamDiscussionsEnabled =
          BOOLEAN_FIELD_DEFAULTS.get("featureMediaAiScanTeamDiscussionsEnabled");
    }
  }
}
