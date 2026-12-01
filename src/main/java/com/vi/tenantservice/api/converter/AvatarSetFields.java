package com.vi.tenantservice.api.converter;

import com.vi.tenantservice.api.model.TenantEntity;
import com.vi.tenantservice.api.model.Theming;
import java.util.function.Function;

/**
 * The rules for the two stored avatar sets (ORISO-Admin#1527), in one place so the converter, the
 * echo stripper, the appearance gate and the update path read them the same way.
 *
 * <p>A stored name that is not a known set reads as unset: it never breaks a picture, never counts
 * as a Träger's own choice and is never written back.
 */
public final class AvatarSetFields {

  private AvatarSetFields() {}

  public static Theming.AvatarSetAskersEnum askers(String stored) {
    return parse(stored, Theming.AvatarSetAskersEnum::fromValue);
  }

  public static Theming.AvatarSetCounsellorsEnum counsellors(String stored) {
    return parse(stored, Theming.AvatarSetCounsellorsEnum::fromValue);
  }

  /** The stored askers name if it is a known set, else null. */
  public static String knownAskers(TenantEntity entity) {
    var set = askers(entity.getThemingAvatarSetAskers());
    return set == null ? null : set.getValue();
  }

  /** The stored counsellors name if it is a known set, else null. */
  public static String knownCounsellors(TenantEntity entity) {
    var set = counsellors(entity.getThemingAvatarSetCounsellors());
    return set == null ? null : set.getValue();
  }

  /**
   * An Admin built before the avatar sets never sends them, and the update copies every theming
   * field, so a left-out set would be cleared. Keeps the stored choice for a set the submission
   * leaves out; an explicitly submitted set is not touched.
   */
  public static void keepOmitted(Theming submitted, TenantEntity existing) {
    if (submitted == null || existing == null) {
      return;
    }
    if (submitted.getAvatarSetAskers() == null) {
      submitted.setAvatarSetAskers(askers(existing.getThemingAvatarSetAskers()));
    }
    if (submitted.getAvatarSetCounsellors() == null) {
      submitted.setAvatarSetCounsellors(counsellors(existing.getThemingAvatarSetCounsellors()));
    }
  }

  private static <T> T parse(String stored, Function<String, T> parser) {
    if (stored == null) {
      return null;
    }
    try {
      return parser.apply(stored);
    } catch (IllegalArgumentException e) {
      return null;
    }
  }
}
