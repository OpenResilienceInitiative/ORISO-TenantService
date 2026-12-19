# Findings on dev 45a80a5

- `TenantServiceFacade` refreshes the tenant with a write lock. Its update helper returns an empty optional both for an unchanged consulting type and for a missing one. Response enrichment reads again in either case. A separate form-of-address check in `TenantFacadeAuthorisationService` can read first.
- ConsultingTypeService has its own transaction. A successful response normally contains the updated type. The existing contract uses HTTP 502 and `CONSULTING_SETTINGS_OUTCOME_UNKNOWN` when the caller must check remote state before retrying.
- In single-domain mode a save can read application settings to check the main tenant's branding, once for each changed legal document and twice to validate and then clear the subdomain. One save must use a consistent answer. Keep the existing best-effort public branding lookup separate from the required write checks.
- `WebSecurityConfig` allows unmatched paths. Preserve public restricted reads, DPA token exchanges, media and runtime probes. The task routes rely on method-level identity checks.
- `TenantController` implements two manually mapped UI operations outside the current provider files. A separate provider file follows the existing SMTP pattern without generating a second handler.
- Admin user and agency editors request 1,000 tenants. `UserScopeFilters` and `AdviceSeekersTable` pass 10,000 via `useTenantsData`. The statistics lookup requests 500, template delivery 200 and add-ons 100. A cross-workspace search for the endpoint and its callers found no larger request. Keep the 10-row default. The private DPA outbox already clamps its limit to 1–100.

## Approach

Use a lazy value confined to a single update. Its first consumer can be the appearance check. A missing result remains known until an actual write requires reconciliation. The upstream PATCH replaces the complete settings subset. Keep omitted or null fields from the read, including nested welcome and notification settings. Explicit false remains a change. Leave the local transaction and permission order intact. Measure from successful refresh to completion and check a competing database connection during the remote read.

## Consulting type absence and confirmation

The provider implements `GET /consultingtypes/bytenant/{tenantId}/full` with HTTP 200 for a type and 204 for absence. A body-only client loses that distinction. Use the generated HTTP response and reject an empty, unreadable or unidentified 200 before any remote write. For both a PATCH body and a readback, check identity and all submitted fields. The provider may return default notification and welcome settings for fields the caller left out.

The pre-dev provider used by the consumer gate lacked 204 in its YAML. A trial adding 204 to the consumer failed `response-success-status-removed`. The consumer description documents the observed behavior. Add the structured response once the provider branch used by CI declares it. No compatibility check changed.

## Search compatibility

The service accepts `perPage` from 1 to 10,000 inclusive. A larger value yields HTTP 400 before looking up tenant owners. The old schema had no upper bound, so deployments with other consumers should inspect requests above 10,000 before rollout and migrate those callers to paging.

The pinned oasdiff 1.17.0 provider check flags a new standard `maximum` as `request-parameter-max-set`. The provider schema documents the enforced bound as `x-server-maximum` and in the parameter and 400 descriptions. The existing CI checks remain unchanged. Clients that ignore vendor extensions still need to handle 400. A standard maximum needs the coordinated compatibility decision for the affected consumers.

When sort values tie, tenant ID follows the requested direction. A page offset outside the range of JPA's integer `setFirstResult` must produce no rows and preserve the matching total. Narrowing a long offset directly can wrap it to zero. The page size limits the result, while an owner-email search can still inspect all eligible tenants to calculate the correct matches and total.
