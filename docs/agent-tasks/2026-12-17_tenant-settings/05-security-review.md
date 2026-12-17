# Tenant API access review

The application controls access in two places. The HTTP filter checks the method and path, while the existing method and facade checks decide which administrators and task actors can act for a tenant. A bearer token by itself grants no administrative permission.

## Findings in the changed paths

| Priority | Risk | Treatment |
| --- | --- | --- |
| High | An upstream response naming a different tenant or consulting type could supply a write target or appear to confirm a save. | Reject contradictory identities. Require the same type ID on a PATCH result or its readback. Test local rollback. |
| Medium | An unlisted operation could reach MVC without authentication. | Deny unmatched requests and exercise the real filter against the route inventory. The existing method checks still apply. |
| Medium | A very large page could request excessive owner enrichment or wrap a deep offset to page one. | Enforce the documented range before owner lookup and check offsets before conversion to an integer. |

## Route inventory

The application mapping check runs with the optional DPA notice outbox enabled. It compares all application HTTP methods and paths to the provider YAML files and the nine reviewed exceptions in `TenantRouteContractTest`. The resulting 80 application operations comprise 65 authenticated and 15 public entries. The three Spring Boot health paths are tested separately. HEAD follows GET.

| Surface | Intended access |
| --- | --- |
| Restricted tenant reads by subdomain, ID, platform, single tenancy or current context, public DPIA and branding | Public GET and corresponding HEAD |
| Tenant ID list lookup | Public POST of the restricted read request |
| DPA preview, confirmation and forwarding | Public GET or POST only on the dedicated paths. Signing still requires the token and domain checks. |
| Media by ID | Public GET and HEAD for legal documents. Upload requires the existing tenant update authority. |
| Version and version info | Public GET and HEAD. Operational probes outside the provider contracts. |
| Health, readiness and liveness | Public GET and HEAD. Helm probes use the latter two paths. |
| Tenant and tenant admin operations | Authenticated. Existing method authorities, role, identity and tenant checks remain in force. The access check uses the signed-in tenant context. |
| Internal SMTP delivery and SMTP test mail | Authenticated with the existing task, technical or matching administrator identity and delivery checks. Separate provider contracts. |
| Account provisioning policy, system email context, three DPA outbox operations, deletion queue and purge | Seven task-only exceptions. Their method-level task identity checks remain mandatory. |

The route test sends anonymous and signed-in probes through the security filter and stops before the controller. Separate controller tests exercise the actual role and tenant decisions. A missing filter restriction on dev did not establish that the method-level checks could be bypassed. The access check at `/tenant/access` uses the caller’s signed-in tenant context in the facade.

Container error dispatch remains available so the application can report the original status. A direct request to `/error` is denied. Legacy API documentation resources allow GET and HEAD only if SpringFox is explicitly enabled. The existing conditional CORS filter still handles configured preflights before Spring Security.

TenantService authenticates bearer tokens and owns no browser session. The framework logout handler would redirect `/logout` before authorization and is disabled. Neither the provider operations nor the ingress rules declare that path. The browser clients handle their own sign-out and identity provider requests.

The Helm ingress rules send both forms of the public root, with and without a trailing slash, to `/tenant/public/online-beratung`. This remains a public subdomain lookup. The Helm health settings retain component details on the existing health paths. Keep the probes internal to the deployment.

## Boundaries to verify

- A request may inspect its own stored form of address during authorization. A failed lookup must block the restricted update. No result or authorization decision may be shared between saves.
- A response naming another tenant must never authorize, target or confirm a write. The older CTS shape can omit the tenant ID. A write acknowledgement must still identify the consulting type, match the PATCH target and confirm every supplied field. An initial 200 with a missing ID or body cannot trigger creation.
- The main subdomain and the legal-content toggle come from a single application settings snapshot scoped to the current save. The next request must observe permission changes.
- A remote write and the tenant database use different transactions. No background replay occurs. A client seeing `CONSULTING_SETTINGS_OUTCOME_UNKNOWN` should refresh the tenant, review the current settings and resubmit only the intended changes.
- The lock metric carries no tenant, user, message, token or URL labels. The existing PATCH request ID remains server-generated.
