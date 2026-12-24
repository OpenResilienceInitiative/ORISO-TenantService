package com.vi.tenantservice.api.converter;

import com.vi.tenantservice.api.model.BooleanPermissionPolicy;
import com.vi.tenantservice.api.model.PermissionPolicyMode;
import com.vi.tenantservice.api.model.Settings;
import com.vi.tenantservice.api.model.TenantAdminAllowedPermissionToggles;
import com.vi.tenantservice.api.model.TenantAdminControls;
import com.vi.tenantservice.api.policy.PermissionFeature;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Function;
import org.springframework.stereotype.Component;

/**
 * Applies an upper role's effective permission constraints (platform {@link TenantAdminControls})
 * to the public feature flags served to the counselling app. {@code allowedPermissionToggles ==
 * false} forces the feature off; {@code enforcedPermissionToggles == true} forces it on; anything
 * else is left as the tenant set it. This is the server-side single source of truth so the Frontend
 * needs no awareness of the controls (which are stripped from the restricted DTO). See ADR-013 P4.
 */
@Component
public class EffectivePermissionSettingsApplier {

  // These new choices have no legacy raw-toggle override. The canonical policy also supplies
  // their effective inherited default; legacy feature hints below retain their old behavior.
  private static final java.util.Set<String> CANONICAL_ACCOUNT_POLICY_DEFAULTS =
      java.util.Set.of(
          "featureAskerEmailCollectionAgencyCounsellingEnabled",
          "featureDisplayNameEditableAgencyCounsellingEnabled",
          "featureDisplayNameEditableLiveChatEnabled",
          "featureDisplayNameEditableSelfHelpEnabled",
          "featureAskerEmailCollectionSelfHelpEnabled");

  private static final Map<String, BiConsumer<Settings, Boolean>> POLICY_SETTERS =
      Map.ofEntries(
          Map.entry("featureAnonymousChatEnabled", Settings::setFeatureAnonymousChatEnabled),
          Map.entry("featureGroupChatV2Enabled", Settings::setFeatureGroupChatV2Enabled),
          Map.entry(
              "featureInternalGroupChatEnabled", Settings::setFeatureInternalGroupChatEnabled),
          Map.entry("featureSelfHelpGroupsEnabled", Settings::setFeatureSelfHelpGroupsEnabled),
          Map.entry("featureCallsEnabled", Settings::setFeatureCallsEnabled),
          Map.entry("featureSupervisionEnabled", Settings::setFeatureSupervisionEnabled),
          Map.entry(
              "featureSupervisionAnonymousChatsEnabled",
              Settings::setFeatureSupervisionAnonymousChatsEnabled),
          Map.entry(
              "featureSupervisionOneOnOneChatsEnabled",
              Settings::setFeatureSupervisionOneOnOneChatsEnabled),
          Map.entry("featureAudioCallsEnabled", Settings::setFeatureAudioCallsEnabled),
          Map.entry(
              "featureAudioCallsAnonymousChatsEnabled",
              Settings::setFeatureAudioCallsAnonymousChatsEnabled),
          Map.entry(
              "featureAudioCallsOneOnOneChatsEnabled",
              Settings::setFeatureAudioCallsOneOnOneChatsEnabled),
          Map.entry(
              "featureAudioCallsGroupChatsEnabled",
              Settings::setFeatureAudioCallsGroupChatsEnabled),
          Map.entry(
              "featureAudioCallsSupervisionChatsEnabled",
              Settings::setFeatureAudioCallsSupervisionChatsEnabled),
          Map.entry("featureVideoCallsEnabled", Settings::setFeatureVideoCallsEnabled),
          Map.entry(
              "featureVideoCallsAnonymousChatsEnabled",
              Settings::setFeatureVideoCallsAnonymousChatsEnabled),
          Map.entry(
              "featureVideoCallsOneOnOneChatsEnabled",
              Settings::setFeatureVideoCallsOneOnOneChatsEnabled),
          Map.entry(
              "featureVideoCallsGroupChatsEnabled",
              Settings::setFeatureVideoCallsGroupChatsEnabled),
          Map.entry(
              "featureVideoCallsSupervisionChatsEnabled",
              Settings::setFeatureVideoCallsSupervisionChatsEnabled),
          Map.entry("featureThreadsEnabled", Settings::setFeatureThreadsEnabled),
          Map.entry(
              "featureThreadsAnonymousChatsEnabled",
              Settings::setFeatureThreadsAnonymousChatsEnabled),
          Map.entry("featureThreadsOneOnOneEnabled", Settings::setFeatureThreadsOneOnOneEnabled),
          Map.entry(
              "featureThreadsGroupChatsEnabled", Settings::setFeatureThreadsGroupChatsEnabled),
          Map.entry(
              "featureThreadsSupervisionChatsEnabled",
              Settings::setFeatureThreadsSupervisionChatsEnabled),
          Map.entry("featureVoiceMessagesEnabled", Settings::setFeatureVoiceMessagesEnabled),
          Map.entry(
              "featureVoiceMessagesAnonymousChatsEnabled",
              Settings::setFeatureVoiceMessagesAnonymousChatsEnabled),
          Map.entry(
              "featureVoiceMessagesOneOnOneChatsEnabled",
              Settings::setFeatureVoiceMessagesOneOnOneChatsEnabled),
          Map.entry(
              "featureVoiceMessagesGroupChatsEnabled",
              Settings::setFeatureVoiceMessagesGroupChatsEnabled),
          Map.entry(
              "featureVoiceMessagesSupervisionChatsEnabled",
              Settings::setFeatureVoiceMessagesSupervisionChatsEnabled),
          Map.entry("featureMediaUploadEnabled", Settings::setFeatureMediaUploadEnabled),
          Map.entry(
              "featureMediaUploadAnonymousChatsEnabled",
              Settings::setFeatureMediaUploadAnonymousChatsEnabled),
          Map.entry(
              "featureMediaUploadOneOnOneChatsEnabled",
              Settings::setFeatureMediaUploadOneOnOneChatsEnabled),
          Map.entry(
              "featureMediaUploadGroupChatsEnabled",
              Settings::setFeatureMediaUploadGroupChatsEnabled),
          Map.entry(
              "featureMediaUploadSupervisionChatsEnabled",
              Settings::setFeatureMediaUploadSupervisionChatsEnabled),
          Map.entry(
              "featureMediaInlineDisplayEnabled", Settings::setFeatureMediaInlineDisplayEnabled),
          Map.entry(
              "featureMediaInlineDisplayAnonymousChatsEnabled",
              Settings::setFeatureMediaInlineDisplayAnonymousChatsEnabled),
          Map.entry(
              "featureMediaInlineDisplayOneOnOneChatsEnabled",
              Settings::setFeatureMediaInlineDisplayOneOnOneChatsEnabled),
          Map.entry(
              "featureMediaInlineDisplayGroupChatsEnabled",
              Settings::setFeatureMediaInlineDisplayGroupChatsEnabled),
          Map.entry(
              "featureMediaInlineDisplaySupervisionChatsEnabled",
              Settings::setFeatureMediaInlineDisplaySupervisionChatsEnabled),
          Map.entry("featureMediaAiScanEnabled", Settings::setFeatureMediaAiScanEnabled),
          Map.entry(
              "featureMediaAiScanAnonymousChatsEnabled",
              Settings::setFeatureMediaAiScanAnonymousChatsEnabled),
          Map.entry(
              "featureMediaAiScanOneOnOneChatsEnabled",
              Settings::setFeatureMediaAiScanOneOnOneChatsEnabled),
          Map.entry(
              "featureMediaAiScanGroupChatsEnabled",
              Settings::setFeatureMediaAiScanGroupChatsEnabled),
          Map.entry(
              "featureMediaAiScanSupervisionChatsEnabled",
              Settings::setFeatureMediaAiScanSupervisionChatsEnabled),
          Map.entry(
              "featureMultipleSupervisorsEnabled", Settings::setFeatureMultipleSupervisorsEnabled),
          Map.entry(
              "featureTeamDiscussionAfterAcceptEnabled",
              Settings::setFeatureTeamDiscussionAfterAcceptEnabled),
          Map.entry("featureTeamDiscussionEnabled", Settings::setFeatureTeamDiscussionEnabled),
          Map.entry(
              "featureVideoCallsTeamDiscussionsEnabled",
              Settings::setFeatureVideoCallsTeamDiscussionsEnabled),
          Map.entry(
              "featureAudioCallsTeamDiscussionsEnabled",
              Settings::setFeatureAudioCallsTeamDiscussionsEnabled),
          Map.entry(
              "featureVoiceMessagesTeamDiscussionsEnabled",
              Settings::setFeatureVoiceMessagesTeamDiscussionsEnabled),
          Map.entry(
              "featureThreadsTeamDiscussionsEnabled",
              Settings::setFeatureThreadsTeamDiscussionsEnabled),
          Map.entry(
              "featureMediaUploadTeamDiscussionsEnabled",
              Settings::setFeatureMediaUploadTeamDiscussionsEnabled),
          Map.entry(
              "featureMediaInlineDisplayTeamDiscussionsEnabled",
              Settings::setFeatureMediaInlineDisplayTeamDiscussionsEnabled),
          Map.entry(
              "featureMediaAiScanTeamDiscussionsEnabled",
              Settings::setFeatureMediaAiScanTeamDiscussionsEnabled),
          Map.entry("featureDisplayNameEditable", Settings::setFeatureDisplayNameEditable),
          Map.entry("featureAskerEmailEnabled", Settings::setFeatureAskerEmailEnabled),
          Map.entry(
              "featureAskerEmailCollectionAgencyCounsellingEnabled",
              Settings::setFeatureAskerEmailCollectionAgencyCounsellingEnabled),
          Map.entry(
              "featureDisplayNameEditableAgencyCounsellingEnabled",
              Settings::setFeatureDisplayNameEditableAgencyCounsellingEnabled),
          Map.entry(
              "featureDisplayNameEditableLiveChatEnabled",
              Settings::setFeatureDisplayNameEditableLiveChatEnabled),
          Map.entry(
              "featureDisplayNameEditableSelfHelpEnabled",
              Settings::setFeatureDisplayNameEditableSelfHelpEnabled),
          Map.entry(
              "featureAskerEmailCollectionSelfHelpEnabled",
              Settings::setFeatureAskerEmailCollectionSelfHelpEnabled),
          Map.entry(
              "featureAskerEmailAgencyCounsellingEnabled",
              Settings::setFeatureAskerEmailAgencyCounsellingEnabled),
          Map.entry(
              "featureAskerEmailLiveChatEnabled", Settings::setFeatureAskerEmailLiveChatEnabled),
          Map.entry(
              "featureAskerEmailSelfHelpEnabled", Settings::setFeatureAskerEmailSelfHelpEnabled),
          Map.entry(
              "featureAskerBrowserAgencyCounsellingEnabled",
              Settings::setFeatureAskerBrowserAgencyCounsellingEnabled),
          Map.entry(
              "featureAskerBrowserLiveChatEnabled",
              Settings::setFeatureAskerBrowserLiveChatEnabled),
          Map.entry(
              "featureAskerBrowserSelfHelpEnabled",
              Settings::setFeatureAskerBrowserSelfHelpEnabled),
          Map.entry(
              "featureConsultantEmailInternalGroupEnabled",
              Settings::setFeatureConsultantEmailInternalGroupEnabled),
          Map.entry(
              "featureConsultantBrowserInternalGroupEnabled",
              Settings::setFeatureConsultantBrowserInternalGroupEnabled),
          Map.entry("featureDirectInviteChatEnabled", Settings::setFeatureDirectInviteChatEnabled),
          Map.entry(
              "featureDirectInviteAudioEnabled", Settings::setFeatureDirectInviteAudioEnabled),
          Map.entry(
              "featureDirectInviteVideoEnabled", Settings::setFeatureDirectInviteVideoEnabled),
          Map.entry(
              "featureGuestAccountTemporaryChatEnabled",
              Settings::setFeatureGuestAccountTemporaryChatEnabled),
          Map.entry(
              "featureGuestAccountGuestChoosesChatEnabled",
              Settings::setFeatureGuestAccountGuestChoosesChatEnabled),
          Map.entry(
              "featureGuestAccountPermanentChatEnabled",
              Settings::setFeatureGuestAccountPermanentChatEnabled),
          Map.entry(
              "featureGuestAccountTemporaryAudioEnabled",
              Settings::setFeatureGuestAccountTemporaryAudioEnabled),
          Map.entry(
              "featureGuestAccountGuestChoosesAudioEnabled",
              Settings::setFeatureGuestAccountGuestChoosesAudioEnabled),
          Map.entry(
              "featureGuestAccountPermanentAudioEnabled",
              Settings::setFeatureGuestAccountPermanentAudioEnabled),
          Map.entry(
              "featureGuestAccountTemporaryVideoEnabled",
              Settings::setFeatureGuestAccountTemporaryVideoEnabled),
          Map.entry(
              "featureGuestAccountGuestChoosesVideoEnabled",
              Settings::setFeatureGuestAccountGuestChoosesVideoEnabled),
          Map.entry(
              "featureGuestAccountPermanentVideoEnabled",
              Settings::setFeatureGuestAccountPermanentVideoEnabled));

  private record ToggleBinding(
      Function<TenantAdminAllowedPermissionToggles, Boolean> getter,
      BiConsumer<Settings, Boolean> setter) {}

  private static final ToggleBinding MULTIPLE_SUPERVISORS =
      new ToggleBinding(
          TenantAdminAllowedPermissionToggles::getMultipleSupervisors,
          Settings::setFeatureMultipleSupervisorsEnabled);

  // One binding per conversation feature: the toggle getter <-> the Settings feature-flag setter it
  // governs. Mirrors ORISO-Admin's TOGGLE_KEY_TO_FIELD (note the irregular threadsOneOnOneChats ->
  // featureThreadsOneOnOneEnabled).
  private static final List<ToggleBinding> BINDINGS =
      List.of(
          new ToggleBinding(
              TenantAdminAllowedPermissionToggles::getAnonymousChat,
              Settings::setFeatureAnonymousChatEnabled),
          new ToggleBinding(
              TenantAdminAllowedPermissionToggles::getGroupChat,
              Settings::setFeatureGroupChatV2Enabled),
          new ToggleBinding(
              TenantAdminAllowedPermissionToggles::getInternalGroupChat,
              Settings::setFeatureInternalGroupChatEnabled),
          new ToggleBinding(
              TenantAdminAllowedPermissionToggles::getSelfHelpGroups,
              Settings::setFeatureSelfHelpGroupsEnabled),
          new ToggleBinding(
              TenantAdminAllowedPermissionToggles::getCalls, Settings::setFeatureCallsEnabled),
          new ToggleBinding(
              TenantAdminAllowedPermissionToggles::getSupervision,
              Settings::setFeatureSupervisionEnabled),
          new ToggleBinding(
              TenantAdminAllowedPermissionToggles::getSupervisionAnonymousChats,
              Settings::setFeatureSupervisionAnonymousChatsEnabled),
          new ToggleBinding(
              TenantAdminAllowedPermissionToggles::getSupervisionOneOnOneChats,
              Settings::setFeatureSupervisionOneOnOneChatsEnabled),
          new ToggleBinding(
              TenantAdminAllowedPermissionToggles::getAudioCalls,
              Settings::setFeatureAudioCallsEnabled),
          new ToggleBinding(
              TenantAdminAllowedPermissionToggles::getAudioCallsAnonymousChats,
              Settings::setFeatureAudioCallsAnonymousChatsEnabled),
          new ToggleBinding(
              TenantAdminAllowedPermissionToggles::getAudioCallsOneOnOneChats,
              Settings::setFeatureAudioCallsOneOnOneChatsEnabled),
          new ToggleBinding(
              TenantAdminAllowedPermissionToggles::getAudioCallsGroupChats,
              Settings::setFeatureAudioCallsGroupChatsEnabled),
          new ToggleBinding(
              TenantAdminAllowedPermissionToggles::getAudioCallsSupervisionChats,
              Settings::setFeatureAudioCallsSupervisionChatsEnabled),
          new ToggleBinding(
              TenantAdminAllowedPermissionToggles::getVideoCalls,
              Settings::setFeatureVideoCallsEnabled),
          new ToggleBinding(
              TenantAdminAllowedPermissionToggles::getVideoCallsAnonymousChats,
              Settings::setFeatureVideoCallsAnonymousChatsEnabled),
          new ToggleBinding(
              TenantAdminAllowedPermissionToggles::getVideoCallsOneOnOneChats,
              Settings::setFeatureVideoCallsOneOnOneChatsEnabled),
          new ToggleBinding(
              TenantAdminAllowedPermissionToggles::getVideoCallsGroupChats,
              Settings::setFeatureVideoCallsGroupChatsEnabled),
          new ToggleBinding(
              TenantAdminAllowedPermissionToggles::getVideoCallsSupervisionChats,
              Settings::setFeatureVideoCallsSupervisionChatsEnabled),
          new ToggleBinding(
              TenantAdminAllowedPermissionToggles::getThreads, Settings::setFeatureThreadsEnabled),
          new ToggleBinding(
              TenantAdminAllowedPermissionToggles::getThreadsAnonymousChats,
              Settings::setFeatureThreadsAnonymousChatsEnabled),
          new ToggleBinding(
              TenantAdminAllowedPermissionToggles::getThreadsOneOnOneChats,
              Settings::setFeatureThreadsOneOnOneEnabled),
          new ToggleBinding(
              TenantAdminAllowedPermissionToggles::getThreadsGroupChats,
              Settings::setFeatureThreadsGroupChatsEnabled),
          new ToggleBinding(
              TenantAdminAllowedPermissionToggles::getThreadsSupervisionChats,
              Settings::setFeatureThreadsSupervisionChatsEnabled),
          new ToggleBinding(
              TenantAdminAllowedPermissionToggles::getVoiceMessages,
              Settings::setFeatureVoiceMessagesEnabled),
          new ToggleBinding(
              TenantAdminAllowedPermissionToggles::getVoiceMessagesAnonymousChats,
              Settings::setFeatureVoiceMessagesAnonymousChatsEnabled),
          new ToggleBinding(
              TenantAdminAllowedPermissionToggles::getVoiceMessagesOneOnOneChats,
              Settings::setFeatureVoiceMessagesOneOnOneChatsEnabled),
          new ToggleBinding(
              TenantAdminAllowedPermissionToggles::getVoiceMessagesGroupChats,
              Settings::setFeatureVoiceMessagesGroupChatsEnabled),
          new ToggleBinding(
              TenantAdminAllowedPermissionToggles::getVoiceMessagesSupervisionChats,
              Settings::setFeatureVoiceMessagesSupervisionChatsEnabled),
          new ToggleBinding(
              TenantAdminAllowedPermissionToggles::getMediaUpload,
              Settings::setFeatureMediaUploadEnabled),
          new ToggleBinding(
              TenantAdminAllowedPermissionToggles::getMediaUploadAnonymousChats,
              Settings::setFeatureMediaUploadAnonymousChatsEnabled),
          new ToggleBinding(
              TenantAdminAllowedPermissionToggles::getMediaUploadOneOnOneChats,
              Settings::setFeatureMediaUploadOneOnOneChatsEnabled),
          new ToggleBinding(
              TenantAdminAllowedPermissionToggles::getMediaUploadGroupChats,
              Settings::setFeatureMediaUploadGroupChatsEnabled),
          new ToggleBinding(
              TenantAdminAllowedPermissionToggles::getMediaUploadSupervisionChats,
              Settings::setFeatureMediaUploadSupervisionChatsEnabled),
          new ToggleBinding(
              TenantAdminAllowedPermissionToggles::getMediaInlineDisplay,
              Settings::setFeatureMediaInlineDisplayEnabled),
          new ToggleBinding(
              TenantAdminAllowedPermissionToggles::getMediaInlineDisplayAnonymousChats,
              Settings::setFeatureMediaInlineDisplayAnonymousChatsEnabled),
          new ToggleBinding(
              TenantAdminAllowedPermissionToggles::getMediaInlineDisplayOneOnOneChats,
              Settings::setFeatureMediaInlineDisplayOneOnOneChatsEnabled),
          new ToggleBinding(
              TenantAdminAllowedPermissionToggles::getMediaInlineDisplayGroupChats,
              Settings::setFeatureMediaInlineDisplayGroupChatsEnabled),
          new ToggleBinding(
              TenantAdminAllowedPermissionToggles::getMediaInlineDisplaySupervisionChats,
              Settings::setFeatureMediaInlineDisplaySupervisionChatsEnabled),
          new ToggleBinding(
              TenantAdminAllowedPermissionToggles::getMediaAiScan,
              Settings::setFeatureMediaAiScanEnabled),
          new ToggleBinding(
              TenantAdminAllowedPermissionToggles::getMediaAiScanAnonymousChats,
              Settings::setFeatureMediaAiScanAnonymousChatsEnabled),
          new ToggleBinding(
              TenantAdminAllowedPermissionToggles::getMediaAiScanOneOnOneChats,
              Settings::setFeatureMediaAiScanOneOnOneChatsEnabled),
          new ToggleBinding(
              TenantAdminAllowedPermissionToggles::getMediaAiScanGroupChats,
              Settings::setFeatureMediaAiScanGroupChatsEnabled),
          new ToggleBinding(
              TenantAdminAllowedPermissionToggles::getMediaAiScanSupervisionChats,
              Settings::setFeatureMediaAiScanSupervisionChatsEnabled),
          MULTIPLE_SUPERVISORS,
          new ToggleBinding(
              TenantAdminAllowedPermissionToggles::getTeamDiscussionAfterAccept,
              Settings::setFeatureTeamDiscussionAfterAcceptEnabled),
          new ToggleBinding(
              TenantAdminAllowedPermissionToggles::getTeamDiscussion,
              Settings::setFeatureTeamDiscussionEnabled),
          new ToggleBinding(
              TenantAdminAllowedPermissionToggles::getVideoCallsTeamDiscussions,
              Settings::setFeatureVideoCallsTeamDiscussionsEnabled),
          new ToggleBinding(
              TenantAdminAllowedPermissionToggles::getAudioCallsTeamDiscussions,
              Settings::setFeatureAudioCallsTeamDiscussionsEnabled),
          new ToggleBinding(
              TenantAdminAllowedPermissionToggles::getVoiceMessagesTeamDiscussions,
              Settings::setFeatureVoiceMessagesTeamDiscussionsEnabled),
          new ToggleBinding(
              TenantAdminAllowedPermissionToggles::getThreadsTeamDiscussions,
              Settings::setFeatureThreadsTeamDiscussionsEnabled),
          new ToggleBinding(
              TenantAdminAllowedPermissionToggles::getMediaUploadTeamDiscussions,
              Settings::setFeatureMediaUploadTeamDiscussionsEnabled),
          new ToggleBinding(
              TenantAdminAllowedPermissionToggles::getMediaInlineDisplayTeamDiscussions,
              Settings::setFeatureMediaInlineDisplayTeamDiscussionsEnabled),
          new ToggleBinding(
              TenantAdminAllowedPermissionToggles::getMediaAiScanTeamDiscussions,
              Settings::setFeatureMediaAiScanTeamDiscussionsEnabled));

  public void applyTo(Settings settings, TenantAdminControls controls) {
    if (settings == null || controls == null) {
      return;
    }
    TenantAdminAllowedPermissionToggles allowed = controls.getAllowedPermissionToggles();
    TenantAdminAllowedPermissionToggles enforced = controls.getEnforcedPermissionToggles();
    for (ToggleBinding binding : BINDINGS) {
      if (allowed != null && Boolean.FALSE.equals(binding.getter().apply(allowed))) {
        binding.setter().accept(settings, false);
        // Explicit denial wins for the opt-in, even with conflicting legacy controls.
        if (binding == MULTIPLE_SUPERVISORS) continue;
      }
      if (enforced != null && Boolean.TRUE.equals(binding.getter().apply(enforced))) {
        binding.setter().accept(settings, true);
      }
    }
  }

  /** Funktionszugriff features: registry entries that have an Admin toggle key (#363). */
  static boolean isFunctionAccessFeature(String feature) {
    return PermissionFeature.byApiKey(feature)
        .map(f -> f.legacyToggleKey() != null && f != PermissionFeature.APPEARANCE)
        .orElse(false);
  }

  /** Resolved policies in the shape {@link #applyPolicies} and the public settings use. */
  public static Map<String, BooleanPermissionPolicy> toBooleanPolicies(
      Map<String, com.vi.tenantservice.api.policy.ResolvedPolicyValue<Boolean>> resolved) {
    return resolved.entrySet().stream()
        .collect(
            java.util.stream.Collectors.toUnmodifiableMap(
                Map.Entry::getKey,
                entry ->
                    new BooleanPermissionPolicy(
                            entry.getValue().value(),
                            PermissionPolicyMode.valueOf(entry.getValue().mode().name()))
                        .inherited(entry.getValue().inherited())));
  }

  /**
   * Applies locked policies and resolved tenant-local values. Inherited suggestions are hints: a
   * Träger keeps the values it was created with until it changes them; only a platform lock
   * (enforced or forbidden) overrides them, at any time (#363).
   */
  public void applyPolicies(
      Settings settings, Map<String, BooleanPermissionPolicy> permissionPolicies) {
    if (settings == null || permissionPolicies == null) {
      return;
    }
    permissionPolicies.forEach(
        (feature, policy) -> {
          BiConsumer<Settings, Boolean> setter = POLICY_SETTERS.get(feature);
          if (setter != null
              && policy != null
              && (policy.getMode() == PermissionPolicyMode.ENFORCED
                  || Boolean.FALSE.equals(policy.getInherited())
                  || CANONICAL_ACCOUNT_POLICY_DEFAULTS.contains(feature))) {
            setter.accept(settings, policy.getValue());
          }
        });
  }
}
