package com.vi.tenantservice.api.repository;

import com.vi.tenantservice.api.model.SessionPolicyChangeEntity;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SessionPolicyChangeRepository
    extends JpaRepository<SessionPolicyChangeEntity, Long> {

  /** Newest first; lines of one save share {@code effectiveFrom} and keep insertion order. */
  List<SessionPolicyChangeEntity> findTop500ByOrderByEffectiveFromDescIdAsc();
}
