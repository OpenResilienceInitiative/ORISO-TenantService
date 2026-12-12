package com.vi.tenantservice.api.facade;

import static org.assertj.core.api.Assertions.assertThat;

import com.vi.tenantservice.api.model.MultilingualTenantDTO;
import com.vi.tenantservice.api.model.TenantEntity;
import com.vi.tenantservice.api.model.Theming;
import org.junit.jupiter.api.Test;

/** The grey warmth is branding, so the "organisation admins may edit" switch locks it too. */
class AppearanceLockedFieldsGreyWarmthTest {

  @Test
  void changed_should_listAChangedGreyWarmth() {
    var existing = new TenantEntity();
    existing.setThemingGreyWarmth(3);
    var submitted = new MultilingualTenantDTO().theming(new Theming().greyWarmth(-3));

    assertThat(AppearanceLockedFields.changed(submitted, existing, () -> null))
        .contains("theming.greyWarmth");
  }

  @Test
  void changed_should_notListAnOmittedGreyWarmthBecauseNullKeepsTheStoredValue() {
    // The current Admin never sends greyWarmth; its saves must not count as a change.
    var existing = new TenantEntity();
    existing.setThemingGreyWarmth(3);
    var submitted = new MultilingualTenantDTO().theming(new Theming());

    assertThat(AppearanceLockedFields.changed(submitted, existing, () -> null))
        .doesNotContain("theming.greyWarmth");
  }

  @Test
  void changed_should_listAResetToThePlatformValueAsAChange() {
    // Resetting sends the platform's effective value; the lock sees it before it becomes null.
    var existing = new TenantEntity();
    existing.setThemingGreyWarmth(3);
    var submitted = new MultilingualTenantDTO().theming(new Theming().greyWarmth(6));

    assertThat(AppearanceLockedFields.changed(submitted, existing, () -> null))
        .contains("theming.greyWarmth");
  }

  @Test
  void changed_should_listAZeroGreyWarmthWhenNothingIsStored() {
    // 0 is a deliberate neutral choice, not an omission: on an inheriting Träger it is a change.
    var existing = new TenantEntity();
    existing.setThemingGreyWarmth(null);
    var submitted = new MultilingualTenantDTO().theming(new Theming().greyWarmth(0));

    assertThat(AppearanceLockedFields.changed(submitted, existing, () -> null))
        .contains("theming.greyWarmth");
  }

  @Test
  void changed_should_notListAnUnchangedGreyWarmth() {
    var existing = new TenantEntity();
    existing.setThemingGreyWarmth(0);
    var submitted = new MultilingualTenantDTO().theming(new Theming().greyWarmth(0));

    assertThat(AppearanceLockedFields.changed(submitted, existing, () -> null))
        .doesNotContain("theming.greyWarmth");
  }
}
