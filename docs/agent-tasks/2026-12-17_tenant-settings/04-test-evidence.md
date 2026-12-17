# Verification and rollout

Verification is local only. It uses synthetic tenants, an isolated MariaDB Testcontainer, H2 and local HTTP fixtures. The base is the dev revision below. No deployment or shared database is involved.

```text
Base 45a80a580ac978b48f565ff95b7162d0f24e07b7
JDK 21
Spring Boot 4.1.2
MariaDB 10.11.18
Redocly CLI 2.40.0
oasdiff 1.17.0
```

## Reproduce

Run from the repository root with Java 21 and Docker available. The integration tests select their own ports. Use separate working directories for concurrent JVMs because the test cache has a local persistence directory.

```bash
./mvnw -B test -Dtest=ConsultingTypePatchDTOConverterTest,TenantFacadeAuthorisationServiceTest,TenantServiceFacadeTest,TenantServiceTest
./mvnw -B test -Dtest=TenantControllerIT,OrganisationAdminEditingLockIT,TenantConsultingSettingsOutcomeIT,TenantUpdateLockMariaDbIT,PlatformLogoFromMainTenantIT
./mvnw -B test -Dtest=TenantRouteContractTest,TenantSearchVisibilityIT,ActuatorControllerIT,DpaAdminNoticeOutboxContractTest
./mvnw -B verify
./mvnw -B -Dsurefire.runOrder=alphabetical verify
python -m pytest -q tests/contracts tests/ci
```

The two verification commands run the same suites in different class orders. Use the alphabetical order to reproduce the successful run on this shared host. See [the progress log](03-progress-log.md#local-verification) for the existing WireMock cold-start timeout with the default filesystem order.

The standard Maven run excludes `RealTaskTokenAuthorizationIT`. To exercise that profile separately, use the Helm fixture with a disposable Keycloak, synthetic identities and a local checkout of the Helm repository. The fixture removes its private files and container after the run.

```bash
ORISO_REQUIRE_KEYCLOAK_DOCKER=1 python -B ../ORISO-Helm/tests/scenario_c_receiver_fixture.py \
  --receiver "$PWD" --java-home "$JAVA_HOME" --expected-tests 5
```

Use the pinned contract tools on PATH and a temporary directory for the baseline and bundled artifacts.

```bash
audit_dir=$(mktemp -d)
mkdir -p "$audit_dir/base"
git archive 45a80a580ac978b48f565ff95b7162d0f24e07b7 api services | tar -x -C "$audit_dir/base"
REDOCLY_VERSION=2.40.0 REDOCLY_TELEMETRY=off REDOCLY_BIN=redocly \
  bash scripts/contracts/publish-provider-contracts.sh . "$audit_dir/head"
OASDIFF_BIN=oasdiff bash scripts/contracts/verify-provider-source-compatibility.sh \
  "$audit_dir/base" "$audit_dir/head"
```

## Red and green checks

The initial focused Maven run reproduced four duplicate-read failures. Additional comparisons used the same classes through the JUnit Platform launcher, including the original implementation and provider files for the baseline.

| Scenario | Baseline | Observed after the change |
| --- | --- | --- |
| Missing consulting type and absent or empty settings | Two GETs | One GET, no create or PATCH |
| Initial GET with an empty 200 or JSON null | Attempted creation | HTTP 502 and no write. Only a 204 allows creation. |
| Unchanged settings during an appearance lock | Three GETs | One GET shared with the permission check |
| Single-domain save with a theme and three legal documents | Six application settings lookups | One lookup shared with branding, legal permissions and subdomain validation |
| Multi-domain save with three legal documents | Three application settings lookups | One permission lookup. An unrelated metadata save still needs none. |
| Existing setting omitted during a partial change | Some fields sent as null | Preserve omitted fields and honour explicit false |
| Already applied change after lost acknowledgement | Extra GET on retry | Check a fresh snapshot on retry and skip the applied PATCH |
| Retrying an already applied create | Three reads over two saves | One read per request, one create, no PATCH |
| PATCH without a body | Stale or missing readback accepted | One GET must confirm the same type and supplied fields |
| PATCH for the right type with a stale or absent submitted field | HTTP 200 | HTTP 502, unknown-outcome header, invalid-response metric, local rollback |
| Write response identifies a different tenant or type | Accepted as the saved object | Block the operation and roll back local changes |
| Search size 10,001 or maximum signed integer | HTTP 200 | HTTP 400 before owner enrichment |
| Offset 2³² | First page returned | Empty page with the original total |
| Contract coverage | Two undocumented handlers | 71 provider operations and nine explicit exceptions |
| Framework logout requests | Anonymous and signed-in GET, POST, PUT and DELETE redirected with 302 | Anonymous 401, signed-in 403 |

- Three overlapping JUnit selections passed. The first covered routes, search, health and the DPA outbox (51 tests). The second covered the converter, authorization, saves, uncertain outcomes and MariaDB locks (356 tests). The third covered further route and create cases, task identities and media access (43 tests). The standalone launcher kept Spring threads alive after the first two summaries and was stopped after all assertions finished.
- A review pass added 12 failing assertions on initial GET decoding, direct PATCH confirmation and the framework logout handler. The resulting 62-test selection passed after the fixes.
- Four new call-count assertions for application settings failed before consolidation. All 369 tests in the expanded settings and authorization selection passed afterward. A second save with a revoked legal permission returned 403.
- All 95 tests for statistics names, deletion, batched search, tenant isolation, technical identities, invalid input and tracing passed together. This included the 1,000-row comparison with the previous search behavior.
- Full Maven verification with alphabetical Surefire class order passed 1,615 unit tests and 567 integration tests. No tests were skipped. These 2,182 cases include the relevant focused selections, so their counts should not be added together. The run packaged the Spring Boot application and passed Spotless for 393 Java files. It exercised seven temporary MariaDB instances, including the competing row lock fixture.
- The separate native permission matrix passed all five `RealTaskTokenAuthorizationIT` tests with zero skips. The fixture used a disposable Keycloak 26.8.2-3 on a loopback port and an in-memory H2 database. The application JAR checksum matched the Maven build. The standard and native reports total 2,187 Java tests.
- Python contract and CI checks passed all 31 tests.
- Redocly bundled all four provider files. The unchanged compatibility gate accepted all three existing provider files against the new bundles. The additional provider file documents the previously unmapped statistics and deletion operations.
- All four local consumer specifications passed the same strict oasdiff check as CI against provider files archived at the following revisions. The consulting type consumer also passed against the proposed provider with the 204 response.
- After removal of the six redundant object declarations in the Agency administration consumer, the 31 Python tests, four bundle checksums, three provider checks and four consumer checks passed again. The updated consumer also passed against the current local AgencyService provider.
- In a separate local check, the packaged ConsultingTypeService returned HTTP 204 with zero response bytes for a missing tenant on `GET /consultingtypes/bytenant/{tenantId}/full` in both tenancy modes. The TenantService tests exercise this response and malformed 200 replies through the generated client with a mock HTTP server.

```text
AgencyService                  299d4792820747ff8c5b387e421a6e971fb760d3
ConsultingTypeService          a75e7f8a0208c841e4bc98e4d6652d8241e0ccd3
UserService                    a0c5afa2911b43773760c8e38fac15a294180183
```

## Local runtime image

A separate local image check used the repository Dockerfile and the packaged application staged with mode 0644. The application JAR had SHA-256 `0f3a514009e1be0c376e1a54766d2616d21634bd0341f7eacf96453fafe714a6`. The updated Dockerfile upgrades both packages from Ubuntu's shadow source package and checks their installed versions at build time.

An offline package query in the built image confirmed the following versions.

| Package | Installed version |
| --- | --- |
| apt | `3.2.2ubuntu0.1` |
| libc6 | `2.43-2ubuntu2.8` |
| login.defs | `1:4.17.4-2ubuntu3.2` |
| passwd | `1:4.17.4-2ubuntu3.2` |

## Interpreting measurements

The Micrometer timer `oriso.tenant.settings.write.lock` starts after a successful pessimistic refresh and stops on transaction completion, including rollback. It approximates the interval for which a row remains locked. It excludes time waiting to acquire the lock. It covers subsequent remote calls and can include commit callback overhead. A request rejected before refresh adds no sample. A change refused after refresh contributes a rollback sample. The metric has no tenant or request tags.

The MariaDB check uses an independent transaction to attempt an immediate write lock during the consulting type lookup. The edited row must be busy, a second tenant must be available, and the edited row must be available after the HTTP response. Timing on a shared test host is diagnostic. Compare production distributions under equivalent traffic before attributing a latency improvement.

The same synthetic metadata save produced the following samples on a shared four-core host. The fixture exercises the first save in each test context and replaces HTTP with a callback. The variation illustrates the effects of build load and JVM startup. These samples cannot estimate the benefit of a removed network round trip.

| Test execution | Locking refresh to transaction completion | Competing connection testing both rows during the callback |
| --- | ---: | ---: |
| Initial focused selection | 4,100.49 ms | 47.55 ms |
| Isolated fixture | 2,857.36 ms | 262.50 ms |
| Full Maven verification | 346.43 ms | 9.32 ms |

## Deployment checks

1. Inspect any additional clients for requests above 10,000 rows. Admin selectors use exactly 10,000. Larger requests now fail with 400, so migrate them to pagination before rollout. The contract uses `x-server-maximum` with an explicit range and 400 description. See [the compatibility check](01-spike.md#search-compatibility).
2. Keep the existing tenant and task identity policies. Exercise health probes, public metadata, DPA confirmation, media reads, administrator saves and task calls. Unlisted direct requests now receive 401 or 403.
3. A timeout may occur after the remote commit. On 502 with `X-Reason: CONSULTING_SETTINGS_OUTCOME_UNKNOWN`, reload the tenant and reconcile current values before resubmitting. Even if consulting settings already changed, check the other tenant metadata because the local transaction rolled back. A retry reads current state again. No automatic replay, distributed transaction or cross-request cache was added.
4. Monitor the lock timer alongside `oriso.tenant.consulting.settings.patch`. The latter now records `empty_response` separately. It measures the HTTP attempt, so a later successful readback does not change that classification.
