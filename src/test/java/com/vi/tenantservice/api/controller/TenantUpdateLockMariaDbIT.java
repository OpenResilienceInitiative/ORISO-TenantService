package com.vi.tenantservice.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.vi.tenantservice.TenantServiceApplication;
import com.vi.tenantservice.api.authorisation.RoleAuthorizationAuthorityMapper;
import com.vi.tenantservice.api.exception.TenantIdAllocationConflictException;
import com.vi.tenantservice.api.model.TenantEntity;
import com.vi.tenantservice.api.service.TenantIdAllocationService;
import com.vi.tenantservice.api.service.consultingtype.ApplicationSettingsService;
import com.vi.tenantservice.api.service.consultingtype.ConsultingTypeService;
import com.vi.tenantservice.api.service.consultingtype.UserAdminService;
import com.vi.tenantservice.api.util.MultilingualTenantTestDataBuilder;
import io.micrometer.core.instrument.MeterRegistry;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.MariaDBContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

// Register the container extension first so Spring closes the pool before MariaDB stops.
@Testcontainers
@SpringBootTest(
    classes = TenantServiceApplication.class,
    properties = {
      "spring.profiles.active=testing",
      "spring.datasource.driver-class-name=org.mariadb.jdbc.Driver",
      "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.MariaDBDialect",
      "spring.jpa.hibernate.ddl-auto=validate",
      "spring.liquibase.enabled=true",
      "spring.liquibase.change-log=classpath:db/changelog/tenantservice-master.xml",
      "spring.liquibase.contexts=seed"
    })
@AutoConfigureMockMvc
@DirtiesContext
class TenantUpdateLockMariaDbIT {
  @Container
  private static final MariaDBContainer<?> DATABASE =
      new MariaDBContainer<>("mariadb:10.11.18").withDatabaseName("tenantservice");

  @DynamicPropertySource
  static void database(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url", DATABASE::getJdbcUrl);
    registry.add("spring.datasource.username", DATABASE::getUsername);
    registry.add("spring.datasource.password", DATABASE::getPassword);
  }

  @Autowired private TenantIdAllocationService allocation;
  @Autowired private PlatformTransactionManager transactions;
  @Autowired private MockMvc mvc;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private DataSource dataSource;
  @Autowired private MeterRegistry meters;
  @MockitoBean private ConsultingTypeService consultingTypes;
  @MockitoBean private ApplicationSettingsService applicationSettings;
  @MockitoBean private UserAdminService userAdmin;

  @Test
  void assignmentProofRequiresCommittedProvisioningOnTheMigratedDatabase() {
    var id = 7200L;
    var proof = allocation.reserve(id, "fixture").getToken();
    var transaction = new TransactionTemplate(transactions);
    transaction.executeWithoutResult(
        status -> {
          allocation.assignIdForNewTenant(TenantEntity.builder().id(id).build(), proof);
          insertTenant(id);
        });

    assertThat(allocation.hasMatchingAssignment(id, proof)).isFalse();
    assertThat(allocation.hasMatchingOpenReservation(id, proof)).isFalse();
    assertThat(allocation.release(id)).isFalse();
    assertThatThrownBy(() -> allocation.confirmAssignment(id, "another-proof"))
        .isInstanceOf(TenantIdAllocationConflictException.class);
    transaction.executeWithoutResult(
        status -> {
          allocation.confirmAssignment(id, proof);
          status.setRollbackOnly();
        });
    assertThat(allocation.hasMatchingAssignment(id, proof)).isFalse();

    allocation.confirmAssignment(id, proof);
    assertThat(allocation.hasMatchingAssignment(id, proof)).isTrue();
  }

  @Test
  void olderAssignmentsRemainValidWhenTheWriterDoesNotKnowTheColumn() {
    insertTenant(7201L);
    jdbc.update(
        "INSERT INTO tenant_id_reservation(tenant_id,status,token) VALUES (7201,'ASSIGNED','previous')");
    assertThat(allocation.hasMatchingAssignment(7201L, "previous")).isTrue();
  }

  private void insertTenant(long id) {
    jdbc.update(
        "INSERT INTO tenant(id,name,subdomain,create_date,update_date,active,settings)"
            + " VALUES(?,?,?,CURRENT_TIMESTAMP,CURRENT_TIMESTAMP,TRUE,'{}')",
        id,
        "Test tenant",
        "tenant-" + id);
  }

  @Test
  void metadataSaveHoldsOnlyTheEditedTenantAcrossOneRemoteRead() throws Exception {
    for (long id : List.of(7100L, 7101L)) {
      insertTenant(id);
    }
    var duringRead = new AtomicLong();
    try (var competingWriter = dataSource.getConnection()) {
      competingWriter.setAutoCommit(false);
      when(consultingTypes.getConsultingTypesByTenantId(7100))
          .thenAnswer(
              call -> {
                long start = System.nanoTime();
                assertThatThrownBy(() -> lock(competingWriter, 7100))
                    .isInstanceOfSatisfying(
                        SQLException.class, ex -> assertThat(ex.getErrorCode()).isEqualTo(1205));
                lock(competingWriter, 7101);
                competingWriter.rollback();
                duringRead.addAndGet(System.nanoTime() - start);
                return null;
              });

      var roles = Set.of("user-admin", "agency-admin", "tenant-admin", "topic-admin");
      var admin =
          jwt()
              .jwt(
                  token ->
                      token
                          .subject("fixture")
                          .claim("tenantId", "0")
                          .claim("username", "fixture")
                          .claim("realm_access", Map.of("roles", List.copyOf(roles))))
              .authorities(new RoleAuthorizationAuthorityMapper().mapAuthorities(roles));
      var request =
          new MultilingualTenantTestDataBuilder()
              .tenantDTO()
              .withId(7100L)
              .withSubdomain("tenant-7100")
              .withName("Updated name")
              .jsonify();
      mvc.perform(
              put("/tenantadmin/7100").with(admin).contentType(APPLICATION_JSON).content(request))
          .andExpect(status().isOk());

      lock(competingWriter, 7100);
      competingWriter.rollback();
      assertThat(jdbc.queryForObject("SELECT name FROM tenant WHERE id=7100", String.class))
          .isEqualTo("Updated name");
      verify(consultingTypes).getConsultingTypesByTenantId(7100);
      var timer = meters.get("oriso.tenant.settings.write.lock").timer();
      assertThat(timer.count()).isEqualTo(1);
      assertThat(timer.totalTime(TimeUnit.NANOSECONDS)).isGreaterThanOrEqualTo(duringRead.get());
      System.out.printf(
          "Tenant update refresh-to-completion %.2f ms, in remote fixture %.2f ms%n",
          timer.totalTime(TimeUnit.MILLISECONDS), duringRead.get() / 1_000_000.0);
    }
  }

  private static void lock(Connection connection, long tenantId) throws SQLException {
    try (var statement =
        connection.prepareStatement("SELECT id FROM tenant WHERE id=? FOR UPDATE NOWAIT")) {
      statement.setLong(1, tenantId);
      try (var result = statement.executeQuery()) {
        assertThat(result.next()).isTrue();
      }
    }
  }
}
