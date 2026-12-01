package com.vi.tenantservice.api.service.translation;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static com.github.tomakehurst.wiremock.stubbing.Scenario.STARTED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.github.tomakehurst.wiremock.WireMockServer;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Dev, 1 Dec 2026: the topic catalogue's "Translate missing texts with AI" failed with "Provider
 * openrouter returned HTTP 404" and "Provider mistral returned HTTP 429", and nobody could see why.
 * The provider's own error text now reaches the log and the error message (shortened, never with
 * the key), and a 429 is retried with backoff, honouring Retry-After.
 */
class OpenAiCompatibleChatClientRetryTest {

  private static final String CHAT_COMPLETIONS = "/chat/completions";
  private static final String API_KEY = "sk-or-v1-test-secret-key-1234";
  private static final String OK_BODY =
      "{\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":\"<p>Debt</p>\"}}]}";

  private static WireMockServer wireMock;

  private final List<Long> sleeps = new ArrayList<>();
  private OpenRouterClient client;

  @BeforeAll
  static void startWireMock() {
    wireMock = new WireMockServer(wireMockConfig().dynamicPort());
    wireMock.start();
  }

  @AfterAll
  static void stopWireMock() {
    wireMock.stop();
  }

  @BeforeEach
  void setUp() {
    wireMock.resetAll();
    sleeps.clear();
    client = new OpenRouterClient(wireMock.baseUrl(), "openai/gpt-4o-mini", 1000, 1500);
    client.setSleeper(sleeps::add);
  }

  private String translate() {
    return client.translateHtml(API_KEY, "de", "en", "<p>Schulden</p>");
  }

  @Test
  void translateHtml_Should_retryAfterRateLimit_andHonourRetryAfterSeconds() {
    wireMock.stubFor(
        post(urlEqualTo(CHAT_COMPLETIONS))
            .inScenario("rate limit")
            .whenScenarioStateIs(STARTED)
            .willReturn(aResponse().withStatus(429).withHeader("Retry-After", "2"))
            .willSetStateTo("free"));
    wireMock.stubFor(
        post(urlEqualTo(CHAT_COMPLETIONS))
            .inScenario("rate limit")
            .whenScenarioStateIs("free")
            .willReturn(aResponse().withStatus(200).withBody(OK_BODY)));

    assertThat(translate()).isEqualTo("<p>Debt</p>");
    assertThat(sleeps).containsExactly(2000L);
    wireMock.verify(2, postRequestedFor(urlEqualTo(CHAT_COMPLETIONS)));
  }

  @Test
  void translateHtml_Should_backOffExponentially_andGiveUpAsRateLimited() {
    wireMock.stubFor(post(urlEqualTo(CHAT_COMPLETIONS)).willReturn(aResponse().withStatus(429)));

    assertThatThrownBy(this::translate)
        .isInstanceOfSatisfying(
            TranslationException.class,
            e ->
                assertThat(e.getErrorCode())
                    .isEqualTo(TranslationErrorCode.TRANSLATION_RATE_LIMITED));
    assertThat(sleeps).containsExactly(1000L, 2000L, 4000L);
    wireMock.verify(4, postRequestedFor(urlEqualTo(CHAT_COMPLETIONS)));
  }

  @Test
  void translateHtml_Should_capALongRetryAfter() {
    wireMock.stubFor(
        post(urlEqualTo(CHAT_COMPLETIONS))
            .willReturn(aResponse().withStatus(429).withHeader("Retry-After", "3600")));

    assertThatThrownBy(this::translate).isInstanceOf(TranslationException.class);
    assertThat(sleeps).isNotEmpty().allMatch(millis -> millis <= 10_000L);
  }

  @Test
  void translateHtml_Should_notRetry_otherErrors() {
    wireMock.stubFor(post(urlEqualTo(CHAT_COMPLETIONS)).willReturn(aResponse().withStatus(404)));

    assertThatThrownBy(this::translate).isInstanceOf(TranslationException.class);
    assertThat(sleeps).isEmpty();
    wireMock.verify(1, postRequestedFor(urlEqualTo(CHAT_COMPLETIONS)));
  }

  @Test
  void translateHtml_Should_carryTheProvidersErrorMessage() {
    wireMock.stubFor(
        post(urlEqualTo(CHAT_COMPLETIONS))
            .willReturn(
                aResponse()
                    .withStatus(404)
                    .withHeader("Content-Type", "application/json")
                    .withBody(
                        "{\"error\":{\"message\":\"No endpoints found matching your data"
                            + " policy\",\"code\":404}}")));

    assertThatThrownBy(this::translate)
        .isInstanceOfSatisfying(
            TranslationException.class,
            e -> {
              assertThat(e.getErrorCode())
                  .isEqualTo(TranslationErrorCode.TRANSLATION_PROVIDER_UNAVAILABLE);
              assertThat(e.getMessage())
                  .contains("HTTP 404")
                  .contains("No endpoints found matching your data policy");
            });
  }

  @Test
  void translateHtml_Should_neverRepeatTheKey_andShortenALongBody() {
    var longTail = "x".repeat(5000);
    wireMock.stubFor(
        post(urlEqualTo(CHAT_COMPLETIONS))
            .willReturn(
                aResponse()
                    .withStatus(400) // the JDK client drops the body of a 401 without a challenge
                    .withBody(
                        "Invalid key " + API_KEY + " Bearer sk-other-token-999 " + longTail)));

    assertThatThrownBy(this::translate)
        .isInstanceOfSatisfying(
            TranslationException.class,
            e -> {
              assertThat(e.getMessage())
                  .doesNotContain(API_KEY)
                  .doesNotContain("sk-other-token-999")
                  .contains("Invalid key");
              assertThat(e.getMessage().length()).isLessThan(500);
            });
  }
}
