# NFR3 — Input security and credential exclusion

**Acceptance status: Verified for the tested scope; no claim of complete security.**

**Release Candidate:** 3ed9ab23c0b454b9cfce4c50f3b0754f602eb875 (main). **Date:** 24 December 2026.

## Executed verification

The author's local Maven clean verify completed with 382/382 tests, zero failures, errors or skips. The executed class summaries are preserved in [backend-test-classes.csv](../final-release/backend-test-classes.csv).

| Area | Executed release check | Passed |
|---|---|---:|
| Declared input boundaries on write routes | Nfr3InputBoundaryPostgresTest | 9/9 |
| SQL injection regression | SqlInjectionPostgresTest | 6/6 |
| CSV import security | CsvImportSecurityPostgresTest | 10/10 |
| Product/batch input service and HTTP checks | CatalogServiceTest; CatalogInputPostgresTest | 21/21 + 1/1 |
| Existing import service regression | ProductImportPostgresTest | 5/5 |
| Zone input | ZoneInputPostgresTest | 1/1 |
| Authentication/authorization and security | SecurityIntegrationTest | 81/81 |
| Frontend XSS regression | Nfr3XssRendering.test.tsx; RecommendationCardEscaping.test.tsx | 9/9 + 1/1 |

These are subsets of the full backend and frontend runs; do not add them again to the full test totals. The [17-operation validation coverage matrix](../../nfr3-input-coverage.md) describes the route-level tests and earlier stages. Execution-pending statements in that historical matrix refer to the preparation stage and are superseded for the named classes by the final-run results above. API error-envelope and redaction behavior are additionally described in [API error handling evidence](../api-error-handling/README.md) and [distributed tracing evidence](../distributed-tracing/README.md).

The final frontend run passed 82/82 Vitest tests, with 0 ESLint errors and 3 warnings, and production build succeeded. The two XSS suites explicitly test literal text rendering instead of executable markup. These tests are scoped regression checks, not an exhaustive penetration test.

## Final secret scan

Gitleaks version 8.30.1. The source archive was generated using git archive HEAD, then extracted to a temporary directory. The history scan was limited to the history reachable from HEAD. Both scans used redaction.

| Target | Findings | Exit code | Confirmed credentials among reviewed findings |
|---|---:|---:|---:|
| Tracked HEAD snapshot | 1 | 1 | 0 |
| HEAD history (70 commits) | 2 | 1 | 0 |

All reported findings were reviewed as false positives. Exit code 1 is retained; no ignore rules were introduced to turn the scanner output green.

| Target | Rule | Path | Line | Historical commit | Classification |
|---|---|---|---:|---|---|
| HEAD snapshot | generic-api-key | .env.example | 24 | — | False positive |
| History | generic-api-key | .env.example | 20 | bb54b401a832ca0206c27e6dfb430f76b6ab165d | False positive |
| History | generic-api-key | docs/api/README.md | 83 | bb54b401a832ca0206c27e6dfb430f76b6ab165d | False positive |

Each match corresponds to an empty JWT secret assignment adjacent to the numeric expiration parameter. Historical commit lines were independently inspected in the archived Git history. On the final release, the author confirmed both boolean checks: JWT_SECRET empty = True; JWT_EXPIRATION_SECONDS numeric = True. No actual values of local secrets are included. Redacted console findings and exit codes were supplied by the author; a raw Gitleaks JSON file is not bundled because it was not supplied. The table is a transcription of those results, not a generated scanner report.

Git exclusion checks confirmed .env, compiled artifacts, IDE metadata, node_modules and local SQL backups are ignored and not tracked. This result applies to Git archive and HEAD history scope, not an arbitrary ZIP of the full working directory. Retain the local environment privately and generate the submission ZIP from the final verified tracked revision. No guarantee about secrets outside the scanned scope is made.

## Additional security evidence

- Local npm dependency installation reported zero known vulnerabilities for the resolved tree at the time of the check.
- GitHub Actions Automated Tests #55 passed, including Trivy dependency scanning and image-publication jobs; the job status alone does not establish zero findings in the Trivy reports.
- Historical defect register/forced rollback and final live Swagger confirmation are separate QA items; do not infer their closure from this report.

See the [final release verification](../final-release/README.md) for the release identity and screenshot evidence. Re-run the secret scan after further source or documentation commits before creating the final submission archive.
