package com.vi.tenantservice.api.config;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.matching;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;

import com.github.tomakehurst.wiremock.WireMockServer;
import io.micrometer.tracing.Span;
import io.micrometer.tracing.Tracer;
import io.opentelemetry.api.trace.SpanKind;
import io.opentelemetry.sdk.testing.exporter.InMemorySpanExporter;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import io.opentelemetry.sdk.trace.data.SpanData;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.micrometer.observation.autoconfigure.ObservationAutoConfiguration;
import org.springframework.boot.micrometer.tracing.autoconfigure.MicrometerTracingAutoConfiguration;
import org.springframework.boot.micrometer.tracing.opentelemetry.autoconfigure.OpenTelemetryTracingAutoConfiguration;
import org.springframework.boot.opentelemetry.autoconfigure.OpenTelemetrySdkAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.web.client.RestTemplate;

/**
 * Uses Spring Boot's own tracing auto-configuration, the same one the running service gets, rather
 * than handlers built by hand. It shows that a call made while a request span is active leaves
 * TenantService as a child span of that request and carries its trace id to the next service.
 */
@SpringBootTest(
    classes = {RestTemplateConfig.class, RestTemplateTracingIT.SpanCapture.class},
    webEnvironment = SpringBootTest.WebEnvironment.NONE,
    properties = "management.tracing.sampling.probability=1.0")
@ImportAutoConfiguration({
  ObservationAutoConfiguration.class,
  OpenTelemetrySdkAutoConfiguration.class,
  OpenTelemetryTracingAutoConfiguration.class,
  MicrometerTracingAutoConfiguration.class
})
class RestTemplateTracingIT {

  private static WireMockServer wireMockServer;

  @Autowired private RestTemplate restTemplate;
  @Autowired private Tracer tracer;
  @Autowired private InMemorySpanExporter exporter;
  @Autowired private SdkTracerProvider tracerProvider;

  @BeforeAll
  static void startWireMock() {
    wireMockServer = new WireMockServer(wireMockConfig().dynamicPort());
    wireMockServer.start();
  }

  @AfterAll
  static void stopWireMock() {
    if (wireMockServer != null) {
      wireMockServer.stop();
    }
  }

  @Test
  void outboundCall_shouldBeAChildOfTheActiveRequestSpanAndCarryItsTraceId() {
    wireMockServer.stubFor(get(urlEqualTo("/users/1")).willReturn(aResponse().withStatus(200)));

    Span incoming = tracer.nextSpan().name("incoming request").start();
    try (Tracer.SpanInScope ignored = tracer.withSpan(incoming)) {
      restTemplate.getForObject(wireMockServer.baseUrl() + "/users/1", String.class);
    } finally {
      incoming.end();
    }

    // Spring Boot exports spans in batches; flush so the finished spans are visible here.
    tracerProvider.forceFlush().join(5, TimeUnit.SECONDS);

    String traceId = incoming.context().traceId();
    SpanData client =
        exporter.getFinishedSpanItems().stream()
            .filter(span -> span.getKind() == SpanKind.CLIENT)
            .filter(span -> span.getTraceId().equals(traceId))
            .findFirst()
            .orElseThrow(() -> new AssertionError("no client span in the request's trace"));
    assertThat(client.getParentSpanId()).isEqualTo(incoming.context().spanId());
    wireMockServer.verify(
        getRequestedFor(urlEqualTo("/users/1"))
            .withHeader(
                "traceparent",
                matching("00-" + traceId + "-" + client.getSpanId() + "-[0-9a-f]{2}")));
  }

  @TestConfiguration(proxyBeanMethods = false)
  static class SpanCapture {

    @Bean
    InMemorySpanExporter inMemorySpanExporter() {
      return InMemorySpanExporter.create();
    }
  }
}
