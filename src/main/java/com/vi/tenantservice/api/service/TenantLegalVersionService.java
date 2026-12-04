package com.vi.tenantservice.api.service;

import com.vi.tenantservice.api.model.TenantEntity;
import com.vi.tenantservice.api.model.TenantLegalDraftKind;
import com.vi.tenantservice.api.model.TenantLegalTextVersionEntity;
import com.vi.tenantservice.api.repository.TenantLegalTextVersionRepository;
import com.vi.tenantservice.api.util.JsonConverter;
import com.vi.tenantservice.api.validation.InputSanitizer;
import com.vi.tenantservice.config.security.AuthorisationService;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Publication history of the Träger and platform imprint and privacy policy (ORISO-Admin#270),
 * mirroring AgencyService's {@code LegalTextVersionService}. On the tenant a save is the publish,
 * so a version is written whenever a save changes the stored wording, and only then.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class TenantLegalVersionService {

  private final @NonNull TenantLegalTextVersionRepository repository;
  private final @NonNull AuthorisationService authorisationService;
  private final @NonNull InputSanitizer inputSanitizer;

  /** The published wordings before a save, captured before the converter mutates the entity. */
  public record PublishedLegalTexts(String impressum, String privacy) {
    public static final PublishedLegalTexts NONE = new PublishedLegalTexts(null, null);

    public static PublishedLegalTexts of(TenantEntity tenant) {
      return new PublishedLegalTexts(tenant.getContentImpressum(), tenant.getContentPrivacy());
    }
  }

  /** Runs the tenant save and its history writes in one transaction, so neither lands alone. */
  @Transactional
  public <T extends TenantEntity> T saveRecordingPublications(
      PublishedLegalTexts before, Supplier<T> save) {
    T saved = save.get();
    record(
        saved.getId(),
        TenantLegalDraftKind.IMPRINT,
        before.impressum(),
        saved.getContentImpressum());
    record(
        saved.getId(), TenantLegalDraftKind.PRIVACY, before.privacy(), saved.getContentPrivacy());
    return saved;
  }

  @Transactional(readOnly = true)
  public List<TenantLegalTextVersionEntity> list(Long tenantId, TenantLegalDraftKind kind) {
    return repository.findByTenantIdAndKindOrderByPublishedAtDescIdDesc(tenantId, kind);
  }

  private void record(Long tenantId, TenantLegalDraftKind kind, String before, String after) {
    if (tenantId == null || sameWording(before, after)) {
      return;
    }
    List<TenantLegalTextVersionEntity> open = repository.findLockedOpen(tenantId, kind);
    if (isBlank(after)) {
      // A withdrawn text must not stay "in force" in the history.
      if (!open.isEmpty()) {
        LocalDateTime now = now();
        open.forEach(version -> version.setSupersededAt(now));
        repository.saveAll(open);
      }
      return;
    }
    if (open.stream().anyMatch(version -> sameWording(version.getContent(), after))) {
      return;
    }
    LocalDateTime now = now();
    open.forEach(version -> version.setSupersededAt(now));
    if (!open.isEmpty()) repository.saveAll(open);
    repository.save(
        TenantLegalTextVersionEntity.builder()
            .tenantId(tenantId)
            .kind(kind)
            .content(after)
            .publishedAt(now)
            .publishedBy(publisher())
            .build());
  }

  /**
   * The Admin publishes one legal text with a full-tenant PUT built from a fresh read, so the other
   * text comes back as read (ORISO-Admin#1724). That echo passes the sanitiser and the converter
   * again, which rewrite a value stored in an older form (JSON spacing or key order, markup the
   * sanitiser normalises), although the wording is the same. Compared in that canonical form, the
   * echo is no publication.
   */
  private boolean sameWording(String stored, String saved) {
    if (Objects.equals(stored, saved)) {
      return true;
    }
    if (isBlank(stored) || isBlank(saved)) {
      return false;
    }
    var canonicalStored = canonical(stored);
    return canonicalStored != null && canonicalStored.equals(canonical(saved));
  }

  /** The language map as the update path would store it; {@code null} when it is not one. */
  private Map<String, String> canonical(String content) {
    try {
      var canonical = new HashMap<String, String>();
      JsonConverter.convertMapFromJson(content)
          .forEach(
              (language, text) ->
                  canonical.put(
                      language,
                      text == null
                          ? null
                          : inputSanitizer.sanitizeAllowingFormattingAndLinks(text)));
      return canonical;
    } catch (RuntimeException e) {
      log.debug("Legal text is not a language map; comparing it verbatim", e);
      return null;
    }
  }

  private String publisher() {
    try {
      return authorisationService.getUserId();
    } catch (RuntimeException e) {
      log.debug("No authenticated publisher for a legal text version", e);
      return null;
    }
  }

  /** Second precision: MariaDB TIMESTAMP drops the rest, and the wire format has none. */
  private static LocalDateTime now() {
    return LocalDateTime.now(ZoneOffset.UTC).truncatedTo(ChronoUnit.SECONDS);
  }

  /** The converter stores an absent language map as "{}" or "null"; neither is a wording. */
  private static boolean isBlank(String content) {
    if (content == null) return true;
    String trimmed = content.trim();
    return trimmed.isEmpty() || "{}".equals(trimmed) || "null".equals(trimmed);
  }
}
