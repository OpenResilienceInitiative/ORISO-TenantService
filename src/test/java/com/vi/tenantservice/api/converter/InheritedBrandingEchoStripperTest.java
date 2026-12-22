package com.vi.tenantservice.api.converter;

import static org.assertj.core.api.Assertions.assertThat;

import com.vi.tenantservice.api.model.TenantEntity;
import com.vi.tenantservice.api.model.Theming;
import org.junit.jupiter.api.Test;

class InheritedBrandingEchoStripperTest {

  private final InheritedBrandingEchoStripper stripper = new InheritedBrandingEchoStripper();

  @Test
  void strip_shouldNotMaterializeInheritedAssetsOnAnUnchangedTenantSave() {
    var submitted =
        new Theming()
            .logo("platform-logo")
            .favicon("platform-favicon")
            .associationLogo("platform-association");
    var existing = new TenantEntity();
    var platform = new TenantEntity();
    platform.setThemingLogo("platform-logo");
    platform.setThemingFavicon("platform-favicon");
    platform.setThemingAssociationLogo("platform-association");

    stripper.strip(submitted, existing, platform);

    assertThat(submitted.getLogo()).isNull();
    assertThat(submitted.getFavicon()).isNull();
    assertThat(submitted.getAssociationLogo()).isNull();
  }

  @Test
  void strip_shouldKeepExplicitTenantOverrides() {
    var submitted = new Theming().logo("tenant-logo");
    var existing = new TenantEntity();
    var platform = new TenantEntity();
    platform.setThemingLogo("platform-logo");

    stripper.strip(submitted, existing, platform);

    assertThat(submitted.getLogo()).isEqualTo("tenant-logo");
  }

  @Test
  void strip_shouldNotMaterializeInheritedColoursOnAnUnchangedTenantSave() {
    var submitted =
        new Theming()
            .primaryColor("#111111")
            .secondaryColor("#222222")
            .accent("#333333")
            .signal("#444444");
    var existing = new TenantEntity();
    var platform = new TenantEntity();
    platform.setThemingPrimaryColor("#111111");
    platform.setThemingSecondaryColor("#222222");
    platform.setThemingAccent("#333333");
    platform.setThemingSignal("#444444");

    stripper.strip(submitted, existing, platform);

    assertThat(submitted.getPrimaryColor()).isNull();
    assertThat(submitted.getSecondaryColor()).isNull();
    assertThat(submitted.getAccent()).isNull();
    assertThat(submitted.getSignal()).isNull();
  }

  @Test
  void strip_shouldKeepAColourTheTenantChoseItself() {
    var submitted = new Theming().primaryColor("#111111");
    var existing = new TenantEntity();
    existing.setThemingPrimaryColor("#111111");
    var platform = new TenantEntity();
    platform.setThemingPrimaryColor("#111111");

    stripper.strip(submitted, existing, platform);

    assertThat(submitted.getPrimaryColor()).isEqualTo("#111111");
  }

  @Test
  void stripInheritedColours_shouldClearColoursEchoedFromTheMainTenant() {
    var submitted = new Theming().primaryColor("#a5000a").accent("#fdeaea").signal("#b1005e");
    var effectivePlatform =
        new Theming().primaryColor("#a5000a").accent("#fdeaea").signal("#b1005e");

    stripper.stripInheritedColours(submitted, new TenantEntity(), effectivePlatform);

    assertThat(submitted.getPrimaryColor()).isNull();
    assertThat(submitted.getAccent()).isNull();
    assertThat(submitted.getSignal()).isNull();
  }

  @Test
  void stripInheritedColours_shouldKeepADifferentOrAlreadyOwnColour() {
    var submitted = new Theming().primaryColor("#00796b").accent("#fdeaea");
    var existing = new TenantEntity();
    existing.setThemingAccent("#fdeaea");
    var effectivePlatform = new Theming().primaryColor("#a5000a").accent("#fdeaea");

    stripper.stripInheritedColours(submitted, existing, effectivePlatform);

    assertThat(submitted.getPrimaryColor()).isEqualTo("#00796b");
    assertThat(submitted.getAccent()).isEqualTo("#fdeaea");
  }

  @Test
  void strip_shouldNotMaterializeInheritedAvatarSetsButKeepAnOwnChoice() {
    var submitted =
        new Theming()
            .avatarSetAskers(Theming.AvatarSetAskersEnum.GEOMETRY)
            .avatarSetCounsellors(Theming.AvatarSetCounsellorsEnum.INITIALS);
    var existing = new TenantEntity();
    var platform = new TenantEntity();
    platform.setThemingAvatarSetAskers("geometry");
    platform.setThemingAvatarSetCounsellors("persons");

    stripper.strip(submitted, existing, platform);

    assertThat(submitted.getAvatarSetAskers()).isNull();
    assertThat(submitted.getAvatarSetCounsellors())
        .isEqualTo(Theming.AvatarSetCounsellorsEnum.INITIALS);
  }

  @Test
  void strip_shouldTreatAnUnknownStoredAvatarSetAsMissing() {
    // review: an unknown stored name reads as unset, so the form shows the inherited value;
    // echoing it back must not turn it into the Träger's own choice
    var submitted = new Theming().avatarSetAskers(Theming.AvatarSetAskersEnum.GEOMETRY);
    var existing = new TenantEntity();
    existing.setThemingAvatarSetAskers("dinosaurs");
    var platform = new TenantEntity();
    platform.setThemingAvatarSetAskers("geometry");

    stripper.strip(submitted, existing, platform);

    assertThat(submitted.getAvatarSetAskers()).isNull();
  }

  @Test
  void strip_shouldNotMaterializeAnInheritedGreyWarmthOnAnUnchangedTenantSave() {
    var submitted = new Theming().greyWarmth(4);
    var platform = new TenantEntity();
    platform.setThemingGreyWarmth(4);

    stripper.strip(submitted, new TenantEntity(), platform);

    assertThat(submitted.getGreyWarmth()).isNull();
  }

  @Test
  void strip_shouldKeepAGreyWarmthTheTenantChoseItselfOrThatDiffers() {
    var platform = new TenantEntity();
    platform.setThemingGreyWarmth(4);
    var existing = new TenantEntity();
    existing.setThemingGreyWarmth(4);
    var ownChoice = new Theming().greyWarmth(4);
    var different = new Theming().greyWarmth(-3);

    stripper.strip(ownChoice, existing, platform);
    stripper.strip(different, new TenantEntity(), platform);

    assertThat(ownChoice.getGreyWarmth()).isEqualTo(4);
    assertThat(different.getGreyWarmth()).isEqualTo(-3);
  }

  @Test
  void stripInheritedColours_shouldClearAGreyWarmthEchoedFromTheMainTenant() {
    var submitted = new Theming().greyWarmth(-5).signal("#b1005e");
    var effectivePlatform = new Theming().greyWarmth(-5).signal("#b1005e");

    stripper.stripInheritedColours(submitted, new TenantEntity(), effectivePlatform);

    assertThat(submitted.getGreyWarmth()).isNull();
    assertThat(submitted.getSignal()).isNull();
  }

  @Test
  void resolveGreyWarmth_shouldKeepTheStoredValueWhenTheSubmissionLeavesItOut() {
    var submitted = new Theming();
    var existing = new TenantEntity();
    existing.setThemingGreyWarmth(4);

    stripper.resolveGreyWarmth(submitted, existing, new Theming().greyWarmth(6));

    assertThat(submitted.getGreyWarmth()).isEqualTo(4);
  }

  @Test
  void resolveGreyWarmth_shouldClearAStoredValueWhenThePlatformValueIsSent() {
    // Reset to "inherit": the Admin sends the platform's effective value.
    var submitted = new Theming().greyWarmth(6);
    var existing = new TenantEntity();
    existing.setThemingGreyWarmth(4);

    stripper.resolveGreyWarmth(submitted, existing, new Theming().greyWarmth(6));

    assertThat(submitted.getGreyWarmth()).isNull();
  }

  @Test
  void resolveGreyWarmth_shouldKeepAValueThatDiffersFromThePlatform() {
    var submitted = new Theming().greyWarmth(0);
    var existing = new TenantEntity();
    existing.setThemingGreyWarmth(4);

    stripper.resolveGreyWarmth(submitted, existing, new Theming().greyWarmth(6));

    assertThat(submitted.getGreyWarmth()).isZero();
  }

  @Test
  void resolveGreyWarmth_shouldNotResetWhenThePlatformHasNoValue() {
    var neutral = new Theming().greyWarmth(0);
    var omitted = new Theming();
    var existing = new TenantEntity();
    existing.setThemingGreyWarmth(4);

    stripper.resolveGreyWarmth(neutral, existing, new Theming());
    stripper.resolveGreyWarmth(omitted, existing, null);

    assertThat(neutral.getGreyWarmth()).isZero();
    assertThat(omitted.getGreyWarmth()).isEqualTo(4);
  }

  @Test
  void resolveGreyWarmth_shouldIgnoreAMissingTheming() {
    var existing = new TenantEntity();
    existing.setThemingGreyWarmth(4);

    stripper.resolveGreyWarmth(null, existing, new Theming().greyWarmth(6));

    assertThat(existing.getThemingGreyWarmth()).isEqualTo(4);
  }

  @Test
  void resolveGreyWarmth_shouldKeepTheTenantsOwnValueWhenThePlatformLaterChoseTheSame() {
    // Stored 4 as its own, the platform later also chose 4: re-saving 4 is no reset.
    var submitted = new Theming().greyWarmth(4);
    var existing = new TenantEntity();
    existing.setThemingGreyWarmth(4);

    stripper.resolveGreyWarmth(submitted, existing, new Theming().greyWarmth(4));

    assertThat(submitted.getGreyWarmth()).isEqualTo(4);
  }
}
