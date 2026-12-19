package com.vi.tenantservice.api.repository;

import com.vi.tenantservice.api.model.TenantDataView;
import com.vi.tenantservice.api.model.TenantEntity;
import com.vi.tenantservice.api.model.TenantRestrictedDataView;
import com.vi.tenantservice.api.model.TenantSettingsView;
import com.vi.tenantservice.api.model.TenantStatisticsNameDTO;
import com.vi.tenantservice.api.service.search.TenantSearchText;
import jakarta.persistence.LockModeType;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TenantRepository
    extends JpaRepository<TenantEntity, Long>, TenantSearchRepository {

  /**
   * Leaves a Träger marked for deletion untouched (ORISO-Admin#1525): it must stay switched off
   * until its final deletion, so 0 rows means "not found" or "in deletion".
   */
  @Modifying(clearAutomatically = true, flushAutomatically = true)
  @Query(
      "UPDATE TenantEntity t SET t.active = :active, t.updateDate = :updatedAt "
          + "WHERE t.id = :id AND t.deleteDate IS NULL")
  int updateOperationalStatus(
      @Param("id") Long id,
      @Param("active") Boolean active,
      @Param("updatedAt") LocalDateTime updatedAt);

  /** Platform approval of a Träger (T-W12); a Träger marked for deletion is left untouched. */
  @Modifying(clearAutomatically = true, flushAutomatically = true)
  @Query(
      "UPDATE TenantEntity t SET t.approved = :approved, t.updateDate = :updatedAt "
          + "WHERE t.id = :id AND t.deleteDate IS NULL")
  int updatePlatformApproval(
      @Param("id") Long id,
      @Param("approved") Boolean approved,
      @Param("updatedAt") LocalDateTime updatedAt);

  /**
   * Marks a Träger for deletion and switches it off in one conditional update, so of two
   * overlapping deletions only the first sets the date (ORISO-Admin#1525).
   *
   * @return 1 when this call marked the Träger, 0 when it was already marked or does not exist
   */
  @Modifying(clearAutomatically = true, flushAutomatically = true)
  @Query(
      "UPDATE TenantEntity t SET t.deleteDate = :now, t.active = false, t.updateDate = :now "
          + "WHERE t.id = :id AND t.deleteDate IS NULL")
  int markForDeletion(@Param("id") Long id, @Param("now") LocalDateTime now);

  /**
   * Switches a Träger already in deletion off again without touching its first deletion date
   * (ORISO-Admin#1525).
   */
  @Modifying(clearAutomatically = true, flushAutomatically = true)
  @Query(
      "UPDATE TenantEntity t SET t.active = false, t.updateDate = :now "
          + "WHERE t.id = :id AND t.deleteDate IS NOT NULL AND t.active <> false")
  int deactivateMarkedForDeletion(@Param("id") Long id, @Param("now") LocalDateTime now);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("SELECT t FROM TenantEntity t WHERE t.id = :id")
  Optional<TenantEntity> findByIdForSmtpTest(@Param("id") Long id);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("SELECT t FROM TenantEntity t WHERE t.id = :id")
  Optional<TenantEntity> findForDpaPublication(@Param("id") Long id);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("SELECT t FROM TenantEntity t WHERE t.id IN :ids ORDER BY t.id")
  List<TenantEntity> findForDpaSigning(@Param("ids") Set<Long> ids);

  TenantEntity findBySubdomain(String subdomain);

  @Query("SELECT t.id FROM TenantEntity t WHERE t.subdomain = :subdomain")
  Long findIdBySubdomain(@Param("subdomain") String subdomain);

  @Query(
      "SELECT COUNT(t) > 0 FROM TenantEntity t WHERE t.id = 0"
          + " AND NOT EXISTS (SELECT other.id FROM TenantEntity other WHERE other.id <> 0)")
  boolean onlyTechnicalTenantExists();

  @Query("SELECT t.id FROM TenantEntity t")
  List<Long> findAllIds();

  /** Träger waiting for their final deletion (ORISO-Admin#1525). */
  @Query("SELECT t.id FROM TenantEntity t WHERE t.deleteDate IS NOT NULL ORDER BY t.id")
  List<Long> findIdsMarkedForDeletion();

  /** Id and name of every tenant except the technical tenant 0, in one query, sorted by name. */
  @Query(
      "SELECT new com.vi.tenantservice.api.model.TenantStatisticsNameDTO(t.id, t.name) "
          + "FROM TenantEntity t WHERE t.id <> 0 ORDER BY t.name ASC, t.id ASC")
  List<TenantStatisticsNameDTO> findStatisticsNamesExceptTechnical();

  @Query(
      value =
          "SELECT new com.vi.tenantservice.api.model.TenantDataView("
              + "t.id, "
              + "t.name, "
              + "t.subdomain, "
              + "t.address, "
              + "t.description, "
              + "t.legalName, "
              + "t.contactEmail, "
              + "t.contactPhone, "
              + "t.licensingAllowedNumberOfUsers, "
              + "t.themingLogo, "
              + "t.themingAssociationLogo, "
              + "t.themingFavicon, "
              + "t.themingAssistantName, "
              + "t.themingAssistantIcon, "
              + "t.themingPrimaryColor, "
              + "t.themingSecondaryColor, "
              + "t.themingAccent, "
              + "t.themingSignal, "
              + "t.themingLoginEffect, "
              + "t.themingAvatarSetAskers, "
              + "t.themingAvatarSetCounsellors, "
              + "t.themingGreyWarmth, "
              + "t.contentImpressum, "
              + "t.contentClaim, "
              + "t.contentPrivacy, "
              + "t.contentPrivacyActivationDate, "
              + "t.contentTermsAndConditions, "
              + "t.contentTermsAndConditionsActivationDate, "
              + "t.contentErstantwortGreeting, "
              + "t.contentErstantwortWhoReadsAlong, "
              + "t.contentErstantwortEmergencyAddition, "
              + "t.contentErstantwortFreeNotice, "
              + "t.contentErstantwortClosing, "
              + "t.erstantwortResponseDeadlineDays, "
              + "t.settings, "
              + "t.createDate, "
              + "t.updateDate, "
              + "t.dataProtectionOfficer, t.active, t.approved, t.deleteDate) "
              + "FROM TenantEntity t WHERE t.id = :id")
  TenantDataView findTenantDataById(@Param("id") Long id);

  @Query(
      value =
          "SELECT new com.vi.tenantservice.api.model.TenantDataView("
              + "t.id, "
              + "t.name, "
              + "t.subdomain, "
              + "t.address, "
              + "t.description, "
              + "t.legalName, "
              + "t.contactEmail, "
              + "t.contactPhone, "
              + "t.licensingAllowedNumberOfUsers, "
              + "t.themingLogo, "
              + "t.themingAssociationLogo, "
              + "t.themingFavicon, "
              + "t.themingAssistantName, "
              + "t.themingAssistantIcon, "
              + "t.themingPrimaryColor, "
              + "t.themingSecondaryColor, "
              + "t.themingAccent, "
              + "t.themingSignal, "
              + "t.themingLoginEffect, "
              + "t.themingAvatarSetAskers, "
              + "t.themingAvatarSetCounsellors, "
              + "t.themingGreyWarmth, "
              + "t.contentImpressum, "
              + "t.contentClaim, "
              + "t.contentPrivacy, "
              + "t.contentPrivacyActivationDate, "
              + "t.contentTermsAndConditions, "
              + "t.contentTermsAndConditionsActivationDate, "
              + "t.contentErstantwortGreeting, "
              + "t.contentErstantwortWhoReadsAlong, "
              + "t.contentErstantwortEmergencyAddition, "
              + "t.contentErstantwortFreeNotice, "
              + "t.contentErstantwortClosing, "
              + "t.erstantwortResponseDeadlineDays, "
              + "t.settings, "
              + "t.createDate, "
              + "t.updateDate, "
              + "t.dataProtectionOfficer, t.active, t.approved, t.deleteDate) "
              + "FROM TenantEntity t")
  List<TenantDataView> findAllTenantData();

  default Page<TenantDataView> findAllTenantDataExceptTechnicalByInfix(
      String infix, Pageable pageable) {
    return searchTenantData(TenantSearchText.tokens(infix), java.util.Map.of(), pageable);
  }

  @Query(
      value =
          "SELECT new com.vi.tenantservice.api.model.TenantRestrictedDataView("
              + "t.id, "
              + "t.name, "
              + "t.subdomain, "
              + "t.themingLogo, "
              + "t.themingAssociationLogo, "
              + "t.themingFavicon, "
              + "t.themingAssistantName, "
              + "t.themingAssistantIcon, "
              + "t.themingPrimaryColor, "
              + "t.themingSecondaryColor, "
              + "t.themingAccent, "
              + "t.themingSignal, "
              + "t.themingLoginEffect, "
              + "t.themingAvatarSetAskers, "
              + "t.themingAvatarSetCounsellors, "
              + "t.themingGreyWarmth, "
              + "t.contentImpressum, "
              + "t.contentClaim, "
              + "t.contentPrivacy, "
              + "t.contentPrivacyActivationDate, "
              + "t.contentTermsAndConditions, "
              + "t.contentTermsAndConditionsActivationDate, "
              + "t.settings, "
              + "t.dataProtectionOfficer, t.active, t.approved) "
              + "FROM TenantEntity t WHERE t.subdomain = :subdomain")
  TenantRestrictedDataView findRestrictedDataBySubdomain(@Param("subdomain") String subdomain);

  @Query(
      value =
          "SELECT new com.vi.tenantservice.api.model.TenantRestrictedDataView("
              + "t.id, "
              + "t.name, "
              + "t.subdomain, "
              + "t.themingLogo, "
              + "t.themingAssociationLogo, "
              + "t.themingFavicon, "
              + "t.themingAssistantName, "
              + "t.themingAssistantIcon, "
              + "t.themingPrimaryColor, "
              + "t.themingSecondaryColor, "
              + "t.themingAccent, "
              + "t.themingSignal, "
              + "t.themingLoginEffect, "
              + "t.themingAvatarSetAskers, "
              + "t.themingAvatarSetCounsellors, "
              + "t.themingGreyWarmth, "
              + "t.contentImpressum, "
              + "t.contentClaim, "
              + "t.contentPrivacy, "
              + "t.contentPrivacyActivationDate, "
              + "t.contentTermsAndConditions, "
              + "t.contentTermsAndConditionsActivationDate, "
              + "t.settings, "
              + "t.dataProtectionOfficer, t.active, t.approved) "
              + "FROM TenantEntity t WHERE t.id = :id")
  TenantRestrictedDataView findRestrictedDataById(@Param("id") Long id);

  @Query(
      value =
          "SELECT new com.vi.tenantservice.api.model.TenantRestrictedDataView("
              + "t.id, "
              + "t.name, "
              + "t.subdomain, "
              + "t.themingLogo, "
              + "t.themingAssociationLogo, "
              + "t.themingFavicon, "
              + "t.themingAssistantName, "
              + "t.themingAssistantIcon, "
              + "t.themingPrimaryColor, "
              + "t.themingSecondaryColor, "
              + "t.themingAccent, "
              + "t.themingSignal, "
              + "t.themingLoginEffect, "
              + "t.themingAvatarSetAskers, "
              + "t.themingAvatarSetCounsellors, "
              + "t.themingGreyWarmth, "
              + "t.contentImpressum, "
              + "t.contentClaim, "
              + "t.contentPrivacy, "
              + "t.contentPrivacyActivationDate, "
              + "t.contentTermsAndConditions, "
              + "t.contentTermsAndConditionsActivationDate, "
              + "t.settings, "
              + "t.dataProtectionOfficer, t.active, t.approved) "
              + "FROM TenantEntity t WHERE t.id IN :ids")
  List<TenantRestrictedDataView> findRestrictedDataByIdIn(@Param("ids") Set<Long> ids);

  List<TenantEntity> findAllByIdIn(List<Long> tenantIds);

  @Query(
      "SELECT new com.vi.tenantservice.api.model.TenantSettingsView(t.id, t.settings) "
          + "FROM TenantEntity t WHERE t.id IN :ids")
  List<TenantSettingsView> findSettingsByIdIn(@Param("ids") Set<Long> ids);
}
