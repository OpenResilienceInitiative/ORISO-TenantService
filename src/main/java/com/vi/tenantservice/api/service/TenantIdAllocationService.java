package com.vi.tenantservice.api.service;

import com.vi.tenantservice.api.exception.TenantIdAllocationConflictException;
import com.vi.tenantservice.api.exception.TenantIdAllocationExhaustedException;
import com.vi.tenantservice.api.model.TenantEntity;
import com.vi.tenantservice.api.model.TenantIdAllocationStatus;
import com.vi.tenantservice.api.model.TenantIdReservationEntity;
import com.vi.tenantservice.api.model.TenantIdReservationStatus;
import com.vi.tenantservice.api.repository.TenantIdReservationRepository;
import com.vi.tenantservice.api.repository.TenantRepository;
import com.vi.tenantservice.api.service.TenantIdAllocationMetrics.Event;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Authoritative allocation of tenant IDs (TEN-INV-U1, ORISO-TenantService#143).
 *
 * <p>An ID is FREE, RESERVED (held by an open invite) or ASSIGNED (consumed by a real tenant).
 * Every reservation and every new tenant creation writes a row into the {@code
 * tenant_id_reservation} ledger inside the allocating transaction, so the ledger's primary key -
 * not an application-level check - guarantees that an ID is handed out exactly once. AUTO mode
 * assigns the smallest currently free ID; a lost race on the primary key is retried with the next
 * candidate in a fresh transaction.
 */
@Service
@Slf4j
public class TenantIdAllocationService {

  /** Tenant ID 0 is the technical tenant and never assignable. */
  private static final long MIN_ASSIGNABLE_TENANT_ID = 1L;

  /** Shared retry budget for AUTO allocation, also used by the facade's create-retry loop. */
  public static final int MAX_AUTO_ATTEMPTS = 20;

  private final TenantRepository tenantRepository;
  private final TenantIdReservationRepository reservationRepository;
  private final TransactionTemplate requiresNewTransaction;
  private final TenantIdAllocationMetrics metrics;

  public TenantIdAllocationService(
      TenantRepository tenantRepository,
      TenantIdReservationRepository reservationRepository,
      PlatformTransactionManager transactionManager,
      TenantIdAllocationMetrics metrics) {
    this.tenantRepository = tenantRepository;
    this.reservationRepository = reservationRepository;
    this.requiresNewTransaction = new TransactionTemplate(transactionManager);
    this.requiresNewTransaction.setPropagationBehavior(
        TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    this.metrics = metrics;
  }

  /** Returns the allocation status of a single tenant ID. */
  public TenantIdAllocationStatus getStatus(long tenantId) {
    if (tenantId < MIN_ASSIGNABLE_TENANT_ID) {
      return TenantIdAllocationStatus.ASSIGNED;
    }
    Optional<TenantIdReservationEntity> ledgerRow = reservationRepository.findById(tenantId);
    if (ledgerRow.isPresent()) {
      return ledgerRow.get().getStatus() == TenantIdReservationStatus.RESERVED
          ? TenantIdAllocationStatus.RESERVED
          : TenantIdAllocationStatus.ASSIGNED;
    }
    return tenantRepository.existsById(tenantId)
        ? TenantIdAllocationStatus.ASSIGNED
        : TenantIdAllocationStatus.FREE;
  }

  @Transactional(readOnly = true)
  public boolean hasMatchingAssignment(long tenantId, String token) {
    return reservationRepository
        .findMatchingAssignmentProof(tenantId, TenantIdReservationStatus.ASSIGNED, token)
        // The database collation can equate strings that are distinct proofs.
        .filter(token::equals)
        .isPresent();
  }

  /**
   * Returns the next free tenant ID from {@code from} (exclusive) in the given direction, skipping
   * assigned and reserved IDs. Empty if no free ID exists in that direction.
   */
  public Optional<Long> nextFreeId(long from, boolean upwards) {
    Set<Long> usedIds = loadUsedIds();
    if (upwards) {
      long candidate = Math.max(from + 1, MIN_ASSIGNABLE_TENANT_ID);
      while (usedIds.contains(candidate)) {
        candidate++;
      }
      return Optional.of(candidate);
    }
    long candidate = from - 1;
    while (candidate >= MIN_ASSIGNABLE_TENANT_ID && usedIds.contains(candidate)) {
      candidate--;
    }
    return candidate >= MIN_ASSIGNABLE_TENANT_ID ? Optional.of(candidate) : Optional.empty();
  }

  /**
   * Reserves a tenant ID for an open invite. With {@code requestedId == null} (AUTO mode) the
   * smallest currently free ID is reserved; a concurrent loser on the ledger's primary key retries
   * with the next candidate. For a specific ID a conflict is reported as {@link
   * TenantIdAllocationConflictException}.
   */
  public TenantIdReservationEntity reserve(Long requestedId, String reservedBy) {
    if (requestedId != null) {
      if (requestedId < MIN_ASSIGNABLE_TENANT_ID) {
        throw new TenantIdAllocationConflictException(
            "Tenant ID " + requestedId + " is not assignable");
      }
      return insertReservationInNewTransaction(requestedId, reservedBy);
    }
    return reserveSmallestFreeId(reservedBy);
  }

  private TenantIdReservationEntity reserveSmallestFreeId(String reservedBy) {
    for (int attempt = 1; attempt <= MAX_AUTO_ATTEMPTS; attempt++) {
      long candidate = smallestFreeId();
      try {
        var reservation = insertReservationInNewTransaction(candidate, reservedBy);
        metrics.record(Event.AUTO_ALLOCATED);
        return reservation;
      } catch (TenantIdAllocationConflictException e) {
        log.info(
            "Lost the race for AUTO tenant ID {} (attempt {}/{}), retrying with next candidate",
            candidate,
            attempt,
            MAX_AUTO_ATTEMPTS);
      }
    }
    recordExhausted();
    throw new TenantIdAllocationExhaustedException(
        "Could not auto-reserve a tenant ID after " + MAX_AUTO_ATTEMPTS + " attempts");
  }

  private TenantIdReservationEntity insertReservationInNewTransaction(
      long tenantId, String reservedBy) {
    try {
      return requiresNewTransaction.execute(
          transactionStatus -> {
            assertIdIsFree(tenantId);
            return reservationRepository.saveAndFlush(
                newLedgerRow(tenantId, TenantIdReservationStatus.RESERVED, reservedBy));
          });
    } catch (DataIntegrityViolationException e) {
      // only a lost duplicate-key race is a conflict; infrastructure failures (connection
      // loss, lock-wait timeout, ...) must surface as 500 instead of blaming the ID
      throw collision("Tenant ID " + tenantId + " is already assigned or reserved", e);
    }
  }

  /** Also called by the facade, whose create-retry loop has the same budget. */
  public void recordExhausted() {
    metrics.record(Event.EXHAUSTED);
  }

  private TenantIdAllocationConflictException collision(String message, Throwable cause) {
    metrics.record(Event.COLLISION);
    return new TenantIdAllocationConflictException(message, cause);
  }

  private boolean recordRelease(boolean released) {
    if (released) {
      metrics.recordAfterCommit(Event.RELEASED);
    }
    return released;
  }

  /**
   * Releases an unconsumed reservation so the ID becomes assignable again. Returns {@code false} if
   * no open reservation exists for the ID (assigned IDs are not releasable).
   */
  @Transactional
  public boolean release(long tenantId) {
    return recordRelease(
        reservationRepository.deleteByTenantIdAndStatus(
                tenantId, TenantIdReservationStatus.RESERVED)
            > 0);
  }

  @Transactional
  public boolean releaseWithProof(long tenantId, String token) {
    if (token == null || token.isBlank() || !releaseMatchingReservation(tenantId, token)) {
      throw new org.springframework.security.access.AccessDeniedException(
          "Reservation ownership proof required");
    }
    return true;
  }

  /** Deletes only the open reservation matching the proof. A retry can find no matching row. */
  @Transactional
  public boolean releaseMatchingReservation(long tenantId, String token) {
    return recordRelease(
        reservationRepository.deleteWithProof(tenantId, TenantIdReservationStatus.RESERVED, token)
            > 0);
  }

  @Transactional(readOnly = true)
  public boolean hasMatchingOpenReservation(long tenantId, String token) {
    return reservationRepository
        .findMatchingReservationProof(tenantId, TenantIdReservationStatus.RESERVED, token)
        // The database collation can equate strings that are distinct proofs.
        .filter(token::equals)
        .isPresent();
  }

  /**
   * Assigns the definitive ID to a tenant that is about to be created, inside the creating
   * transaction (atomic consumption).
   *
   * <ul>
   *   <li>A supplied proof always requires a specific, open reservation.
   *   <li>ID not set: AUTO mode - the smallest currently free ID is assigned and recorded in the
   *       ledger. The ledger's primary key resolves races; the caller may retry on conflict.
   *   <li>ID set and FREE: recorded in the ledger and assigned.
   *   <li>ID set and RESERVED: consumed only when the matching reservation token is presented,
   *       otherwise rejected with a conflict.
   *   <li>ID set and ASSIGNED: rejected with a conflict.
   * </ul>
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public void assignIdForNewTenant(TenantEntity entity, String reservationToken) {
    if (entity.getId() == null) {
      requireNoReservationProof(reservationToken);
      long candidate = smallestFreeId();
      insertAssignedLedgerRow(candidate);
      entity.setId(candidate);
      metrics.recordAfterCommit(Event.AUTO_ALLOCATED);
      return;
    }

    long requestedId = entity.getId();
    if (requestedId < MIN_ASSIGNABLE_TENANT_ID) {
      throw new TenantIdAllocationConflictException(
          "Tenant ID " + requestedId + " is not assignable");
    }
    Optional<TenantIdReservationEntity> ledgerRow = reservationRepository.findById(requestedId);
    if (ledgerRow.isPresent()) {
      consumeReservationOrConflict(ledgerRow.orElseThrow(), reservationToken);
      return;
    }
    requireNoReservationProof(reservationToken);
    if (tenantRepository.existsById(requestedId)) {
      throw collision("Tenant ID " + requestedId + " is already assigned", null);
    }
    insertAssignedLedgerRow(requestedId);
  }

  private static void requireNoReservationProof(String token) {
    if (token != null) {
      throw new TenantIdAllocationConflictException("No matching reservation for this tenant ID");
    }
  }

  private void consumeReservationOrConflict(
      TenantIdReservationEntity row, String reservationToken) {
    long requestedId = row.getTenantId();
    // Check exact equality before the atomic update, also on case-insensitive databases.
    if (reservationToken == null
        || reservationToken.isBlank()
        || !reservationToken.equals(row.getToken())) {
      throw collision("Tenant ID " + requestedId + " is reserved by an open invite", null);
    }
    int consumed =
        reservationRepository.consumeReservation(
            requestedId,
            reservationToken,
            TenantIdReservationStatus.RESERVED,
            TenantIdReservationStatus.ASSIGNED,
            LocalDateTime.now(ZoneOffset.UTC));
    if (consumed != 1) {
      throw collision(
          "Tenant ID " + requestedId + " is already assigned or reserved with a different token",
          null);
    }
  }

  /** Publish the proof after all mandatory onboarding steps have completed. */
  @Transactional
  public void confirmAssignment(long tenantId, String token) {
    if (reservationRepository.confirmAssignment(
            tenantId, token, TenantIdReservationStatus.ASSIGNED, LocalDateTime.now(ZoneOffset.UTC))
        != 1) {
      throw new TenantIdAllocationConflictException("Could not confirm the tenant ID assignment");
    }
  }

  /**
   * Compensates a tenant creation that was rolled back after commit (e.g. consulting type creation
   * failed). When the assignment consumed an open invite's reservation (the caller presents the
   * matching reservation token), the ledger row is restored to RESERVED with its original token so
   * the invite keeps its ID. A row created fresh in the failed creation is deleted, making the ID
   * assignable again.
   */
  @Transactional
  public void rollbackAssignment(long tenantId, String reservationToken) {
    if (reservationToken != null && !reservationToken.isBlank()) {
      int restored =
          reservationRepository.restoreReservation(
              tenantId,
              reservationToken,
              TenantIdReservationStatus.ASSIGNED,
              TenantIdReservationStatus.RESERVED,
              LocalDateTime.now(ZoneOffset.UTC));
      if (restored == 1) {
        log.info(
            "Rolled back tenant creation for ID {}: restored the consumed invite reservation",
            tenantId);
        return;
      }
    }
    recordRelease(
        reservationRepository.deleteByTenantIdAndStatus(
                tenantId, TenantIdReservationStatus.ASSIGNED)
            > 0);
  }

  private void insertAssignedLedgerRow(long tenantId) {
    try {
      reservationRepository.saveAndFlush(
          newLedgerRow(tenantId, TenantIdReservationStatus.ASSIGNED, null));
    } catch (DataIntegrityViolationException e) {
      throw collision("Tenant ID " + tenantId + " is already assigned or reserved", e);
    }
  }

  private void assertIdIsFree(long tenantId) {
    if (reservationRepository.existsById(tenantId) || tenantRepository.existsById(tenantId)) {
      throw collision("Tenant ID " + tenantId + " is already assigned or reserved", null);
    }
  }

  private long smallestFreeId() {
    Set<Long> usedIds = loadUsedIds();
    long candidate = MIN_ASSIGNABLE_TENANT_ID;
    while (usedIds.contains(candidate)) {
      candidate++;
    }
    return candidate;
  }

  private Set<Long> loadUsedIds() {
    Set<Long> usedIds = new HashSet<>(tenantRepository.findAllIds());
    usedIds.addAll(reservationRepository.findAllLedgerIds());
    return usedIds;
  }

  private TenantIdReservationEntity newLedgerRow(
      long tenantId, TenantIdReservationStatus status, String reservedBy) {
    LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
    return TenantIdReservationEntity.builder()
        .tenantId(tenantId)
        .status(status)
        .token(UUID.randomUUID().toString())
        .reservedBy(reservedBy)
        .createDate(now)
        .updateDate(now)
        .build();
  }
}
