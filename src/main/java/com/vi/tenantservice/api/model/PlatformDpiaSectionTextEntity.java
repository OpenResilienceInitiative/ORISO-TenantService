package com.vi.tenantservice.api.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * One operator free-text slot of the platform DPIA (ORISO-TenantService#189). The published text is
 * public; the draft is a pending change which only the platform super admin sees.
 */
@Entity
@Table(name = "platform_dpia_section_text")
@Data
@NoArgsConstructor
public class PlatformDpiaSectionTextEntity {

  @Id
  @Enumerated(EnumType.STRING)
  @Column(name = "section", length = 40, updatable = false, nullable = false)
  private DpiaSectionKey section;

  /** Null until the slot was published for the first time. */
  @Column(name = "published_text", columnDefinition = "LONGTEXT")
  private String publishedText;

  /** Null without a pending change; empty when the pending change clears the slot. */
  @Column(name = "draft_text", columnDefinition = "LONGTEXT")
  private String draftText;

  @Column(name = "update_date", nullable = false)
  private LocalDateTime updateDate;
}
