package com.vi.tenantservice.api.converter;

import com.vi.tenantservice.api.model.TenantEntity;
import com.vi.tenantservice.api.model.Theming;
import java.util.function.BiConsumer;
import java.util.function.Function;
import org.springframework.stereotype.Component;

/** Keeps inherited assets unset when an effective public DTO is submitted unchanged. */
@Component
public class InheritedBrandingEchoStripper {

  public void strip(Theming submitted, TenantEntity existing, TenantEntity platform) {
    if (submitted == null || existing == null || platform == null) {
      return;
    }
    stripEcho(
        submitted,
        existing.getThemingAssistantName(),
        platform.getThemingAssistantName(),
        Theming::getAssistantName,
        Theming::setAssistantName);
    stripEcho(
        submitted,
        existing.getThemingAssistantIcon(),
        platform.getThemingAssistantIcon(),
        Theming::getAssistantIcon,
        Theming::setAssistantIcon);
    stripEcho(
        submitted,
        existing.getThemingLogo(),
        platform.getThemingLogo(),
        Theming::getLogo,
        Theming::setLogo);
    stripEcho(
        submitted,
        existing.getThemingFavicon(),
        platform.getThemingFavicon(),
        Theming::getFavicon,
        Theming::setFavicon);
    stripEcho(
        submitted,
        existing.getThemingAssociationLogo(),
        platform.getThemingAssociationLogo(),
        Theming::getAssociationLogo,
        Theming::setAssociationLogo);
    stripEcho(
        submitted,
        existing.getThemingPrimaryColor(),
        platform.getThemingPrimaryColor(),
        Theming::getPrimaryColor,
        Theming::setPrimaryColor);
    stripEcho(
        submitted,
        existing.getThemingSecondaryColor(),
        platform.getThemingSecondaryColor(),
        Theming::getSecondaryColor,
        Theming::setSecondaryColor);
    stripEcho(
        submitted,
        existing.getThemingAccent(),
        platform.getThemingAccent(),
        Theming::getAccent,
        Theming::setAccent);
    stripEcho(
        submitted,
        existing.getThemingSignal(),
        platform.getThemingSignal(),
        Theming::getSignal,
        Theming::setSignal);
    stripEcho(
        submitted,
        existing.getThemingGreyWarmth(),
        platform.getThemingGreyWarmth(),
        Theming::getGreyWarmth,
        Theming::setGreyWarmth);
    stripEcho(
        submitted,
        // an unknown stored name reads as unset, so it counts as missing here too
        AvatarSetFields.knownAskers(existing),
        platform.getThemingAvatarSetAskers(),
        t -> t.getAvatarSetAskers() == null ? null : t.getAvatarSetAskers().getValue(),
        (t, v) -> t.setAvatarSetAskers(null));
    stripEcho(
        submitted,
        AvatarSetFields.knownCounsellors(existing),
        platform.getThemingAvatarSetCounsellors(),
        t -> t.getAvatarSetCounsellors() == null ? null : t.getAvatarSetCounsellors().getValue(),
        (t, v) -> t.setAvatarSetCounsellors(null));
  }

  /**
   * The brand colours a Träger inherits are not always stored on tenant 0: on a single-domain
   * installation they come from the main tenant (#328). Compares the submitted colours with the
   * effective platform branding, so an echoed inherited colour is not saved as the Träger's own.
   */
  public void stripInheritedColours(
      Theming submitted, TenantEntity existing, Theming effectivePlatform) {
    if (submitted == null || existing == null || effectivePlatform == null) {
      return;
    }
    stripEcho(
        submitted,
        existing.getThemingPrimaryColor(),
        effectivePlatform.getPrimaryColor(),
        Theming::getPrimaryColor,
        Theming::setPrimaryColor);
    stripEcho(
        submitted,
        existing.getThemingAccent(),
        effectivePlatform.getAccent(),
        Theming::getAccent,
        Theming::setAccent);
    stripEcho(
        submitted,
        existing.getThemingSignal(),
        effectivePlatform.getSignal(),
        Theming::getSignal,
        Theming::setSignal);
    stripEcho(
        submitted,
        existing.getThemingGreyWarmth(),
        effectivePlatform.getGreyWarmth(),
        Theming::getGreyWarmth,
        Theming::setGreyWarmth);
  }

  /**
   * Grautonwärme on update, after the appearance lock check has seen the submitted value. Null or
   * absent keeps the stored value: an Admin built before the field never sends it. The stored value
   * re-sent is kept as it is. Any other value equal to the effective platform value is the reset to
   * "inherit" and is stored as null. {@code effectivePlatform} null means there is nothing to
   * inherit from (the technical tenant itself); a platform without a value offers no reset either.
   */
  public void resolveGreyWarmth(
      Theming submitted, TenantEntity existing, Theming effectivePlatform) {
    if (submitted == null || existing == null) {
      return;
    }
    if (submitted.getGreyWarmth() == null) {
      submitted.setGreyWarmth(existing.getThemingGreyWarmth());
      return;
    }
    if (submitted.getGreyWarmth().equals(existing.getThemingGreyWarmth())) {
      // Re-saving the stored value is no reset, even if the platform later chose the same value.
      return;
    }
    Integer platformValue = effectivePlatform == null ? null : effectivePlatform.getGreyWarmth();
    if (submitted.getGreyWarmth().equals(platformValue)) {
      submitted.setGreyWarmth(null);
    }
  }

  private static <T> void stripEcho(
      Theming submitted,
      T existingValue,
      T platformValue,
      Function<Theming, T> getter,
      BiConsumer<Theming, T> setter) {
    boolean existingIsMissing =
        existingValue == null || existingValue instanceof String text && text.isBlank();
    if (existingIsMissing
        && platformValue != null
        && platformValue.equals(getter.apply(submitted))) {
      setter.accept(submitted, null);
    }
  }
}
