package com.vi.tenantservice.api.repository;

import com.vi.tenantservice.api.model.DpiaSectionKey;
import com.vi.tenantservice.api.model.PlatformDpiaSectionTextEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PlatformDpiaSectionTextRepository
    extends JpaRepository<PlatformDpiaSectionTextEntity, DpiaSectionKey> {}
