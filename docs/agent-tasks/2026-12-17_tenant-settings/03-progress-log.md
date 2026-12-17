# Change history

## Saving settings

Four focused assertions on the dev implementation failed. The two missing-type cases and a normal unchanged save made two remote reads each. An organisation administrator who submitted the unchanged, locked form of address caused three reads. The facade now supplies the permission check with a lazy, per-save lookup. Both a populated and an absent result can feed the response without another network call.

Partial settings revealed a second failure. A form-of-address change cleared omitted video and welcome settings in the outbound request. ConsultingTypeService replaces every patchable field, including the nested notification preference. The converter now retains omitted values and compares the effective change before issuing a write.

Additional tests found six application settings calls for a single-domain save carrying a theme and three legal documents. Branding used one, the permission check used three and subdomain handling used two. Multi-domain mode made three calls for the same legal change. The save now shares one lazy lookup across those steps, and subdomain validation and clearing use one mutually exclusive decision. Creation uses the same subdomain helper.

## Uncertain outcomes

The old handler accepted a missing, stale or unrelated readback and counted a bodyless or unrelated PATCH response as confirmed. Retrying an already applied update triggered another lookup. A lost create followed by a retry previously made three reads in total, and a response for another tenant could become the write target. A PATCH with no response body now requires a single matching readback. A timeout, unreadable response or conflicting identity still requires an explicit client decision.

Review tests also reproduced 200 replies that identified the correct type but omitted the submitted value or returned its previous value. The provider client now checks the same submitted fields on the direct PATCH response and the readback. An empty 200 or JSON null during the initial GET previously led to a create attempt. Only an explicit 204 can take that path now.

## Search and access

On dev, the largest signed integer page size reached the search. An offset of 2³² returned page one, and tenants with equal names did not follow descending ID order. The search now rejects sizes above the largest Admin selector request and avoids narrowing an unrepresentable offset.

The route comparison initially found two handlers without provider contracts. Unknown paths could reach MVC, and unsupported methods reached public resources. The provider inventory and security filter now cover explicit method and path pairs. The former bulk DPA acknowledgement path is denied even for the mail service.

An unlisted framework route still redirected requests to `/logout` before the authorization filter. GET, POST, PUT and DELETE all returned 302 for anonymous and signed-in MockMvc requests. This stateless service has no application logout operation, so the framework handler is disabled.

The Agency administration consumer had six data protection properties that declared `type: object` alongside a schema reference. Both referenced schemas already define objects. A structural comparison confirmed that only those redundant declarations changed.

## Local verification

The first isolated MariaDB runs exposed two test setup issues. The temporary baseline classpath contained the Liquibase resources twice, then two test JVMs shared an Ehcache persistence directory. The baseline runner now uses one copy of the classes and a separate working directory. The repository test configuration and migration checks are unchanged.

The initial lock test closed MariaDB while Spring still held pooled connections. The final fixture registers Testcontainers before Spring and closes the application context after the class. The isolated rerun confirmed pool shutdown before database removal.

The first full Maven run reached 1,611 unit tests and stopped on three failures in the existing translation retry fixture. The local WireMock server missed a 1.5 second read timeout, and the next checks saw missing or late requests. A first isolated run passed five of its six checks. Separate fresh runs with the original and updated service classes then passed all six. The relevant client and test bytecode was identical. No translation code, timeout or test gate changed.

After the review changes, a second full run compiled all sources, passed Spotless and passed 1,612 of 1,615 unit tests. The same three translation cases failed. In both runs, the first WireMock HTTP response of the suite was subject to the 1.5 second timeout. The next verification used Surefire's alphabetical class order. This runs the existing 12-call local owner lookup before the translation fixture, loading the HTTP server classes before the timed checks.

A separate low-priority selection of seven integration classes hit a loopback connection timeout in the 1,000-row legacy search comparison. Seven other cases could not initialize Spring after the temporary launcher evicted contexts from its reduced cache. The existing Ehcache instance still held its directory lock. All 95 cases passed under ordinary scheduling with the default Spring context cache.

The alphabetical Maven run passed all 2,182 cases including the 1,000-row comparison and all six translation retry checks. The separate native fixture waited for Testcontainers to remove the last two local databases before starting Keycloak. All five real-token checks passed. The application JAR retained its checksum. The local Keycloak fixture, its temporary files and the dedicated image were removed. The shared MariaDB image remains available.

A follow-up check traced the tenant claim and settings request through the client and the creation rollback. The original implementation failed eight checks in a 133-test selection. They covered three accepted claim formats, two malformed values, two client failures and the creation rollback. The same 133 tests passed after removing claim and request dumps and the attached service exceptions. The caller still receives the expected failure and the reservation is restored.

The first full run with these changes passed 1,624 unit tests and 567 integration tests. A second check followed exceptions to the HTTP advice. Four more regressions were reproduced in a 142-test selection. They covered wrapped client failures, rejected input, malformed defaults and the missing-file fallback. All 142 tests then passed. HTTP responses and the exception types used by callers were preserved.

The review then reproduced early assignment proof, a lost catalogue reply, retries of a missing ID and a full directory read on tenant creation. The old single-domain condition was evaluated after the new tenant had been saved. Its test simulated a directory containing only tenant 0, which was no longer possible after the insert. A real Spring and H2 fixture now covers first and later tenants, mismatches and the configured domain. The unused domain write was removed. The provider remains authoritative for platform configuration.

The small-context run exposed a separate startup dependency. An unused Ehcache manager held a filesystem lock even though the configuration declared only a template and the service used no entries. The same lock caused 75 failures across 397 cases. All 18 allocation cases also failed on application startup with a read-only working directory. Removing the unused cache configuration, logger, dependencies and generated marker restored all 18 in that directory. The branding image TTL uses a separate in-process value and remains covered. The reduced-context rerun passed all 397 cases, including the MariaDB confirmation checks, after removing a duplicate changelog from the temporary launcher.

See [test evidence](04-test-evidence.md) for reproduction and results.

An HTTP controller test then found an administrative account name on the reservation and save paths. The focused controller run passed all 135 cases after removing those log fields. The complete alphabetical Maven verification then passed 1,634 unit tests and 602 integration tests without skips. The packaged application contains no Ehcache provider or JSR-107 cache API.

A local comparison built the original dev revision and the current application separately. The older service confirmed the assignment while the catalogue POST was still waiting for its reply. The new service kept both checks unavailable until completion. A rejected creation could be retried by the holder. For a conflict, a lost reply or a different tenant in the confirmation, neither proof worked and the ID could not be reserved again. The packaged service started from the repository Dockerfile with a read-only working directory.

The paired registration check exercised the complete TenantService and ConsultingTypeService with disposable MariaDB and MongoDB instances. A numeric catalogue host caused HTTP 500 during lookup and creation. The same calls with a single-label service host passed for both the platform admin and the signed config wizard. The host parser was shared by convention across four services. Three invalid-host cases failed here before the fix. All four request host cases passed afterwards, including the positive service and tenant names.
