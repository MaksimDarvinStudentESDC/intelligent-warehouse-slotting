# Security Architecture

## Scope

This document describes the implemented authentication and authorization foundation for the Intelligent Warehouse Slotting Optimization System (API v0.1.0). It supports BA US8.1 and US8.2 and contributes to NFR4. Account administration (US8.3) is restricted to Admin and supports account creation, role assignment and deactivation. See [RBAC](rbac.md) for the current permission matrix and [API documentation](api/README.md) for integration instructions.

## Components and trust boundaries

```mermaid
flowchart LR
    UI[React UI / AuthProvider] -->|REST / Bearer JWT| SC[Spring Security filter chain]
    SC -->|Public login| AC[AuthController]
    AC --> AS[AuthService]
    AS --> AM[AuthenticationManager]
    AM --> UD[CustomUserDetailsService]
    UD --> UR[UserRepository]
    AS --> JS[JwtService]
    SC --> JD[JWT decoder and account converter]
    JD --> UR
    UR --> DB[(PostgreSQL users)]
    SC -->|Authorized request| API[Business controllers]
```

The browser is not a trusted authorization boundary. Spring Security enforces permissions before business controllers execute. The database is the authoritative source of account status and role. The frontend route guard is a usability control, not a substitute for backend authorization.

| Component | Responsibility |
|---|---|
| `SecurityConfig` | Stateless filter chain, BCrypt encoder, current-account JWT converter and endpoint authorization |
| `JwtConfig` | HS256 key, encoder, decoder and issuer/timestamp validation |
| `JwtService` | Token generation and configured lifetime |
| `CustomUserDetailsService` | Case-insensitive login lookup and account status |
| `AuthService` / `AuthController` | Login and current-user API |
| `UserRepository` | Account lookup |
| `AuthContext.tsx` / `apiClient.ts` | In-memory token with tab-scoped sessionStorage restoration, Bearer header and logout handling |
| `permissions.ts` | Frontend route permissions |

## Authentication flow

1. The client sends `POST /api/auth/login` with login and password. This endpoint is public.
2. Request validation rejects blank fields and excessive lengths. AuthService also rejects passwords exceeding 72 UTF-8 bytes (BCrypt limit).
3. AuthenticationManager checks credentials using the stored BCrypt hash. Unknown users, incorrect passwords and inactive accounts are rejected with HTTP 401.
4. AuthService retrieves the active account and issues a signed JWT. The response contains `accessToken`, `tokenType`, `expiresIn` and `user` (ID, login, full name and role). Password hashes are not returned.
5. Subsequent protected requests carry `Authorization: Bearer <accessToken>`.
6. Spring Security validates the signature and issuer/timestamps, then resolves the numeric subject against the database. Missing or inactive accounts are rejected. Authorities are derived from the current database role, not the role claim.
7. The filter chain checks the requested HTTP method and path. Unspecified endpoints are denied. `GET /api/auth/me` returns the current active user's profile.

## JWT configuration

| Setting | Implemented value |
|---|---|
| Algorithm | HS256 (HMAC SHA-256) |
| `JWT_SECRET` | Required Base64-encoded secret, at least 32 decoded bytes |
| `JWT_EXPIRATION_SECONDS` | Positive integer; default 1800 seconds |
| Issuer (`iss`) | `warehouse-slotting` |
| Subject (`sub`) | User ID as a string |
| Other claims | `iat`, `exp`, `login`, `role` (uppercase) |
| Session policy | `STATELESS` |

Tokens are signed, not encrypted. Do not put confidential data in claims. Keep the signing key outside source control and use a separate non-production key for tests. Spring Security's default timestamp validator permits clock skew; the browser timer is not the authoritative expiry check.

## Browser session lifecycle

The frontend stores the token in module memory and persists the token and expiry in tab-scoped sessionStorage (warehouse.auth.session), not localStorage. On reload, it restores the session only after validating it with GET /api/auth/me. Login starts an expiry timer. Logout clears session storage, the token, user state, timer and React Query cache and cancels active queries. A 401 for the current authenticated request triggers logout; a normal authenticated 403 reports insufficient permissions without ending the session. Restoration failures invalidate the stored session. Login failures do not trigger authenticated-session handling. sessionStorage is accessible to scripts in the same origin; XSS prevention remains important.

Logout is client-side only: an already issued token can remain valid until expiry if copied elsewhere. Deactivating an account blocks subsequent authenticated requests; changing its database role changes backend permissions on subsequent requests. Frontend role information is a login-time snapshot and can remain stale until reauthentication.

## HTTP security behavior

| Condition | Response |
|---|---|
| Invalid login body or excessive password byte length | 400 |
| Invalid credentials, missing/invalid token on protected API, inactive or missing account | 401 |
| Authenticated account lacks required role | 403 |
| Valid authorized request | Business endpoint response |

Security 401/403 responses use the common ApiErrorResponse envelope; requestId is a request-correlation identifier, not the distributed trace ID. Unhandled 500 responses are sanitized. See [error handling](api/error-handling.md). Form login and HTTP Basic are disabled. CSRF protection is disabled for the current stateless Bearer-header API; reassess this if cookie-based authentication is introduced. Swagger UI and API documentation are public in the current configuration. Internal ERROR dispatches are permitted for error rendering.

## Verification and limitations

Historical verification on 24 November 2026: 156 backend tests passed, 13 Vitest tests passed and 18 Playwright executions passed (desktop and mobile). The backend suite includes JWT cryptographic tests and MockMvc authorization tests. The latter mock the decoder and account repository; Playwright uses mocked API responses. Manual API checks covered 45 role/endpoint combinations. JaCoCo reported 84% instruction, 73% branch and approximately 82% line coverage overall. Coverage is not a security audit; real PostgreSQL automated integration testing had not yet been confirmed at that date. On 24 December the [release report](testing/evidence/final-release/README.md) records 382 backend tests and the scoped [NFR3 report](testing/evidence/nfr3/README.md) records reviewed security checks, real PostgreSQL input cases, frontend escaping and Gitleaks results. Gitleaks exited 1 with manually classified false positives (one current-tree and two history findings); Trivy is report-only in CI. These results are not a comprehensive penetration test.

## Deployment and future work

- Use HTTPS outside local development; TLS termination is not configured by this authentication module.
- Disable temporary Spring Security DEBUG logging before deployment; never log passwords, signing keys or Bearer tokens.
- Restrict access to Swagger in non-local environments as appropriate.
- Administrators can create accounts, assign roles and deactivate accounts. Refresh tokens, server-side token revocation, login rate limiting, MFA and key rotation workflows are not implemented in the current foundation.
- Endpoint-level RBAC does not establish per-object or per-warehouse authorization. Reassess access boundaries as the application expands.
- Revalidate security when adding new endpoints, especially placement confirmation, imports, experiments and account management.

## Product compatibility-group lookup — 24 December 2026

The new authenticated read endpoint is restricted to Planner by the Spring Security filter chain. It returns only the requested warehouse's group IDs, codes and names; product creation/update still validates the selected ID against the product's warehouse. It neither changes group conflicts nor grants additional write permissions. Group names are rendered by React as literal text, and the frontend rejects unselected search text. The added RBAC, PostgreSQL and frontend regression cases are scoped checks, not a new comprehensive security audit. See [RBAC](rbac.md), [API guide](api/README.md) and [post-polish verification](testing/evidence/ui-polish/README.md).
