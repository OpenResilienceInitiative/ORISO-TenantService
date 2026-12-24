package com.vi.tenantservice.api.converter;

import static org.assertj.core.api.Assertions.assertThat;

import com.vi.tenantservice.api.model.Settings;
import java.util.function.BiConsumer;
import org.junit.jupiter.api.Test;

class LegacyMasterSwitchesTest {

  private static Settings allOff() {
    return new Settings()
        .featureCallsEnabled(false)
        .featureAnonymousChatEnabled(false)
        .featureSelfHelpGroupsEnabled(false)
        .featureInternalGroupChatEnabled(false)
        .featureTeamDiscussionEnabled(false)
        .featureSupervisionEnabled(false)
        .featureVideoCallsTeamDiscussionsEnabled(false)
        .featureAudioCallsTeamDiscussionsEnabled(false)
        .featureVideoCallsSupervisionChatsEnabled(false)
        .featureAudioCallsSupervisionChatsEnabled(false)
        .featureVideoCallsOneOnOneChatsEnabled(false)
        .featureAudioCallsOneOnOneChatsEnabled(false)
        .featureVideoCallsAnonymousChatsEnabled(false)
        .featureAudioCallsAnonymousChatsEnabled(false)
        .featureVideoCallsGroupChatsEnabled(false)
        .featureAudioCallsGroupChatsEnabled(false)
        .isVideoCallAllowed(true)
        .featureGroupChatV2Enabled(true);
  }

  private static Settings derived(Settings settings) {
    LegacyMasterSwitches.derive(settings);
    return settings;
  }

  @Test
  void derive_Should_overrideStoredValues_When_noTileOffersIt() {
    var settings = derived(allOff());

    assertThat(settings.getIsVideoCallAllowed()).isFalse();
    assertThat(settings.getFeatureGroupChatV2Enabled()).isFalse();
  }

  @Test
  void derive_Should_allowCalls_When_anyTileWithItsMasterOnOffersACall() {
    tile(Settings::setFeatureCallsEnabled, Settings::setFeatureVideoCallsOneOnOneChatsEnabled);
    tile(Settings::setFeatureCallsEnabled, Settings::setFeatureAudioCallsOneOnOneChatsEnabled);
    tile(
        Settings::setFeatureAnonymousChatEnabled,
        Settings::setFeatureVideoCallsAnonymousChatsEnabled);
    tile(
        Settings::setFeatureAnonymousChatEnabled,
        Settings::setFeatureAudioCallsAnonymousChatsEnabled);
    tile(
        Settings::setFeatureSelfHelpGroupsEnabled, Settings::setFeatureVideoCallsGroupChatsEnabled);
    tile(
        Settings::setFeatureSelfHelpGroupsEnabled, Settings::setFeatureAudioCallsGroupChatsEnabled);
    tile(
        Settings::setFeatureInternalGroupChatEnabled,
        Settings::setFeatureVideoCallsGroupChatsEnabled);
    tile(
        Settings::setFeatureInternalGroupChatEnabled,
        Settings::setFeatureAudioCallsGroupChatsEnabled);
    tile(
        Settings::setFeatureTeamDiscussionEnabled,
        Settings::setFeatureVideoCallsTeamDiscussionsEnabled);
    tile(
        Settings::setFeatureTeamDiscussionEnabled,
        Settings::setFeatureAudioCallsTeamDiscussionsEnabled);
    tile(
        Settings::setFeatureSupervisionEnabled,
        Settings::setFeatureVideoCallsSupervisionChatsEnabled);
    tile(
        Settings::setFeatureSupervisionEnabled,
        Settings::setFeatureAudioCallsSupervisionChatsEnabled);
  }

  private void tile(BiConsumer<Settings, Boolean> master, BiConsumer<Settings, Boolean> call) {
    var onlyCall = allOff().isVideoCallAllowed(false);
    call.accept(onlyCall, true);
    assertThat(derived(onlyCall).getIsVideoCallAllowed()).isFalse();

    var onlyMaster = allOff().isVideoCallAllowed(false);
    master.accept(onlyMaster, true);
    assertThat(derived(onlyMaster).getIsVideoCallAllowed()).isFalse();

    var both = allOff().isVideoCallAllowed(false);
    master.accept(both, true);
    call.accept(both, true);
    assertThat(derived(both).getIsVideoCallAllowed()).isTrue();
  }

  @Test
  void derive_Should_allowGroupChats_When_eitherGroupTileIsOn() {
    var selfHelp = allOff().featureSelfHelpGroupsEnabled(true).featureGroupChatV2Enabled(false);
    var internal = allOff().featureInternalGroupChatEnabled(true).featureGroupChatV2Enabled(false);

    assertThat(derived(selfHelp).getFeatureGroupChatV2Enabled()).isTrue();
    assertThat(derived(internal).getFeatureGroupChatV2Enabled()).isTrue();
  }
}
