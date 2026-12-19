# Tenant settings saves and API access

The workspace API review found redundant ConsultingTypeService reads during tenant saves. Administrators can wait for a second network request while the tenant row remains locked. A lost write acknowledgement leaves the remote state uncertain. New routes outside the protected prefixes can also become public by accident.

## Acceptance criteria

- Preserve the authorization checks, tenant context and locally stored fields on a settings save.
- Read the current consulting type once on unchanged and metadata-only saves, including when it is absent. Reuse an acknowledged write result.
- Share one application settings read across branding, legal permissions and subdomain validation when needed. A new request must see revoked permissions.
- Exercise independent commits, uncertain outcomes and explicit retries. Check row lock scope on MariaDB.
- Verify public, authenticated and task-only routes. Compare live application mappings with the provider contracts in CI.
- Bound tenant search pages while preserving the requests made by the Admin selectors.

Changes are confined to TenantService. Verification uses synthetic local data. Production traffic, shared databases and deployment configuration are out of scope.
