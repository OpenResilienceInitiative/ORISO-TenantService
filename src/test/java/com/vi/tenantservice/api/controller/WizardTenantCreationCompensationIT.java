package com.vi.tenantservice.api.controller;

import static com.vi.tenantservice.api.util.LogAssertions.assertPrivateLogs;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.vi.tenantservice.TenantServiceApplication;
import com.vi.tenantservice.api.config.apiclient.ApplicationSettingsApiControllerFactory;
import com.vi.tenantservice.api.config.apiclient.ConsultingTypeServiceApiControllerFactory;
import com.vi.tenantservice.api.facade.TenantFacadeAuthorisationService;
import com.vi.tenantservice.api.model.TenantIdReservationStatus;
import com.vi.tenantservice.api.repository.TenantIdReservationRepository;
import com.vi.tenantservice.api.repository.TenantRepository;
import com.vi.tenantservice.api.service.TenantIdAllocationService;
import com.vi.tenantservice.api.service.TenantService;
import com.vi.tenantservice.api.service.consultingtype.ApplicationSettingsService;
import com.vi.tenantservice.api.service.consultingtype.ConsultingTypeService;
import com.vi.tenantservice.api.service.consultingtype.UserAdminService;
import com.vi.tenantservice.api.service.httpheader.SecurityHeaderSupplier;
import com.vi.tenantservice.api.util.MultilingualTenantTestDataBuilder;
import com.vi.tenantservice.config.security.JwtAuthConverter;
import com.vi.tenantservice.consultingtypeservice.generated.ApiClient;
import com.vi.tenantservice.consultingtypeservice.generated.web.ConsultingTypeControllerApi;
import com.vi.tenantservice.consultingtypeservice.generated.web.model.FullConsultingTypeResponseDTO;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Stream;
import org.assertj.core.api.SoftAssertions;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.http.MockHttpInputMessage;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.server.ResponseStatusException;

@SpringBootTest(classes = TenantServiceApplication.class)
@TestPropertySource(
    properties = {
      "spring.profiles.active=testing",
      "TASK_IDENTITY_AUDIENCE=tenantservice",
      "ORISO_WIZARD_POLICY_CONTEXT_KEY=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
      "ORISO_TENANT_CREATION_CONTEXT_KEY=",
      "TASK_IDENTITY_REQUIRED_TASKS=",
      "IDENTITY_CONFIG_WIZARD_CLIENT_ID=backend-config-wizard",
      "IDENTITY_CONFIG_WIZARD_SERVICE_SUBJECT=wizard-subject",
      "IDENTITY_INVITE_RESERVATIONS_CLIENT_ID=backend-invite-reservations",
      "IDENTITY_INVITE_RESERVATIONS_SERVICE_SUBJECT=reservation-subject",
      "IDENTITY_RUNTIME_POLICY_CLIENT_ID=backend-runtime-policy",
      "IDENTITY_RUNTIME_POLICY_SERVICE_SUBJECT=policy-subject",
      "IDENTITY_NOTIFICATION_DISPATCH_CLIENT_ID=backend-notification-dispatch",
      "IDENTITY_NOTIFICATION_DISPATCH_SERVICE_SUBJECT=dispatch-subject"
    })
@Sql(scripts = {"/database/TenantServiceDatabase.sql", "/database/MultiTenantData.sql"})
class WizardTenantCreationCompensationIT {
  @Autowired private WebApplicationContext context;
  @Autowired private TenantIdAllocationService tenantIdAllocationService;
  @Autowired private TenantIdReservationRepository reservationRepository;
  @Autowired private JwtAuthConverter jwtAuthConverter;

  @MockitoBean private ApplicationSettingsService applicationSettingsService;

  @MockitoBean
  private ApplicationSettingsApiControllerFactory applicationSettingsApiControllerFactory;

  @MockitoBean
  private ConsultingTypeServiceApiControllerFactory consultingTypeServiceApiControllerFactory;

  @MockitoBean private ConsultingTypeControllerApi consultingTypeControllerApi;

  @MockitoBean private SecurityHeaderSupplier securityHeaderSupplier;
  @MockitoSpyBean private ConsultingTypeService consultingTypeService;
  @MockitoSpyBean private TenantService tenantService;
  @MockitoBean private UserAdminService userAdminService;

  @Autowired private TenantRepository tenantRepository;
  @Autowired private ConfigurableEnvironment environment;
  @Autowired private JdbcTemplate jdbc;
  private static final String KEY_PROPERTY = "ORISO_TENANT_CREATION_CONTEXT_KEY";
  private static final String OVERRIDE = "wizardProofFailure";
  private static final String VALID_KEY = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=";
  private MockMvc mvc;

  @BeforeEach
  void setUp() {
    environment.getPropertySources().remove(OVERRIDE);
    tenantRepository.findById(500L).ifPresent(tenantRepository::delete);
    reservationRepository.deleteAll();
    mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    when(consultingTypeServiceApiControllerFactory.createControllerApi())
        .thenReturn(consultingTypeControllerApi);
    when(consultingTypeControllerApi.createConsultingType(any()))
        .thenReturn(new FullConsultingTypeResponseDTO().id(1).tenantId(500));
    when(consultingTypeControllerApi.getApiClient()).thenReturn(mock(ApiClient.class));
    when(securityHeaderSupplier.getCsrfHttpHeaders()).thenReturn(mock(HttpHeaders.class));
    when(securityHeaderSupplier.getKeycloakAndCsrfHttpHeaders())
        .thenReturn(mock(HttpHeaders.class));
  }

  @AfterEach
  void tearDown() {
    environment.getPropertySources().remove(OVERRIDE);
    tenantRepository.findById(500L).ifPresent(tenantRepository::delete);
    reservationRepository.deleteAll();
  }

  @Test
  void missingBootstrapKeyCannotLeaveATenantOrConsumeItsReservation() throws Exception {
    String token = tenantIdAllocationService.reserve(500L, "original-owner").getToken();
    var wizard = task("wizard-subject", "backend-config-wizard", "config-wizard", "tenantservice");
    mvc.perform(createTenant(wizard, 500L, token, "missingproof"))
        .andExpect(status().isForbidden());
    var tenant = tenantRepository.findById(500L);
    var reservation = reservationRepository.findById(500L).orElseThrow();
    SoftAssertions.assertSoftly(
        softly -> {
          softly.assertThat(tenant).isEmpty();
          softly.assertThat(reservation.getStatus()).isEqualTo(TenantIdReservationStatus.RESERVED);
          softly.assertThat(reservation.getToken()).isEqualTo(token);
        });
    verifyNoInteractions(consultingTypeService);
  }

  @Test
  void proofBecomesValidOnlyAfterProvisioningCompletes() throws Exception {
    var token = reserveForWizard();
    var attempted = new AtomicBoolean();
    when(consultingTypeControllerApi.createConsultingType(any()))
        .thenAnswer(
            invocation -> {
              assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
              assertThat(tenantRepository.findById(500L)).isPresent();
              assertThat(tenantIdAllocationService.hasMatchingAssignment(500L, token)).isFalse();
              attempted.set(true);
              return new FullConsultingTypeResponseDTO().id(1).tenantId(500);
            });
    submitWizard(token, 200);
    assertThat(attempted).isTrue();
    assertThat(tenantIdAllocationService.hasMatchingAssignment(500L, token)).isTrue();
  }

  @Test
  void evenAFailedCleanupCannotIssueProofForAnUnconfirmedRegistration() throws Exception {
    var token = reserveForWizard();
    when(consultingTypeControllerApi.createConsultingType(any()))
        .thenThrow(new ResourceAccessException("response lost"));
    doThrow(new IllegalStateException("cleanup unavailable")).when(tenantService).delete(any());
    submitWizard(token, 502);
    assertAssigned();
    assertThat(tenantIdAllocationService.hasMatchingAssignment(500L, token)).isFalse();
    assertThat(tenantIdAllocationService.hasMatchingOpenReservation(500L, token)).isFalse();
  }

  @Test
  void anInvalidTaskClaimCannotConsumeTheReservationOrReachTheCatalogue() throws Exception {
    var token = reserveForWizard();
    var wizard =
        task(
            "wizard-subject",
            "backend-config-wizard",
            "config-wizard",
            "tenantservice",
            "private-claim");
    var reply = mvc.perform(createTenant(wizard, 500L, token, "invalidclaim")).andReturn();
    assertRestored(token);
    assertThat(tenantIdAllocationService.hasMatchingAssignment(500L, token)).isFalse();
    verify(tenantService, never()).create(any(), any());
    assertThat(reply.getResponse().getStatus()).isEqualTo(403);
    verifyNoInteractions(consultingTypeControllerApi);
  }

  @Test
  void aFailedClientSetupRestoresTheReservationBeforeAnyNetworkCall() throws Exception {
    var token = reserveForWizard();
    when(consultingTypeServiceApiControllerFactory.createControllerApi())
        .thenThrow(new IllegalStateException("unavailable client configuration"));
    submitWizard(token, 400);
    assertRestored(token);
    verifyNoInteractions(consultingTypeControllerApi);
  }

  @Test
  void checkingAdministratorRightsDoesNotDiscloseAnInvalidTenantClaim() {
    var token = reserveForWizard();
    var wizard =
        task(
            "wizard-subject",
            "backend-config-wizard",
            "config-wizard",
            "tenantservice",
            "private-claim");
    assertPrivateLogs(
        TenantFacadeAuthorisationService.class,
        () ->
            assertThatCode(() -> mvc.perform(createTenant(wizard, 500L, token, "badclaim")))
                .doesNotThrowAnyException(),
        "private-claim");
  }

  @ParameterizedTest
  @ValueSource(strings = {"invalid payload", "null payload", "invalid path"})
  void brokenDefaultsDoNotConsumeAReservation(String failure, @TempDir Path temp) throws Exception {
    var file = temp.resolve("defaults.json");
    var field = "defaultConsultingTypesFilePath";
    var original = ReflectionTestUtils.getField(consultingTypeService, field);
    var token = reserveForWizard();
    try {
      Files.writeString(
          file, failure.equals("null payload") ? "null" : "{\"tenantId\":\"invalid-id\"}");
      var path = failure.equals("invalid path") ? "invalid\0defaults" : file.toString();
      ReflectionTestUtils.setField(consultingTypeService, field, path);
      submitWizard(token, 400);
      assertRestored(token);
      verifyNoInteractions(consultingTypeServiceApiControllerFactory);
    } finally {
      ReflectionTestUtils.setField(consultingTypeService, field, original);
    }

    submitWizard(token, 200);
    assertAssigned();
  }

  @ParameterizedTest
  @ValueSource(ints = {400, 401, 403, 422})
  void catalogueRefusalPreservesTheHttpStatusAndAllowsRetry(int status) throws Exception {
    var token = reserveForWizard();
    when(consultingTypeControllerApi.createConsultingType(any()))
        .thenThrow(new ResponseStatusException(HttpStatus.valueOf(status)))
        .thenReturn(new FullConsultingTypeResponseDTO().id(1).tenantId(500));

    submitWizard(token, status);
    assertRestored(token);
    submitWizard(token, 200);
    assertAssigned();
  }

  @ParameterizedTest
  @ValueSource(strings = {"missing body", "missing ID", "different tenant"})
  void unconfirmedCreationCannotCompleteOnboarding(String reply) throws Exception {
    var token = reserveForWizard();
    FullConsultingTypeResponseDTO result =
        switch (reply) {
          case "missing body" -> null;
          case "missing ID" -> new FullConsultingTypeResponseDTO().tenantId(500);
          case "different tenant" -> new FullConsultingTypeResponseDTO().id(1).tenantId(501);
          default -> throw new AssertionError(reply);
        };
    when(consultingTypeControllerApi.createConsultingType(any())).thenReturn(result);
    submitWizard(token, 502);
    assertIncompleteAssignment(token);
  }

  @ParameterizedTest
  @ValueSource(ints = {409, 500, 503})
  void aConflictOrServerFailureKeepsTheIdAssigned(int status) throws Exception {
    var token = reserveForWizard();
    when(consultingTypeControllerApi.createConsultingType(any()))
        .thenThrow(new ResponseStatusException(HttpStatus.valueOf(status)));
    submitWizard(token, status);
    assertIncompleteAssignment(token);
  }

  @ParameterizedTest
  @MethodSource("uncertainOutcomes")
  void losingTheCatalogueResponseCannotMakeAnIdAvailableToAnotherTenant(RuntimeException failure)
      throws Exception {
    var token = reserveForWizard();
    when(consultingTypeControllerApi.createConsultingType(any())).thenThrow(failure);
    var wizard = task("wizard-subject", "backend-config-wizard", "config-wizard", "tenantservice");
    mvc.perform(createTenant(wizard, 500L, token, "provisioning"))
        .andExpect(status().isBadGateway())
        .andExpect(header().string("X-Reason", "CONSULTING_SETTINGS_OUTCOME_UNKNOWN"));
    assertIncompleteAssignment(token);
    // The configuration wizard can only create tenants for open reservations.
    submitWizard(token, 403);
    verify(consultingTypeControllerApi).createConsultingType(any());
  }

  static Stream<RuntimeException> uncertainOutcomes() {
    return Stream.of(
        new IllegalStateException("response handling interrupted"),
        new RestClientException("unusable response"),
        new ResourceAccessException("response lost"),
        new RestClientException("interrupted", new java.io.IOException()),
        new RestClientException(
            "cannot decode",
            new HttpMessageNotReadableException(
                "malformed", new MockHttpInputMessage(new byte[0]))));
  }

  private String reserveForWizard() {
    environment
        .getPropertySources()
        .addFirst(new MapPropertySource(OVERRIDE, Map.of(KEY_PROPERTY, VALID_KEY)));
    return tenantIdAllocationService.reserve(500L, "original-owner").getToken();
  }

  private void submitWizard(String token, int expected) throws Exception {
    var wizard = task("wizard-subject", "backend-config-wizard", "config-wizard", "tenantservice");
    mvc.perform(createTenant(wizard, 500L, token, "provisioning")).andExpect(status().is(expected));
  }

  private void assertRestored(String token) {
    assertThat(tenantRepository.findById(500L)).isEmpty();
    var reservation = reservationRepository.findById(500L).orElseThrow();
    assertThat(reservation.getStatus()).isEqualTo(TenantIdReservationStatus.RESERVED);
    assertThat(token.equals(reservation.getToken())).isTrue();
  }

  private void assertIncompleteAssignment(String token) {
    // No application tenant can pass the onboarding proof before DPA acceptance.
    assertThat(tenantIdAllocationService.hasMatchingAssignment(500L, token)).isFalse();
    assertThat(tenantRepository.findById(500L)).isEmpty();
    assertThat(reservationRepository.findById(500L).orElseThrow().getStatus())
        .isEqualTo(TenantIdReservationStatus.ASSIGNED);
  }

  private void assertAssigned() {
    assertThat(tenantRepository.findById(500L)).isPresent();
    assertThat(reservationRepository.findById(500L).orElseThrow().getStatus())
        .isEqualTo(TenantIdReservationStatus.ASSIGNED);
  }

  @Test
  void signingFailureAfterPersistenceRestoresOnlyTheOriginalReservationAndAllowsRetry()
      throws Exception {
    String token = tenantIdAllocationService.reserve(500L, "original-owner").getToken();
    String unrelatedToken = tenantIdAllocationService.reserve(501L, "other-owner").getToken();
    var persistedAtSigning = new AtomicBoolean();
    environment
        .getPropertySources()
        .addFirst(
            new MapPropertySource(OVERRIDE, Map.of(KEY_PROPERTY, VALID_KEY)) {
              @Override
              public Object getProperty(String name) {
                if (!KEY_PROPERTY.equals(name)) return null;
                if (jdbc.queryForObject("select count(*) from tenant where id=500", Integer.class)
                    == 0) {
                  return VALID_KEY;
                }
                persistedAtSigning.set(
                    "ASSIGNED"
                            .equals(
                                jdbc.queryForObject(
                                    "select status from tenant_id_reservation where tenant_id=500",
                                    String.class))
                        && token.equals(
                            jdbc.queryForObject(
                                "select token from tenant_id_reservation where tenant_id=500",
                                String.class)));
                return "";
              }
            });
    org.assertj.core.api.Assertions.assertThat(
            VALID_KEY.equals(environment.getProperty(KEY_PROPERTY)))
        .isTrue();
    var wizard = task("wizard-subject", "backend-config-wizard", "config-wizard", "tenantservice");
    mvc.perform(createTenant(wizard, 500L, token, "lateproof")).andExpect(status().isForbidden());
    org.assertj.core.api.Assertions.assertThat(persistedAtSigning).isTrue();
    org.assertj.core.api.Assertions.assertThat(
            jdbc.queryForObject("select count(*) from tenant where id=500", Integer.class))
        .isZero();
    org.assertj.core.api.Assertions.assertThat(
            jdbc.queryForObject(
                "select status from tenant_id_reservation where tenant_id=500", String.class))
        .isEqualTo("RESERVED");
    org.assertj.core.api.Assertions.assertThat(
            token.equals(
                jdbc.queryForObject(
                    "select token from tenant_id_reservation where tenant_id=500", String.class)))
        .isTrue();
    org.assertj.core.api.Assertions.assertThat(
            jdbc.queryForObject(
                "select status from tenant_id_reservation where tenant_id=501", String.class))
        .isEqualTo("RESERVED");
    org.assertj.core.api.Assertions.assertThat(
            unrelatedToken.equals(
                jdbc.queryForObject(
                    "select token from tenant_id_reservation where tenant_id=501", String.class)))
        .isTrue();
    verifyNoInteractions(consultingTypeService);

    environment.getPropertySources().remove(OVERRIDE);
    environment
        .getPropertySources()
        .addFirst(new MapPropertySource(OVERRIDE, Map.of(KEY_PROPERTY, VALID_KEY)));
    mvc.perform(createTenant(wizard, 500L, token, "lateproof")).andExpect(status().isOk());
    org.assertj.core.api.Assertions.assertThat(tenantRepository.findById(500L)).isPresent();
    org.assertj.core.api.Assertions.assertThat(
            reservationRepository.findById(500L).orElseThrow().getStatus())
        .isEqualTo(TenantIdReservationStatus.ASSIGNED);
  }

  private RequestPostProcessor task(String subject, String client, String role, String audience) {
    return task(subject, client, role, audience, 0L);
  }

  private RequestPostProcessor task(
      String subject, String client, String role, String audience, Object tenantId) {
    return jwt()
        .jwt(
            token ->
                token
                    .issuer("https://identity.example/realms/test")
                    .subject(subject)
                    .claim("azp", client)
                    .audience(List.of(audience))
                    .issuedAt(Instant.now().minusSeconds(10))
                    .expiresAt(Instant.now().plusSeconds(60))
                    .claim("tenantId", tenantId)
                    .claim("realm_access", Map.of("roles", Arrays.asList(role.split(",")))))
        .authorities(token -> jwtAuthConverter.convert(token).getAuthorities());
  }

  private RequestBuilder createTenant(
      RequestPostProcessor caller, Long id, String reservationToken, String subdomain) {
    var builder =
        new MultilingualTenantTestDataBuilder()
            .withName("onboarded " + subdomain)
            .withSubdomain(subdomain)
            .withLicensing();
    if (id != null) {
      builder.withId(id);
    }
    if (reservationToken != null) {
      builder.withTenantIdReservationToken(reservationToken);
    }
    return post("/tenantadmin")
        .with(caller)
        .contentType(APPLICATION_JSON)
        .content(builder.jsonify());
  }
}
