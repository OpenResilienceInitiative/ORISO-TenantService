# Tenant settings saves, access checks and search limits

Administrators waited for extra remote reads when saving unchanged settings. A lost acknowledgement could also leave the local and remote settings out of sync. Each save now reuses its first read, keeps omitted settings and checks uncertain outcomes without automatically resending a write. The API denies unlisted requests and accepts the current Admin selectors up to 10,000 rows.

## Files changed

The local branch `perf/tenant-settings-reads` starts at the fetched `dev` revision in [test evidence](04-test-evidence.md). The working tree includes the following changes.

- Nine production Java files cover authorization, settings conversion, tenant saves, remote responses, timing, search and HTTP security.
- Eleven existing Java tests and two new ones exercise the changes. `TenantRouteContractTest` compares Spring mappings with provider files, and `TenantUpdateLockMariaDbIT` checks competing row locks.
- The main provider YAML documents save and search semantics. The new `api/tenant-admin-manual.yaml` describes the existing statistics and deletion handlers. The consulting type consumer records the distinction between 200 and 204. The Agency administration consumer uses the referenced data protection schemas without repeating their object type. The README and this task folder explain review and rollout.
- The runtime Dockerfile upgrades and checks the Ubuntu `login.defs` and `passwd` packages for CVE-2026-150246. The local image check confirmed both installed versions.

## Local verification

The full Maven run passed 1,615 unit and 567 integration tests with alphabetical test class order. The default order hit the existing translation fixture's loopback timeout on this shared host. All five additional real-token cases passed with disposable Keycloak. Python passed 31 contract and CI tests. All four provider files bundled, the three prior contracts passed the existing compatibility check and all four pinned consumers passed. See [test evidence](04-test-evidence.md) and [the access inventory](05-security-review.md).

## Reviewer checks

1. Save tenant metadata with absent and unchanged consulting settings. Verify a single consulting type read and no write. Change one setting and verify that the others survive.
2. Simulate a lost PATCH response. Verify local rollback and reload the current tenant before retrying. Check that the retry skips any change that already reached the remote service.
3. Check public reads, protected operations with and without the required role, task identities and an unknown path.
4. Search across tied names in both directions. Verify that 10,000 rows are accepted and 10,001 rejected before owner enrichment.

## Rollout

Check external callers for pages above 10,000. The vendor extension documents the enforced bound for a parameter that previously had no maximum. A standard schema maximum requires coordinated contract review. The local write lock still spans remote work, and the two services commit independently. Inspect the new lock timer alongside remote PATCH outcomes under comparable traffic.
