package com.vi.tenantservice.api.converter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.vi.tenantservice.api.model.AdminTenantDTO;
import com.vi.tenantservice.api.model.BasicTenantLicensingDTO;
import com.vi.tenantservice.api.model.BooleanPermissionPolicy;
import com.vi.tenantservice.api.model.DataProtectionContactTemplateDTO;
import com.vi.tenantservice.api.model.MultilingualTenantDTO;
import com.vi.tenantservice.api.model.NoAgencyContextDTO;
import com.vi.tenantservice.api.model.PermissionPolicyMode;
import com.vi.tenantservice.api.model.RestrictedTenantDTO;
import com.vi.tenantservice.api.model.Settings;
import com.vi.tenantservice.api.model.SmtpConfig;
import com.vi.tenantservice.api.model.TenantAdminAllowedPermissionToggles;
import com.vi.tenantservice.api.model.TenantAdminControls;
import com.vi.tenantservice.api.model.TenantDTO;
import com.vi.tenantservice.api.model.TenantEntity;
import com.vi.tenantservice.api.model.Theming;
import com.vi.tenantservice.api.service.SmtpPasswordEncryptionService;
import com.vi.tenantservice.api.service.TemplateDescriptionServiceException;
import com.vi.tenantservice.api.service.TemplateRenderer;
import com.vi.tenantservice.api.service.TemplateService;
import com.vi.tenantservice.api.util.MultilingualTenantTestDataBuilder;
import java.time.LocalDateTime;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class TenantConverterTest {

  @InjectMocks TenantConverter tenantConverter;

  @Mock TemplateService templateService;

  @Spy TemplateRenderer templateRenderer = new TemplateRenderer();

  @Mock com.vi.tenantservice.api.service.legal.PlatformLegalTextTokens platformLegalTextTokens;

  // A secret is configured: saving an SMTP password without one is refused (#346), so tests that
  // only need a password to exist run with encryption on.
  @Spy
  SmtpPasswordEncryptionService smtpPasswordEncryptionService =
      new SmtpPasswordEncryptionService("unit-test-secret");

  @Test
  void toEntity_should_convertToEntityAndBackToDTO() {
    // given
    MultilingualTenantDTO tenantDTO =
        new MultilingualTenantTestDataBuilder()
            .tenantDTO()
            .withContent()
            .withTheming()
            .withLicensing()
            .withSettings()
            .build();
    tenantDTO.getSettings().extendedSettings(null);
    // when
    TenantEntity entity = tenantConverter.toEntity(tenantDTO);

    // then
    TenantDTO converted = tenantConverter.toDTO(entity, "de");
    assertThat(converted.getId()).isEqualTo(tenantDTO.getId());
    assertThat(converted.getName()).isEqualTo(tenantDTO.getName());
    assertThat(converted.getSubdomain()).isEqualTo(tenantDTO.getSubdomain());
    assertThat(converted.getLicensing()).isEqualTo(tenantDTO.getLicensing());
    assertCoreSettingsAreConverted(tenantDTO.getSettings(), converted.getSettings());
    assertThat(converted.getTheming()).isEqualTo(asRead(tenantDTO.getTheming()));
    assertThat(converted.getSettings().getIsVideoCallAllowed()).isTrue();
    assertThat(converted.getSettings().getShowAskerProfile()).isTrue();
    assertThat(converted.getSettings().getEmailVisible()).isTrue();
    assertThat(converted.getSettings().getEmailRequired()).isTrue();
    // content comparision is skipped, due to i18n feature, so the structure is different
  }

  @Test
  void toEntity_should_roundTripTheLoginStageEffect() {
    // given
    MultilingualTenantDTO tenantDTO =
        new MultilingualTenantTestDataBuilder()
            .tenantDTO()
            .withTheming()
            .withThemingLoginEffect(Theming.LoginEffectEnum.CRACKS)
            .build();

    // when
    TenantEntity entity = tenantConverter.toEntity(tenantDTO);

    // then — stored as the enum NAME, not an ordinal, and read back unchanged
    assertThat(entity.getThemingLoginEffect()).isEqualTo("CRACKS");
    assertThat(tenantConverter.toDTO(entity, "de").getTheming().getLoginEffect())
        .isEqualTo(Theming.LoginEffectEnum.CRACKS);
  }

  @Test
  void toEntity_should_keepAnUnsetLoginEffectNull() {
    // given — a tenant that never configured an effect
    MultilingualTenantDTO tenantDTO =
        new MultilingualTenantTestDataBuilder().tenantDTO().withTheming().build();

    // when
    TenantEntity entity = tenantConverter.toEntity(tenantDTO);

    // then — the column stays null: a written NONE would be indistinguishable
    // from an administrator having chosen it (same reasoning as the 0027 migration)
    assertThat(entity.getThemingLoginEffect()).isNull();
    // ...but a reader is told NONE. "Never configured" is a storage fact, not an
    // answer to "which effect does this tenant run", and null in the API would
    // force every consumer to invent that mapping for itself.
    assertThat(tenantConverter.toDTO(entity, "de").getTheming().getLoginEffect())
        .isEqualTo(Theming.LoginEffectEnum.NONE);
  }

  @Test
  void toDTO_should_fallBackToNoneForAnUnknownStoredLoginEffect() {
    // given — a value written by a newer version, or a hand-edited row
    MultilingualTenantDTO tenantDTO =
        new MultilingualTenantTestDataBuilder().tenantDTO().withTheming().build();
    TenantEntity entity = tenantConverter.toEntity(tenantDTO);
    entity.setThemingLoginEffect("KALEIDOSCOPE");

    // then — the login screen must never break over decoration
    assertThat(tenantConverter.toDTO(entity, "de").getTheming().getLoginEffect())
        .isEqualTo(Theming.LoginEffectEnum.NONE);
  }

  @Test
  void toEntity_should_roundTripTheAvatarSetsOfBothAudiences() {
    // given — ORISO-Admin#1527: one choice for advice seekers, one for counsellors
    MultilingualTenantDTO tenantDTO =
        new MultilingualTenantTestDataBuilder()
            .tenantDTO()
            .withTheming()
            .withThemingAvatarSets(
                Theming.AvatarSetAskersEnum.GEOMETRY, Theming.AvatarSetCounsellorsEnum.INITIALS)
            .build();

    // when
    TenantEntity entity = tenantConverter.toEntity(tenantDTO);

    // then — stored as the set name and read back unchanged
    assertThat(entity.getThemingAvatarSetAskers()).isEqualTo("geometry");
    assertThat(entity.getThemingAvatarSetCounsellors()).isEqualTo("initials");
    Theming read = tenantConverter.toDTO(entity, "de").getTheming();
    assertThat(read.getAvatarSetAskers()).isEqualTo(Theming.AvatarSetAskersEnum.GEOMETRY);
    assertThat(read.getAvatarSetCounsellors()).isEqualTo(Theming.AvatarSetCounsellorsEnum.INITIALS);
  }

  @Test
  void toEntity_should_keepUnsetAvatarSetsNullSoTheyInheritThePlatformChoice() {
    // given — a Träger that never chose a set
    MultilingualTenantDTO tenantDTO =
        new MultilingualTenantTestDataBuilder().tenantDTO().withTheming().build();

    // when
    TenantEntity entity = tenantConverter.toEntity(tenantDTO);

    // then — null, not "animals": null means "follow the platform", animals is a choice
    assertThat(entity.getThemingAvatarSetAskers()).isNull();
    assertThat(entity.getThemingAvatarSetCounsellors()).isNull();
    Theming read = tenantConverter.toDTO(entity, "de").getTheming();
    assertThat(read.getAvatarSetAskers()).isNull();
    assertThat(read.getAvatarSetCounsellors()).isNull();
  }

  @Test
  void toDTO_should_readAnUnknownStoredAvatarSetAsUnset() {
    // given — a value written by a newer version, or a hand-edited row
    MultilingualTenantDTO tenantDTO =
        new MultilingualTenantTestDataBuilder().tenantDTO().withTheming().build();
    TenantEntity entity = tenantConverter.toEntity(tenantDTO);
    entity.setThemingAvatarSetAskers("dinosaurs");
    entity.setThemingAvatarSetCounsellors("initials-but-wrong");

    // then — unset, so the reader falls back to the platform choice or the animals
    Theming read = tenantConverter.toDTO(entity, "de").getTheming();
    assertThat(read.getAvatarSetAskers()).isNull();
    assertThat(read.getAvatarSetCounsellors()).isNull();
  }

  @Test
  void toEntity_should_roundTripEmailVisibleAndEmailRequired() {
    assertEmailSettingsRoundTrip(true, false);
    assertEmailSettingsRoundTrip(false, true);
  }

  private void assertEmailSettingsRoundTrip(boolean emailVisible, boolean emailRequired) {
    MultilingualTenantDTO tenantDTO =
        new MultilingualTenantTestDataBuilder().tenantDTO().withSettings().build();
    tenantDTO.getSettings().emailVisible(emailVisible).emailRequired(emailRequired);

    TenantEntity entity = tenantConverter.toEntity(tenantDTO);
    TenantDTO converted = tenantConverter.toDTO(entity, "de");

    assertThat(converted.getSettings().getEmailVisible()).isEqualTo(emailVisible);
    assertThat(converted.getSettings().getEmailRequired()).isEqualTo(emailRequired);
  }

  @Test
  void toEntity_should_roundTripAddressAndDescription() {
    // given
    MultilingualTenantDTO tenantDTO = new MultilingualTenantTestDataBuilder().tenantDTO().build();
    tenantDTO.setAddress("Musterstraße 1, 12345 Musterstadt");
    tenantDTO.setDescription("Short description of the tenant.");

    // when
    TenantEntity entity = tenantConverter.toEntity(tenantDTO);

    // then
    assertThat(entity.getAddress()).isEqualTo("Musterstraße 1, 12345 Musterstadt");
    assertThat(entity.getDescription()).isEqualTo("Short description of the tenant.");

    // and entity -> DTO conversions preserve the values
    TenantDTO converted = tenantConverter.toDTO(entity, "de");
    assertThat(converted.getAddress()).isEqualTo("Musterstraße 1, 12345 Musterstadt");
    assertThat(converted.getDescription()).isEqualTo("Short description of the tenant.");

    MultilingualTenantDTO multilingualConverted = tenantConverter.toMultilingualDTO(entity);
    assertThat(multilingualConverted.getAddress()).isEqualTo("Musterstraße 1, 12345 Musterstadt");
    assertThat(multilingualConverted.getDescription())
        .isEqualTo("Short description of the tenant.");

    AdminTenantDTO adminConverted = tenantConverter.toAdminTenantDTO(entity);
    assertThat(adminConverted.getAddress()).isEqualTo("Musterstraße 1, 12345 Musterstadt");
    assertThat(adminConverted.getDescription()).isEqualTo("Short description of the tenant.");
  }

  @Test
  void toEntity_should_preserveServerManagedDpaFieldsOnTenantUpdate() {
    // given
    var activationDate = LocalDateTime.of(2026, 7, 19, 18, 24, 47);
    var targetEntity =
        TenantEntity.builder()
            .id(84L)
            .contentDataProcessingAgreement("{\"de\":\"Published DPA\"}")
            .contentDataProcessingAgreementActivationDate(activationDate)
            .build();
    var tenantDTO = new MultilingualTenantTestDataBuilder().tenantDTO().build();

    // when
    TenantEntity converted = tenantConverter.toEntity(targetEntity, tenantDTO);

    // then
    assertThat(converted.getContentDataProcessingAgreement())
        .isEqualTo("{\"de\":\"Published DPA\"}");
    assertThat(converted.getContentDataProcessingAgreementActivationDate())
        .isEqualTo(activationDate);
  }

  @Test
  void toRestrictedTenantDTO_should_convertAttributesProperly()
      throws TemplateDescriptionServiceException {
    // given
    String privacyText = "<p>${responsible} · ${dataProtectionOfficer}</p>";
    MultilingualTenantDTO tenantDTO =
        new MultilingualTenantTestDataBuilder()
            .tenantDTO()
            .withContent()
            .withTheming()
            .withLicensing()
            .withSettings()
            .build();
    tenantDTO.getSettings().extendedSettings(null);
    tenantDTO.getContent().setPrivacy(Map.of("de", privacyText));

    when(templateService.getMultilingualDataProtectionTemplate())
        .thenReturn(
            Map.of(
                "de",
                new DataProtectionContactTemplateDTO()
                    .noAgencyContext(
                        new NoAgencyContextDTO()
                            .responsibleContact("Organisation")
                            .dataProtectionOfficerContact("Privacy team"))));

    TenantEntity entity = tenantConverter.toEntity(tenantDTO);
    // when
    RestrictedTenantDTO restrictedTenantDTO =
        tenantConverter.toRestrictedTenantDTO(entity, TenantConverter.DE);
    // then
    assertThat(restrictedTenantDTO.getName()).isEqualTo(tenantDTO.getName());
    assertThat(restrictedTenantDTO.getId()).isEqualTo(tenantDTO.getId());
    assertThat(restrictedTenantDTO.getSubdomain()).isEqualTo(tenantDTO.getSubdomain());
    assertThat(restrictedTenantDTO.getTheming()).isEqualTo(asRead(tenantDTO.getTheming()));
    assertContentIsProperlyConverted(tenantDTO, restrictedTenantDTO);
    assertRestrictedPublicSettingsAreConverted(
        tenantDTO.getSettings(), restrictedTenantDTO.getSettings());
    assertThat(restrictedTenantDTO.getContent().getPrivacy()).isEqualTo(privacyText);
    assertThat(restrictedTenantDTO.getContent().getRenderedPrivacy())
        .isEqualTo("<p>Organisation · Privacy team</p>");
  }

  @Test
  void toRestrictedTenantDTO_should_exposeRawLanguageMapsIncludingTranslationMeta()
      throws TemplateDescriptionServiceException {
    // given
    var impressumJson =
        "{\"de\":\"<h2 id=\\\"intro\\\">Impressum</h2>\",\"en\":\"<h2>Imprint</h2>\","
            + "\"en__meta\":\"{\\\"mt\\\":true,\\\"src\\\":\\\"de\\\",\\\"at\\\":\\\"2026-07-04T10:00:00Z\\\"}\"}";
    var privacyJson =
        "{\"de\":\"<p>Datenschutz</p>\",\"en\":\"<p>Privacy</p>\","
            + "\"en__meta\":\"{\\\"mt\\\":true,\\\"src\\\":\\\"de\\\",\\\"at\\\":\\\"2026-07-04T10:00:00Z\\\"}\"}";
    var entity = new TenantEntity();
    entity.setId(5L);
    entity.setName("tenant");
    entity.setContentImpressum(impressumJson);
    entity.setContentPrivacy(privacyJson);
    when(templateService.getMultilingualDataProtectionTemplate()).thenReturn(Map.of());

    // when
    RestrictedTenantDTO restrictedTenantDTO =
        tenantConverter.toRestrictedTenantDTO(entity, TenantConverter.DE);

    // then: resolved fields are unchanged
    assertThat(restrictedTenantDTO.getContent().getImpressum())
        .isEqualTo("<h2 id=\"intro\">Impressum</h2>");
    assertThat(restrictedTenantDTO.getContent().getPrivacy()).isEqualTo("<p>Datenschutz</p>");

    // and: the raw language maps incl. __meta keys are exposed as stored (no processing)
    assertThat(restrictedTenantDTO.getContent().getImpressumLanguages())
        .containsOnly(
            Map.entry("de", "<h2 id=\"intro\">Impressum</h2>"),
            Map.entry("en", "<h2>Imprint</h2>"),
            Map.entry("en__meta", "{\"mt\":true,\"src\":\"de\",\"at\":\"2026-07-04T10:00:00Z\"}"));
    assertThat(restrictedTenantDTO.getContent().getPrivacyLanguages())
        .containsOnly(
            Map.entry("de", "<p>Datenschutz</p>"),
            Map.entry("en", "<p>Privacy</p>"),
            Map.entry("en__meta", "{\"mt\":true,\"src\":\"de\",\"at\":\"2026-07-04T10:00:00Z\"}"));
  }

  @Test
  void toRestrictedTenantDTO_should_redactSensitivePublicSettings() {
    // given
    MultilingualTenantDTO tenantDTO =
        new MultilingualTenantTestDataBuilder()
            .tenantDTO()
            .withContent()
            .withTheming()
            .withLicensing()
            .withSettings()
            .build();
    tenantDTO
        .getSettings()
        .featureToolsOICDToken("secret-oidc-token")
        .smtp(
            new SmtpConfig()
                .enabled(true)
                .host("smtp.example.org")
                .port(587)
                .secure(false)
                .username("smtp-user")
                .password("smtp-pass")
                .from("notifications@example.org"));

    TenantEntity entity = tenantConverter.toEntity(tenantDTO);

    // when
    RestrictedTenantDTO restrictedTenantDTO =
        tenantConverter.toRestrictedTenantDTO(entity, TenantConverter.DE);

    // then
    assertThat(restrictedTenantDTO.getSettings().getFeatureToolsOICDToken()).isNull();
    // ORISO-Frontend#2926: no public reader needs a Träger's own mail server; host, port and
    // sender of it are nobody's business on the unauthenticated endpoint.
    assertThat(restrictedTenantDTO.getSettings().getSmtp()).isNull();
  }

  @Test
  void toRestrictedTenantDTO_should_convertDefaultValuesForSettingsInCaseOfNull() {
    // given
    MultilingualTenantDTO tenantDTO =
        new MultilingualTenantTestDataBuilder()
            .tenantDTO()
            .withContent()
            .withTheming()
            .withLicensing()
            .build();
    TenantEntity entity = tenantConverter.toEntity(tenantDTO);

    // when
    RestrictedTenantDTO restrictedTenantDTO =
        tenantConverter.toRestrictedTenantDTO(entity, TenantConverter.DE);

    // then
    assertThat(restrictedTenantDTO.getName()).isEqualTo(tenantDTO.getName());
    assertThat(restrictedTenantDTO.getId()).isEqualTo(tenantDTO.getId());
    assertThat(restrictedTenantDTO.getSubdomain()).isEqualTo(tenantDTO.getSubdomain());
    assertThat(restrictedTenantDTO.getTheming()).isEqualTo(asRead(tenantDTO.getTheming()));
    assertContentIsProperlyConverted(tenantDTO, restrictedTenantDTO);
    assertThat(restrictedTenantDTO.getContent().getRenderedPrivacy())
        .isEqualTo(getGermanTranslation(tenantDTO.getContent().getPrivacy()));
    // topics are the only settings that are on without stored settings.
    // Decision:
    // https://github.com/OpenResilienceInitiative/ORISO-Frontend/issues/2926#issuecomment-7620392238
    assertThat(restrictedTenantDTO.getSettings())
        .isEqualTo(new Settings().featureTopicsEnabled(true).topicsInRegistrationEnabled(true));
  }

  @Test
  void toDTO_should_preserveAppearancePermissionToggle() {
    // given
    MultilingualTenantDTO tenantDTO =
        new MultilingualTenantTestDataBuilder().tenantDTO().withSettings().build();
    tenantDTO
        .getSettings()
        .tenantAdminControls(
            new TenantAdminControls()
                .allowedPermissionToggles(
                    new TenantAdminAllowedPermissionToggles().appearance(false)));

    // when
    TenantDTO converted = tenantConverter.toDTO(tenantConverter.toEntity(tenantDTO), "de");

    // then
    assertThat(
            converted
                .getSettings()
                .getTenantAdminControls()
                .getAllowedPermissionToggles()
                .getAppearance())
        .isFalse();
  }

  @Test
  void toDTO_should_defaultMissingAppearancePermissionToggleToTrue() {
    // given
    MultilingualTenantDTO tenantDTO =
        new MultilingualTenantTestDataBuilder().tenantDTO().withSettings().build();
    tenantDTO
        .getSettings()
        .tenantAdminControls(
            new TenantAdminControls()
                .allowedPermissionToggles(new TenantAdminAllowedPermissionToggles()));

    // when
    TenantDTO converted = tenantConverter.toDTO(tenantConverter.toEntity(tenantDTO), "de");

    // then
    assertThat(
            converted
                .getSettings()
                .getTenantAdminControls()
                .getAllowedPermissionToggles()
                .getAppearance())
        .isTrue();
  }

  @Test
  void toDTO_should_preserveEnforcedPermissionToggle() {
    // given
    MultilingualTenantDTO tenantDTO =
        new MultilingualTenantTestDataBuilder().tenantDTO().withSettings().build();
    tenantDTO
        .getSettings()
        .tenantAdminControls(
            new TenantAdminControls()
                .enforcedPermissionToggles(
                    new TenantAdminAllowedPermissionToggles().videoCalls(true)));

    // when
    TenantDTO converted = tenantConverter.toDTO(tenantConverter.toEntity(tenantDTO), "de");

    // then
    assertThat(
            converted
                .getSettings()
                .getTenantAdminControls()
                .getEnforcedPermissionToggles()
                .getVideoCalls())
        .isTrue();
  }

  @Test
  void toDTO_should_defaultMissingEnforcedPermissionToggleToFalse() {
    // given - unlike allowed (defaults true), an unset enforced flag means "not enforced" = false
    MultilingualTenantDTO tenantDTO =
        new MultilingualTenantTestDataBuilder().tenantDTO().withSettings().build();
    tenantDTO
        .getSettings()
        .tenantAdminControls(
            new TenantAdminControls()
                .enforcedPermissionToggles(new TenantAdminAllowedPermissionToggles()));

    // when
    TenantDTO converted = tenantConverter.toDTO(tenantConverter.toEntity(tenantDTO), "de");

    // then
    assertThat(
            converted
                .getSettings()
                .getTenantAdminControls()
                .getEnforcedPermissionToggles()
                .getVideoCalls())
        .isFalse();
  }

  @Test
  void toDTO_should_keepEnforcedTogglesNullWhenAbsent() {
    // given - a legacy row / DTO without enforcedPermissionToggles stays null (nothing enforced)
    MultilingualTenantDTO tenantDTO =
        new MultilingualTenantTestDataBuilder().tenantDTO().withSettings().build();
    tenantDTO
        .getSettings()
        .tenantAdminControls(
            new TenantAdminControls()
                .allowedPermissionToggles(new TenantAdminAllowedPermissionToggles()));

    // when
    TenantDTO converted = tenantConverter.toDTO(tenantConverter.toEntity(tenantDTO), "de");

    // then
    assertThat(converted.getSettings().getTenantAdminControls().getEnforcedPermissionToggles())
        .isNull();
  }

  @Test
  void tenantAdminControls_shouldRoundTripTypedPermissionPolicies() {
    TenantAdminControls controls =
        new TenantAdminControls()
            .permissionPolicies(
                Map.of(
                    "featureSupervisionEnabled",
                    new BooleanPermissionPolicy(true, PermissionPolicyMode.ENFORCED),
                    "featureVideoCallsEnabled",
                    new BooleanPermissionPolicy(false, PermissionPolicyMode.SUGGESTED)));

    TenantAdminControls converted =
        tenantConverter.toTenantAdminControls(
            tenantConverter.toTenantAdminControlsSettings(controls));

    assertThat(converted.getPermissionPolicies()).isEqualTo(controls.getPermissionPolicies());
  }

  // ORISO-Frontend#2926: the API keeps emailThemeColor as deprecated for source compatibility;
  // a value an older Admin still sends is neither stored nor returned.
  @Test
  void retiredEmailThemeColor_should_beNeitherStoredNorReturned() {
    MultilingualTenantDTO tenantDTO =
        new MultilingualTenantTestDataBuilder()
            .tenantDTO()
            .withContent()
            .withTheming()
            .withLicensing()
            .withSettings()
            .build();
    tenantDTO
        .getSettings()
        .smtp(new SmtpConfig().enabled(true).host("smtp.example.org").emailThemeColor("#0f3b8f"));

    TenantEntity entity = tenantConverter.toEntity(tenantDTO);

    assertThat(entity.getSettings()).doesNotContain("emailThemeColor");
    assertThat(tenantConverter.toDTO(entity, TenantConverter.DE).getSettings().getSmtp())
        .satisfies(
            smtp -> {
              assertThat(smtp.getHost()).isEqualTo("smtp.example.org");
              assertThat(smtp.getEmailThemeColor()).isNull();
            });
  }

  @Test
  void toDTO_should_neverExposeSmtpPassword_butReportPasswordSet() {
    // given
    MultilingualTenantDTO tenantDTO =
        new MultilingualTenantTestDataBuilder().tenantDTO().withSettings().build();
    tenantDTO
        .getSettings()
        .featureToolsOICDToken("secret-oidc-token")
        .smtp(
            new SmtpConfig()
                .enabled(true)
                .host("smtp.example.org")
                .port(587)
                .secure(false)
                .username("smtp-user")
                .password("smtp-pass")
                .from("notifications@example.org"));

    // when
    TenantDTO converted = tenantConverter.toDTO(tenantConverter.toEntity(tenantDTO), "de");

    // then
    assertThat(converted.getSettings().getFeatureToolsOICDToken()).isEqualTo("secret-oidc-token");
    assertThat(converted.getSettings().getSmtp()).isNotNull();
    assertThat(converted.getSettings().getSmtp().getUsername()).isEqualTo("smtp-user");
    assertThat(converted.getSettings().getSmtp().getPassword()).isNull();
    assertThat(converted.getSettings().getSmtp().getPasswordSet()).isTrue();
  }

  @Test
  void smtpModeRoundTripsAndIsAbsentFromPublicTenant() {
    for (Settings.SmtpModeEnum mode : Settings.SmtpModeEnum.values()) {
      MultilingualTenantDTO tenantDTO =
          new MultilingualTenantTestDataBuilder().tenantDTO().withSettings().build();
      tenantDTO.getSettings().smtpMode(mode);

      TenantEntity entity = tenantConverter.toEntity(tenantDTO);

      assertThat(tenantConverter.toDTO(entity, "de").getSettings().getSmtpMode()).isEqualTo(mode);
      assertThat(tenantConverter.toRestrictedTenantDTO(entity, "de").getSettings().getSmtpMode())
          .isNull();
    }
  }

  @Test
  void toDTO_should_returnNoSmtpMode_When_storedSettingsHaveNone() {
    MultilingualTenantDTO tenantDTO =
        new MultilingualTenantTestDataBuilder().tenantDTO().withSettings().build();
    tenantDTO.getSettings().smtpMode(null);

    TenantEntity entity = tenantConverter.toEntity(tenantDTO);

    assertThat(tenantConverter.toDTO(entity, "de").getSettings().getSmtpMode()).isNull();
  }

  @Test
  void toDTO_should_reportPasswordSetFalse_When_noSmtpPasswordStored() {
    // given
    MultilingualTenantDTO tenantDTO =
        new MultilingualTenantTestDataBuilder().tenantDTO().withSettings().build();
    tenantDTO.getSettings().smtp(new SmtpConfig().enabled(true).host("smtp.example.org"));

    // when
    TenantDTO converted = tenantConverter.toDTO(tenantConverter.toEntity(tenantDTO), "de");

    // then
    assertThat(converted.getSettings().getSmtp().getPassword()).isNull();
    assertThat(converted.getSettings().getSmtp().getPasswordSet()).isFalse();
  }

  @Test
  void toEntity_should_encryptSmtpPassword_When_encryptionConfigured() {
    // given
    var encryptionService = new SmtpPasswordEncryptionService("unit-test-secret");
    var encryptingConverter =
        new TenantConverter(
            templateService, templateRenderer, encryptionService, platformLegalTextTokens);
    MultilingualTenantDTO tenantDTO =
        new MultilingualTenantTestDataBuilder().tenantDTO().withSettings().build();
    tenantDTO.getSettings().smtp(new SmtpConfig().enabled(true).password("plain-secret"));

    // when
    TenantEntity entity = encryptingConverter.toEntity(tenantDTO);

    // then
    assertThat(entity.getSettings()).doesNotContain("plain-secret").contains("ENC:");
  }

  /** #346: without a secret the password used to be stored in plain text, silently. */
  @Test
  void toEntity_should_refuseSmtpPassword_When_encryptionIsNotConfigured() {
    // given
    var converterWithoutSecret = converterWithoutSecret();
    MultilingualTenantDTO tenantDTO =
        new MultilingualTenantTestDataBuilder().tenantDTO().withSettings().build();
    tenantDTO.getSettings().smtp(new SmtpConfig().enabled(true).password("plain-secret"));

    // when / then
    org.assertj.core.api.Assertions.assertThatThrownBy(
            () -> converterWithoutSecret.toEntity(tenantDTO))
        .isInstanceOfSatisfying(
            com.vi.tenantservice.api.exception.TenantValidationException.class,
            e ->
                assertThat(e.getStatusExceptionReason())
                    .isEqualTo(
                        com.vi.tenantservice.api.exception.httpresponse.HttpStatusExceptionReason
                            .SMTP_PASSWORD_ENCRYPTION_NOT_CONFIGURED));
  }

  /**
   * Saving other SMTP settings without touching the password must keep working without a secret.
   */
  @Test
  void toEntity_should_acceptSmtpSettings_When_noPasswordIsSupplied_andNoSecretIsConfigured() {
    MultilingualTenantDTO tenantDTO =
        new MultilingualTenantTestDataBuilder().tenantDTO().withSettings().build();
    tenantDTO.getSettings().smtp(new SmtpConfig().enabled(true).host("smtp.example.org"));

    assertThat(converterWithoutSecret().toEntity(tenantDTO).getSettings())
        .contains("smtp.example.org");
  }

  /** "Unchanged" passwords need no encryption, so they must not be refused without a secret. */
  @ParameterizedTest
  @ValueSource(strings = {"", "   ", "********"})
  void toEntity_should_acceptBlankOrMaskedSmtpPassword_When_noSecretIsConfigured(String password) {
    MultilingualTenantDTO tenantDTO =
        new MultilingualTenantTestDataBuilder().tenantDTO().withSettings().build();
    tenantDTO
        .getSettings()
        .smtp(new SmtpConfig().enabled(true).host("smtp.example.org").password(password));

    var settings = converterWithoutSecret().toEntity(tenantDTO).getSettings();

    assertThat(settings).contains("smtp.example.org").doesNotContain("********");
  }

  private TenantConverter converterWithoutSecret() {
    return new TenantConverter(
        templateService,
        templateRenderer,
        new SmtpPasswordEncryptionService(""),
        platformLegalTextTokens);
  }

  @Test
  void toEntity_should_normalizeBlankOrMaskedSmtpPasswordToNull() {
    // given
    MultilingualTenantDTO tenantDTO =
        new MultilingualTenantTestDataBuilder().tenantDTO().withSettings().build();
    tenantDTO.getSettings().smtp(new SmtpConfig().enabled(true).password("********"));

    // when
    TenantEntity entity = tenantConverter.toEntity(tenantDTO);

    // then
    assertThat(entity.getSettings()).doesNotContain("********");
  }

  private static void assertContentIsProperlyConverted(
      MultilingualTenantDTO tenantDTO, RestrictedTenantDTO restrictedTenantDTO) {
    assertThat(restrictedTenantDTO.getContent().getClaim())
        .isEqualTo(getGermanTranslation(tenantDTO.getContent().getClaim()));
    assertThat(restrictedTenantDTO.getContent().getPrivacy())
        .isEqualTo(getGermanTranslation(tenantDTO.getContent().getPrivacy()));
    assertThat(restrictedTenantDTO.getContent().getTermsAndConditions())
        .isEqualTo(getGermanTranslation(tenantDTO.getContent().getTermsAndConditions()));
    assertThat(restrictedTenantDTO.getContent().getImpressum())
        .isEqualTo(getGermanTranslation(tenantDTO.getContent().getImpressum()));
  }

  private static void assertCoreSettingsAreConverted(Settings expected, Settings actual) {
    assertThat(actual.getFeatureStatisticsEnabled())
        .isEqualTo(expected.getFeatureStatisticsEnabled());
    assertThat(actual.getFeatureTopicsEnabled()).isEqualTo(expected.getFeatureTopicsEnabled());
    assertThat(actual.getTopicsInRegistrationEnabled())
        .isEqualTo(expected.getTopicsInRegistrationEnabled());
    assertThat(actual.getFeatureDemographicsEnabled())
        .isEqualTo(expected.getFeatureDemographicsEnabled());
    assertThat(actual.getFeatureAppointmentsEnabled())
        .isEqualTo(expected.getFeatureAppointmentsEnabled());
    assertThat(actual.getFeatureGroupChatV2Enabled())
        .isEqualTo(expected.getFeatureGroupChatV2Enabled());
    assertThat(actual.getFeatureTeamDiscussionEnabled())
        .isEqualTo(expected.getFeatureTeamDiscussionEnabled());
    assertThat(actual.getFeatureToolsEnabled()).isEqualTo(expected.getFeatureToolsEnabled());
    assertThat(actual.getFeatureMediaUploadEnabled())
        .isEqualTo(expected.getFeatureMediaUploadEnabled());
    assertThat(actual.getFeatureMediaUploadAnonymousChatsEnabled())
        .isEqualTo(expected.getFeatureMediaUploadAnonymousChatsEnabled());
    assertThat(actual.getFeatureMediaInlineDisplayEnabled())
        .isEqualTo(expected.getFeatureMediaInlineDisplayEnabled());
    assertThat(actual.getFeatureMediaAiScanEnabled())
        .isEqualTo(expected.getFeatureMediaAiScanEnabled());
    assertThat(actual.getFeatureToolsOICDToken()).isEqualTo(expected.getFeatureToolsOICDToken());
    assertThat(actual.getActiveLanguages()).isEqualTo(expected.getActiveLanguages());
    assertThat(actual.getShowAskerProfile()).isEqualTo(expected.getShowAskerProfile());
    assertThat(actual.getIsVideoCallAllowed()).isEqualTo(expected.getIsVideoCallAllowed());
    assertThat(actual.getEmailVisible()).isEqualTo(expected.getEmailVisible());
    assertThat(actual.getEmailRequired()).isEqualTo(expected.getEmailRequired());
    assertThat(actual.getFeatureCentralDataProtectionTemplateEnabled())
        .isEqualTo(expected.getFeatureCentralDataProtectionTemplateEnabled());
    assertThat(actual.getTenantAdminControls()).isEqualTo(expected.getTenantAdminControls());
  }

  private static void assertRestrictedPublicSettingsAreConverted(
      Settings expected, Settings actual) {
    assertThat(actual.getFeatureStatisticsEnabled())
        .isEqualTo(expected.getFeatureStatisticsEnabled());
    assertThat(actual.getFeatureTopicsEnabled()).isEqualTo(expected.getFeatureTopicsEnabled());
    assertThat(actual.getTopicsInRegistrationEnabled())
        .isEqualTo(expected.getTopicsInRegistrationEnabled());
    assertThat(actual.getFeatureDemographicsEnabled())
        .isEqualTo(expected.getFeatureDemographicsEnabled());
    assertThat(actual.getFeatureAppointmentsEnabled())
        .isEqualTo(expected.getFeatureAppointmentsEnabled());
    assertThat(actual.getFeatureGroupChatV2Enabled())
        .isEqualTo(expected.getFeatureGroupChatV2Enabled());
    assertThat(actual.getFeatureTeamDiscussionEnabled())
        .isEqualTo(expected.getFeatureTeamDiscussionEnabled());
    assertThat(actual.getFeatureToolsEnabled()).isEqualTo(expected.getFeatureToolsEnabled());
    assertThat(actual.getFeatureMediaUploadEnabled())
        .isEqualTo(expected.getFeatureMediaUploadEnabled());
    assertThat(actual.getFeatureMediaUploadAnonymousChatsEnabled())
        .isEqualTo(expected.getFeatureMediaUploadAnonymousChatsEnabled());
    assertThat(actual.getFeatureMediaInlineDisplayEnabled())
        .isEqualTo(expected.getFeatureMediaInlineDisplayEnabled());
    assertThat(actual.getFeatureMediaAiScanEnabled())
        .isEqualTo(expected.getFeatureMediaAiScanEnabled());
    assertThat(actual.getActiveLanguages()).isEqualTo(expected.getActiveLanguages());
    assertThat(actual.getShowAskerProfile()).isEqualTo(expected.getShowAskerProfile());
    assertThat(actual.getIsVideoCallAllowed()).isEqualTo(expected.getIsVideoCallAllowed());
    assertThat(actual.getEmailVisible()).isEqualTo(expected.getEmailVisible());
    assertThat(actual.getEmailRequired()).isEqualTo(expected.getEmailRequired());
    assertThat(actual.getFeatureCentralDataProtectionTemplateEnabled())
        .isEqualTo(expected.getFeatureCentralDataProtectionTemplateEnabled());
    assertThat(actual.getTenantAdminControls()).isEqualTo(expected.getTenantAdminControls());
    assertThat(actual.getFeatureToolsOICDToken()).isNull();
    if (expected.getSmtp() == null) {
      assertThat(actual.getSmtp()).isNull();
      return;
    }

    assertThat(actual.getSmtp()).isNotNull();
    assertThat(actual.getSmtp().getEnabled()).isEqualTo(expected.getSmtp().getEnabled());
    assertThat(actual.getSmtp().getHost()).isEqualTo(expected.getSmtp().getHost());
    assertThat(actual.getSmtp().getPort()).isEqualTo(expected.getSmtp().getPort());
    assertThat(actual.getSmtp().getSecure()).isEqualTo(expected.getSmtp().getSecure());
    assertThat(actual.getSmtp().getFrom()).isEqualTo(expected.getSmtp().getFrom());
    assertThat(actual.getSmtp().getUsername()).isNull();
    assertThat(actual.getSmtp().getPassword()).isNull();
  }

  private static String getGermanTranslation(Map<String, String> translations) {
    return translations.get("de");
  }

  // Topics and the registration topic filter are always on.

  // Decision:
  // https://github.com/OpenResilienceInitiative/ORISO-Frontend/issues/2926#issuecomment-7620392238
  @ParameterizedTest
  @ValueSource(
      strings = {
        "{}",
        "{\"featureTopicsEnabled\":false,\"topicsInRegistrationEnabled\":false}",
        "{\"featureTopicsEnabled\":null,\"topicsInRegistrationEnabled\":null}"
      })
  void everyTenantResponse_should_reportTopicsOn_whateverIsStored(String storedSettings) {
    TenantEntity entity =
        TenantEntity.builder().id(1L).name("t").subdomain("t").settings(storedSettings).build();

    assertTopicsOn(tenantConverter.toDTO(entity, "de").getSettings());
    assertTopicsOn(tenantConverter.toMultilingualDTO(entity).getSettings());
    assertTopicsOn(tenantConverter.toRestrictedTenantDTO(entity, TenantConverter.DE).getSettings());
  }

  @Test
  void everyTenantResponse_should_reportTopicsOn_whenNoSettingsAreStored() {
    TenantEntity entity = TenantEntity.builder().id(1L).name("t").subdomain("t").build();

    assertTopicsOn(tenantConverter.toDTO(entity, "de").getSettings());
    assertTopicsOn(tenantConverter.toMultilingualDTO(entity).getSettings());
    assertTopicsOn(tenantConverter.toRestrictedTenantDTO(entity, TenantConverter.DE).getSettings());
  }

  @Test
  void toEntity_should_ignoreAWriteThatSwitchesTopicsOff() {
    MultilingualTenantDTO tenantDTO =
        new MultilingualTenantTestDataBuilder().tenantDTO().withSettings().build();
    tenantDTO.getSettings().featureTopicsEnabled(false).topicsInRegistrationEnabled(false);

    TenantEntity entity = tenantConverter.toEntity(tenantDTO);

    assertThat(entity.getSettings())
        .contains("\"featureTopicsEnabled\":true")
        .contains("\"topicsInRegistrationEnabled\":true");
    assertTopicsOn(tenantConverter.toDTO(entity, "de").getSettings());
  }

  private static void assertTopicsOn(Settings settings) {
    assertThat(settings.getFeatureTopicsEnabled()).isTrue();
    assertThat(settings.getTopicsInRegistrationEnabled()).isTrue();
  }

  @Test
  void toDTO_should_applyPerFieldDefaults_When_storedSettingsJsonIsEmpty() {
    // given — all keys absent from stored JSON
    TenantEntity entity = TenantEntity.builder().settings("{}").build();

    // when
    Settings settings = tenantConverter.toDTO(entity, "de").getSettings();

    // then — false-default fields (sample of 3)
    assertThat(settings.getFeatureDemographicsEnabled()).isFalse();
    assertThat(settings.getFeatureStatisticsEnabled()).isFalse();
    assertThat(settings.getFeatureToolsEnabled()).isFalse();
    assertThat(settings.getEmailVisible()).isFalse();
    assertThat(settings.getEmailRequired()).isFalse();
    // then — true-default fields (sample of 3)
    assertThat(settings.getFeatureAudioCallsEnabled()).isTrue();
    assertThat(settings.getFeatureAnonymousChatEnabled()).isTrue();
    assertThat(settings.getFeatureCallsEnabled()).isTrue();
  }

  @Test
  void toDTO_should_respectExplicitFalse_When_trueDefaultFieldIsSetToFalseInJson() {
    // given — one true-default field explicitly false; all other keys absent
    TenantEntity entity =
        TenantEntity.builder().settings("{\"featureAudioCallsEnabled\":false}").build();

    // when
    Settings settings = tenantConverter.toDTO(entity, "de").getSettings();

    // then
    assertThat(settings.getFeatureAudioCallsEnabled()).isFalse();
    assertThat(settings.getFeatureDemographicsEnabled()).isFalse();
    assertThat(settings.getFeatureAnonymousChatEnabled()).isTrue();
    assertThat(settings.getFeatureStatisticsEnabled()).isFalse();
  }

  @Test
  void toDTO_should_defaultInternalGroupChannelsToTrue_When_storedSettingsJsonIsEmpty() {
    // given — FE#1725: legacy tenant without the counsellor channel keys
    TenantEntity entity = TenantEntity.builder().settings("{}").build();

    // when
    Settings settings = tenantConverter.toDTO(entity, "de").getSettings();

    // then
    assertThat(settings.getFeatureConsultantEmailInternalGroupEnabled()).isTrue();
    assertThat(settings.getFeatureConsultantBrowserInternalGroupEnabled()).isTrue();
  }

  @Test
  void toEntity_should_roundTripExplicitFalseForInternalGroupChannels() {
    // given
    MultilingualTenantDTO tenantDTO =
        new MultilingualTenantTestDataBuilder().tenantDTO().withSettings().build();
    tenantDTO
        .getSettings()
        .featureConsultantEmailInternalGroupEnabled(false)
        .featureConsultantBrowserInternalGroupEnabled(false);

    // when
    Settings settings =
        tenantConverter.toDTO(tenantConverter.toEntity(tenantDTO), "de").getSettings();

    // then
    assertThat(settings.getFeatureConsultantEmailInternalGroupEnabled()).isFalse();
    assertThat(settings.getFeatureConsultantBrowserInternalGroupEnabled()).isFalse();
  }

  @Test
  void toDTO_should_notCrossContaminate_When_jsonContainsMisspelledFieldName() {
    // given — typo must not satisfy .contains() for the correctly-spelled key
    TenantEntity entity =
        TenantEntity.builder().settings("{\"featureAudioCalls_Enabled\":false}").build();

    // when
    Settings settings = tenantConverter.toDTO(entity, "de").getSettings();

    // then — correctly-spelled field keeps its true default; typo is ignored
    assertThat(settings.getFeatureAudioCallsEnabled()).isTrue();
    assertThat(settings.getFeatureDemographicsEnabled()).isFalse();
  }

  @Test
  void toBasicLicensingTenantDTO_should_convertAttributesProperly() {
    // given
    MultilingualTenantDTO tenantDTO =
        new MultilingualTenantTestDataBuilder()
            .tenantDTO()
            .withContent()
            .withTheming()
            .withLicensing()
            .build();
    TenantEntity entity = tenantConverter.toEntity(tenantDTO);

    // when
    BasicTenantLicensingDTO basicTenantLicensingDTO =
        tenantConverter.toBasicLicensingTenantDTO(entity);

    // then
    assertThat(basicTenantLicensingDTO.getId()).isEqualTo(tenantDTO.getId());
    assertThat(basicTenantLicensingDTO.getCreateDate()).isEqualTo(tenantDTO.getCreateDate());
    assertThat(basicTenantLicensingDTO.getUpdateDate()).isEqualTo(tenantDTO.getUpdateDate());
    assertThat(basicTenantLicensingDTO.getName()).isEqualTo(tenantDTO.getName());
    assertThat(basicTenantLicensingDTO.getSubdomain()).isEqualTo(tenantDTO.getSubdomain());
    assertThat(basicTenantLicensingDTO.getLicensing()).isEqualTo(tenantDTO.getLicensing());
  }

  /** The tenant list shows a Träger in deletion as such (ORISO-Admin#1525). */
  @Test
  void toBasicLicensingTenantDTO_should_carryTheDeleteDate_onlyWhileTheTraegerIsBeingDeleted() {
    TenantEntity entity =
        tenantConverter.toEntity(new MultilingualTenantTestDataBuilder().tenantDTO().build());

    assertThat(tenantConverter.toBasicLicensingTenantDTO(entity).getDeleteDate()).isNull();

    entity.setDeleteDate(java.time.LocalDateTime.of(2026, 11, 24, 9, 30));
    assertThat(tenantConverter.toBasicLicensingTenantDTO(entity).getDeleteDate())
        .isEqualTo("2026-11-24T09:30");
  }

  /**
   * The theming a reader gets back for a given input theming.
   *
   * <p>Only one field is not an identity on the round trip: an unconfigured login effect is stored
   * as NULL but read as NONE, so "never configured" stays a storage fact while the API always
   * answers with an effect. Normalising here keeps these assertions about everything else.
   */
  private Theming asRead(Theming written) {
    if (written == null || written.getLoginEffect() != null) {
      return written;
    }
    return written.loginEffect(Theming.LoginEffectEnum.NONE);
  }

  // --- Träger DPO (ORISO-Admin#1067)

  @Test
  void dataProtectionOfficer_Should_roundTripThroughTheEntity_And_dropBlankFields() {
    var dto = new MultilingualTenantTestDataBuilder().tenantDTO().withSettings().build();
    dto.setDataProtectionOfficer(
        new com.vi.tenantservice.api.model.TenantDataProtectionOfficerDTO()
            .nameAndLegalForm(" Dr. Maria Muster ")
            .email("datenschutz@example.org")
            .street(" "));

    var entity = tenantConverter.toEntity(dto);
    var back = tenantConverter.toMultilingualDTO(entity).getDataProtectionOfficer();

    assertThat(back.getNameAndLegalForm()).isEqualTo("Dr. Maria Muster");
    assertThat(back.getEmail()).isEqualTo("datenschutz@example.org");
    assertThat(back.getStreet()).isNull();
    assertThat(tenantConverter.toRestrictedTenantDTO(entity, "de").getDataProtectionOfficer())
        .isEqualTo(back);
  }

  @Test
  void dataProtectionOfficer_Should_keepStoredValue_When_absent_And_clear_When_allBlank() {
    var stored =
        TenantEntity.builder()
            .dataProtectionOfficer("{\"nameAndLegalForm\":\"Dr. Maria Muster\"}")
            .build();
    var withoutDpo = new MultilingualTenantTestDataBuilder().tenantDTO().withSettings().build();

    tenantConverter.toEntity(stored, withoutDpo);
    assertThat(stored.getDataProtectionOfficer()).contains("Dr. Maria Muster");

    withoutDpo.setDataProtectionOfficer(
        new com.vi.tenantservice.api.model.TenantDataProtectionOfficerDTO().nameAndLegalForm(" "));
    tenantConverter.toEntity(stored, withoutDpo);
    assertThat(stored.getDataProtectionOfficer()).isNull();
  }

  @Test
  void dataProtectionOfficer_Should_readAsNotEntered_When_storedJsonIsDamaged() {
    var stored = TenantEntity.builder().dataProtectionOfficer("{not json").build();
    assertThat(tenantConverter.toMultilingualDTO(stored).getDataProtectionOfficer()).isNull();
  }

  @Test
  void toEntity_withExistingEntity_Should_keepErstantwortWhenDtoHasNone() {
    // given
    TenantEntity existing = new TenantEntity();
    existing.setContentErstantwortClosing("{\"de\":\"<p>x</p>\"}");
    existing.setErstantwortResponseDeadlineDays(5);
    MultilingualTenantDTO dto = new MultilingualTenantDTO();
    dto.setContent(new com.vi.tenantservice.api.model.MultilingualContent());

    // when
    TenantEntity result = tenantConverter.toEntity(existing, dto);

    // then
    assertThat(result.getContentErstantwortClosing()).isEqualTo("{\"de\":\"<p>x</p>\"}");
    assertThat(result.getErstantwortResponseDeadlineDays()).isEqualTo(5);
  }

  @Test
  void toEntity_withExistingEntity_Should_replaceErstantwortWhenDtoHasValues() {
    // given
    TenantEntity existing = new TenantEntity();
    existing.setContentErstantwortClosing("{\"de\":\"old\"}");
    existing.setErstantwortResponseDeadlineDays(5);
    MultilingualTenantDTO dto = new MultilingualTenantDTO();
    dto.setContent(new com.vi.tenantservice.api.model.MultilingualContent());
    dto.getContent().setErstantwortClosing(java.util.Map.of("de", "new"));
    dto.getContent().setErstantwortResponseDeadlineDays(7);

    // when
    TenantEntity result = tenantConverter.toEntity(existing, dto);

    // then
    assertThat(result.getContentErstantwortClosing()).isEqualTo("{\"de\":\"new\"}");
    assertThat(result.getErstantwortResponseDeadlineDays()).isEqualTo(7);
  }

  private MultilingualTenantDTO dtoWithContent() {
    MultilingualTenantDTO dto = new MultilingualTenantDTO();
    dto.setContent(new com.vi.tenantservice.api.model.MultilingualContent());
    return dto;
  }

  @Test
  void toEntity_withExistingEntity_Should_removeOnlyTheLanguageWithBlankValue() {
    // given
    TenantEntity existing = new TenantEntity();
    existing.setContentErstantwortClosing("{\"de\":\"a\",\"en\":\"b\"}");
    MultilingualTenantDTO dto = dtoWithContent();
    dto.getContent().setErstantwortClosing(Map.of("de", "", "en", "b"));

    // when
    TenantEntity result = tenantConverter.toEntity(existing, dto);

    // then
    assertThat(result.getContentErstantwortClosing()).isEqualTo("{\"en\":\"b\"}");
  }

  @Test
  void toEntity_withExistingEntity_Should_storeEmptyObjectWhenEveryLanguageIsBlank() {
    // given
    TenantEntity existing = new TenantEntity();
    existing.setContentErstantwortClosing("{\"de\":\"a\",\"en\":\"b\"}");
    MultilingualTenantDTO dto = dtoWithContent();
    dto.getContent().setErstantwortClosing(Map.of("de", "", "en", "  "));

    // when
    TenantEntity result = tenantConverter.toEntity(existing, dto);

    // then
    assertThat(result.getContentErstantwortClosing()).isEqualTo("{}");
  }

  @Test
  void toEntity_withExistingEntity_Should_keepStoredTextWhenMapIsEmpty() {
    // given
    TenantEntity existing = new TenantEntity();
    existing.setContentErstantwortClosing("{\"de\":\"a\"}");
    MultilingualTenantDTO dto = dtoWithContent();
    dto.getContent().setErstantwortClosing(Map.of());

    // when
    TenantEntity result = tenantConverter.toEntity(existing, dto);

    // then
    assertThat(result.getContentErstantwortClosing()).isEqualTo("{\"de\":\"a\"}");
  }

  @Test
  void toEntity_withExistingEntity_Should_dropMetaOfClearedLanguageButKeepNewMeta() {
    // given
    String meta = "{\"mt\":true,\"src\":\"de\",\"at\":\"2026-10-14T10:00:00Z\"}";
    TenantEntity existing = new TenantEntity();
    existing.setContentErstantwortClosing("{\"de\":\"a\",\"en\":\"b\",\"en__meta\":\"old\"}");
    MultilingualTenantDTO dto = dtoWithContent();
    dto.getContent()
        .setErstantwortClosing(
            Map.of("de", "a", "en", "", "en__meta", "", "fr", "c", "fr__meta", meta));

    // when
    TenantEntity result = tenantConverter.toEntity(existing, dto);

    // then
    assertThat(result.getContentErstantwortClosing())
        .doesNotContain("en__meta")
        .doesNotContain("\"en\"")
        .contains("fr__meta");
  }

  @Test
  void toEntity_withExistingEntity_Should_clearDeadlineWhenZero() {
    // given
    TenantEntity existing = new TenantEntity();
    existing.setErstantwortResponseDeadlineDays(5);
    MultilingualTenantDTO dto = dtoWithContent();
    dto.getContent().setErstantwortResponseDeadlineDays(0);

    // when
    TenantEntity result = tenantConverter.toEntity(existing, dto);

    // then
    assertThat(result.getErstantwortResponseDeadlineDays()).isNull();
  }

  @Test
  void toEntity_withExistingEntity_Should_keepStoredDeadlineWhenDtoDeadlineIsNull() {
    // given
    TenantEntity existing = new TenantEntity();
    existing.setErstantwortResponseDeadlineDays(5);
    MultilingualTenantDTO dto = new MultilingualTenantDTO();
    dto.setContent(new com.vi.tenantservice.api.model.MultilingualContent());
    dto.getContent().setErstantwortGreeting(java.util.Map.of("de", "hi"));

    // when
    TenantEntity result = tenantConverter.toEntity(existing, dto);

    // then
    assertThat(result.getErstantwortResponseDeadlineDays()).isEqualTo(5);
    assertThat(result.getContentErstantwortGreeting()).isEqualTo("{\"de\":\"hi\"}");
  }

  @Test
  void toEntity_withExistingEntity_Should_dropNonBlankMetaOfClearedLanguage() {
    // given
    String meta = "{\"mt\":true,\"src\":\"de\",\"at\":\"2026-10-14T10:00:00Z\"}";
    TenantEntity existing = new TenantEntity();
    existing.setContentErstantwortClosing("{\"de\":\"a\",\"en\":\"b\",\"en__meta\":\"old\"}");
    MultilingualTenantDTO dto = dtoWithContent();
    dto.getContent()
        .setErstantwortClosing(Map.of("de", "a", "en", "", "en__meta", meta, "de__meta", meta));

    // when
    TenantEntity result = tenantConverter.toEntity(existing, dto);

    // then
    assertThat(result.getContentErstantwortClosing())
        .doesNotContain("en__meta")
        .doesNotContain("\"en\"")
        .contains("de__meta");
  }

  @Test
  void toEntity_forCreate_Should_storeNullDeadlineWhenZero() {
    // given
    MultilingualTenantDTO dto = dtoWithContent();
    dto.getContent().setErstantwortResponseDeadlineDays(0);

    // when
    TenantEntity result = tenantConverter.toEntity(dto);

    // then
    assertThat(result.getErstantwortResponseDeadlineDays()).isNull();
  }

  @Test
  void toEntity_forCreate_Should_keepPositiveDeadline() {
    // given
    MultilingualTenantDTO dto = dtoWithContent();
    dto.getContent().setErstantwortResponseDeadlineDays(4);

    // when
    TenantEntity result = tenantConverter.toEntity(dto);

    // then
    assertThat(result.getErstantwortResponseDeadlineDays()).isEqualTo(4);
  }

  @Test
  void roundTripsMixedCollectionPreferencesWhenTheAccountMasterIsOff() {
    var mapper = new com.fasterxml.jackson.databind.ObjectMapper();
    var settings =
        mapper.convertValue(
            Map.of(
                "featureAskerEmailEnabled", false,
                "featureAskerEmailCollectionAgencyCounsellingEnabled", false,
                "featureDisplayNameEditableLiveChatEnabled", true,
                "featureAskerEmailCollectionSelfHelpEnabled", false),
            Settings.class);
    var input = new MultilingualTenantTestDataBuilder().tenantDTO().withTheming().build();
    input.setSettings(settings);
    var entity = tenantConverter.toEntity(input);
    var converted = tenantConverter.toDTO(entity, "de");
    var json = mapper.valueToTree(converted.getSettings());
    assertThat(json.path("featureAskerEmailEnabled").asBoolean()).isFalse();
    assertThat(json.has("featureAskerEmailCollectionAgencyCounsellingEnabled")).isTrue();
    assertThat(json.path("featureAskerEmailCollectionAgencyCounsellingEnabled").asBoolean())
        .isFalse();
    assertThat(json.path("featureDisplayNameEditableLiveChatEnabled").asBoolean()).isTrue();
    assertThat(json.has("featureAskerEmailCollectionSelfHelpEnabled")).isTrue();
    assertThat(json.path("featureAskerEmailCollectionSelfHelpEnabled").asBoolean()).isFalse();
  }
}
