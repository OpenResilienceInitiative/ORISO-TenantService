# Verification plan

| Change | Production area | Test selection for `./mvnw -B test -Dtest=…` | Status |
| --- | --- | --- | --- |
| Share one lookup through permission checks and enrichment | Tenant facades | TenantServiceFacadeTest, TenantControllerIT, OrganisationAdminEditingLockIT | Passed |
| Reconcile writes and observe lock duration | Consulting settings telemetry and facade | TenantConsultingSettingsOutcomeIT, TenantUpdateLockMariaDbIT | Passed |
| Restrict unmatched routes and check provider coverage | Security configuration and OpenAPI | TenantRouteContractTest, ActuatorControllerIT, TenantMediaControllerIT | Passed |
| Set search bounds | Tenant controller and search contract | TenantSearchVisibilityIT | Passed |

Check the full unit suite, integration suite, package, formatting, OpenAPI compatibility and the separate five-actor permission matrix after the focused runs. A remote write may outlive local rollback. The permission check must still fail closed when it needs a value that the remote service cannot supply.
