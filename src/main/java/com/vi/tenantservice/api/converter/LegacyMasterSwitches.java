package com.vi.tenantservice.api.converter;

import com.vi.tenantservice.api.model.Settings;

/**
 * ORISO-TenantService#380: {@code isVideoCallAllowed} and {@code featureGroupChatV2Enabled} no
 * longer have a control of their own. Both are derived from the conversation-type tiles; whatever
 * is stored or submitted for them is overwritten. Every conversation type with call switches
 * counts, each behind its own master: the consulting type's switch also gates team chats and
 * internal groups, so leaving one out would refuse its calls. ORISO-Admin's {@code
 * derivedLegacySettings.ts} still counts only 1:1, live chat and self-help.
 *
 * <p>Pass effective settings (defaults filled, platform and Träger policies applied).
 */
public final class LegacyMasterSwitches {

  private LegacyMasterSwitches() {}

  public static void derive(Settings settings) {
    settings.setIsVideoCallAllowed(callsAllowed(settings));
    settings.setFeatureGroupChatV2Enabled(
        on(settings.getFeatureSelfHelpGroupsEnabled())
            || on(settings.getFeatureInternalGroupChatEnabled()));
  }

  private static boolean callsAllowed(Settings s) {
    return offers(
            s.getFeatureCallsEnabled(),
            s.getFeatureVideoCallsOneOnOneChatsEnabled(),
            s.getFeatureAudioCallsOneOnOneChatsEnabled())
        || offers(
            s.getFeatureAnonymousChatEnabled(),
            s.getFeatureVideoCallsAnonymousChatsEnabled(),
            s.getFeatureAudioCallsAnonymousChatsEnabled())
        // Self-help and internal groups share the group call switches.
        || offers(
            on(s.getFeatureSelfHelpGroupsEnabled()) || on(s.getFeatureInternalGroupChatEnabled()),
            s.getFeatureVideoCallsGroupChatsEnabled(),
            s.getFeatureAudioCallsGroupChatsEnabled())
        || offers(
            s.getFeatureTeamDiscussionEnabled(),
            s.getFeatureVideoCallsTeamDiscussionsEnabled(),
            s.getFeatureAudioCallsTeamDiscussionsEnabled())
        || offers(
            s.getFeatureSupervisionEnabled(),
            s.getFeatureVideoCallsSupervisionChatsEnabled(),
            s.getFeatureAudioCallsSupervisionChatsEnabled());
  }

  private static boolean offers(Boolean tileMaster, Boolean video, Boolean audio) {
    return on(tileMaster) && (on(video) || on(audio));
  }

  private static boolean on(Boolean value) {
    return Boolean.TRUE.equals(value);
  }
}
