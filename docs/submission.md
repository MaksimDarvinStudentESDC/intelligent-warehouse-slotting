# Submission status — 25 December 2026

This is the current evidence index after the final UI changes on 24 December 2026. The author supplied the application revision `992fe813e854317d9a45f60483477c39ce58d420` on main on 25 December 2026; local HEAD and the local origin/main tracking reference matched. See the [post-polish release evidence](testing/evidence/ui-polish/README.md). Earlier runs, SI3 and frozen research evidence retain their original scope; documentation-only commits do not constitute fresh verification.

| Area | Status and evidence |
|---|---|
| Repository hygiene | On 25 December, author-reported HEAD and origin/main matched `992fe813e854317d9a45f60483477c39ce58d420` (main); no tracked changes shown. One untracked directory remains: `docs/testing/evidence/performance/nfr9/raw/`; review it separately and do not stage it blindly. Earlier ignore/tracking checks remain in [release evidence](testing/evidence/final-release/README.md). |
| Backend | Local Maven verification: 391/391 passed, 0 failures, 0 errors, 0 skipped; BUILD SUCCESS in 6 min 50 s on 25 December. JaCoCo: 2,566/2,787 lines (92.07%); 1,239/1,519 branches (81.57%); 184/190 classes (96.84%). Maven line gate 80%; NFR10 minimum 70%. [Post-polish evidence](testing/evidence/ui-polish/README.md). |
| Frontend | 115 Vitest tests in 18 files, 26 Playwright desktop/mobile executions passed; ESLint zero errors and three warnings; build succeeded with warnings. Author confirmed manual sorting and compatibility autocomplete checks; ABC help and safe creation are covered by the final frontend suite. [Post-polish evidence](testing/evidence/ui-polish/README.md). |
| API | 35 method/path operations across 32 paths in the supplied updated spec; both OpenAPI copies match. Planner-only compatibility-group lookup added; earlier API contracts unchanged. CI/CD reported successful. Live Swagger response capture remains separate; [API reference](api/README.md). |
| Deployment | GitHub Actions push to main at `992fe81`: Success, 3 min 12 s, six artifacts; GHCR and CodePipeline tag publication succeeded. AWS Source and EC2 Deploy succeeded for the full application SHA; execution 13e82e32-049d-481e-bc52-167e781c8b26. [CI/CD](deployment/github-actions-ec2.md). |
| NFR2 | Historical runtime/progress observation; release regression support, not a fresh timed run. [Evidence](testing/evidence/nfr2/README.md). |
| NFR3 | Scoped security evidence; Gitleaks exit 1, all three findings manually classified false positives (one current tree, two history). Trivy report-only. No comprehensive security audit claimed. [Evidence](testing/evidence/nfr3/README.md). |
| NFR7 | Real PostgreSQL concurrency passed; forced mid-transaction failure and rollback are separate. [Traceability](requirements/placement-traceability.md). |
| NFR9 | Partial: historical performance series, not verified anew on this release. [Evidence](testing/evidence/performance/nfr9/README.md). |
| SI3 | Two independent non-domain users; 2/2 met threshold, 9/10 unassisted answers; one assisted Q5. Small sample and study runtime SHA not captured. [Session](testing/evidence/SI3-session.md). |
| Research | Partially achieved. W1 reduced mean putaway distance and completed relocations on tested MEDIUM scenarios. Utilization unchanged; B2 retained its frequency-weighted outbound-distance advantage. LARGE incomplete (one of nine comparisons). [Results](README.md), [follow-up](experiment/exploratory-follow-up.md). |

## Documentation and final packaging

The current setup guide is the [root README](../README.md); see [RBAC](rbac.md), [backend architecture](architecture/backend-architecture.md), [frontend architecture](architecture/frontend-architecture.md), [database migrations](database/database.md), [security](security.md) and [API](api/README.md). The [documentation review](documentation-review.md) records the source basis, changed documents and preserved historical material.

Before submission, check the exact final commit and confirm the explanatory note and presentation match this evidence, then prepare the final source archive with source files, migrations, scripts, lockfiles, configuration templates, CI files and selected evidence. Exclude active environment files, private credentials, generated builds, caches and temporary backups. Do not claim a new test or deployment result solely because documentation changed.

Remaining separate checks include a release-specific forced rollback, live Swagger verification, any outstanding defect retests and final submission packaging. These limits are not undone by a successful CI/CD execution. Do not add a license without the author's authorization.
