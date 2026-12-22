package com.vi.tenantservice.api.repository;

import com.vi.tenantservice.api.model.PlatformLegalNoteEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface PlatformLegalNoteRepository extends JpaRepository<PlatformLegalNoteEntity, Long> {

  /** Creates the fixed row or locks it until the caller's transaction commits. */
  @Modifying
  @Query(
      value =
          """
      INSERT INTO platform_legal_note (id, update_date)
      VALUES (1, CURRENT_TIMESTAMP)
      ON DUPLICATE KEY UPDATE id = 1
      """,
      nativeQuery = true)
  void initializeSingletonForUpdate();
}
