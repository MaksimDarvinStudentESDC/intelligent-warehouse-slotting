# Repository documentation review — P0.6

**Date:** 24 December 2026  
**Evidence basis:** available project source snapshot, overlaid with the author-confirmed applied P0.4 compact evidence and P0.5 SI3 documentation packages, plus the author-supplied main-branch conditions and 24 December regression/deployment outputs. The reviewed source snapshot is not a clean archive of the new remote HEAD. The tested application SHA is 3ed9ab23c0b454b9cfce4c50f3b0754f602eb875; later documentation commits have not been independently obtained. Compare this patch with the exact current checkout before committing it.

## Review focus

- Launch modes, ports, credentials and migrations versus Compose, scripts and V1–V9.
- Frontend routes and auth lifecycle versus source; backend ranking, migration and module documentation versus code.
- API contract copies and operation count, RBAC, common errors and setup consistency.
- CI/CD from main, SHA-tagged artifacts and external deployment boundaries versus workflow/script structure and author-confirmed current conditions.
- Current regression, usability and experimental status versus recorded evidence. Separate historical observations from current release claims.
- Relative-link target existence against the available source and both applied evidence packages. No code change, fresh execution of tests, live infrastructure inspection or new research evidence.

## Material findings corrected

| Area | Finding | Correction |
|---|---|---|
| Root and frontend README | Features described as unfinished; outdated regression counts | Implemented scope, release evidence, warnings; canonical launch-mode instructions |
| API | Conflicting setup ports and manual role creation; outdated token lifecycle | Canonical setup and role loader; actual API prefix/version, documented contract |
| Database | V1–V4/V6 only; original weights described as active | V1–V9, W1, updated dictionary supplement |
| Architecture | Old route list, memory-only tokens, full-sort complexity, stale experiments and errors | Current source behavior, bounded Top-N, shared error contract, trace and cache boundaries |
| CI/CD | Feature-branch and old deployment assumptions | Main conditions reported by author, GHCR/CodePipeline, honest rollback scope |
| Verification | Old test totals, deployment deferred, SI3 unmeasured | Evidence index with test SHA, 382/82/26, reported CI/CD, separate limited SI3 assessment |
| Requirements | Historical pending entries presented as current | Actual MEDIUM/LARGE scope, SI1 limits, implemented catalog and override behavior |

## Inventory

The inventory covers the maintained Markdown documents found in the available source and the two applied evidence packages; generated build/dependency/performance-report directories are out of scope. Historical materials remain unchanged unless a clearly identified dated follow-up is added. Russian experimental materials and operational guides are not translated solely for consistency.

| Existing file | Disposition |
|---|---|
| README.md | Updated |
| database/DEFENSE-DEMO.md | Retained — no material conflict identified in scope |
| database/README.md | Updated |
| docker/README.md | Retained — no material conflict identified in scope |
| docker/performance/README-NFR9.md | Retained — no material conflict identified in scope |
| docker/performance/README.md | Retained — no material conflict identified in scope |
| docs/BA-section-2.4-replacement.md | Preserved — historical or recently updated evidence |
| docs/PROTOCOL-v1.3-execution.md | Preserved — historical or recently updated evidence |
| docs/PROTOCOL-v1.3.md | Preserved — frozen protocol |
| docs/README.md | Preserved — historical or recently updated evidence |
| docs/api/README.md | Updated |
| docs/api/error-handling.md | Updated |
| docs/api/integration-tutorial.md | Updated |
| docs/api/validation-results.md | Updated |
| docs/architecture/backend-architecture.md | Updated |
| docs/architecture/caching-layer.md | Retained — no material conflict identified in scope |
| docs/architecture/distributed-tracing.md | Updated |
| docs/architecture/frontend-architecture.md | Updated |
| docs/architecture/recommendation-engine.md | Updated |
| docs/architecture/technology-stack.md | Updated |
| docs/architecture/user-flows.md | Updated |
| docs/database/database.md | Updated |
| docs/database/warehouse_slotting_data_dictionary.md | Updated |
| docs/deployment/containerization.md | Updated |
| docs/deployment/github-actions-ec2.md | Updated |
| docs/experiment/experiment-protocol.md | Preserved — frozen protocol |
| docs/experiment/exploratory-follow-up.md | Preserved — historical or recently updated evidence |
| docs/experiment/stage5/README.md | Preserved — historical or recently updated evidence |
| docs/experiment/stage5/frozen.md | Preserved — frozen protocol |
| docs/rbac.md | Updated |
| docs/requirements/demand-forecast.md | Updated |
| docs/requirements/placement-traceability.md | Updated |
| docs/requirements/recommendation-traceability.md | Updated |
| docs/security.md | Updated |
| docs/submission.md | Updated |
| docs/testing/evidence/SI3-questions.md | Preserved — historical or recently updated evidence |
| docs/testing/evidence/SI3-session.md | Preserved — historical or recently updated evidence |
| docs/testing/evidence/api-error-handling/README.md | Preserved — historical or recently updated evidence |
| docs/testing/evidence/caching-layer/README.md | Preserved — historical or recently updated evidence |
| docs/testing/evidence/distributed-tracing/README.md | Updated |
| docs/testing/evidence/final-release/README.md | Updated |
| docs/testing/evidence/nfr2/README.md | Preserved — historical or recently updated evidence |
| docs/testing/evidence/nfr3/README.md | Preserved — historical or recently updated evidence |
| docs/testing/evidence/p0-backend/README.md | Preserved — historical or recently updated evidence |
| docs/testing/evidence/performance/extended/README.md | Preserved — historical or recently updated evidence |
| docs/testing/evidence/performance/nfr9/README.md | Preserved — historical or recently updated evidence |
| docs/testing/evidence/test-suite-consolidation/README.md | Preserved — historical or recently updated evidence |
| docs/testing/evidence/test-suite-consolidation/scenario-mapping.md | Preserved — historical or recently updated evidence |
| docs/testing/evidence/weighted-recommendation-example.md | Preserved — historical or recently updated evidence |
| docs/testing/nfr3-input-coverage.md | Updated |
| docs/testing/recommendation-performance.md | Preserved — historical or recently updated evidence |
| docs/testing/stage4-acceptance.md | Preserved — historical or recently updated evidence |
| frontend/README.md | Updated |
| monitoring/README.md | Retained — no material conflict identified in scope |
| docs/documentation-review.md | New review inventory |

## Acceptance and residual limitations

This documentation-only package changes Markdown files; no source, SQL migration, OpenAPI contract, raw evidence, frozen protocol or research result is replaced. Final acceptance requires the author to compare the changes with the latest clean main, review the diff, confirm local links on that checkout and commit. The historical regression is associated with its original SHA; no fresh application or deployment test has been executed by this review. A full live API contract review, any outstanding forced rollback and defect retest evidence, and final source/PZ/presentation packaging remain distinct tasks.

## P0.6 follow-up — final usability changes (24–25 December 2026)

This follow-up consolidates the earlier 27-file documentation patch and the later author-confirmed applied UI/API updates. The author supplied the application revision `992fe813e854317d9a45f60483477c39ce58d420` on main on 25 December 2026; local HEAD and the local origin/main tracking reference matched. The review used the available original project snapshot plus the exact delivered source patches for table sorting, ABC info tooltips, safe location/zone creation, compatibility-group autocomplete and the two test fixes. The remote checkout itself was not re-fetched by this review. Review source files against the actual main branch before committing.

| Reviewed area | Revised documentation |
| --- | --- |
| Application scope and user instructions | Root and frontend README; user flows, including the supported table columns, ABC share help, explicit creation/editing and group search |
| Frontend structure and test isolation | Frontend architecture; dedicated Playwright server port 4175 and no reuse |
| Backend, API and access | Backend architecture, API README/tutorial/validation, RBAC and security: one read-only Planner endpoint, 32 paths and 35 operations, warehouse scope |
| Database | Data guide clarifies compatibility-group catalogue usage; schema and migrations unchanged |
| Security/QA | NFR3 clarification of the new literal-rendering and scoped lookup tests, with no new comprehensive audit claim |
| Submission/deployment status | Submission index and deployment guide distinguish the post-polish regression from previous run #55 |
| Evidence | New [post-polish release report](testing/evidence/ui-polish/README.md), derived aggregate JaCoCo CSV, two author-supplied CI/CD screenshots and one Maven screenshot confirming 391/391 passing tests; earlier report unchanged except cross-reference |

Historical NFR2/NFR3/NFR9 runs, SI3 study, simulation protocol and frozen weight-selection records retain their original evidence and timestamps. Sorting changes display order only; no new experimental KPI result or SLA claim follows from these changes. Public OpenAPI copies were already included in the functional patch and are intentionally not overwritten in this documentation-only package. The previous P0.6 inventory and unrelated documentation corrections remain in force.

**Acceptance:** compare the cumulative documentation and compact evidence patch against the current repository before applying. Review the untracked NFR9 raw directory separately before staging. Preserve any intervening author edits. The final manual and automated regression outcome and CI/CD success were reported by the author; this documentation pass did not rerun the application. Remaining separate checks in the submission index are not declared closed by a documentation change.
