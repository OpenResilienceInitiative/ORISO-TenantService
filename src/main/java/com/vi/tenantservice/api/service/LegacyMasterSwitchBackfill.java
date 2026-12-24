package com.vi.tenantservice.api.service;

import com.vi.tenantservice.api.model.TenantEntity;
import com.vi.tenantservice.api.repository.TenantRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.util.Objects;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * ORISO-TenantService#380: repairs the stored legacy switches of every tenant at startup. Runs in
 * Java rather than as a Liquibase SQL change because the value depends on the platform and Träger
 * policies, which only the application resolves. Idempotent; each tenant is locked and updated on
 * its own, so several instances and concurrent saves are safe; a failure never stops the service.
 *
 * <p>It does not reach ConsultingTypeService: that needs a signed-in administrator. See {@code
 * TenantServiceFacade#syncConsultingSettings()}.
 */
@Component
@Slf4j
@RequiredArgsConstructor
public class LegacyMasterSwitchBackfill {

  private final @NonNull TenantRepository tenantRepository;
  private final @NonNull LegacyMasterSwitchResolver resolver;
  private final @NonNull EntityManager entityManager;
  private final @NonNull PlatformTransactionManager transactionManager;

  @EventListener(ApplicationReadyEvent.class)
  public void backfill() {
    try {
      var transaction = new TransactionTemplate(transactionManager);
      long updated =
          tenantRepository.findAllIds().stream().filter(id -> repair(id, transaction)).count();
      if (updated > 0) {
        log.info("Updated the derived legacy switches of {} tenant(s)", updated);
      }
    } catch (RuntimeException failure) {
      log.error("Legacy switch backfill failed ({})", failure.getClass().getSimpleName());
    }
  }

  private boolean repair(Long tenantId, TransactionTemplate transaction) {
    try {
      return Boolean.TRUE.equals(
          transaction.execute(
              status -> {
                var tenant =
                    entityManager.find(
                        TenantEntity.class, tenantId, LockModeType.PESSIMISTIC_WRITE);
                if (tenant == null) {
                  return false;
                }
                var repaired = resolver.withStoredLegacySwitches(tenant.getSettings(), tenantId);
                if (Objects.equals(repaired, tenant.getSettings())) {
                  return false;
                }
                tenant.setSettings(repaired);
                return true;
              }));
    } catch (RuntimeException failure) {
      // Never log the settings: they can hold credentials.
      log.warn(
          "Legacy switch backfill skipped tenant {} ({})",
          tenantId,
          failure.getClass().getSimpleName());
      return false;
    }
  }
}
