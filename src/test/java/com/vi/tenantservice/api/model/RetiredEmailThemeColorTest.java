package com.vi.tenantservice.api.model;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

/**
 * ORISO-Frontend#2926: a Träger's mails take their accent from the Träger's dark accent ({@code
 * theming.primaryColor}); the SMTP setting {@code emailThemeColor} is retired.
 */
class RetiredEmailThemeColorTest {

  // The default tenant settings file is read with a plain ObjectMapper (TenantService). A file
  // or stored settings JSON that still carries the retired key must keep parsing.
  @Test
  void storedSmtpSettingsWithTheRetiredKeyStillParse() throws Exception {
    String json =
        "{\"smtp\":{\"enabled\":true,\"host\":\"smtp.example.org\",\"port\":587,"
            + "\"from\":\"notifications@example.org\",\"emailThemeColor\":\"#0f3b8f\"}}";

    TenantSettings settings = new ObjectMapper().readValue(json, TenantSettings.class);

    assertThat(settings.getSmtp().getHost()).isEqualTo("smtp.example.org");
  }

  @Test
  void theMailDispatcherContextCarriesNoEmailThemeColor() throws Exception {
    TenantSettings settings =
        new ObjectMapper()
            .readValue(
                "{\"smtp\":{\"enabled\":true,\"host\":\"smtp.example.org\"}}",
                TenantSettings.class);
    TenantDTO tenant = new TenantDTO();
    tenant.setId(7L);

    String json = new ObjectMapper().writeValueAsString(SystemEmailContext.from(tenant, settings));

    assertThat(json).doesNotContain("emailThemeColor");
  }

  @Test
  void theApiSmtpModelHasNoEmailThemeColor() {
    assertThat(SmtpConfig.class.getDeclaredFields())
        .extracting("name")
        .doesNotContain("emailThemeColor");
  }
}
