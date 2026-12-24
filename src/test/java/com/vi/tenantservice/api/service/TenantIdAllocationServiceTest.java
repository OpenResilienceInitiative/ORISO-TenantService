package com.vi.tenantservice.api.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.vi.tenantservice.api.exception.TenantIdAllocationConflictException;
import com.vi.tenantservice.api.exception.TenantIdAllocationExhaustedException;
import com.vi.tenantservice.api.model.TenantEntity;
import com.vi.tenantservice.api.model.TenantIdReservationEntity;
import com.vi.tenantservice.api.model.TenantIdReservationStatus;
import com.vi.tenantservice.api.repository.TenantIdReservationRepository;
import com.vi.tenantservice.api.repository.TenantRepository;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Unit tests for the exception classification of the tenant ID allocation (TEN-INV hardening): a
 * duplicate-key loss is a 409 conflict, an infrastructure failure must surface as-is (500), and
 * AUTO exhaustion is a 503, not a client error.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class TenantIdAllocationServiceTest {

  @Mock private TenantRepository tenantRepository;
  @Mock private TenantIdReservationRepository reservationRepository;
  @Mock private PlatformTransactionManager transactionManager;

  private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
  private TenantIdAllocationService allocationService;

  @BeforeEach
  void setUp() {
    allocationService =
        new TenantIdAllocationService(
            tenantRepository,
            reservationRepository,
            transactionManager,
            new TenantIdAllocationMetrics(registry));
    when(tenantRepository.findAllIds()).thenReturn(List.of());
    when(reservationRepository.findAllLedgerIds()).thenReturn(List.of());
    when(tenantRepository.existsById(any())).thenReturn(false);
    when(reservationRepository.existsById(any())).thenReturn(false);
  }

  @Test
  void diagnosticsDoNotExposeTheReservationProofOrItsOwner() {
    var row =
        TenantIdReservationEntity.builder()
            .tenantId(11L)
            .token("private-proof")
            .reservedBy("private-owner")
            .build();
    assertThat(row.toString()).doesNotContain("private-proof", "private-owner");
  }

  @Test
  void reserve_Should_throwConflict_When_manualInsertLosesOnDuplicateKey() {
    when(reservationRepository.saveAndFlush(any()))
        .thenThrow(new DataIntegrityViolationException("duplicate key"));

    assertThatThrownBy(() -> allocationService.reserve(5L, "admin"))
        .isInstanceOf(TenantIdAllocationConflictException.class);
  }

  @Test
  void reserve_Should_surfaceInfrastructureFailure_When_manualInsertFailsNonIntegrity() {
    when(reservationRepository.saveAndFlush(any()))
        .thenThrow(new DataAccessResourceFailureException("connection lost"));

    assertThatThrownBy(() -> allocationService.reserve(5L, "admin"))
        .isInstanceOf(DataAccessResourceFailureException.class);
  }

  @Test
  void reserve_Should_surfaceInfrastructureFailure_When_autoInsertFailsNonIntegrity() {
    when(reservationRepository.saveAndFlush(any()))
        .thenThrow(new DataAccessResourceFailureException("connection lost"));

    assertThatThrownBy(() -> allocationService.reserve(null, "admin"))
        .isInstanceOf(DataAccessResourceFailureException.class);
  }

  @Test
  void reserve_Should_throwExhausted_When_autoModeLosesEveryRace() {
    when(reservationRepository.saveAndFlush(any()))
        .thenThrow(new DataIntegrityViolationException("duplicate key"));

    assertThatThrownBy(() -> allocationService.reserve(null, "admin"))
        .isInstanceOf(TenantIdAllocationExhaustedException.class);

    verify(reservationRepository, times(TenantIdAllocationService.MAX_AUTO_ATTEMPTS))
        .saveAndFlush(any(TenantIdReservationEntity.class));
    assertThat(events("exhausted")).isEqualTo(1);
    assertThat(events("collision")).isEqualTo(TenantIdAllocationService.MAX_AUTO_ATTEMPTS);
    assertThat(events("auto_allocated")).isZero();
  }

  @Test
  void assignIdForNewTenant_Should_throwConflict_When_freshInsertLosesOnDuplicateKey() {
    when(reservationRepository.saveAndFlush(any()))
        .thenThrow(new DataIntegrityViolationException("duplicate key"));

    var entity = TenantEntity.builder().id(7L).build();
    assertThatThrownBy(() -> allocationService.assignIdForNewTenant(entity, null))
        .isInstanceOf(TenantIdAllocationConflictException.class);
  }

  @Test
  void assignIdForNewTenant_Should_surfaceInfrastructureFailure_When_freshInsertFails() {
    when(reservationRepository.saveAndFlush(any()))
        .thenThrow(new DataAccessResourceFailureException("lock wait timeout"));

    var entity = TenantEntity.builder().id(7L).build();
    assertThatThrownBy(() -> allocationService.assignIdForNewTenant(entity, null))
        .isInstanceOf(DataAccessResourceFailureException.class);
  }

  @Test
  void exhaustedException_Should_mapToServiceUnavailable() {
    var responseStatus =
        TenantIdAllocationExhaustedException.class.getAnnotation(ResponseStatus.class);

    assertThat(responseStatus).isNotNull();
    assertThat(responseStatus.value()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
  }

  @Test
  void metrics_Should_countAutoAllocationsButNotRequestedIds() {
    allocationService.reserve(null, "admin");
    allocationService.assignIdForNewTenant(TenantEntity.builder().build(), null);
    allocationService.reserve(5L, "admin");

    assertThat(events("auto_allocated")).isEqualTo(2);
    assertThat(events("collision")).isZero();
  }

  @Test
  void metrics_Should_countOneCollision_When_requestedIdIsTaken() {
    when(tenantRepository.existsById(5L)).thenReturn(true);

    assertThatThrownBy(() -> allocationService.reserve(5L, "admin"))
        .isInstanceOf(TenantIdAllocationConflictException.class);

    assertThat(events("collision")).isEqualTo(1);
  }

  @Test
  void metrics_Should_countOnlyReleasesThatFreedAnId() {
    when(reservationRepository.deleteByTenantIdAndStatus(5L, TenantIdReservationStatus.RESERVED))
        .thenReturn(1)
        .thenReturn(0);

    assertThat(allocationService.release(5L)).isTrue();
    assertThat(allocationService.release(5L)).isFalse();

    assertThat(events("released")).isEqualTo(1);
  }

  @Test
  void metrics_Should_countReleasesAndAutoAssignments_OnlyWhen_theTransactionCommits() {
    when(reservationRepository.deleteByTenantIdAndStatus(5L, TenantIdReservationStatus.RESERVED))
        .thenReturn(1);

    releaseAndAssignInTransaction(
        sync -> sync.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK));
    assertThat(events("released")).isZero();
    assertThat(events("auto_allocated")).isZero();

    releaseAndAssignInTransaction(TransactionSynchronization::afterCommit);
    assertThat(events("released")).isEqualTo(1);
    assertThat(events("auto_allocated")).isEqualTo(1);
  }

  private void releaseAndAssignInTransaction(Consumer<TransactionSynchronization> end) {
    TransactionSynchronizationManager.initSynchronization();
    try {
      allocationService.release(5L);
      allocationService.assignIdForNewTenant(TenantEntity.builder().build(), null);
      TransactionSynchronizationManager.getSynchronizations().forEach(end);
    } finally {
      TransactionSynchronizationManager.clearSynchronization();
    }
  }

  private double events(String event) {
    return registry
        .get("oriso.id.allocation.events")
        .tags("resource", "tenant", "event", event)
        .counter()
        .count();
  }
}
