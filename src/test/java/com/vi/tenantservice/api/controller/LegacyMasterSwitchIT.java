package com.vi.tenantservice.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.is;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.vi.tenantservice.TenantServiceApplication;
import com.vi.tenantservice.api.config.apiclient.ApplicationSettingsApiControllerFactory;
import com.vi.tenantservice.api.repository.TenantAdminControlsRepository;
import com.vi.tenantservice.api.repository.TenantPermissionPolicyRepository;
import com.vi.tenantservice.api.repository.TenantRepository;
import com.vi.tenantservice.api.service.LegacyMasterSwitchBackfill;
import com.vi.tenantservice.api.service.consultingtype.ApplicationSettingsService;
import com.vi.tenantservice.api.service.consultingtype.ConsultingTypeService;
import com.vi.tenantservice.api.service.consultingtype.UserAdminService;
import com.vi.tenantservice.consultingtypeservice.generated.web.model.FullConsultingTypeResponseDTO;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/** ORISO-TenantService#380: the stored legacy switches follow the tiles. */
@SpringBootTest(classes = TenantServiceApplication.class)
@TestPropertySource(properties = "spring.profiles.active=testing")
@Sql(scripts = {"/database/TenantServiceDatabase.sql", "/database/MultiTenantData.sql"})
class LegacyMasterSwitchIT {

  private static final String SYNC = "/tenantadmin/consulting-settings/sync";

  /** A group chat tenant from before the tile masters, with a retired key and no call opt-in. */
  private static final String LEGACY =
      "{\"featureGroupChatV2Enabled\":true,\"isVideoCallAllowed\":false,"
          + "\"featureAttachmentUploadDisabled\":true}";

  private static final String NO_CALLS =
      "{\"featureCallsEnabled\":false,\"featureAnonymousChatEnabled\":false,"
          + "\"featureSelfHelpGroupsEnabled\":false,\"featureInternalGroupChatEnabled\":false,"
          + "\"featureTeamDiscussionEnabled\":false,\"featureSupervisionEnabled\":false,"
          + "\"featureGroupChatV2Enabled\":true,\"isVideoCallAllowed\":true}";

  @Autowired WebApplicationContext context;
  @Autowired TenantRepository tenantRepository;
  @Autowired TenantAdminControlsRepository platformControlsRepository;
  @Autowired TenantPermissionPolicyRepository tenantPolicyRepository;
  @Autowired LegacyMasterSwitchBackfill backfill;
  @MockitoBean ApplicationSettingsService applicationSettingsService;
  @MockitoBean ApplicationSettingsApiControllerFactory applicationSettingsApiControllerFactory;
  @MockitoBean ConsultingTypeService consultingTypeService;
  @MockitoBean UserAdminService userAdminService;
  private MockMvc mvc;

  @BeforeEach
  void setup() {
    platformControlsRepository.deleteAll();
    tenantPolicyRepository.deleteAll();
    mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
  }

  @AfterEach
  void cleanUp() {
    // other ITs share this Spring context and database
    platformControlsRepository.deleteAll();
    tenantPolicyRepository.deleteAll();
  }

  private void store(long tenantId, String settings) {
    var tenant = tenantRepository.findById(tenantId).orElseThrow();
    tenant.setSettings(settings);
    tenantRepository.save(tenant);
  }

  private String stored(long tenantId) {
    return tenantRepository.findById(tenantId).orElseThrow().getSettings();
  }

  @Test
  void backfillRepairsStoredValuesWithoutChangingAnyTileOrDroppingKeys() throws Exception {
    store(1L, LEGACY);

    backfill.backfill();

    var settings = new ObjectMapper().readTree(stored(1L));
    assertThat(settings.get("isVideoCallAllowed").asBoolean()).isTrue();
    assertThat(settings.get("featureGroupChatV2Enabled").asBoolean()).isTrue();
    assertThat(settings.get("featureInternalGroupChatEnabled").asBoolean()).isTrue();
    assertThat(settings.get("featureSelfHelpGroupsEnabled").asBoolean()).isTrue();
    assertThat(settings.get("featureAttachmentUploadDisabled").asBoolean()).isTrue();

    var once = stored(1L);
    backfill.backfill();
    assertThat(stored(1L)).isEqualTo(once);
  }

  @Test
  void backfillSwitchesBothOffWhereNoTileOffersThem() throws Exception {
    store(1L, NO_CALLS);

    backfill.backfill();

    var settings = new ObjectMapper().readTree(stored(1L));
    assertThat(settings.get("isVideoCallAllowed").asBoolean()).isFalse();
    assertThat(settings.get("featureGroupChatV2Enabled").asBoolean()).isFalse();
  }

  @Test
  void publicReadIgnoresTheStoredValues() throws Exception {
    store(1L, NO_CALLS);

    mvc.perform(get("/tenant/public/id/1"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.settings.featureGroupChatV2Enabled", is(false)));
  }

  @Test
  void publicAndSignedInReadAgreeForATenantWithoutStoredSettings() throws Exception {
    store(1L, null);

    var signedIn = settingsOf(get("/tenant/1").with(admin(1L)));
    var anonymous = settingsOf(get("/tenant/public/id/1"));

    for (var key : new String[] {"isVideoCallAllowed", "featureGroupChatV2Enabled"}) {
      assertThat(anonymous.hasNonNull(key)).as(key).isTrue();
      assertThat(anonymous.get(key)).as(key).isEqualTo(signedIn.get(key));
    }
  }

  private JsonNode settingsOf(MockHttpServletRequestBuilder request) throws Exception {
    var body =
        mvc.perform(request)
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return new ObjectMapper().readTree(body).get("settings");
  }

  private RequestPostProcessor admin(long tenantId) {
    return jwt()
        .jwt(
            token ->
                token
                    .claim("tenantId", tenantId)
                    .claim("realm_access", Map.of("roles", List.of("tenant-admin"))))
        .authorities(
            new SimpleGrantedAuthority("AUTHORIZATION_GET_ALL_TENANTS"),
            new SimpleGrantedAuthority("AUTHORIZATION_GET_TENANT"),
            new SimpleGrantedAuthority("AUTHORIZATION_UPDATE_TENANT"));
  }

  @Test
  void syncWritesTheDerivedValueIntoEachConsultingType() throws Exception {
    store(1L, LEGACY);
    var stale =
        new FullConsultingTypeResponseDTO()
            .id(11)
            .tenantId(1)
            .languageFormal(true)
            .isVideoCallAllowed(false);
    when(consultingTypeService.getConsultingTypesByTenantId(1)).thenReturn(stale);
    when(consultingTypeService.patchConsultingType(eq(1), eq(11), any(), any()))
        .thenReturn(
            new FullConsultingTypeResponseDTO()
                .id(11)
                .tenantId(1)
                .languageFormal(true)
                .isVideoCallAllowed(true));

    mvc.perform(post(SYNC).with(admin(0L)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.updated", contains(1)));

    verify(consultingTypeService)
        .patchConsultingType(
            eq(1),
            eq(11),
            argThat(
                patch ->
                    patch.getIsVideoCallAllowed()
                        && Boolean.TRUE.equals(patch.getLanguageFormal())),
            any());
  }

  private void consultingTypeSaysCallsAreOff() {
    when(consultingTypeService.getConsultingTypesByTenantId(1))
        .thenReturn(
            new FullConsultingTypeResponseDTO()
                .id(11)
                .tenantId(1)
                .languageFormal(true)
                .isVideoCallAllowed(false));
  }

  private void verifyCallsSwitchedOnInTheConsultingType() {
    verify(consultingTypeService)
        .patchConsultingType(eq(1), eq(11), argThat(patch -> patch.getIsVideoCallAllowed()), any());
  }

  @Test
  void adminReadShowsTheConsultingTypesOwnValueSoDriftStaysVisible() throws Exception {
    store(1L, LEGACY);
    consultingTypeSaysCallsAreOff();

    mvc.perform(get("/tenantadmin/1").with(admin(0L)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.settings.extendedSettings.isVideoCallAllowed", is(false)));
  }

  @Test
  void aPlatformControlsChangeSyncsTheConsultingTypes() throws Exception {
    store(1L, LEGACY);
    consultingTypeSaysCallsAreOff();

    mvc.perform(
            put("/tenantadmin/controls")
                .with(admin(0L))
                .contentType(APPLICATION_JSON)
                .content("{\"allowedPermissionToggles\":{\"calls\":true}}"))
        .andExpect(status().isOk());

    verifyCallsSwitchedOnInTheConsultingType();
  }

  @Test
  void aTileChangeSyncsThatTraegersConsultingType() throws Exception {
    store(1L, LEGACY);
    consultingTypeSaysCallsAreOff();

    savePolicies(admin(0L));

    verifyCallsSwitchedOnInTheConsultingType();
  }

  @Test
  void aTileChangeBySingleTenantAdminLeavesTheConsultingTypeAlone() throws Exception {
    store(1L, LEGACY);
    consultingTypeSaysCallsAreOff();

    savePolicies(
        jwt()
            .jwt(
                token ->
                    token
                        .claim("tenantId", 1L)
                        .claim("realm_access", Map.of("roles", List.of("single-tenant-admin"))))
            .authorities(new SimpleGrantedAuthority("AUTHORIZATION_UPDATE_TENANT")));

    verify(consultingTypeService, never()).patchConsultingType(any(), any(), any(), any());
  }

  private void savePolicies(RequestPostProcessor caller) throws Exception {
    mvc.perform(
            put("/tenantadmin/1/permission-policies")
                .with(caller)
                .contentType(APPLICATION_JSON)
                .content("{\"tenantId\":1,\"policies\":{}}"))
        .andExpect(status().isOk());
  }

  @Test
  void syncReportsAFailureAndGoesOn() throws Exception {
    when(consultingTypeService.getConsultingTypesByTenantId(1))
        .thenThrow(new IllegalStateException("down"));

    mvc.perform(post(SYNC).with(admin(0L)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.failed", hasItem(1)));
  }

  @Test
  void syncIsRefusedForATraegerAdmin() throws Exception {
    mvc.perform(post(SYNC).with(admin(1L))).andExpect(status().isForbidden());

    verify(consultingTypeService, never()).getConsultingTypesByTenantId(any());
  }
}
