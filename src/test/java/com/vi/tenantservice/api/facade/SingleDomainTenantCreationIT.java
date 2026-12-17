package com.vi.tenantservice.api.facade;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.vi.tenantservice.TenantServiceApplication;
import com.vi.tenantservice.api.exception.TenantValidationException;
import com.vi.tenantservice.api.repository.TenantRepository;
import com.vi.tenantservice.api.service.consultingtype.ApplicationSettingsService;
import com.vi.tenantservice.api.service.consultingtype.ConsultingTypeService;
import com.vi.tenantservice.api.service.consultingtype.UserAdminService;
import com.vi.tenantservice.api.tenant.SubdomainExtractor;
import com.vi.tenantservice.api.util.MultilingualTenantTestDataBuilder;
import com.vi.tenantservice.applicationsettingsservice.generated.web.model.ApplicationSettingsDTO;
import com.vi.tenantservice.applicationsettingsservice.generated.web.model.SettingDTO;
import com.vi.tenantservice.config.security.AuthorisationService;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.context.jdbc.Sql;

@SpringBootTest(
    classes = TenantServiceApplication.class,
    properties = {
      "spring.profiles.active=testing",
      "feature.multitenancy.with.single.domain.enabled=true"
    })
@Sql(scripts = {"/database/TenantServiceDatabase.sql", "/database/MultiTenantData.sql"})
class SingleDomainTenantCreationIT {
  @Autowired TenantServiceFacade facade;
  @Autowired JdbcTemplate jdbc;
  @MockitoSpyBean TenantRepository tenants;
  @MockitoBean AuthorisationService auth;
  @MockitoBean SubdomainExtractor subdomain;
  @MockitoBean ApplicationSettingsService settings;
  @MockitoBean ConsultingTypeService catalogue;
  @MockitoBean UserAdminService userAdmin;

  @BeforeEach
  void setUp() {
    when(auth.hasAuthority(anyString())).thenReturn(true);
    when(auth.findTenantIdInAccessToken()).thenReturn(Optional.of(0L));
    when(auth.hasRole("tenant-admin")).thenReturn(true);
    when(settings.getApplicationSettings())
        .thenReturn(
            new ApplicationSettingsDTO()
                .mainTenantSubdomainForSingleDomainMultitenancy(new SettingDTO().value("main")));
    when(subdomain.getCurrentSubdomain()).thenReturn(Optional.of("main"));
  }

  @Test
  void firstTenantUsesTheConfiguredMainDomainWithoutReadingTheDirectoryOrRewritingSettings() {
    jdbc.update("DELETE FROM tenant WHERE id <> 0");
    create("main");
    verifyCreated("main");
  }

  @Test
  void aFirstTenantWithADifferentSubdomainCannotReplaceThePlatformDomain() {
    jdbc.update("DELETE FROM tenant WHERE id <> 0");
    create("other");
    verifyCreated("");
  }

  @Test
  void aLaterTenantNeedsNeitherTheDirectoryNorAnotherSettingsRequest() {
    create("other");
    verifyCreated("");
  }

  @Test
  void anInconsistentMainDomainCannotCreateATenantOrProvisionTheCatalogue() {
    jdbc.update("DELETE FROM tenant WHERE id <> 0");
    when(subdomain.getCurrentSubdomain()).thenReturn(Optional.of("other"));
    assertThatThrownBy(() -> create("main")).isInstanceOf(TenantValidationException.class);
    assertThat(tenants.existsById(53L)).isFalse();
    verifyNoInteractions(catalogue);
  }

  private void create(String domain) {
    facade.createTenant(
        new MultilingualTenantTestDataBuilder()
            .withId(53L)
            .withName("Example")
            .withSubdomain(domain)
            .withLicensing()
            .build());
  }

  private void verifyCreated(String domain) {
    assertThat(tenants.findById(53L).orElseThrow().getSubdomain()).isEqualTo(domain);
    verify(catalogue).provisionNewTenant(53L, null);
    verify(settings).getApplicationSettings();
    verifyNoMoreInteractions(settings);
    verify(tenants, never()).findAllTenantData();
    verify(tenants, never()).onlyTechnicalTenantExists();
  }
}
