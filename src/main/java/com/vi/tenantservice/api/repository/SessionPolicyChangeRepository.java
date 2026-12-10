package com.vi.tenantservice.api.repository;

import com.vi.tenantservice.api.model.SessionPolicyChangeEntity;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SessionPolicyChangeRepository
    extends JpaRepository<SessionPolicyChangeEntity, Long> {

  List<SessionPolicyChangeEntity> findAllByOrderByEffectiveFromDescIdDesc();
}
