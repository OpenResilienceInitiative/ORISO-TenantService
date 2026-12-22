package com.vi.tenantservice.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.vi.tenantservice.TenantServiceApplication;
import com.vi.tenantservice.api.config.apiclient.ApplicationSettingsApiControllerFactory;
import com.vi.tenantservice.api.config.apiclient.ConsultingTypeServiceApiControllerFactory;
import com.vi.tenantservice.api.model.TenantAdminControlsEntity;
import com.vi.tenantservice.api.repository.SessionPolicyChangeRepository;
import com.vi.tenantservice.api.repository.TenantAdminControlsRepository;
import com.vi.tenantservice.api.service.consultingtype.ApplicationSettingsService;
import com.vi.tenantservice.api.service.consultingtype.ConsultingTypeService;
import com.vi.tenantservice.api.service.consultingtype.UserAdminService;
import com.vi.tenantservice.api.service.httpheader.SecurityHeaderSupplier;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * ORISO-TenantService#400: the platform admin sets inactivity sign-out and "stay signed in" per
 * user type (ORISO-Frontend#1071 D4). Contract as consumed by ORISO-Admin#1745 ({@code
 * src/types/SessionPolicySettings.ts}) and read by the app through the public tenant settings
 * (ORISO-Frontend#2469).
 */
@SpringBootTest(classes = TenantServiceApplication.class)
@TestPropertySource(properties = "spring.profiles.active=testing")
@Sql(scripts = {"/database/TenantServiceDatabase.sql", "/database/MultiTenantData.sql"})
class SessionPolicySettingsControllerIT {
  private static final String URL = "/tenantadmin/controls/session-policy";
  private static final String HISTORY = URL + "/history";
  private static final String CHANGED =
      "{\"asker\":{\"inactivityMinutes\":60,\"staySignedInEnabled\":true,\"staySignedInMaxDays\":180},"
          + "\"consultant\":{\"inactivityMinutes\":30,\"staySignedInEnabled\":false,\"staySignedInMaxDays\":30},"
          + "\"revision\":0}";

  @Autowired WebApplicationContext context;
  @Autowired TenantAdminControlsRepository repository;
  @Autowired SessionPolicyChangeRepository changeRepository;
  @MockitoBean ApplicationSettingsService applicationSettingsService;
  @MockitoBean ApplicationSettingsApiControllerFactory applicationSettingsApiControllerFactory;
  @MockitoBean ConsultingTypeServiceApiControllerFactory consultingTypeServiceApiControllerFactory;

  @MockitoBean
  com.vi.tenantservice.consultingtypeservice.generated.web.ConsultingTypeControllerApi
      consultingTypeControllerApi;

  @MockitoBean SecurityHeaderSupplier securityHeaderSupplier;
  @MockitoBean ConsultingTypeService consultingTypeService;
  @MockitoBean UserAdminService userAdminService;
  private MockMvc mvc;

  @BeforeEach
  void setup() {
    repository.deleteAll();
    changeRepository.deleteAll();
    mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    when(consultingTypeServiceApiControllerFactory.createControllerApi())
        .thenReturn(consultingTypeControllerApi);
    when(consultingTypeControllerApi.getApiClient())
        .thenReturn(mock(com.vi.tenantservice.consultingtypeservice.generated.ApiClient.class));
    when(securityHeaderSupplier.getCsrfHttpHeaders()).thenReturn(mock(HttpHeaders.class));
    when(securityHeaderSupplier.getKeycloakAndCsrfHttpHeaders())
        .thenReturn(mock(HttpHeaders.class));
  }

  private RequestPostProcessor admin(long tenantId) {
    return jwt()
        .jwt(
            token ->
                token
                    .claim("tenantId", tenantId)
                    .claim("username", "platform-admin")
                    .claim("realm_access", Map.of("roles", List.of("tenant-admin"))))
        .authorities(new SimpleGrantedAuthority("AUTHORIZATION_GET_ALL_TENANTS"));
  }

  private static String with(String field, String userType, String json) throws Exception {
    ObjectNode body = (ObjectNode) new ObjectMapper().readTree(CHANGED);
    ((ObjectNode) body.get(userType)).set(field, new ObjectMapper().readTree(json));
    return body.toString();
  }

  @Test
  void readsDefaultsUntilThePlatformAdminSavesAndThenTheSavedValues() throws Exception {
    mvc.perform(get(URL).with(admin(0)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.asker.inactivityMinutes").value(30))
        .andExpect(jsonPath("$.asker.staySignedInEnabled").value(false))
        .andExpect(jsonPath("$.asker.staySignedInMaxDays").value(30))
        .andExpect(jsonPath("$.consultant.inactivityMinutes").value(30))
        .andExpect(jsonPath("$.consultant.staySignedInEnabled").value(false))
        .andExpect(jsonPath("$.consultant.staySignedInMaxDays").value(30))
        .andExpect(jsonPath("$.revision").value(0));
    mvc.perform(put(URL).with(admin(0)).contentType(APPLICATION_JSON).content(CHANGED))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.asker.inactivityMinutes").value(60))
        .andExpect(jsonPath("$.revision").value(1));
    mvc.perform(get(URL).with(admin(0)))
        .andExpect(jsonPath("$.asker.inactivityMinutes").value(60))
        .andExpect(jsonPath("$.asker.staySignedInEnabled").value(true))
        .andExpect(jsonPath("$.asker.staySignedInMaxDays").value(180))
        .andExpect(jsonPath("$.consultant.inactivityMinutes").value(30))
        .andExpect(jsonPath("$.revision").value(1));
  }

  @Test
  void auditLogRecordsEachChangedValueWithOldValueAuthorAndStart() throws Exception {
    Instant before = Instant.now().minusSeconds(1);
    mvc.perform(put(URL).with(admin(0)).contentType(APPLICATION_JSON).content(CHANGED))
        .andExpect(status().isOk());
    var response =
        mvc.perform(get(HISTORY).with(admin(0)))
            .andExpect(status().isOk())
            // asker: minutes 30 -> 60, enabled false -> true, days 30 -> 180; consultant unchanged
            .andExpect(jsonPath("$", hasSize(3)))
            .andReturn()
            .getResponse()
            .getContentAsString();
    var lines = new ObjectMapper().readTree(response);
    var byKey = new java.util.HashMap<String, com.fasterxml.jackson.databind.JsonNode>();
    lines.forEach(
        line ->
            byKey.put(line.get("userType").asText() + ":" + line.get("setting").asText(), line));
    assertThat(byKey.keySet())
        .containsExactlyInAnyOrder(
            "asker:inactivityMinutes", "asker:staySignedInEnabled", "asker:staySignedInMaxDays");
    var minutes = byKey.get("asker:inactivityMinutes");
    assertThat(minutes.get("oldValue").asText()).isEqualTo("30");
    assertThat(minutes.get("newValue").asText()).isEqualTo("60");
    assertThat(minutes.get("changedByName").asText()).isEqualTo("platform-admin");
    assertThat(Instant.parse(minutes.get("effectiveFrom").asText())).isAfter(before);
    assertThat(byKey.get("asker:staySignedInEnabled").get("oldValue").asText()).isEqualTo("false");
    assertThat(byKey.get("asker:staySignedInEnabled").get("newValue").asText()).isEqualTo("true");
    assertThat(byKey.get("asker:staySignedInMaxDays").get("newValue").asText()).isEqualTo("180");
  }

  @Test
  void savingUnchangedValuesWritesNoLogLineAndKeepsTheRevision() throws Exception {
    mvc.perform(
            put(URL)
                .with(admin(0))
                .contentType(APPLICATION_JSON)
                .content(
                    "{\"asker\":{\"inactivityMinutes\":30,\"staySignedInEnabled\":false,\"staySignedInMaxDays\":30},"
                        + "\"consultant\":{\"inactivityMinutes\":30,\"staySignedInEnabled\":false,\"staySignedInMaxDays\":30},"
                        + "\"revision\":0}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.revision").value(0));
    mvc.perform(get(HISTORY).with(admin(0))).andExpect(jsonPath("$", hasSize(0)));
  }

  @Test
  void theKdgSignOutOfFifteenMinutesCanBeSavedAndReadBack() throws Exception {
    mvc.perform(
            put(URL)
                .with(admin(0))
                .contentType(APPLICATION_JSON)
                .content(CHANGED.replace("\"inactivityMinutes\":60", "\"inactivityMinutes\":15")))
        .andExpect(status().isOk());
    mvc.perform(get(URL).with(admin(0))).andExpect(jsonPath("$.asker.inactivityMinutes").value(15));
  }

  @Test
  void staleSaveIsRejectedAndLeavesValuesAndLogUntouched() throws Exception {
    mvc.perform(put(URL).with(admin(0)).contentType(APPLICATION_JSON).content(CHANGED))
        .andExpect(status().isOk());
    mvc.perform(
            put(URL)
                .with(admin(0))
                .contentType(APPLICATION_JSON)
                .content(with("inactivityMinutes", "asker", "90")))
        .andExpect(status().isConflict());
    mvc.perform(get(URL).with(admin(0)))
        .andExpect(jsonPath("$.asker.inactivityMinutes").value(60))
        .andExpect(jsonPath("$.revision").value(1));
    mvc.perform(get(HISTORY).with(admin(0))).andExpect(jsonPath("$", hasSize(3)));
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "inactivityMinutes|asker|0",
        "inactivityMinutes|asker|40",
        "inactivityMinutes|asker|14",
        "inactivityMinutes|consultant|-30",
        "inactivityMinutes|consultant|630",
        "inactivityMinutes|asker|30.5",
        "inactivityMinutes|asker|\"30\"",
        "inactivityMinutes|asker|null",
        "staySignedInMaxDays|asker|0",
        "staySignedInMaxDays|asker|181",
        "staySignedInMaxDays|consultant|31",
        "staySignedInMaxDays|consultant|1.5",
        "staySignedInMaxDays|consultant|null",
        "staySignedInEnabled|asker|\"true\"",
        "staySignedInEnabled|asker|1",
        "staySignedInEnabled|consultant|null"
      })
  void valuesOutsideTheAllowedRangesAreRejected(String field, String userType, String value)
      throws Exception {
    mvc.perform(
            put(URL)
                .with(admin(0))
                .contentType(APPLICATION_JSON)
                .content(with(field, userType, value)))
        .andExpect(status().isBadRequest());
    mvc.perform(get(URL).with(admin(0)))
        .andExpect(jsonPath("$.revision").value(0))
        .andExpect(jsonPath("$.asker.inactivityMinutes").value(30));
    mvc.perform(get(HISTORY).with(admin(0))).andExpect(jsonPath("$", hasSize(0)));
  }

  @Test
  void missingUserTypeOrRevisionIsRejected() throws Exception {
    for (String field : List.of("asker", "consultant", "revision")) {
      ObjectNode body = (ObjectNode) new ObjectMapper().readTree(CHANGED);
      body.remove(field);
      mvc.perform(put(URL).with(admin(0)).contentType(APPLICATION_JSON).content(body.toString()))
          .andExpect(status().isBadRequest());
    }
    mvc.perform(
            put(URL)
                .with(admin(0))
                .contentType(APPLICATION_JSON)
                .content(CHANGED.replace("\"revision\":0", "\"revision\":-1")))
        .andExpect(status().isBadRequest());
  }

  @Test
  void onlyThePlatformAdministratorCanReadWriteOrSeeTheLog() throws Exception {
    var authority = new SimpleGrantedAuthority("AUTHORIZATION_GET_ALL_TENANTS");
    for (RequestPostProcessor rejected :
        List.of(
            admin(5),
            jwt(),
            jwt().authorities(authority),
            jwt().jwt(token -> token.claim("tenantId", 0)).authorities(authority))) {
      mvc.perform(get(URL).with(rejected)).andExpect(status().isForbidden());
      mvc.perform(get(HISTORY).with(rejected)).andExpect(status().isForbidden());
      mvc.perform(put(URL).with(rejected).contentType(APPLICATION_JSON).content(CHANGED))
          .andExpect(status().isForbidden());
    }
    mvc.perform(get(URL)).andExpect(status().isUnauthorized());
    mvc.perform(get(HISTORY)).andExpect(status().isUnauthorized());
    mvc.perform(put(URL).contentType(APPLICATION_JSON).content(CHANGED))
        .andExpect(status().isUnauthorized());
    mvc.perform(get(URL).with(admin(0))).andExpect(jsonPath("$.revision").value(0));
  }

  /**
   * The security filter chain denies every route it does not list (ORISO-TenantService#442). Each
   * session-policy route must pass that chain for the platform administrator and still be refused
   * for a caller without the authority (403) and for a request without a token (401).
   */
  @ParameterizedTest
  @CsvSource({
    "GET, /tenantadmin/controls/session-policy",
    "PUT, /tenantadmin/controls/session-policy",
    "GET, /tenantadmin/controls/session-policy/history"
  })
  void eachRouteIsReachableForThePlatformAdministratorAndRefusedWithoutTheRole(
      String method, String path) throws Exception {
    mvc.perform(route(method, path).with(admin(0))).andExpect(status().isOk());
    mvc.perform(route(method, path).with(withoutPlatformAuthority()))
        .andExpect(status().isForbidden());
    mvc.perform(route(method, path)).andExpect(status().isUnauthorized());
  }

  private static MockHttpServletRequestBuilder route(String method, String path) {
    return "PUT".equals(method)
        ? put(path).contentType(APPLICATION_JSON).content(CHANGED)
        : get(path);
  }

  private static RequestPostProcessor withoutPlatformAuthority() {
    return jwt()
        .jwt(
            token ->
                token
                    .claim("tenantId", 0L)
                    .claim("username", "platform-admin")
                    .claim("realm_access", Map.of("roles", List.of("tenant-admin"))))
        .authorities(new SimpleGrantedAuthority("AUTHORIZATION_GET_TENANT"));
  }

  @Test
  void appReadsTheValuesForEveryUserTypeFromThePublicTenantSettings() throws Exception {
    mvc.perform(put(URL).with(admin(0)).contentType(APPLICATION_JSON).content(CHANGED))
        .andExpect(status().isOk());
    for (int tenantId : List.of(0, 1)) {
      mvc.perform(get("/tenant/public/id/" + tenantId))
          .andExpect(status().isOk())
          .andExpect(
              jsonPath(
                      "$.settings.tenantAdminControls.sessionPolicySettings.asker.inactivityMinutes")
                  .value(60))
          .andExpect(
              jsonPath(
                      "$.settings.tenantAdminControls.sessionPolicySettings.asker.staySignedInEnabled")
                  .value(true))
          .andExpect(
              jsonPath(
                      "$.settings.tenantAdminControls.sessionPolicySettings.asker.staySignedInMaxDays")
                  .value(180))
          .andExpect(
              jsonPath(
                      "$.settings.tenantAdminControls.sessionPolicySettings.consultant.inactivityMinutes")
                  .value(30));
    }
  }

  @Test
  void generalControlsSaveCannotChangeTheSessionPolicyOrBypassTheLog() throws Exception {
    mvc.perform(
            put("/tenantadmin/controls")
                .with(admin(0))
                .contentType(APPLICATION_JSON)
                .content(
                    "{\"permissionsPageEnabled\":false,\"sessionPolicySettings\":"
                        + CHANGED.replace("\"revision\":0", "\"revision\":99")
                        + "}"))
        .andExpect(status().isOk());
    mvc.perform(get(URL).with(admin(0)))
        .andExpect(jsonPath("$.asker.inactivityMinutes").value(30))
        .andExpect(jsonPath("$.revision").value(0));
    mvc.perform(put(URL).with(admin(0)).contentType(APPLICATION_JSON).content(CHANGED))
        .andExpect(status().isOk());
    mvc.perform(
            put("/tenantadmin/controls")
                .with(admin(0))
                .contentType(APPLICATION_JSON)
                .content("{\"permissionsPageEnabled\":true}"))
        .andExpect(status().isOk());
    mvc.perform(get(URL).with(admin(0)))
        .andExpect(jsonPath("$.asker.inactivityMinutes").value(60))
        .andExpect(jsonPath("$.revision").value(1));
    mvc.perform(get(HISTORY).with(admin(0)))
        .andExpect(jsonPath("$", hasSize(3)))
        .andExpect(jsonPath("$[0].changedByName").value("platform-admin"));
  }

  @Test
  void systemRecordedLinesHaveNoAuthorName() throws Exception {
    changeRepository.save(
        com.vi.tenantservice.api.model.SessionPolicyChangeEntity.builder()
            .userType("asker")
            .setting("inactivityMinutes")
            .oldValue(null)
            .newValue("30")
            .changedByName(null)
            .effectiveFrom(java.time.LocalDateTime.of(2026, 12, 10, 12, 0))
            .build());
    mvc.perform(get(HISTORY).with(admin(0)))
        .andExpect(jsonPath("$", hasSize(1)))
        .andExpect(jsonPath("$[0].oldValue").value(nullValue()))
        .andExpect(jsonPath("$[0].changedByName").value(nullValue()))
        .andExpect(jsonPath("$[0].effectiveFrom").value("2026-12-10T12:00:00Z"));
  }

  @Test
  void aLogLineThisBuildDoesNotKnowIsSkippedInsteadOfBreakingTheLog() throws Exception {
    mvc.perform(put(URL).with(admin(0)).contentType(APPLICATION_JSON).content(CHANGED))
        .andExpect(status().isOk());
    changeRepository.save(
        com.vi.tenantservice.api.model.SessionPolicyChangeEntity.builder()
            .userType("guest")
            .setting("absoluteMaxHours")
            .newValue("12")
            .effectiveFrom(java.time.LocalDateTime.of(2026, 12, 10, 12, 0))
            .build());
    mvc.perform(get(HISTORY).with(admin(0)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$", hasSize(3)));
  }

  @Test
  void anAdminWithoutUsernameClaimIsRecordedByUserIdNotAsTheSystem() throws Exception {
    var withoutUsername =
        jwt()
            .jwt(
                token ->
                    token
                        .subject("admin-subject")
                        .claim("tenantId", 0)
                        .claim("userId", "admin-user-id")
                        .claim("realm_access", Map.of("roles", List.of("tenant-admin"))))
            .authorities(new SimpleGrantedAuthority("AUTHORIZATION_GET_ALL_TENANTS"));
    mvc.perform(put(URL).with(withoutUsername).contentType(APPLICATION_JSON).content(CHANGED))
        .andExpect(status().isOk());
    mvc.perform(get(HISTORY).with(admin(0)))
        .andExpect(jsonPath("$[0].changedByName").value("admin-user-id"));
  }

  @Test
  void linesOfOneSaveAreListedInFormOrder() throws Exception {
    mvc.perform(put(URL).with(admin(0)).contentType(APPLICATION_JSON).content(CHANGED))
        .andExpect(status().isOk());
    mvc.perform(get(HISTORY).with(admin(0)))
        .andExpect(jsonPath("$[0].setting").value("inactivityMinutes"))
        .andExpect(jsonPath("$[1].setting").value("staySignedInEnabled"))
        .andExpect(jsonPath("$[2].setting").value("staySignedInMaxDays"));
  }

  @Test
  void newerSaveIsListedFirstAndEachSaveKeepsFormOrder() throws Exception {
    var older = java.time.LocalDateTime.of(2026, 12, 1, 9, 0);
    var newer = java.time.LocalDateTime.of(2026, 12, 2, 9, 0);
    for (var line :
        List.of(
            List.of(older, "asker", "inactivityMinutes"),
            List.of(older, "asker", "staySignedInEnabled"),
            List.of(newer, "consultant", "inactivityMinutes"),
            List.of(newer, "consultant", "staySignedInMaxDays"))) {
      changeRepository.save(
          com.vi.tenantservice.api.model.SessionPolicyChangeEntity.builder()
              .effectiveFrom((java.time.LocalDateTime) line.get(0))
              .userType((String) line.get(1))
              .setting((String) line.get(2))
              .newValue("1")
              .build());
    }
    mvc.perform(get(HISTORY).with(admin(0)))
        .andExpect(jsonPath("$", hasSize(4)))
        .andExpect(jsonPath("$[0].userType").value("consultant"))
        .andExpect(jsonPath("$[0].setting").value("inactivityMinutes"))
        .andExpect(jsonPath("$[1].setting").value("staySignedInMaxDays"))
        .andExpect(jsonPath("$[2].userType").value("asker"))
        .andExpect(jsonPath("$[2].setting").value("inactivityMinutes"))
        .andExpect(jsonPath("$[3].setting").value("staySignedInEnabled"));
  }

  private void storeControls(String sessionPolicyJson) {
    var entity = new TenantAdminControlsEntity();
    entity.setControls(
        "{\"permissionsPageEnabled\":true,\"sessionPolicySettings\":" + sessionPolicyJson + "}");
    entity.setUpdateDate(LocalDateTime.now());
    repository.saveAndFlush(entity);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "{\"asker\":{\"inactivityMinutes\":2147483648,\"staySignedInEnabled\":true},\"revision\":-1}",
        "{\"asker\":{\"inactivityMinutes\":\"sixty\",\"staySignedInMaxDays\":[1],\"staySignedInEnabled\":true},\"revision\":9223372036854775807}",
        "{\"asker\":\"broken\",\"revision\":\"x\"}",
        "[1,2]"
      })
  void unreadableStoredValuesFallBackToDefaultsAndTheAdminCanStillSave(String stored)
      throws Exception {
    storeControls(stored);
    boolean siblingKept = stored.contains("\"staySignedInEnabled\":true");

    mvc.perform(get("/tenant/public/id/1"))
        .andExpect(status().isOk())
        .andExpect(
            jsonPath("$.settings.tenantAdminControls.sessionPolicySettings.asker.inactivityMinutes")
                .value(30));
    mvc.perform(get(URL).with(admin(0)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.asker.inactivityMinutes").value(30))
        .andExpect(jsonPath("$.asker.staySignedInEnabled").value(siblingKept))
        .andExpect(jsonPath("$.asker.staySignedInMaxDays").value(30))
        .andExpect(jsonPath("$.consultant.inactivityMinutes").value(30))
        .andExpect(jsonPath("$.revision").value(0));
    mvc.perform(put(URL).with(admin(0)).contentType(APPLICATION_JSON).content(CHANGED))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.revision").value(1));
    mvc.perform(get(URL).with(admin(0))).andExpect(jsonPath("$.asker.inactivityMinutes").value(60));
  }

  @Test
  void otherControlsSavesKeepTheStoredSessionPolicyUntouched() throws Exception {
    String stored =
        "{\"asker\":{\"inactivityMinutes\":60,\"staySignedInEnabled\":true,\"staySignedInMaxDays\":[90],\"warningMinutes\":5},\"revision\":3}";
    storeControls(stored);

    mvc.perform(
            put("/tenantadmin/controls")
                .with(admin(0))
                .contentType(APPLICATION_JSON)
                .content("{\"permissionsPageEnabled\":false}"))
        .andExpect(status().isOk());
    mvc.perform(
            put("/tenantadmin/controls/account-inactivity")
                .with(admin(0))
                .contentType(APPLICATION_JSON)
                .content(
                    "{\"askerMonths\":12,\"consultantMonths\":24,\"otherMonths\":24,\"revision\":0}"))
        .andExpect(status().isOk());

    var saved =
        new ObjectMapper().readTree(repository.findTopByOrderByIdAsc().orElseThrow().getControls());
    assertThat(saved.get("sessionPolicySettings")).isEqualTo(new ObjectMapper().readTree(stored));
    mvc.perform(get(HISTORY).with(admin(0))).andExpect(jsonPath("$", hasSize(0)));
  }

  @Test
  void otherControlsSavesDoNotWriteDefaultsWhenNoSessionPolicyWasStored() throws Exception {
    mvc.perform(
            put("/tenantadmin/controls")
                .with(admin(0))
                .contentType(APPLICATION_JSON)
                .content("{\"permissionsPageEnabled\":false}"))
        .andExpect(status().isOk());
    var saved =
        new ObjectMapper().readTree(repository.findTopByOrderByIdAsc().orElseThrow().getControls());
    assertThat(saved.has("sessionPolicySettings")).isFalse();
  }
}
