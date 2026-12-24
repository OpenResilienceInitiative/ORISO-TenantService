package com.vi.tenantservice.api.converter;

import com.vi.tenantservice.api.model.Settings;

/**
 * ORISO-TenantService#380: {@code isVideoCallAllowed} and {@code featureGroupChatV2Enabled} no
 * longer have a control of their own. Both are derived from the conversation-type tiles; whatever
 * is stored or submitted for them is overwritten. The rule matches ORISO-Admin's {@code
 * derivedLegacySettings.ts}. Supervision and team chat calls do not count.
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
    boolean oneOnOne =
        on(s.getFeatureCallsEnabled())
            && (on(s.getFeatureVideoCallsOneOnOneChatsEnabled())
                || on(s.getFeatureAudioCallsOneOnOneChatsEnabled()));
    boolean liveChat =
        on(s.getFeatureAnonymousChatEnabled())
            && (on(s.getFeatureVideoCallsAnonymousChatsEnabled())
                || on(s.getFeatureAudioCallsAnonymousChatsEnabled()));
    boolean group =
        on(s.getFeatureSelfHelpGroupsEnabled())
            && (on(s.getFeatureVideoCallsGroupChatsEnabled())
                || on(s.getFeatureAudioCallsGroupChatsEnabled()));
    return oneOnOne || liveChat || group;
  }

  private static boolean on(Boolean value) {
    return Boolean.TRUE.equals(value);
  }
}
