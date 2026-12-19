package com.vi.tenantservice.api.service.consultingtype;

import static com.vi.tenantservice.api.util.LogAssertions.assertPrivateLogs;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.vi.tenantservice.api.config.apiclient.ConsultingTypeServiceApiControllerFactory;
import com.vi.tenantservice.api.exception.ConsultingSettingsOutcomeUnknownException;
import com.vi.tenantservice.api.service.ConfigurationFileLoader;
import com.vi.tenantservice.api.service.httpheader.SecurityHeaderSupplier;
import com.vi.tenantservice.api.tenant.TenantResolverService;
import com.vi.tenantservice.consultingtypeservice.generated.ApiClient;
import com.vi.tenantservice.consultingtypeservice.generated.web.ConsultingTypeControllerApi;
import com.vi.tenantservice.consultingtypeservice.generated.web.model.ConsultingTypeDTO;
import com.vi.tenantservice.consultingtypeservice.generated.web.model.FullConsultingTypeResponseDTO;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.RestClientException;

/**
 * A new Träger needs its own consulting type, or the form of address (and every other extended
 * setting) has nowhere to live. No deployment configures {@code
 * default.consulting.types.json.path}, so the service must fall back to the default it ships with.
 */
@ExtendWith(MockitoExtension.class)
class ConsultingTypeServiceDefaultTest {

  @Mock ConsultingTypeServiceApiControllerFactory controllerFactory;
  @Mock SecurityHeaderSupplier securityHeaderSupplier;
  @Mock TenantResolverService tenantResolverService;
  @Mock ConsultingSettingsTelemetry telemetry;
  @Mock ConsultingTypeControllerApi controllerApi;
  @Mock ApiClient apiClient;

  ConsultingTypeService service;

  @BeforeEach
  void setUp() {
    service =
        new ConsultingTypeService(
            controllerFactory,
            securityHeaderSupplier,
            tenantResolverService,
            new ConfigurationFileLoader(),
            telemetry);
    when(controllerFactory.createControllerApi()).thenReturn(controllerApi);
    when(controllerApi.getApiClient()).thenReturn(apiClient);
    when(securityHeaderSupplier.getKeycloakAndCsrfHttpHeaders()).thenReturn(new HttpHeaders());
    when(tenantResolverService.tryResolve()).thenReturn(Optional.empty());
  }

  @Test
  void invalidDefaultsStayPrivateAndCanBeCorrectedBeforeRetrying(@TempDir Path temp)
      throws IOException {
    var config = temp.resolve("default.json");
    Files.writeString(config, "{\"tenantId\":\"private-default\"}");
    ReflectionTestUtils.setField(service, "defaultConsultingTypesFilePath", config.toString());

    assertPrivateLogs(
        ConsultingTypeService.class,
        () ->
            assertThatThrownBy(() -> service.createDefaultConsultingTypes(7L))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageNotContaining("private-default")
                .hasNoCause(),
        "private-default");
    verifyNoInteractions(controllerFactory);

    Files.writeString(config, "{\"slug\":\"corrected\"}");
    var created = new FullConsultingTypeResponseDTO().id(42).tenantId(7);
    when(controllerApi.createConsultingType(any())).thenReturn(created);
    assertThat(service.createDefaultConsultingTypes(7L)).isSameAs(created);
    verify(controllerApi).createConsultingType(any());
  }

  @Test
  void creatingSettingsPropagatesFailuresWithoutLoggingTheRequestOrResponse() {
    var failure = new RestClientException("private-upstream-body");
    when(controllerApi.createConsultingType(any())).thenThrow(failure);

    assertPrivateLogs(
        ConsultingTypeService.class,
        () ->
            assertThatThrownBy(() -> service.createDefaultConsultingTypes(7L))
                .isInstanceOf(ConsultingSettingsOutcomeUnknownException.class)
                .hasCause(failure),
        "private-upstream-body",
        "ConsultingTypeDTO",
        "welcomeMessage");
  }

  @Test
  void tenantIdOutsideTheCatalogueRangeNeverWrapsToAnotherTenant() {
    var tooLarge = (1L << 32) + 7;
    assertThatThrownBy(() -> service.createDefaultConsultingTypes(tooLarge))
        .isInstanceOf(IllegalStateException.class);
    verifyNoInteractions(controllerFactory);
    var created = new FullConsultingTypeResponseDTO().id(23).tenantId(Integer.MAX_VALUE);
    when(controllerApi.createConsultingType(any())).thenReturn(created);
    assertThat(service.createDefaultConsultingTypes((long) Integer.MAX_VALUE)).isSameAs(created);
    var sent = ArgumentCaptor.forClass(ConsultingTypeDTO.class);
    verify(controllerApi).createConsultingType(sent.capture());
    assertThat(sent.getValue().getTenantId()).isEqualTo(Integer.MAX_VALUE);
  }

  @Test
  void loadingSettingsPropagatesFailuresWithoutLoggingTheResponse() {
    var failure = new RestClientException("private-upstream-body");
    when(controllerApi.getFullConsultingTypeByTenantIdWithHttpInfo(7)).thenThrow(failure);

    assertPrivateLogs(
        ConsultingTypeService.class,
        () -> assertThatThrownBy(() -> service.getConsultingTypesByTenantId(7)).isSameAs(failure),
        "private-upstream-body");
  }

  @Test
  void createsTheBundledDefaultWithFormalAddressWhenNoPathIsConfigured() {
    ReflectionTestUtils.setField(service, "defaultConsultingTypesFilePath", "");
    var created = new FullConsultingTypeResponseDTO().id(42).tenantId(7).languageFormal(true);
    when(controllerApi.createConsultingType(any())).thenReturn(created);

    var result = service.createDefaultConsultingTypes(7L);

    var sent = ArgumentCaptor.forClass(ConsultingTypeDTO.class);
    verify(controllerApi).createConsultingType(sent.capture());
    assertThat(sent.getValue().getTenantId()).isEqualTo(7);
    assertThat(sent.getValue().getLanguageFormal()).isTrue();
    assertThat(sent.getValue().getSlug()).isNotBlank();
    assertThat(result).isSameAs(created);
  }

  @Test
  void createsTheBundledDefaultWhenTheConfiguredFileIsMissing() {
    ReflectionTestUtils.setField(
        service, "defaultConsultingTypesFilePath", "/does/not/exist/consulting-type.json");
    when(controllerApi.createConsultingType(any()))
        .thenReturn(new FullConsultingTypeResponseDTO().id(43));

    assertPrivateLogs(
        ConsultingTypeService.class,
        () -> service.createDefaultConsultingTypes(8L),
        "/does/not/exist",
        "tenant 8");

    var sent = ArgumentCaptor.forClass(ConsultingTypeDTO.class);
    verify(controllerApi).createConsultingType(sent.capture());
    assertThat(sent.getValue().getTenantId()).isEqualTo(8);
    assertThat(sent.getValue().getLanguageFormal()).isTrue();
  }

  /**
   * The ConsultingTypeService converter dereferences registration.notes, registration
   * .mandatoryFields and welcomeMessage.welcomeMessageText without null checks, so a default
   * without them fails every Träger creation with HTTP 500 (E2E J03, 2 Dec).
   */
  @Test
  void sendsEveryRegistrationBlockTheConsultingTypeServiceRequires() {
    ReflectionTestUtils.setField(service, "defaultConsultingTypesFilePath", "");
    when(controllerApi.createConsultingType(any()))
        .thenReturn(new FullConsultingTypeResponseDTO().id(44));

    service.createDefaultConsultingTypes(9L);

    var sent = ArgumentCaptor.forClass(ConsultingTypeDTO.class);
    verify(controllerApi).createConsultingType(sent.capture());
    var registration = sent.getValue().getRegistration();
    assertThat(registration).isNotNull();
    assertThat(registration.getNotes()).isNotNull();
    assertThat(registration.getMandatoryFields()).isNotNull();
    assertThat(registration.getMandatoryFields().getAge()).isFalse();
    assertThat(registration.getMandatoryFields().getState()).isFalse();
    assertThat(sent.getValue().getWelcomeMessage().getWelcomeMessageText()).isNotNull();
  }

  /**
   * The ConsultingTypeService maps its create response without null checks on {@code roles}, {@code
   * roles.consultant} and {@code urls}; it stores the consulting type first, so a missing block
   * leaves an orphan and answers 500 (J03 on Dev, 2 Dec, after #426).
   */
  @Test
  void sendsTheRolesAndUrlsBlocksTheCreateResponseNeeds() {
    ReflectionTestUtils.setField(service, "defaultConsultingTypesFilePath", "");
    when(controllerApi.createConsultingType(any()))
        .thenReturn(new FullConsultingTypeResponseDTO().id(45));

    service.createDefaultConsultingTypes(10L);

    var sent = ArgumentCaptor.forClass(ConsultingTypeDTO.class);
    verify(controllerApi).createConsultingType(sent.capture());
    assertThat(sent.getValue().getUrls()).isNotNull();
    assertThat(sent.getValue().getRoles()).isNotNull();
    assertThat(sent.getValue().getRoles().getConsultant()).isNotNull();
    assertThat(sent.getValue().getRoles().getConsultant().getRoleSets())
        .containsEntry("defaultRole", List.of("consultant"));
  }

  /**
   * Every path the ConsultingTypeService create path dereferences without a null check, read from
   * the JSON this service actually sends: ConsultingTypeConverter.convert(ConsultingTypeDTO) and
   * FullConsultingTypeMapper / ConsultingTypeMapper (CTS dev, 2 Dec). Mandatory blocks must exist;
   * an optional block that is sent must be complete, or the CTS stores the type and answers 500.
   */
  @Test
  void bundledDefaultCoversEveryPathTheConsultingTypeServiceDereferences() throws Exception {
    ReflectionTestUtils.setField(service, "defaultConsultingTypesFilePath", "");
    when(controllerApi.createConsultingType(any()))
        .thenReturn(new FullConsultingTypeResponseDTO().id(46));

    service.createDefaultConsultingTypes(11L);

    var sent = ArgumentCaptor.forClass(ConsultingTypeDTO.class);
    verify(controllerApi).createConsultingType(sent.capture());
    JsonNode wire = new ObjectMapper().valueToTree(sent.getValue());

    // Mandatory: dereferenced unconditionally by the converter or the response mapper.
    assertThat(wire.path("slug").asText()).isNotBlank();
    assertPresent(wire, "registration", "notes");
    assertPresent(wire, "registration", "mandatoryFields");
    assertPresent(wire, "urls");
    assertThat(wire.path("roles").path("consultant").isObject()).isTrue();
    assertThat(wire.path("roles").path("consultant").size()).isPositive();

    // Optional: null is safe, but a block that is sent must carry its nested paths.
    assertCompleteIfSent(wire, "notifications", "teamSessions", "newMessage");
    assertCompleteIfSent(wire, "welcomeScreen", "anonymous");
    assertCompleteIfSent(wire, "requiredComponents", "age", "options");
    assertCompleteIfSent(wire, "requiredComponents", "state");
  }

  private static void assertPresent(JsonNode root, String... path) {
    JsonNode node = root;
    for (String segment : path) {
      node = node.path(segment);
      assertThat(node.isMissingNode() || node.isNull())
          .as("CTS dereferences %s", String.join(".", path))
          .isFalse();
    }
  }

  private static void assertCompleteIfSent(JsonNode root, String block, String... nested) {
    JsonNode node = root.path(block);
    if (node.isMissingNode() || node.isNull()) {
      return;
    }
    String[] path = new String[nested.length + 1];
    path[0] = block;
    System.arraycopy(nested, 0, path, 1, nested.length);
    assertPresent(root, path);
  }
}
