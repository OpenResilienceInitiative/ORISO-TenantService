package com.vi.tenantservice.api.facade;

import static com.vi.tenantservice.api.model.TenantSetting.*;
import static com.vi.tenantservice.api.util.JsonConverter.convertToJson;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.AssertionsForInterfaceTypes.assertThat;

import com.google.common.collect.Maps;
import com.google.common.collect.Sets;
import com.vi.tenantservice.api.model.MultilingualContent;
import com.vi.tenantservice.api.model.MultilingualTenantDTO;
import com.vi.tenantservice.api.model.Settings;
import com.vi.tenantservice.api.model.TenantContent;
import com.vi.tenantservice.api.model.TenantEntity;
import com.vi.tenantservice.api.model.TenantSettings;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class TenantFacadeChangeDetectionServiceTest {

  @InjectMocks TenantFacadeChangeDetectionService tenantFacadeChangeDetectionService;

  @Test
  void determineChangedSettings_Should_NotDetectAnyChanges_When_InputDTOIsNull() {
    Object o = null;
    assertThat(Sets.newHashSet(o)).isEqualTo(Sets.newHashSet(o));
    // given
    MultilingualTenantDTO sanitizedTenantDTO = new MultilingualTenantDTO();
    TenantEntity existingTenant = new TenantEntity();

    // when, then
    assertThat(
            tenantFacadeChangeDetectionService.determineChangedSettings(
                sanitizedTenantDTO, existingTenant))
        .isEmpty();
  }

  @Test
  void
      determineChangedSettings_Should_NotDetectAnyChanges_When_InputDTOIsEmptyAndEntitySettingsAreNull() {
    // given
    MultilingualTenantDTO sanitizedTenantDTO = new MultilingualTenantDTO().settings(new Settings());
    TenantEntity existingTenant = new TenantEntity();

    // when, then
    assertThat(
            tenantFacadeChangeDetectionService.determineChangedSettings(
                sanitizedTenantDTO, existingTenant))
        .isEmpty();
  }

  @Test
  void determineChangedSettings_Should_DetectChanges_When_InputDTOContainsChangesToDefaultValues() {
    // given
    Settings settings =
        new Settings()
            .featureDemographicsEnabled(true)
            .featureTopicsEnabled(true)
            .topicsInRegistrationEnabled(true)
            .featureGroupChatV2Enabled(true);
    MultilingualTenantDTO sanitizedTenantDTO = new MultilingualTenantDTO().settings(settings);
    TenantEntity existingTenant = new TenantEntity();

    // when, then
    assertThat(
            tenantFacadeChangeDetectionService.determineChangedSettings(
                sanitizedTenantDTO, existingTenant))
        .contains(FEATURE_DEMOGRAPHICS_ENABLED, FEATURE_GROUP_CHAT_V2_ENABLED);
  }

  @Test
  void
      determineChangedSettings_Should_Not_DetectChanges_When_InputDTOContainsSameSettingsAsEntity() {
    // given
    Settings settings =
        new Settings()
            .featureDemographicsEnabled(true)
            .featureTopicsEnabled(true)
            .topicsInRegistrationEnabled(true)
            .featureGroupChatV2Enabled(true);
    MultilingualTenantDTO sanitizedTenantDTO = new MultilingualTenantDTO().settings(settings);

    TenantSettings existingTenantSettings =
        TenantSettings.builder()
            .featureDemographicsEnabled(true)
            .featureTopicsEnabled(true)
            .topicsInRegistrationEnabled(true)
            .featureGroupChatV2Enabled(true)
            .build();
    TenantEntity existingTenant =
        TenantEntity.builder().settings(convertToJson(existingTenantSettings)).build();
    // when, then
    assertThat(
            tenantFacadeChangeDetectionService.determineChangedSettings(
                sanitizedTenantDTO, existingTenant))
        .isEmpty();
  }

  @Test
  void
      determineChangedSettings_Should_DetectStatisticsFeatureChanges_When_InputDTOContainsDifferentSettingsAsEntity() {
    // given
    Settings settings = new Settings().featureStatisticsEnabled(false);
    MultilingualTenantDTO sanitizedTenantDTO = new MultilingualTenantDTO().settings(settings);

    TenantSettings existingTenantSettings =
        TenantSettings.builder().featureStatisticsEnabled(true).build();
    TenantEntity existingTenant =
        TenantEntity.builder().settings(convertToJson(existingTenantSettings)).build();
    // when, then
    assertThat(
            tenantFacadeChangeDetectionService.determineChangedSettings(
                sanitizedTenantDTO, existingTenant))
        .containsOnly(FEATURE_STATISTICS_ENABLED);
  }

  @Test
  void determineChangedSettings_Should_DetectTeamChatSwitchedOff_When_StoredValueWasUnset() {
    // ORISO-Admin#1561: unset reads on, so switching it off is a change.
    MultilingualTenantDTO sanitizedTenantDTO =
        new MultilingualTenantDTO().settings(new Settings().featureTeamDiscussionEnabled(false));
    TenantEntity existingTenant =
        TenantEntity.builder().settings(convertToJson(TenantSettings.builder().build())).build();

    assertThat(
            tenantFacadeChangeDetectionService.determineChangedSettings(
                sanitizedTenantDTO, existingTenant))
        .containsOnly(FEATURE_TEAM_DISCUSSION_ENABLED);
  }

  @Test
  void determineChangedSettings_Should_NotDetectTeamChatChange_When_OmittedAndStoredUnset() {
    MultilingualTenantDTO sanitizedTenantDTO =
        new MultilingualTenantDTO().settings(new Settings().featureTeamDiscussionEnabled(true));
    TenantEntity existingTenant =
        TenantEntity.builder().settings(convertToJson(TenantSettings.builder().build())).build();

    assertThat(
            tenantFacadeChangeDetectionService.determineChangedSettings(
                sanitizedTenantDTO, existingTenant))
        .doesNotContain(FEATURE_TEAM_DISCUSSION_ENABLED);
  }

  @Test
  void
      determineChangedSettings_Should_DetectAppointmentFeatureChanges_When_InputDTOContainsDifferentSettingsAsEntity() {
    // given
    Settings settings = new Settings().featureAppointmentsEnabled(false);
    MultilingualTenantDTO sanitizedTenantDTO = new MultilingualTenantDTO().settings(settings);

    TenantSettings existingTenantSettings =
        TenantSettings.builder().featureAppointmentsEnabled(true).build();
    TenantEntity existingTenant =
        TenantEntity.builder().settings(convertToJson(existingTenantSettings)).build();
    // when, then
    assertThat(
            tenantFacadeChangeDetectionService.determineChangedSettings(
                sanitizedTenantDTO, existingTenant))
        .containsOnly(FEATURE_APPOINTMENTS_ENABLED);
  }

  @Test
  void
      determineChangedSettings_Should_DetectChanges_When_InputDTOContainsDifferentSettingsAsEntity() {
    // given
    Settings settings =
        new Settings()
            .featureDemographicsEnabled(false)
            .featureTopicsEnabled(false)
            .topicsInRegistrationEnabled(true);
    MultilingualTenantDTO sanitizedTenantDTO = new MultilingualTenantDTO().settings(settings);

    TenantSettings existingTenantSettings =
        TenantSettings.builder()
            .featureDemographicsEnabled(true)
            .featureTopicsEnabled(true)
            .topicsInRegistrationEnabled(true)
            .build();
    TenantEntity existingTenant =
        TenantEntity.builder().settings(convertToJson(existingTenantSettings)).build();
    // when, then
    assertThat(
            tenantFacadeChangeDetectionService.determineChangedSettings(
                sanitizedTenantDTO, existingTenant))
        .containsOnly(FEATURE_DEMOGRAPHICS_ENABLED);
  }

  @Test
  void determineChangedSettings_Should_IgnoreTopicSwitches_When_InputSwitchesTopicsOff() {
    // Topics are always on, so a write of the retired switches is no change
    // Decision:
    // https://github.com/OpenResilienceInitiative/ORISO-Frontend/issues/2926#issuecomment-7620392238
    // and needs no permission.
    Settings settings =
        new Settings()
            .featureDemographicsEnabled(true)
            .featureTopicsEnabled(false)
            .topicsInRegistrationEnabled(false);
    MultilingualTenantDTO sanitizedTenantDTO = new MultilingualTenantDTO().settings(settings);

    TenantSettings existingTenantSettings =
        TenantSettings.builder()
            .featureDemographicsEnabled(true)
            .featureTopicsEnabled(true)
            .topicsInRegistrationEnabled(true)
            .build();
    TenantEntity existingTenant =
        TenantEntity.builder().settings(convertToJson(existingTenantSettings)).build();
    // when, then
    assertThat(
            tenantFacadeChangeDetectionService.determineChangedSettings(
                sanitizedTenantDTO, existingTenant))
        .isEmpty();
  }

  @Test
  void
      determineChangedSettings_Should_DetectGroupChatV2FeatureChanges_When_InputDTOContainsDifferentSettingsAsEntity() {
    // given
    Settings settings = new Settings().featureGroupChatV2Enabled(false);
    MultilingualTenantDTO sanitizedTenantDTO = new MultilingualTenantDTO().settings(settings);

    TenantSettings existingTenantSettings =
        TenantSettings.builder().featureGroupChatV2Enabled(true).build();
    TenantEntity existingTenant =
        TenantEntity.builder().settings(convertToJson(existingTenantSettings)).build();
    // when, then — the stored split flags were never set, so they follow featureGroupChatV2Enabled
    // (true). Turning group chat off flips their effective value too, so all three are reported.
    assertThat(
            tenantFacadeChangeDetectionService.determineChangedSettings(
                sanitizedTenantDTO, existingTenant))
        .containsExactlyInAnyOrder(
            FEATURE_GROUP_CHAT_V2_ENABLED,
            FEATURE_INTERNAL_GROUP_CHAT_ENABLED,
            FEATURE_SELF_HELP_GROUPS_ENABLED);
  }

  @Test
  void
      determineChangedSettings_Should_DetectFormatFlagChange_When_OmittedFlagFollowsUnchangedGroupChatV2() {
    // #250 regression: an older client omits the split flags and re-sends the unchanged group chat
    // value. The stored explicit internal flag (true) then falls back to featureGroupChatV2Enabled
    // (false), so its effective value changes and must still be reported for the permission check -
    // even though featureGroupChatV2Enabled itself did not change.
    Settings settings = new Settings().featureGroupChatV2Enabled(false);
    MultilingualTenantDTO sanitizedTenantDTO = new MultilingualTenantDTO().settings(settings);

    TenantSettings existingTenantSettings =
        TenantSettings.builder()
            .featureGroupChatV2Enabled(false)
            .featureInternalGroupChatEnabled(true)
            .featureSelfHelpGroupsEnabled(true)
            .build();
    TenantEntity existingTenant =
        TenantEntity.builder().settings(convertToJson(existingTenantSettings)).build();

    assertThat(
            tenantFacadeChangeDetectionService.determineChangedSettings(
                sanitizedTenantDTO, existingTenant))
        .containsExactlyInAnyOrder(
            FEATURE_INTERNAL_GROUP_CHAT_ENABLED, FEATURE_SELF_HELP_GROUPS_ENABLED);
  }

  @Test
  void
      determineChangedSettings_Should_NotDetectFormatFlagChange_When_OmittedFlagMatchesStoredFallback() {
    // Counterpart: the caller omits the split flags and the stored values already follow the
    // unchanged group chat flag, so nothing effectively changes and nothing is reported.
    Settings settings = new Settings().featureGroupChatV2Enabled(true);
    MultilingualTenantDTO sanitizedTenantDTO = new MultilingualTenantDTO().settings(settings);

    TenantSettings existingTenantSettings =
        TenantSettings.builder().featureGroupChatV2Enabled(true).build();
    TenantEntity existingTenant =
        TenantEntity.builder().settings(convertToJson(existingTenantSettings)).build();

    assertThat(
            tenantFacadeChangeDetectionService.determineChangedSettings(
                sanitizedTenantDTO, existingTenant))
        .isEmpty();
  }

  @Test
  void
      determineChangedSettings_Should_DetectFeatureMediaUploadChanges_When_InputDTOContainsDifferentSettingsAsEntity() {
    // given
    Settings settings = new Settings().featureMediaUploadEnabled(false);
    MultilingualTenantDTO sanitizedTenantDTO = new MultilingualTenantDTO().settings(settings);

    TenantSettings existingTenantSettings =
        TenantSettings.builder().featureMediaUploadEnabled(true).build();
    TenantEntity existingTenant =
        TenantEntity.builder().settings(convertToJson(existingTenantSettings)).build();
    // when, then
    assertThat(
            tenantFacadeChangeDetectionService.determineChangedSettings(
                sanitizedTenantDTO, existingTenant))
        .containsOnly(FEATURE_MEDIA_UPLOAD_ENABLED);
  }

  @Test
  void
      determineChangedSettings_Should_DetectFeatureMediaAiScanChanges_When_InputDTOContainsDifferentSettingsAsEntity() {
    // given — AI scan defaults to false, so null vs false must NOT count as a change
    Settings settings = new Settings().featureMediaAiScanEnabled(true);
    MultilingualTenantDTO sanitizedTenantDTO = new MultilingualTenantDTO().settings(settings);

    TenantEntity existingTenant =
        TenantEntity.builder().settings(convertToJson(TenantSettings.builder().build())).build();
    // when, then
    assertThat(
            tenantFacadeChangeDetectionService.determineChangedSettings(
                sanitizedTenantDTO, existingTenant))
        .containsOnly(FEATURE_MEDIA_AI_SCAN_ENABLED);
  }

  @Test
  void
      determineChangedSettings_Should_ReportExactlyOneChange_When_StoredAndInputDifferInOneFieldOnly() {
    // given — stored JSON uses defaults (audioCalls true); input sets only that field to false
    TenantEntity existingTenant = TenantEntity.builder().settings("{}").build();
    MultilingualTenantDTO sanitizedTenantDTO =
        new MultilingualTenantDTO().settings(new Settings().featureAudioCallsEnabled(false));

    // when, then
    assertThat(
            tenantFacadeChangeDetectionService.determineChangedSettings(
                sanitizedTenantDTO, existingTenant))
        .containsOnly(FEATURE_AUDIO_CALLS_ENABLED);
  }

  @Test
  void determineChangedSettings_Should_NotNpe_When_storedJsonLeavesFalseDefaultFieldsAbsent() {
    // Regresses Boolean-null unboxing in isChanged(Boolean, boolean): after boolean→Boolean,
    // absent keys deserialize as null and isFeature*() must not be unboxed before defaults apply.
    TenantEntity existingTenant = TenantEntity.builder().settings("{}").build();
    MultilingualTenantDTO sanitizedTenantDTO = new MultilingualTenantDTO().settings(new Settings());

    assertThatCode(
            () ->
                tenantFacadeChangeDetectionService.determineChangedSettings(
                    sanitizedTenantDTO, existingTenant))
        .doesNotThrowAnyException();

    assertThat(
            tenantFacadeChangeDetectionService.determineChangedSettings(
                sanitizedTenantDTO, existingTenant))
        .isEmpty();
  }

  @Test
  void determineChangedContent_Should_DetectContentChanges_When_ContentChanged() {
    // given
    MultilingualTenantDTO sanitizedTenantDTO = new MultilingualTenantDTO();

    sanitizedTenantDTO.setContent(
        new MultilingualContent()
            .impressum(mapWithGermanValue("impressum"))
            .privacy(mapWithGermanValue("privacy"))
            .termsAndConditions(mapWithGermanValue("termsAndConditions")));

    TenantEntity existingTenant =
        TenantEntity.builder()
            .contentImpressum("{\"de\":\"impressum change\"}")
            .contentPrivacy("{\"de\":\"privacy change\"}")
            .contentTermsAndConditions("{\"de\":\"termsAndConditions change\"}")
            .build();
    // when, then
    assertThat(
            tenantFacadeChangeDetectionService.determineChangedContent(
                sanitizedTenantDTO, existingTenant))
        .containsOnly(
            TenantContent.IMPRESSUM, TenantContent.PRIVACY, TenantContent.TERMS_AND_CONDITIONS);
  }

  @Test
  void
      determineChangedContent_Should_NotDetectAnyContentChange_When_NoContentTextAttributeChanged() {
    // given
    MultilingualTenantDTO sanitizedTenantDTO = new MultilingualTenantDTO();

    sanitizedTenantDTO.setContent(
        new MultilingualContent()
            .impressum(mapWithGermanValue("impressum"))
            .privacy(mapWithGermanValue("privacy"))
            .termsAndConditions(mapWithGermanValue("termsAndConditions")));

    TenantEntity existingTenant =
        TenantEntity.builder()
            .contentImpressum("{\"de\":\"impressum\"}")
            .contentPrivacy("{\"de\":\"privacy\"}")
            .contentTermsAndConditions("{\"de\":\"termsAndConditions\"}")
            .build();
    // when, then
    assertThat(
            tenantFacadeChangeDetectionService.determineChangedContent(
                sanitizedTenantDTO, existingTenant))
        .isEmpty();
  }

  private Map<String, String> mapWithGermanValue(String value) {
    HashMap<String, String> result = Maps.newHashMap();
    result.put("de", value);
    return result;
  }
}
