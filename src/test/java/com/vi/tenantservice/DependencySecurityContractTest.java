package com.vi.tenantservice;

import static org.assertj.core.api.Assertions.assertThat;

import org.apache.catalina.startup.Tomcat;
import org.junit.jupiter.api.Test;
import org.springframework.boot.security.autoconfigure.SecurityProperties;
import org.springframework.data.util.Version;

class DependencySecurityContractTest {

  @Test
  void bootSecurityMustUseAPatchedRelease() {
    String resolved = SecurityProperties.class.getPackage().getImplementationVersion();
    assertThat(resolved).matches("[0-9]+[.][0-9]+[.][0-9]+");
    assertThat(Version.parse(resolved)).isGreaterThanOrEqualTo(Version.parse("4.1.3"));
  }

  @Test
  void tomcatMustStayOnTheFixedEmbeddedRelease() {
    String resolved = Tomcat.class.getPackage().getImplementationVersion();
    assertThat(resolved).matches("[0-9]+[.][0-9]+[.][0-9]+");
    assertThat(Version.parse(resolved)).isGreaterThanOrEqualTo(Version.parse("11.0.29"));
  }
}
