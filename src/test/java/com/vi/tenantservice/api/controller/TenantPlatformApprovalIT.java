package com.vi.tenantservice.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.vi.tenantservice.TenantServiceApplication;
import com.vi.tenantservice.api.authorisation.RoleAuthorizationAuthorityMapper;
import com.vi.tenantservice.api.config.apiclient.ApplicationSettingsApiControllerFactory;
import com.vi.tenantservice.api.config.apiclient.ConsultingTypeServiceApiControllerFactory;
import com.vi.tenantservice.api.repository.TenantRepository;
import com.vi.tenantservice.api.service.TenantIdAllocationService;
import com.vi.tenantservice.api.service.consultingtype.ApplicationSettingsService;
import com.vi.tenantservice.api.service.consultingtype.ConsultingTypeService;
import com.vi.tenantservice.api.service.consultingtype.UserAdminService;
import com.vi.tenantservice.api.service.httpheader.SecurityHeaderSupplier;
import com.vi.tenantservice.api.util.MultilingualTenantTestDataBuilder;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * A Träger created through Träger onboarding waits for the platform operator (T-W12): it is stored
 * as not approved, the public tenant data say so, and only the platform administrator may approve
 * it. Träger the platform administrator creates are approved from the start.
 */
@SpringBootTest(classes = TenantServiceApplication.class)
@TestPropertySource(
    properties = {
      "spring.profiles.active=testing",
      "technical.service.subject=" + TenantPlatformApprovalIT.TECHNICAL_SUBJECT
    })
@Sql(scripts = {"/database/TenantServiceDatabase.sql", "/database/MultiTenantData.sql"})
class TenantPlatformApprovalIT {

  static final String TECHNICAL_SUBJECT = "userservice-technical-subject";
  private static final long OWN_TENANT = 1L;
  private static final long RESERVED_ID = 501L;

  @Autowired private WebApplicationContext context;
  @Autowired private TenantRepository tenantRepository;
  @Autowired private TenantIdAllocationService tenantIdAllocationService;

  @MockitoBean private ApplicationSettingsService applicationSettingsService;

  @MockitoBean
  private ApplicationSettingsApiControllerFactory applicationSettingsApiControllerFactory;

  @MockitoBean
  private ConsultingTypeServiceApiControllerFactory consultingTypeServiceApiControllerFactory;

  @MockitoBean
  private com.vi.tenantservice.consultingtypeservice.generated.web.ConsultingTypeControllerApi
      consultingTypeControllerApi;

  @MockitoBean private SecurityHeaderSupplier securityHeaderSupplier;
  @MockitoBean private ConsultingTypeService consultingTypeService;
  @MockitoBean private UserAdminService userAdminService;

  private MockMvc mvc;

  @BeforeEach
  void setUp() {
    mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    when(consultingTypeServiceApiControllerFactory.createControllerApi())
        .thenReturn(consultingTypeControllerApi);
    when(consultingTypeControllerApi.getApiClient())
        .thenReturn(mock(com.vi.tenantservice.consultingtypeservice.generated.ApiClient.class));
    when(securityHeaderSupplier.getCsrfHttpHeaders()).thenReturn(mock(HttpHeaders.class));
    when(securityHeaderSupplier.getKeycloakAndCsrfHttpHeaders())
        .thenReturn(mock(HttpHeaders.class));
  }

  @Test
  void onboardedTraeger_Should_waitForThePlatformOperator_AndBeApprovedOnlyByIt() throws Exception {
    long id = createThroughOnboarding("onboarded-traeger");

    // the Träger itself stays operational; only the platform approval is missing
    mvc.perform(get("/tenant/public/id/" + id))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.active").value(true))
        .andExpect(jsonPath("$.approved").value(false));
    mvc.perform(get("/tenantadmin/" + id).with(platformAdmin()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.approved").value(false));

    // neither the Träger's own admin nor another one may approve it
    for (var caller : List.of(traegerAdminOf(id), traegerAdminOf(OWN_TENANT))) {
      mvc.perform(
              put("/tenantadmin/" + id + "/approval")
                  .with(caller)
                  .contentType(APPLICATION_JSON)
                  .content("{\"approved\":true}"))
          .andExpect(status().isForbidden());
    }
    // a Träger admin cannot approve itself through the general update either
    var mapper = new com.fasterxml.jackson.databind.ObjectMapper();
    var json =
        (com.fasterxml.jackson.databind.node.ObjectNode)
            mapper.readTree(readTenant(id, traegerAdminOf(id)));
    json.put("approved", true);
    mvc.perform(
        put("/tenantadmin/" + id)
            .with(traegerAdminOf(id))
            .contentType(APPLICATION_JSON)
            .content(mapper.writeValueAsString(json)));
    mvc.perform(get("/tenant/public/id/" + id)).andExpect(jsonPath("$.approved").value(false));

    mvc.perform(
            put("/tenantadmin/" + id + "/approval")
                .with(platformAdmin())
                .contentType(APPLICATION_JSON)
                .content("{\"approved\":true}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(id))
        .andExpect(jsonPath("$.approved").value(true));
    mvc.perform(get("/tenant/public/id/" + id))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.approved").value(true));
  }

  @Test
  void traegerCreatedByThePlatformAdmin_Should_beApprovedFromTheStart() throws Exception {
    String body =
        mvc.perform(
                post("/tenantadmin")
                    .with(platformAdmin())
                    .contentType(APPLICATION_JSON)
                    .content(newTraeger("platform-approved").jsonify()))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    long id = new com.fasterxml.jackson.databind.ObjectMapper().readTree(body).get("id").asLong();

    mvc.perform(get("/tenant/public/id/" + id)).andExpect(jsonPath("$.approved").value(true));
  }

  @Test
  void existingTraeger_Should_stayApproved() throws Exception {
    mvc.perform(get("/tenant/public/id/" + OWN_TENANT))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.approved").value(true));
    assertThat(tenantRepository.findById(OWN_TENANT).orElseThrow().getApproved()).isTrue();
  }

  private long createThroughOnboarding(String subdomain) throws Exception {
    String token = tenantIdAllocationService.reserve(RESERVED_ID, "platform-admin").getToken();
    String body =
        mvc.perform(
                post("/tenantadmin")
                    .with(technicalIdentity())
                    .contentType(APPLICATION_JSON)
                    .content(
                        newTraeger(subdomain)
                            .withId(RESERVED_ID)
                            .withTenantIdReservationToken(token)
                            .jsonify()))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return new com.fasterxml.jackson.databind.ObjectMapper().readTree(body).get("id").asLong();
  }

  private static MultilingualTenantTestDataBuilder newTraeger(String subdomain) {
    return new MultilingualTenantTestDataBuilder()
        .withName("Träger " + subdomain)
        .withSubdomain(subdomain)
        .withLicensing();
  }

  private String readTenant(long tenantId, RequestPostProcessor caller) throws Exception {
    return mvc.perform(get("/tenantadmin/" + tenantId).with(caller))
        .andExpect(status().isOk())
        .andReturn()
        .getResponse()
        .getContentAsString();
  }

  private static RequestPostProcessor technicalIdentity() {
    Set<String> realmRoles = Set.of("technical");
    return jwt()
        .jwt(
            token ->
                token
                    .subject(TECHNICAL_SUBJECT)
                    .claim("username", "userservice-technical")
                    .claim("realm_access", Map.of("roles", List.copyOf(realmRoles))))
        .authorities(new RoleAuthorizationAuthorityMapper().mapAuthorities(realmRoles));
  }

  private static RequestPostProcessor traegerAdminOf(long tenantId) {
    return tenantAdminToken("traeger-admin-" + tenantId, String.valueOf(tenantId));
  }

  private static RequestPostProcessor platformAdmin() {
    return tenantAdminToken("platform-admin", "0");
  }

  private static RequestPostProcessor tenantAdminToken(String username, String tenantIdClaim) {
    Set<String> realmRoles =
        Set.of(
            "default-roles-online-beratung",
            "user-admin",
            "agency-admin",
            "tenant-admin",
            "topic-admin");
    return jwt()
        .jwt(
            token ->
                token
                    .subject(username + "-subject")
                    .claim("tenantId", tenantIdClaim)
                    .claim("username", username)
                    .claim("realm_access", Map.of("roles", List.copyOf(realmRoles))))
        .authorities(new RoleAuthorizationAuthorityMapper().mapAuthorities(realmRoles));
  }
}
