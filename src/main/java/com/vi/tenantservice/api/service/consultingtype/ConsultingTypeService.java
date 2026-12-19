package com.vi.tenantservice.api.service.consultingtype;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.vi.tenantservice.api.config.apiclient.ConsultingTypeServiceApiControllerFactory;
import com.vi.tenantservice.api.exception.ConsultingSettingsOutcomeUnknownException;
import com.vi.tenantservice.api.service.ConfigurationFileLoader;
import com.vi.tenantservice.api.service.consultingtype.ConsultingSettingsTelemetry.Outcome;
import com.vi.tenantservice.api.service.httpheader.SecurityHeaderSupplier;
import com.vi.tenantservice.api.tenant.TenantResolverService;
import com.vi.tenantservice.consultingtypeservice.generated.web.model.ConsultingTypeDTO;
import com.vi.tenantservice.consultingtypeservice.generated.web.model.ConsultingTypePatchDTO;
import com.vi.tenantservice.consultingtypeservice.generated.web.model.FullConsultingTypeResponseDTO;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.SocketTimeoutException;
import java.net.http.HttpTimeoutException;
import java.util.Optional;
import java.util.function.Predicate;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpStatus;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.stereotype.Service;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.UnknownContentTypeException;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
@Slf4j
public class ConsultingTypeService {

  private final @NonNull ConsultingTypeServiceApiControllerFactory
      consultingTypeServiceApiControllerFactory;
  private final @NonNull SecurityHeaderSupplier securityHeaderSupplier;
  private final @NonNull TenantResolverService tenantResolverService;
  private final @NonNull ConfigurationFileLoader configurationFileLoader;
  private final @NonNull ConsultingSettingsTelemetry settingsTelemetry;

  static final String BUNDLED_DEFAULT_CONSULTING_TYPE =
      "consulting-type/default-consulting-type.json";

  @Value("${default.consulting.types.json.path}")
  private String defaultConsultingTypesFilePath;

  public FullConsultingTypeResponseDTO createDefaultConsultingTypes(Long tenantId) {
    return createDefaultConsultingTypes(tenantId, null);
  }

  /** A newly registered tenant needs a confirmed write before it can complete onboarding. */
  public void provisionNewTenant(Long tenantId, String creationContext) {
    var created = createDefaultConsultingTypes(tenantId, creationContext);
    requireMatchingWriteResult(Math.toIntExact(tenantId), created, null);
  }

  /**
   * Creates the Träger's own consulting type, which holds its extended settings (form of address,
   * welcome message, video calls). A configured file wins; without one the bundled default is used,
   * so a new Träger always starts with the formal form of address (A-W3).
   */
  private FullConsultingTypeResponseDTO createDefaultConsultingTypes(
      Long tenantId, String creationContext) {
    final ConsultingTypeDTO defaults;
    final int catalogueId;
    try {
      catalogueId = Math.toIntExact(tenantId);
      defaults = readDefaultConsultingType();
    } catch (IOException | IllegalStateException | ArithmeticException e) {
      // Neither the parser's rejected value nor a configured path belongs in the cause chain.
      throw new InvalidDefaults(e.getClass().getSimpleName());
    }
    if (defaults == null) {
      throw new InvalidDefaults("null document");
    }
    defaults.setTenantId(catalogueId);
    return createConsultingType(defaults, creationContext);
  }

  /** Reading the file failed before the catalogue received any request. */
  public static final class InvalidDefaults extends IllegalStateException {
    private InvalidDefaults(String category) {
      super("Could not prepare the consulting type defaults (" + category + ")");
    }
  }

  private ConsultingTypeDTO readDefaultConsultingType() throws IOException {
    var objectMapper = new ObjectMapper();
    if (StringUtils.isNotBlank(defaultConsultingTypesFilePath)) {
      final File file = configurationFileLoader.loadFrom(defaultConsultingTypesFilePath);
      if (file.exists() && !file.isDirectory()) {
        return objectMapper.readValue(file, ConsultingTypeDTO.class);
      }
      log.warn("Configured consulting type file missing, using the bundled default");
    }
    try (InputStream bundled =
        new ClassPathResource(BUNDLED_DEFAULT_CONSULTING_TYPE).getInputStream()) {
      return objectMapper.readValue(bundled, ConsultingTypeDTO.class);
    }
  }

  private FullConsultingTypeResponseDTO createConsultingType(
      ConsultingTypeDTO consultingTypeDTO, String creationContext) throws RestClientException {
    var consultingTypeControllerApi =
        consultingTypeServiceApiControllerFactory.createControllerApi();
    addDefaultHeaders(consultingTypeControllerApi.getApiClient());
    if (creationContext != null) {
      consultingTypeControllerApi
          .getApiClient()
          .addDefaultHeader(
              com.vi.tenantservice.config.security.TenantCreationContext.HEADER, creationContext);
    }
    try {
      return consultingTypeControllerApi.createConsultingType(consultingTypeDTO);
    } catch (ResponseStatusException e) {
      throw e;
    } catch (RuntimeException e) {
      // The request may already have reached the provider. Never release its ID on a lost reply.
      throw new ConsultingSettingsOutcomeUnknownException(e);
    }
  }

  public FullConsultingTypeResponseDTO patchConsultingType(
      Integer tenantId,
      Integer id,
      ConsultingTypePatchDTO consultingTypeDTO,
      Predicate<FullConsultingTypeResponseDTO> confirmsSettings)
      throws RestClientException {
    var consultingTypeControllerApi =
        consultingTypeServiceApiControllerFactory.createControllerApi();
    addDefaultHeaders(consultingTypeControllerApi.getApiClient());
    if (id == null) {
      // Let the generated client apply its input validation without counting a network attempt.
      return consultingTypeControllerApi.patchConsultingType(id, consultingTypeDTO);
    }
    var attempt = settingsTelemetry.startPatch();
    consultingTypeControllerApi
        .getApiClient()
        .addDefaultHeader(
            ConsultingSettingsTelemetry.REQUEST_ID_HEADER, attempt.requestId().toString());
    var outcome = Outcome.OTHER;
    try {
      var result = consultingTypeControllerApi.patchConsultingType(id, consultingTypeDTO);
      if (result == null) {
        outcome = Outcome.EMPTY_RESPONSE;
        return null;
      }
      outcome = Outcome.INVALID_RESPONSE;
      requireMatchingPatchResult(tenantId, id, result, confirmsSettings);
      outcome = Outcome.CONFIRMED;
      return result;
    } catch (ResponseStatusException e) {
      // The CTS response handler preserves its explicit HTTP status.
      if (e.getStatusCode().is5xxServerError()) {
        outcome = Outcome.UPSTREAM_ERROR;
        throw new ConsultingSettingsOutcomeUnknownException(e);
      }
      if (e.getStatusCode().is4xxClientError()) {
        outcome = Outcome.REFUSED;
      }
      throw e;
    } catch (RestClientException e) {
      if (unreadableResponse(e)) {
        outcome = Outcome.INVALID_RESPONSE;
        throw new ConsultingSettingsOutcomeUnknownException(e);
      }
      if (e instanceof ResourceAccessException || e.getCause() instanceof IOException) {
        outcome =
            e.contains(HttpTimeoutException.class) || e.contains(SocketTimeoutException.class)
                ? Outcome.TIMEOUT
                : Outcome.TRANSPORT_ERROR;
        throw new ConsultingSettingsOutcomeUnknownException(e);
      }
      throw e;
    } finally {
      settingsTelemetry.recordPatch(attempt, outcome);
    }
  }

  public FullConsultingTypeResponseDTO getConsultingTypesByTenantId(Integer tenantId) {
    var consultingTypeControllerApi =
        consultingTypeServiceApiControllerFactory.createControllerApi();
    addDefaultHeaders(consultingTypeControllerApi.getApiClient());
    try {
      var response =
          consultingTypeControllerApi.getFullConsultingTypeByTenantIdWithHttpInfo(tenantId);
      // Only a deliberate 204 permits a subsequent create. A broken 200 is not evidence of absence.
      if (response.getStatusCode().value() == HttpStatus.NO_CONTENT.value()) {
        return null;
      }
      var result = response.getBody();
      if (response.getStatusCode().value() != HttpStatus.OK.value()
          || result == null
          || result.getId() == null
          || !belongsToTenant(tenantId, result)) {
        throw new ResponseStatusException(
            HttpStatus.BAD_GATEWAY, "Invalid consulting type response for tenant");
      }
      return result;
    } catch (RestClientException e) {
      if (unreadableResponse(e)) {
        throw new ResponseStatusException(
            HttpStatus.BAD_GATEWAY, "Unreadable consulting type response", e);
      }
      log.error("Could not read consulting settings ({})", e.getClass().getSimpleName());
      throw e;
    }
  }

  private static boolean unreadableResponse(RestClientException exception) {
    return exception instanceof UnknownContentTypeException
        || exception.contains(HttpMessageNotReadableException.class);
  }

  public static void requireMatchingPatchResult(
      Integer tenantId,
      Integer expectedId,
      FullConsultingTypeResponseDTO type,
      Predicate<FullConsultingTypeResponseDTO> confirmsSettings) {
    requireMatchingWriteResult(tenantId, type, expectedId);
    if (!confirmsSettings.test(type)) {
      throw new ConsultingSettingsOutcomeUnknownException(
          new IllegalStateException("The response did not confirm the requested settings"));
    }
  }

  public static void requireMatchingWriteResult(
      Integer tenantId, FullConsultingTypeResponseDTO type, Integer expectedId) {
    if (type == null
        || type.getId() == null
        || (expectedId != null && !expectedId.equals(type.getId()))
        || !belongsToTenant(tenantId, type)) {
      throw new ConsultingSettingsOutcomeUnknownException(
          new IllegalStateException("The response did not identify this tenant's consulting type"));
    }
  }

  private static boolean belongsToTenant(Integer tenantId, FullConsultingTypeResponseDTO type) {
    // Older CTS responses omit tenantId. An explicit, contradictory value is never safe to use.
    return type.getTenantId() == null || type.getTenantId().equals(tenantId);
  }

  private void addDefaultHeaders(
      com.vi.tenantservice.consultingtypeservice.generated.ApiClient apiClient) {
    var headers = this.securityHeaderSupplier.getKeycloakAndCsrfHttpHeaders();

    Optional<Long> optionalTenant = tenantResolverService.tryResolve();
    optionalTenant.ifPresent(aLong -> headers.add("tenantId", aLong.toString()));
    headers.forEach((key, value) -> apiClient.addDefaultHeader(key, value.iterator().next()));
  }
}
