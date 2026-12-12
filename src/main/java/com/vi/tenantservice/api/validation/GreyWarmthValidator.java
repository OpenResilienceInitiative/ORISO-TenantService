package com.vi.tenantservice.api.validation;

import com.vi.tenantservice.api.exception.TenantBadRequestException;
import com.vi.tenantservice.api.model.Theming;

/**
 * Grautonwärme (ORISO-Frontend#2926 decision C, ORISO-Admin#1374): -12 (cool) to +12 (warm), null
 * means not set. The request bean validation generated from the OpenAPI contract already refuses
 * other values on the REST endpoints; this check covers every caller of the facade, with the same
 * 400 the other theming input checks use.
 */
public final class GreyWarmthValidator {

  public static final int MIN = -12;
  public static final int MAX = 12;

  private GreyWarmthValidator() {}

  public static void validate(Theming theming) {
    if (theming == null || theming.getGreyWarmth() == null) {
      return;
    }
    int greyWarmth = theming.getGreyWarmth();
    if (greyWarmth < MIN || greyWarmth > MAX) {
      throw new TenantBadRequestException(
          "theming.greyWarmth must be between " + MIN + " and " + MAX + ", or null");
    }
  }
}
