package com.vi.tenantservice.api.config;

import io.micrometer.observation.ObservationRegistry;
import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestTemplate;

/** Contains the rest template configuration. */
@Configuration
public class RestTemplateConfig {

  /**
   * RestTemplate Bean.
   *
   * <p>Uses {@link JdkClientHttpRequestFactory} rather than {@code SimpleClientHttpRequestFactory}:
   * the latter is backed by {@code HttpURLConnection}, which does not support HTTP PATCH and throws
   * {@code java.net.ProtocolException: Invalid HTTP method: PATCH}. This bean is injected into the
   * generated OpenAPI clients (see {@code ConsultingTypeServiceApiControllerFactory}, {@code
   * ApplicationSettingsApiControllerFactory}, {@code UserAdminServiceApiControllerFactory}), which
   * do exercise PATCH — e.g. {@code ConsultingTypeService#patchConsultingType}. The JDK's {@link
   * HttpClient} supports PATCH natively and does not require an extra HTTP-client dependency.
   *
   * <p>The template is built by hand, so Spring Boot's RestTemplate observation customizer never
   * reaches it. It gets the application's {@link ObservationRegistry} here instead: each outbound
   * call then becomes a client span and carries {@code traceparent}, so a trace that crosses
   * TenantService into UserService or ConsultingTypeService stays one trace in SigNoz. Query
   * strings are left out of the exported URL and URI tag (see {@link
   * QueryFreeClientRequestObservationConvention}), because they can carry tokens.
   *
   * @param observationRegistry the application's registry; absent in slim test contexts
   * @return {@link RestTemplate}
   */
  @Bean
  public RestTemplate restTemplate(ObjectProvider<ObservationRegistry> observationRegistry) {
    HttpClient httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpClient);
    factory.setReadTimeout(Duration.ofSeconds(8));
    RestTemplate restTemplate = new RestTemplate(factory);
    restTemplate.setErrorHandler(new CustomResponseErrorHandler());
    restTemplate.setObservationRegistry(
        observationRegistry.getIfAvailable(() -> ObservationRegistry.NOOP));
    restTemplate.setObservationConvention(new QueryFreeClientRequestObservationConvention());
    return restTemplate;
  }
}
