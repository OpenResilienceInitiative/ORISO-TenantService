package com.vi.tenantservice.api.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Check;

/**
 * The short platform-level imprint and data protection note (ORISO-Admin#698). One row, maintained
 * by the platform super admin, publicly readable. Each column holds a JSON map of language to plain
 * text.
 */
@Entity
@Table(name = "platform_legal_note")
@Check(name = "ck_platform_legal_note_singleton", constraints = "id = 1")
@Data
@NoArgsConstructor
public class PlatformLegalNoteEntity {

  public static final long SINGLETON_ID = 1L;

  @Id
  @Column(name = "id", updatable = false, nullable = false)
  private Long id;

  @Column(name = "imprint", columnDefinition = "LONGTEXT")
  private String imprint;

  @Column(name = "data_protection", columnDefinition = "LONGTEXT")
  private String dataProtection;

  @Column(name = "update_date", nullable = false)
  private LocalDateTime updateDate;
}
