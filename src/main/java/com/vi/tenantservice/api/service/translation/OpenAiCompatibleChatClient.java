package com.vi.tenantservice.api.service.translation;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

/**
 * Base client for OpenAI-compatible chat-completions APIs (OpenRouter, Mistral). Sends a
 * translation prompt instructing the model to return only the translated HTML while keeping tags,
 * structure and attributes untouched, and maps provider failures to typed {@link
 * TranslationException}s: 401/403 = TRANSLATION_KEY_INVALID, 402 = TRANSLATION_NO_CREDIT, 429 =
 * TRANSLATION_RATE_LIMITED, timeouts/5xx (and any other transport failure) =
 * TRANSLATION_PROVIDER_UNAVAILABLE.
 *
 * <p>A 429 is retried up to {@value #MAX_RATE_LIMIT_RETRIES} times, waiting what the provider asks
 * for in {@code Retry-After} (seconds or HTTP date) or else 1s, 2s, 4s; never longer than {@value
 * #MAX_BACKOFF_MILLIS} ms per wait. Every failure carries the provider's own error text, shortened
 * and with the API key and anything token-like removed, so the reason (for example OpenRouter's "No
 * endpoints found matching your data policy") reaches the log and the admin.
 */
@Slf4j
public abstract class OpenAiCompatibleChatClient implements TranslationProviderClient {

  static final int MAX_RATE_LIMIT_RETRIES = 3;
  static final long BASE_BACKOFF_MILLIS = 1_000;
  static final long MAX_BACKOFF_MILLIS = 10_000;
  static final int MAX_ERROR_DETAIL_LENGTH = 300;
  private static final Pattern TOKEN_LIKE =
      Pattern.compile("(?i)(bearer\\s+\\S+|\\bsk-[A-Za-z0-9_\\-]{6,}|\\b[A-Za-z0-9_\\-]{32,}\\b)");

  /** Waits between rate-limit retries; replaced in tests. */
  @FunctionalInterface
  interface Sleeper {
    void sleep(long millis) throws InterruptedException;
  }

  private static final String SYSTEM_PROMPT =
      """
      You are a professional translator for legal and administrative texts. \
      Translate the HTML fragment provided by the user from %s to %s. \
      Return ONLY the translated HTML. Keep every HTML tag, attribute and the document \
      structure exactly as in the input; translate only the human-readable text content. \
      Do not add explanations, comments or code fences.""";

  private final ObjectMapper objectMapper = new ObjectMapper();
  private final RestTemplate restTemplate;
  private final String baseUrl;
  private final String baseUrlVariable;
  private final String model;
  private Sleeper sleeper = Thread::sleep;

  /**
   * The base URL is explicit configuration (ORISO-Helm#368), never a built-in default. Blank
   * disables only this provider; a set but unusable value is a configuration error.
   */
  protected OpenAiCompatibleChatClient(
      String baseUrl,
      String baseUrlVariable,
      String model,
      long connectTimeoutMillis,
      long readTimeoutMillis) {
    this.baseUrlVariable = baseUrlVariable;
    this.baseUrl = StringUtils.isBlank(baseUrl) ? null : requireAbsoluteUrl(baseUrl.trim());
    this.model = model;
    var factory = new SimpleClientHttpRequestFactory();
    factory.setConnectTimeout(Duration.ofMillis(connectTimeoutMillis));
    factory.setReadTimeout(Duration.ofMillis(readTimeoutMillis));
    this.restTemplate = new RestTemplate(factory);
  }

  private String requireAbsoluteUrl(String value) {
    try {
      var uri = java.net.URI.create(value);
      if (("https".equals(uri.getScheme()) || "http".equals(uri.getScheme()))
          && StringUtils.isNotBlank(uri.getHost())) {
        return StringUtils.removeEnd(value, "/");
      }
    } catch (IllegalArgumentException e) {
      // reported below with the variable name
    }
    throw new IllegalStateException(
        baseUrlVariable + " must be an absolute http(s) URL, got: " + value);
  }

  void setSleeper(Sleeper sleeper) {
    this.sleeper = sleeper;
  }

  @Override
  public boolean isConfigured() {
    return baseUrl != null;
  }

  @Override
  public String getModel() {
    return model;
  }

  @Override
  public String translateHtml(String apiKey, String sourceLang, String targetLang, String html) {
    if (!isConfigured()) {
      throw new TranslationException(
          TranslationErrorCode.TRANSLATION_NOT_CONFIGURED,
          getProviderId(),
          "No base URL configured for provider " + getProviderId() + "; set " + baseUrlVariable);
    }
    var headers = new HttpHeaders();
    headers.setContentType(MediaType.APPLICATION_JSON);
    headers.setBearerAuth(apiKey);
    var instruction =
        SYSTEM_PROMPT.formatted(
            TranslationLanguage.describe(sourceLang), TranslationLanguage.describe(targetLang));
    if (html.contains("{{")) {
      instruction +=
          " Copy every double-brace placeholder exactly, including its spelling and braces."
              + " Keep its number of occurrences and enclosing code tags. Never add, remove or translate"
              + " placeholders such as {{newAdvisor}} or {{duration}}.";
    }
    var body =
        Map.of(
            "model",
            model,
            "temperature",
            0,
            "messages",
            List.of(
                Map.of("role", "system", "content", instruction),
                Map.of("role", "user", "content", html)));
    var request = new HttpEntity<>(body, headers);
    for (int attempt = 0; ; attempt++) {
      try {
        var response =
            restTemplate.postForEntity(baseUrl + "/chat/completions", request, String.class);
        return extractContent(response.getBody());
      } catch (HttpStatusCodeException e) {
        if (e.getStatusCode().value() == 429 && attempt < MAX_RATE_LIMIT_RETRIES) {
          waitBeforeRetry(e, attempt);
          continue;
        }
        throw mapStatusError(e, apiKey);
      } catch (ResourceAccessException e) {
        throw new TranslationException(
            TranslationErrorCode.TRANSLATION_PROVIDER_UNAVAILABLE,
            getProviderId(),
            "Provider " + getProviderId() + " unreachable or timed out: " + e.getMessage());
      } catch (RestClientException e) {
        throw new TranslationException(
            TranslationErrorCode.TRANSLATION_PROVIDER_UNAVAILABLE,
            getProviderId(),
            "Unexpected provider error from " + getProviderId() + ": " + e.getMessage());
      }
    }
  }

  private void waitBeforeRetry(HttpStatusCodeException e, int attempt) {
    var millis = backoffMillis(e.getResponseHeaders(), attempt);
    log.warn(
        "Provider {} rate limited the translation (HTTP 429); retry {} of {} in {} ms",
        getProviderId(),
        attempt + 1,
        MAX_RATE_LIMIT_RETRIES,
        millis);
    try {
      sleeper.sleep(millis);
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
      throw new TranslationException(
          TranslationErrorCode.TRANSLATION_RATE_LIMITED,
          getProviderId(),
          "Provider " + getProviderId() + " returned HTTP 429; retry interrupted");
    }
  }

  /** Retry-After (delta seconds or HTTP date) when given, else exponential; always capped. */
  static long backoffMillis(HttpHeaders headers, int attempt) {
    var exponential = BASE_BACKOFF_MILLIS << attempt;
    var retryAfter = headers == null ? null : headers.getFirst(HttpHeaders.RETRY_AFTER);
    var requested = parseRetryAfterMillis(retryAfter);
    var millis = requested >= 0 ? requested : exponential;
    return Math.min(millis, MAX_BACKOFF_MILLIS);
  }

  private static long parseRetryAfterMillis(String value) {
    if (StringUtils.isBlank(value)) {
      return -1;
    }
    var trimmed = value.trim();
    if (StringUtils.isNumeric(trimmed)) {
      try {
        return Math.multiplyExact(Long.parseLong(trimmed), 1000L);
      } catch (ArithmeticException | NumberFormatException e) {
        return MAX_BACKOFF_MILLIS;
      }
    }
    try {
      var at = ZonedDateTime.parse(trimmed, DateTimeFormatter.RFC_1123_DATE_TIME);
      return Math.max(0, Duration.between(ZonedDateTime.now(at.getZone()), at).toMillis());
    } catch (DateTimeParseException e) {
      return -1;
    }
  }

  private TranslationException mapStatusError(HttpStatusCodeException e, String apiKey) {
    var status = e.getStatusCode().value();
    var errorCode =
        switch (status) {
          case 401, 403 -> TranslationErrorCode.TRANSLATION_KEY_INVALID;
          case 402 -> TranslationErrorCode.TRANSLATION_NO_CREDIT;
          case 429 -> TranslationErrorCode.TRANSLATION_RATE_LIMITED;
          default -> TranslationErrorCode.TRANSLATION_PROVIDER_UNAVAILABLE;
        };
    var detail = errorDetail(e.getResponseBodyAsString(), apiKey);
    log.warn(
        "Provider {} refused the translation: HTTP {} ({}): {}",
        getProviderId(),
        status,
        errorCode,
        detail.isEmpty() ? "no error text" : detail);
    var message = "Provider " + getProviderId() + " returned HTTP " + status;
    return new TranslationException(
        errorCode, getProviderId(), detail.isEmpty() ? message : message + ": " + detail);
  }

  /**
   * The provider's own reason: {@code error.message} of an OpenAI-style JSON body, else the raw
   * body. The API key and anything token-like are removed and the text is shortened, so it is safe
   * for the log and the admin's error message.
   */
  String errorDetail(String body, String apiKey) {
    if (StringUtils.isBlank(body)) {
      return "";
    }
    var text = body;
    try {
      var json = objectMapper.readTree(body);
      var message = json.at("/error/message");
      if (message.isMissingNode() || message.isNull()) {
        message = json.at("/message");
      }
      if (message.isTextual()) {
        text = message.asText();
      }
    } catch (Exception notJson) {
      // keep the raw body
    }
    if (StringUtils.isNotBlank(apiKey)) {
      text = text.replace(apiKey, "[key]");
    }
    text = TOKEN_LIKE.matcher(text).replaceAll("[redacted]");
    text = StringUtils.normalizeSpace(text);
    return StringUtils.abbreviate(text, MAX_ERROR_DETAIL_LENGTH);
  }

  private String extractContent(String responseBody) {
    try {
      JsonNode content = objectMapper.readTree(responseBody).at("/choices/0/message/content");
      if (content.isMissingNode() || content.isNull()) {
        throw new TranslationException(
            TranslationErrorCode.TRANSLATION_PROVIDER_UNAVAILABLE,
            getProviderId(),
            "Provider " + getProviderId() + " returned no translation content");
      }
      return stripCodeFences(content.asText());
    } catch (TranslationException e) {
      throw e;
    } catch (Exception e) {
      throw new TranslationException(
          TranslationErrorCode.TRANSLATION_PROVIDER_UNAVAILABLE,
          getProviderId(),
          "Could not parse response of provider " + getProviderId());
    }
  }

  /** Defensively removes markdown code fences some models wrap their output in. */
  private static String stripCodeFences(String content) {
    var trimmed = content.strip();
    if (trimmed.startsWith("```")) {
      trimmed = trimmed.replaceFirst("^```[a-zA-Z]*\\R?", "");
      trimmed = StringUtils.removeEnd(trimmed.stripTrailing(), "```").stripTrailing();
    }
    return trimmed;
  }
}
