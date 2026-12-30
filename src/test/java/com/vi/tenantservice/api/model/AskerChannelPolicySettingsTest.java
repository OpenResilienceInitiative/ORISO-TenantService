package com.vi.tenantservice.api.model;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.vi.tenantservice.api.policy.PermissionFeature;
import java.util.Map;
import org.junit.jupiter.api.Test;

class AskerChannelPolicySettingsTest {
  @Test
  void legacySettingsKeepEmailForAsynchronousAdviceButNotLiveChat() {
    var settings = new TenantSettings().applyDefaults();
    Map<String, Object> publicSettings =
        new ObjectMapper().convertValue(settings, new TypeReference<>() {});
    assertThat(publicSettings.get("featureAskerEmailAgencyCounsellingEnabled")).isEqualTo(true);
    assertThat(publicSettings.get("featureAskerEmailLiveChatEnabled")).isEqualTo(false);
    assertThat(publicSettings.get("featureAskerEmailSelfHelpEnabled")).isEqualTo(true);
    assertThat(publicSettings.get("featureAskerBrowserLiveChatEnabled")).isEqualTo(true);
    // ORISO-Frontend#2798: keeping a live-chat guest account is opt-in.
    assertThat(publicSettings.get("featureLiveChatAccountConversionEnabled")).isEqualTo(false);
    assertThat(PermissionFeature.LIVE_CHAT_ACCOUNT_CONVERSION.defaultValue()).isFalse();
  }
}
