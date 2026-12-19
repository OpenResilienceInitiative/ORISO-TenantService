# Tenant settings saves, access checks and search limits

Administrators waited for extra remote reads when saving unchanged settings. A lost acknowledgement could also leave the local and remote settings out of sync. Each save now reuses its first read, keeps omitted settings and checks uncertain outcomes without automatically resending a write. The API denies unlisted requests and accepts the current Admin selectors up to 10,000 rows.

## Scope

The local branch `perf/tenant-settings-reads` starts at the fetched `dev` revision in [test evidence](04-test-evidence.md). The branch covers these paths.

- The settings, onboarding and authorization layers validate catalogue responses and isolate tenant claims. The new ledger column separates ID consumption from completed registration.
- Startup no longer takes a filesystem lock for an unused cache. The application retains its existing in-memory branding cache.
- Spring, repository and application log tests exercise these changes. `TenantRouteContractTest` compares Spring mappings with provider files, and `TenantUpdateLockMariaDbIT` checks competing row locks.
- The main provider YAML documents save and search semantics. The new `api/tenant-admin-manual.yaml` describes the existing statistics and deletion handlers. The consulting type consumer records the distinction between 200 and 204. The Agency administration consumer uses the referenced data protection schemas without repeating their object type. The README and this task folder explain review and rollout.
- The runtime Dockerfile upgrades and checks the Ubuntu `login.defs` and `passwd` packages for CVE-2026-150246. The local image check confirmed both installed versions.

## Local verification

The final clean Maven run passed 1,638 unit tests and 602 integration tests without skips in alphabetical class order. The local Docker image started from a read-only working directory. Two independent HTTP connections reproduced the premature assignment in dev and verified the correction, including rejection, retry, lost replies and a mismatched tenant. The default order hit the existing translation fixture's loopback timeout on this shared host. All five additional real-token cases passed with disposable Keycloak. Python passed 31 contract and CI tests. All four provider files bundled, the three prior contracts passed the existing compatibility check and all four pinned consumers passed. See [test evidence](04-test-evidence.md) and [the access inventory](05-security-review.md).

## Reviewer checks

1. Save tenant metadata with absent and unchanged consulting settings. Verify a single consulting type read and no write. Change one setting and verify that the others survive.
2. Simulate a lost PATCH response. Verify local rollback and reload the current tenant before retrying. Check that the retry skips any change that already reached the remote service.
3. Check public reads, protected operations with and without the required role, task identities and an unknown path.
4. Simulate an upstream exception with a synthetic response marker. Verify the return status and that the marker is absent from application logs, even if the client exception is wrapped.
5. Search across tied names in both directions. Verify that 10,000 rows are accepted and 10,001 rejected before owner enrichment.
6. In a test environment, pause the catalogue reply during registration. The original proof must yield 404 at both reservation endpoints until the registration completes. Confirm 204 only on the assignment check after success. Lose a response and verify that the ID cannot be reused.

## Rollout

Drain old onboarding writers and assignment readers before switching both paths together. Run migration 0053 before new code takes traffic. An older pod cannot recognize an unconfirmed registration. For rollbacks and lost replies follow [the operator checks](04-test-evidence.md#deployment-and-recovery).

Check external callers for pages above 10,000. The vendor extension documents the enforced bound for a parameter that previously had no maximum. A standard schema maximum requires coordinated contract review. The local write lock still spans remote work, and the two services commit independently. Inspect the new lock timer alongside remote PATCH outcomes under comparable traffic.
