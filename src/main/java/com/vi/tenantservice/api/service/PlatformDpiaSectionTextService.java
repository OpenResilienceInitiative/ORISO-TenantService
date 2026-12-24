package com.vi.tenantservice.api.service;

import com.vi.tenantservice.api.model.DpiaSectionKey;
import com.vi.tenantservice.api.model.DpiaSectionStatus;
import com.vi.tenantservice.api.model.DpiaSectionTextDTO;
import com.vi.tenantservice.api.model.PlatformDpiaSectionTextEntity;
import com.vi.tenantservice.api.repository.PlatformDpiaSectionTextRepository;
import com.vi.tenantservice.api.validation.InputSanitizer;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The DPIA free texts, with the same draft model as the legal texts: a draft never changes what is
 * public until it is published.
 */
@Service
@RequiredArgsConstructor
public class PlatformDpiaSectionTextService {

  private final @NonNull PlatformDpiaSectionTextRepository repository;
  private final @NonNull InputSanitizer inputSanitizer;

  /** What the editor shows: the pending draft if there is one, else the published text. */
  public List<DpiaSectionTextDTO> getEditorSections() {
    return findAllInDocumentOrder().stream()
        .map(
            entity ->
                new DpiaSectionTextDTO()
                    .section(entity.getSection())
                    .text(
                        entity.getDraftText() != null
                            ? entity.getDraftText()
                            : entity.getPublishedText())
                    .status(
                        entity.getDraftText() != null
                            ? DpiaSectionStatus.DRAFT
                            : DpiaSectionStatus.PUBLISHED))
        .toList();
  }

  public List<DpiaSectionTextDTO> getPublishedSections() {
    return findAllInDocumentOrder().stream()
        .filter(entity -> entity.getPublishedText() != null)
        .map(
            entity ->
                new DpiaSectionTextDTO()
                    .section(entity.getSection())
                    .text(entity.getPublishedText()))
        .toList();
  }

  /**
   * Changes the listed slots only. The caller's transaction holds the master data singleton lock,
   * which serialises concurrent writers.
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public void apply(List<DpiaSectionTextDTO> sections) {
    sections.forEach(this::apply);
    repository.flush();
  }

  private void apply(DpiaSectionTextDTO change) {
    var existing = repository.findById(change.getSection());
    var entity = existing.orElseGet(() -> newEntity(change.getSection()));
    String text = sanitize(change.getText());

    if (change.getStatus() == DpiaSectionStatus.PUBLISHED) {
      entity.setPublishedText(text.isEmpty() ? null : text);
      entity.setDraftText(null);
    } else {
      String published = Objects.requireNonNullElse(entity.getPublishedText(), "");
      entity.setDraftText(text.equals(published) ? null : text);
    }

    if (entity.getPublishedText() == null
        && (entity.getDraftText() == null || entity.getDraftText().isEmpty())) {
      existing.ifPresent(repository::delete);
      return;
    }
    entity.setUpdateDate(LocalDateTime.now(ZoneOffset.UTC));
    repository.save(entity);
  }

  /** Empty for blank input, including the empty paragraph a rich-text editor leaves behind. */
  private String sanitize(String html) {
    if (html == null) {
      return "";
    }
    String sanitized = inputSanitizer.sanitizeAllowingFormattingAndLinks(html).trim();
    boolean blank =
        !sanitized.contains("<img")
            && inputSanitizer.sanitizePlainText(sanitized).replace('\u00a0', ' ').isBlank();
    return blank ? "" : sanitized;
  }

  private List<PlatformDpiaSectionTextEntity> findAllInDocumentOrder() {
    return repository.findAll().stream()
        .sorted(Comparator.comparing(PlatformDpiaSectionTextEntity::getSection))
        .toList();
  }

  private static PlatformDpiaSectionTextEntity newEntity(DpiaSectionKey section) {
    var entity = new PlatformDpiaSectionTextEntity();
    entity.setSection(section);
    return entity;
  }
}
