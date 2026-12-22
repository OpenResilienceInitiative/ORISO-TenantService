package com.vi.tenantservice.api.service;

import com.vi.tenantservice.api.model.PlatformLegalNoteDTO;
import com.vi.tenantservice.api.model.PlatformLegalNoteEntity;
import com.vi.tenantservice.api.repository.PlatformLegalNoteRepository;
import com.vi.tenantservice.api.util.JsonConverter;
import com.vi.tenantservice.api.validation.InputSanitizer;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Reads and replaces the platform legal note singleton (ORISO-Admin#698). The note is plain text:
 * markup is removed on write and clients render it escaped. A blank text is not stored, so clients
 * fall back to their shipped default.
 */
@Service
@RequiredArgsConstructor
public class PlatformLegalNoteService {

  static final int MAX_TEXT_LENGTH = 4000;
  private static final Pattern LANGUAGE_KEY = Pattern.compile("[a-z]{2}(@informal)?");

  private final @NonNull PlatformLegalNoteRepository platformLegalNoteRepository;
  private final @NonNull InputSanitizer inputSanitizer;

  public PlatformLegalNoteDTO getNote() {
    return platformLegalNoteRepository
        .findById(PlatformLegalNoteEntity.SINGLETON_ID)
        .map(this::toDto)
        .orElseGet(() -> toDto(new PlatformLegalNoteEntity()));
  }

  @Transactional
  public PlatformLegalNoteDTO updateNote(PlatformLegalNoteDTO note) {
    var imprint = clean(note.getImprint());
    var dataProtection = clean(note.getDataProtection());
    platformLegalNoteRepository.initializeSingletonForUpdate();
    var entity =
        platformLegalNoteRepository.findById(PlatformLegalNoteEntity.SINGLETON_ID).orElseThrow();
    entity.setImprint(JsonConverter.convertToJson(imprint));
    entity.setDataProtection(JsonConverter.convertToJson(dataProtection));
    entity.setUpdateDate(LocalDateTime.now(ZoneOffset.UTC));
    return toDto(platformLegalNoteRepository.save(entity));
  }

  private PlatformLegalNoteDTO toDto(PlatformLegalNoteEntity entity) {
    return new PlatformLegalNoteDTO()
        .imprint(JsonConverter.convertMapFromJson(entity.getImprint()))
        .dataProtection(JsonConverter.convertMapFromJson(entity.getDataProtection()));
  }

  private Map<String, String> clean(Map<String, String> texts) {
    var cleaned = new LinkedHashMap<String, String>();
    if (texts == null) {
      return cleaned;
    }
    texts.forEach(
        (language, text) -> {
          if (!LANGUAGE_KEY.matcher(language).matches()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown language key");
          }
          var plain = inputSanitizer.sanitizePlainText(text);
          if (plain == null || plain.isBlank()) {
            return;
          }
          if (plain.length() > MAX_TEXT_LENGTH) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Text is too long");
          }
          cleaned.put(language, plain.replace("\r\n", "\n").strip());
        });
    return cleaned;
  }
}
