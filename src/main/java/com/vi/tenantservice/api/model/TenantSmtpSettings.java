package com.vi.tenantservice.api.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
// The retired emailThemeColor (ORISO-Frontend#2926) may still be in stored JSON or the default
// settings file; it is read past, never kept. In the default settings file (read with a strict
// ObjectMapper) any other unknown key still fails, so a typo there is not silently dropped.
@JsonIgnoreProperties({"emailThemeColor"})
public class TenantSmtpSettings {

  boolean enabled;
  String host;
  Integer port;
  boolean secure;
  String username;
  String password;
  String from;
}
