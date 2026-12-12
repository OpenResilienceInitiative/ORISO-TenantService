package com.vi.tenantservice.api.model;

import java.time.LocalDateTime;

public interface TenantRestrictedData {

  Long getId();

  Boolean getActive();

  Boolean getApproved();

  String getName();

  String getSubdomain();

  String getThemingLogo();

  String getThemingAssociationLogo();

  String getThemingFavicon();

  String getThemingAssistantName();

  String getThemingAssistantIcon();

  String getThemingPrimaryColor();

  String getThemingSecondaryColor();

  String getThemingAccent();

  String getThemingSignal();

  Integer getThemingGreyWarmth();

  String getThemingLoginEffect();

  String getThemingAvatarSetAskers();

  String getThemingAvatarSetCounsellors();

  String getContentImpressum();

  String getContentClaim();

  String getContentPrivacy();

  LocalDateTime getContentPrivacyActivationDate();

  String getContentTermsAndConditions();

  LocalDateTime getContentTermsAndConditionsActivationDate();

  String getSettings();

  /** JSON contact object of the Träger's DPO, or {@code null}. Public: a DPO must be published. */
  String getDataProtectionOfficer();
}
