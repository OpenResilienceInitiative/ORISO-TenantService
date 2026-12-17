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

## Final verification including host selection

The clean alphabetical Maven run passed 1,638 unit tests and 602 integration tests in 167 suites. There were no failures, errors or skips. Spotless checked 396 files. The seven disposable MariaDB instances included a competing writer and the reservation ledger. The packaged application contained neither Ehcache nor its cache API.

The host tests cover valid service and customer names, numeric addresses and invalid labels. The three negative cases failed on the previous parser. A parse failure now ends tenant selection without revealing the supplied host. A single-label service name can still use the configured tenant source.

The packaged service ran again with a read-only root filesystem. The registration results in the table below were reproduced. In particular, the paused POST did not expose a successful assignment. The refused POST and its explicit retry accounted for two catalogue calls in total. The other valid registrations each issued one POST. A reservation without its required ID issued none. A separate MariaDB instance reproduced the five migration counts and preserved both existing rows.

```text
Final TenantService JAR    d22fc019036b0cbf0114fecc85af37eb71d4d723cc0f9a6fe0da699c9e5fa8a2
Final local runtime image  sha256:b7e4ff9dddb98b7b083f19c9758c7e58845b6a09a7f11e6d26db65cd17bd274e
```

A separate run with a disposable Keycloak instance passed all five
`RealTaskTokenAuthorizationIT` cases without skips.

### Registration across both runtime images

Using the packaged services and fresh MariaDB and MongoDB instances, a
platform administrator and the signed setup wizard each completed a
registration in both catalogue modes. Before creation the assignment
check returned 404 and the full catalogue lookup returned 204. Creation
returned 200, then the assignment check returned 204 and the original
reservation check returned 404. A second reservation of the same ID
returned 409 and left the stored catalogue record unchanged. With separate
catalogues, a direct numeric host returned 403 without echoing the address.
The same calls used a service hostname for valid tenant resolution.
No shared identity provider, ingress or data was involved.

An additional save sequence used the generated TenantService client
against the catalogue image. In each mode the client checked for absence,
created the initial record, loaded it, changed two settings in sequence
and reloaded the result. The text-only change retained delivery, formality,
video call and further steps settings. Repeating the last change did not
send another PATCH.

```text
GET, POST, GET, PATCH, PATCH, GET
```

```text
Catalogue image  sha256:a182c36bd6fc2cc73e68d6e4c5b921d8dd33d68b0d7663a418930600f50a3246
```

## Onboarding verification before the host check

A clean Maven verification using alphabetical Surefire order passed all 1,634 unit tests and 602 integration tests without skips. The earlier counts below document intermediate runs. This run includes the 25 wizard cases, four single-domain cases, the real MVC logging checks and the MariaDB lock and ledger checks. The lock timer recorded 194.47 ms from refresh to completion in that run, including 4.57 ms in the remote fixture. This is one cold observation on a shared runner.

A separate HTTP test held the first catalogue POST open, queried the assignment and reservation on another connection and then released the response. It used an ephemeral local signing key, MariaDB 10.11.18, the packaged TenantService and a loopback catalogue. The original JAR used a writable temporary directory for its cache. The new runtime image used a read-only working directory, with temporary files and log output mounted separately. Its application checksum matched the Maven artifact. The application log contained none of the synthetic operator name, token, reservation proofs, remote error marker or database password.

| Scenario | Tenant creation | Assignment check | Reservation check | Further check |
| --- | --- | --- | --- | --- |
| Original dev, waiting for catalogue | In progress | 204 | 404 | Status stayed the same on success |
| Current, waiting for catalogue | In progress | 404 | 404 | Completion returned 200, then 204 and 404 respectively |
| Explicit rejection | 422 | 404 | 204 | Same holder retried successfully |
| Existing catalogue entry | 409 | 404 | 404 | Reserving again returned 409 |
| Reply lost after receiving request | 502 | 404 | 404 | Reserving again returned 409 |
| Confirmation for a different tenant | 502 | 404 | 404 | Reserving again returned 409 |
| Reservation proof without ID | 409 | 404 | 204 | No catalogue request |

```text
TenantService dev JAR       844374b9d8dfec73a63334260a51a0fecf27ab50b64ea8343eae7b4e015de306
TenantService candidate JAR 0e74b9cb1b7dc254c053d4e6de23ce6680400347da0b27710723608b97c7417b
Local candidate image       sha256:a5f6e49f51137aed6b0faafeb6d08bfe1c0638b242029ada55624d26b7dd5266
```

The comparison used JARs built from both revisions. A separate Liquibase run with the production context applied 73 existing changesets to a new local MariaDB 10.11.20. It inserted one reserved and one assigned ID, ran 0053, rolled back, applied 0053 again and ran a final update. The successive change counts were 73, 74, 73, 74 and 74. The two rows retained their original values. The new flag was false after each application, and rollback restored the original column inventory.

## Reproduce

Run from the repository root with Java 21 and Docker available. The integration tests select their own ports. Use separate working directories for concurrent JVMs because the test cache has a local persistence directory.

```bash
./mvnw -B test -Dtest=ExceptionHandlerAdviceTest,AccessTokenTenantResolverTest,ConsultingTypeServiceDefaultTest,TenantServiceFacadeTest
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

## Initial red and green checks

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

The initial local image check used the repository Dockerfile and the packaged application staged with mode 0644. The application JAR had SHA-256 `0f3a514009e1be0c376e1a54766d2616d21634bd0341f7eacf96453fafe714a6`. The updated Dockerfile upgrades both packages from Ubuntu's shadow source package and checks their installed versions at build time.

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
| Initial full Maven verification | 346.43 ms | 9.32 ms |
| Onboarding changes | 194.47 ms | 4.57 ms |
| Final verification including host selection | 517.42 ms | 4.66 ms |

## Deployment checks

1. Inspect any additional clients for requests above 10,000 rows. Admin selectors use exactly 10,000. Larger requests now fail with 400, so migrate them to pagination before rollout. The contract uses `x-server-maximum` with an explicit range and 400 description. See [the compatibility check](01-spike.md#search-compatibility).
2. Keep the existing tenant and task identity policies. Exercise health probes, public metadata, DPA confirmation, media reads, administrator saves and task calls. Unlisted direct requests now receive 401 or 403.
3. A timeout may occur after the remote commit. On 502 with `X-Reason: CONSULTING_SETTINGS_OUTCOME_UNKNOWN`, reload the tenant and reconcile current values before resubmitting. Even if consulting settings already changed, check the other tenant metadata because the local transaction rolled back. A retry reads current state again. No automatic replay, distributed transaction or cross-request cache was added.
4. Monitor the lock timer alongside `oriso.tenant.consulting.settings.patch`. The latter now records `empty_response` separately. It measures the HTTP attempt, so a later successful readback does not change that classification.

## Onboarding and assignment proof

An open invitation reserves an ID for the original caller. Creating the tenant consumes that reservation in the same database transaction as the tenant insert. The catalogue request runs after commit. The invitation worker must therefore distinguish a blocked ID from a completed registration, including on another replica.

| Step | ID allocation | Original proof at the open-reservation endpoint | Original proof at the assignment endpoint |
| --- | --- | --- | --- |
| Open invitation | RESERVED | 204 | 404 |
| Tenant inserted, provisioning or acceptance still running | ASSIGNED, pending | 404 | 404 |
| Confirmed catalogue result and any submitted DPA acceptance recorded | ASSIGNED, confirmed | 404 | 204 while the tenant exists |
| Local setup failure or explicit rejection, successful compensation | RESERVED | 204 | 404 |
| Uncertain result or failed cleanup | ASSIGNED, pending | 404 | 404 |

The last two columns refer to authorized calls with the original proof. An assignment check is never a general availability check. Manually allocated IDs without an invitation do not issue an invitation proof.

- A reservation token requires its own ID. Only a request carrying neither an ID nor a token can retry an allocation race. A malformed tenant claim is rejected before writing. A task may legitimately have no tenant claim.
- A new tenant must receive a response identifying the created consulting type. An absent response, missing type ID or contradictory tenant is insufficient. For compatibility, an older catalogue may omit the tenant ID.
- Local preparation errors and confirmed catalogue refusals (400, 401, 403 and 422) trigger compensation. The tenant is removed before restoring a consumed reservation. A DPA signature failure continues to use the existing compensation path with the original proof. The catalogue can already have committed, so preserve the invitation identity and check the remote record before reusing an ID.
- A timeout, unreadable acknowledgement, conflict or server error can follow a remote commit. Remove the incomplete local tenant where possible. Keep the allocation blocked even if that deletion fails. A lost response after final confirmation is different. Query the assignment endpoint first.
- In single-domain mode only the configured main subdomain can survive normalization. A first main tenant with a mismatched request host is rejected before allocation. No directory scan or global settings PATCH is needed. The provider owns the application-wide domain.

### Deployment and recovery

1. Drain onboarding POSTs and assignment checks across the old replicas. Existing writers neither set nor read the pending flag. Resolve any pre-existing incomplete registrations before relying on the new guarantee.
2. Apply Liquibase change 0053. It adds one non-null boolean with a false default so existing completed assignments retain their proof. The migration cannot reconstruct historical remote outcomes.
3. Direct both routes exclusively to upgraded instances before resuming creation and proof checks. An old reader can falsely confirm a pending assignment. An old writer can leave a new assignment looking complete. Keep the existing task identity and proof checks enabled.
4. For an unexpected 404 at both endpoints, check whether provisioning is still running. The following counts are safe to inspect without exposing invitation tokens or owner names.

```sql
SELECT r.status, r.assignment_pending, (t.id IS NOT NULL) AS tenant_exists, COUNT(*) AS records
FROM tenant_id_reservation r
LEFT JOIN tenant t ON t.id = r.tenant_id
GROUP BY r.status, r.assignment_pending, (t.id IS NOT NULL);
```

5. For a persistent pending assignment, have the operator reconcile the original registration, the local tenant and ledger, the catalogue owner and result, and any recorded DPA acceptance. If the local row survived failed cleanup, keep the incomplete tenant out of use. A 404 or a timeout alone never authorizes deleting the allocation, creating another consulting type or giving the ID to another tenant. A failed confirmation commit can also leave a complete registration awaiting reconciliation.
6. For rollback, first drain both routes again and reconcile every pending entry. Old code ignores the column even if it is retained. Only drop the column with the supplied Liquibase rollback once no pending work or upgraded writers remain.

### Reproduction

```sh
./mvnw -B test -Dtest=WizardTenantCreationCompensationIT,TenantIdAllocationControllerIT,TenantIdAllocationServiceIT,SingleDomainTenantCreationIT,TenantUpdateLockMariaDbIT
```

The wizard fixture exercises real MVC authorization and the H2 ledger with a controlled catalogue client. It observes the original proof during the POST and after success, as well as after failed cleanup. The MariaDB fixture loads the full changelog, checks the old writer default, rolls a confirmation transaction back and then commits it. The single-domain fixture uses the actual repository and asserts no directory read or application settings write.
