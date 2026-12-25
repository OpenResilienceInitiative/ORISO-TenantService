package com.vi.tenantservice.api.config;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.matching;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;

import com.github.tomakehurst.wiremock.WireMockServer;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationHandler;
import io.micrometer.observation.ObservationRegistry;
import io.micrometer.tracing.handler.DefaultTracingObservationHandler;
import io.micrometer.tracing.handler.PropagatingSenderTracingObservationHandler;
import io.micrometer.tracing.otel.bridge.OtelCurrentTraceContext;
import io.micrometer.tracing.otel.bridge.OtelPropagator;
import io.micrometer.tracing.otel.bridge.OtelTracer;
import io.opentelemetry.api.trace.SpanKind;
import io.opentelemetry.api.trace.propagation.W3CTraceContextPropagator;
import io.opentelemetry.context.propagation.ContextPropagators;
import io.opentelemetry.sdk.testing.exporter.InMemorySpanExporter;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import io.opentelemetry.sdk.trace.data.SpanData;
import io.opentelemetry.sdk.trace.export.SimpleSpanProcessor;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.http.client.observation.ClientRequestObservationContext;
import org.springframework.web.client.RestTemplate;

/**
 * The shared RestTemplate is used by the generated UserService and ConsultingTypeService clients.
 * Without an ObservationRegistry it creates no client span and sends no {@code traceparent}, so
 * every trace that crosses TenantService breaks into unrelated pieces in SigNoz.
 */
class RestTemplateConfigObservationTest {

  private WireMockServer wireMockServer;

  @BeforeEach
  void startWireMock() {
    wireMockServer = new WireMockServer(wireMockConfig().dynamicPort());
    wireMockServer.start();
  }

  @AfterEach
  void stopWireMock() {
    wireMockServer.stop();
  }

  @Test
  void restTemplate_shouldObserveOutboundCallsAndPropagateContext() {
    wireMockServer.stubFor(get(urlEqualTo("/users/1")).willReturn(aResponse().withStatus(200)));
    var started = new AtomicInteger();
    var registry = ObservationRegistry.create();
    registry.observationConfig().observationHandler(new HeaderInjectingHandler(started));

    RestTemplate restTemplate = new RestTemplateConfig().restTemplate(providerOf(registry));
    restTemplate.getForObject(wireMockServer.baseUrl() + "/users/1", String.class);

    assertThat(started.get()).isEqualTo(1);
    wireMockServer.verify(
        getRequestedFor(urlEqualTo("/users/1"))
            .withHeader("traceparent", equalTo("00-test-propagated")));
  }

  @Test
  void restTemplate_shouldCreateAClientSpanUnderTheCurrentSpanAndSendItsTraceparent() {
    wireMockServer.stubFor(get(urlEqualTo("/users/1")).willReturn(aResponse().withStatus(200)));
    var exporter = InMemorySpanExporter.create();
    var tracerProvider =
        SdkTracerProvider.builder().addSpanProcessor(SimpleSpanProcessor.create(exporter)).build();
    var otelTracer = tracerProvider.get("test");
    var tracer = new OtelTracer(otelTracer, new OtelCurrentTraceContext(), event -> {});
    var propagator =
        new OtelPropagator(
            ContextPropagators.create(W3CTraceContextPropagator.getInstance()), otelTracer);
    var registry = ObservationRegistry.create();
    registry
        .observationConfig()
        .observationHandler(
            new ObservationHandler.FirstMatchingCompositeObservationHandler(
                new PropagatingSenderTracingObservationHandler<>(tracer, propagator),
                new DefaultTracingObservationHandler(tracer)));
    RestTemplate restTemplate = new RestTemplateConfig().restTemplate(providerOf(registry));

    Observation.createNotStarted("incoming request", registry)
        .observe(
            () -> restTemplate.getForObject(wireMockServer.baseUrl() + "/users/1", String.class));

    SpanData parent = onlySpanOfKind(exporter, SpanKind.INTERNAL);
    SpanData client = onlySpanOfKind(exporter, SpanKind.CLIENT);
    assertThat(client.getTraceId()).isEqualTo(parent.getTraceId());
    assertThat(client.getParentSpanId()).isEqualTo(parent.getSpanId());
    wireMockServer.verify(
        getRequestedFor(urlEqualTo("/users/1"))
            .withHeader(
                "traceparent",
                matching("00-" + client.getTraceId() + "-" + client.getSpanId() + "-[0-9a-f]{2}")));
  }

  private static SpanData onlySpanOfKind(InMemorySpanExporter exporter, SpanKind kind) {
    var spans = exporter.getFinishedSpanItems().stream().filter(s -> s.getKind() == kind).toList();
    assertThat(spans).hasSize(1);
    return spans.get(0);
  }

  @Test
  void restTemplate_shouldNotExportQueryValuesInTheObservedUrlOrUriTag() {
    wireMockServer.stubFor(
        get(urlPathEqualTo("/protocol/openid-connect/logout"))
            .willReturn(aResponse().withStatus(200)));
    var keyValues = new AtomicReference<String>();
    var registry = ObservationRegistry.create();
    registry.observationConfig().observationHandler(new KeyValueCapturingHandler(keyValues));

    RestTemplate restTemplate = new RestTemplateConfig().restTemplate(providerOf(registry));
    restTemplate.getForEntity(
        wireMockServer.baseUrl() + "/protocol/openid-connect/logout?id_token_hint={hint}",
        String.class,
        "secret-id-token");

    assertThat(keyValues.get())
        .contains("/protocol/openid-connect/logout")
        .doesNotContain("secret-id-token")
        .doesNotContain("id_token_hint");
  }

  @Test
  void restTemplate_shouldStillWorkWhenNoObservationRegistryExists() {
    wireMockServer.stubFor(get(urlEqualTo("/ping")).willReturn(aResponse().withStatus(200)));

    RestTemplate restTemplate =
        new RestTemplateConfig()
            .restTemplate(
                new StaticListableBeanFactory().getBeanProvider(ObservationRegistry.class));

    restTemplate.getForObject(wireMockServer.baseUrl() + "/ping", String.class);
    wireMockServer.verify(getRequestedFor(urlEqualTo("/ping")));
  }

  private static org.springframework.beans.factory.ObjectProvider<ObservationRegistry> providerOf(
      ObservationRegistry registry) {
    var factory = new StaticListableBeanFactory();
    factory.addBean("observationRegistry", registry);
    return factory.getBeanProvider(ObservationRegistry.class);
  }

  /** Records every key value the observation exports (metric tags and span attributes). */
  private record KeyValueCapturingHandler(AtomicReference<String> keyValues)
      implements ObservationHandler<ClientRequestObservationContext> {

    @Override
    public void onStop(ClientRequestObservationContext context) {
      keyValues.set(
          context.getLowCardinalityKeyValues() + " " + context.getHighCardinalityKeyValues());
    }

    @Override
    public boolean supportsContext(Observation.Context context) {
      return context instanceof ClientRequestObservationContext;
    }
  }

  /** Stands in for the tracing handler: it writes the propagation header on the sender side. */
  private record HeaderInjectingHandler(AtomicInteger started)
      implements ObservationHandler<ClientRequestObservationContext> {

    @Override
    public void onStart(ClientRequestObservationContext context) {
      started.incrementAndGet();
      context.getSetter().set(context.getCarrier(), "traceparent", "00-test-propagated");
    }

    @Override
    public boolean supportsContext(Observation.Context context) {
      return context instanceof ClientRequestObservationContext;
    }
  }
}
