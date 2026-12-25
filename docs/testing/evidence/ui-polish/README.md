# Post-polish release verification — 24–25 December 2026

The author supplied the application revision `992fe813e854317d9a45f60483477c39ce58d420` on main on 25 December 2026; local HEAD and the local origin/main tracking reference matched. The supplied git status showed only an untracked `docs/testing/evidence/performance/nfr9/raw/` directory; therefore the worktree was not completely clean. No tracked changes were shown. The local JaCoCo results were extracted while these revision references matched. The raw XML itself and its original build timestamp were not supplied.
This report distinguishes directly supplied console summaries from author-confirmed results. The reviewed source is the prior snapshot with the delivered patches applied, not an independently fetched current remote checkout. It complements, rather than replaces, the [earlier release evidence](../final-release/README.md) associated with application commit 3ed9ab23c0b454b9cfce4c50f3b0754f602eb875 and CI #55.

## Delivered changes and scope

| Change | Implementation | Verification scope |
| --- | --- | --- |
| Sortable tables | `SortableHeader`, `tableSort.ts`, affected catalogue, users, receiving, import, classification, locations/utilization and experiment checkpoint tables | LocationsPageTest and SortableTables; author confirmed manual checks. No change to paginated Movement history/Constraint violations or ranked recommendation order. |
| ABC share help | `InfoTooltip`, shared Input and ClassificationPage | AbcShareTooltips tests; user can open help without changing the inputs or submitting classification. |
| Safe creation/editing | `WarehouseStructurePanel` | WarehouseStructurePanel tests; successful create leaves form in new-item mode; location retains zone; explicit edit/cancel and failure handling. |
| Compatibility-group autocomplete | `CompatibilityGroupSearch`, ProductCatalogPage, productCatalogService; read-only group API | Eight component tests, updated PostgreSQL/service/RBAC/OpenAPI tests and catalogue Playwright scenario; ten manual UI checks confirmed. |
| Playwright isolation | `playwright.config.ts` | Dedicated Vite server on 4175 and no existing-server reuse. |

No dependencies, SQL migrations, optimization formulas, hard constraints, API write contracts or placement strategies changed in these final usability additions. The one additional GET endpoint expands the OpenAPI contract to 32 paths and 35 operations; its role and warehouse isolation are tested. Group selection is optional.

## Test results and provenance

| Check | Result | Evidence |
| --- | --- | --- |
| Backend | 391/391 tests passed; 0 failures, 0 errors, 0 skipped; BUILD SUCCESS; 6 min 50 s | [Author-supplied Maven result screenshot](backend-maven-20261225.webp), finished 2026-12-25T20:16:01+02:00. JaCoCo 0.8.14 analyzed 190 classes and reported all coverage checks met. Earlier failed run had one fixture error; retained as historical context. |
| JaCoCo | 92.07% line; 81.57% branch; 96.84% class | Author-supplied root counters from `backend/target/site/jacoco/jacoco.xml`; aggregate CSV below. |
| Vitest | 115/115 tests; 18/18 files; 55.74 s | Supplied local console output (including 8 CompatibilityGroupSearch tests) |
| ESLint | 0 errors, 3 existing Fast Refresh warnings | Supplied local console output |
| Production build | Successful, 12.35 s; minified JS 533.61 kB, gzip 164.46 kB | Supplied console output; two Zod annotation warnings and chunk-size warning retained |
| Playwright | 26/26 passed; 13 desktop and 13 mobile Chromium; 1.3 min | Supplied final rerun output after test-server isolation |
| Manual compatibility-group UI | 10/10 planned cases reported passing | Author confirmation, real warehouse data |
| Other manual UI | Sorting manual checks reported passing; ABC help and sequential creation covered by the final component test suite | Author confirmation for sorting; supplied Vitest suite summaries for other cases |
| CI/CD | GitHub Actions: Success, 3 min 12 s, six artifacts; AWS Source and Deploy succeeded | [GitHub screenshot](github-actions-992fe81.webp), [AWS screenshot](aws-codepipeline-992fe81.webp), execution `13e82e32-049d-481e-bc52-167e781c8b26`. |

The backend first failed the coverage gate when Docker was unavailable and skipped PostgreSQL tests. After Docker was available, the integration fixture attempted to create a second live warehouse; the schema correctly rejected it. The fixture now creates a simulation warehouse. Playwright initially opened the older UI at the reused development-server port; it passed after the dedicated server change. Those initial failures were resolved in the reported reruns, not hidden by weakening requirements.

## JaCoCo aggregate coverage — recorded 25 December 2026

The author read the root-level `report.counter` values directly from the local JaCoCo XML. The following percentages are recomputed from covered / (covered + missed), not from averages of class percentages. [Derived aggregate CSV](jacoco-summary.csv) contains the supplied integer counters and derived ratios. It is not the original XML or a new independently executed Maven report.

| Metric | Covered | Missed | Total | Coverage | Change vs earlier 24 December revision |
| --- | ---: | ---: | ---: | ---: | ---: |
| INSTRUCTION | 18,079 | 1,491 | 19,570 | 92.3812% | +0.0660 pp |
| BRANCH | 1,239 | 280 | 1,519 | 81.5668% | +0.0243 pp |
| LINE | 2,566 | 221 | 2,787 | 92.0703% | +0.1250 pp |
| COMPLEXITY | 1,222 | 329 | 1,551 | 78.7879% | +0.2627 pp |
| METHOD | 700 | 67 | 767 | 91.2647% | +0.4390 pp |
| CLASS | 184 | 6 | 190 | 96.8421% | Not available |

Line coverage of **92.0703%** exceeds the Maven gate of 80% by 12.0703 percentage points and NFR10's 70% requirement by 22.0703 points. The earlier exact line ratio was calculated from 2,557 covered and 224 missed lines (91.9453%, rounded 91.95%). The increase is approximately 0.1250 percentage points; compare ratios rather than assuming both releases have identical line counts. Earlier class coverage counters were not supplied, so no class-coverage change is calculated.

## CI/CD evidence — application revision 992fe81

The [GitHub Actions screenshot](github-actions-992fe81.webp) shows a push-triggered `automated-tests.yml` run for `992fe81` on main: Success, duration 3 min 12 s, six artifacts. The successful jobs shown are Backend (Java 25/JUnit/JaCoCo), Frontend (Vitest/build), Frontend (Playwright Chromium), OpenAPI validation (Redocly), Maven/npm dependency scan, three GHCR image publication jobs and CodePipeline deployment-tag publication. A successful scan job alone is not evidence that no findings exist. The numeric GitHub run ID and URL are not visible in the screenshot.

The [AWS CodePipeline screenshot](aws-codepipeline-992fe81.webp) shows Source and Deploy stages succeeded in execution `13e82e32-049d-481e-bc52-167e781c8b26`, with Amazon EC2 as the deployment provider. The deployment source revision `1da5be55` is separate from application revision `992fe813e854317d9a45f60483477c39ce58d420`, which appears in the source release description. These screenshots substantiate successful CI and deployment for the application SHA; they do not prove an independently inspected running container image, forced rollback, or newly measured production metrics.

## Manual UI checklist

The author reported the following real-data group search checks passed:

1. Existing warehouse group list is shown.
2. Code substring search returns matching groups.
3. Name search is case-insensitive.
4. Unmatched text cannot be saved.
5. Mouse selection displays code and name.
6. Product creation with a selected group succeeds.
7. Reload and edit restore the saved group.
8. Keyboard selection changes the group and saves successfully.
9. Clearing a group and saving succeeds.
10. Mobile layout and selection work.

These are functional manual checks, not an additional SI3 independent participant session. The [original SI3 report](../SI3-session.md) remains unchanged.

## Reproduction and follow-up

From the exact intended source revision with a configured isolated PostgreSQL test database or Docker:

```powershell
cd backend
mvn -B -ntp clean verify
cd ../frontend
npm ci
npm test
npm run lint
npm run build
npx playwright install chromium
npx playwright test
```

Playwright uses its own port 4175; this does not change the normal UI launch modes. For the manual checks, see [user flows](../../../architecture/user-flows.md). The local tests with mocked APIs are not proof of every end-to-end live backend behavior or full WCAG compliance.

The supplied SHA and the two CI/CD screenshots identify the post-polish revision. The additional Maven screenshot supplied on 25 December confirms the final local test counts and successful coverage gate; it does not display a commit SHA or the numerical coverage counters. The aggregate JaCoCo counters above are separately supplied evidence. If needed, append the GitHub run URL when available. Do not treat earlier raw artifacts as measurements of the new commit. No new timed NFR2/NFR9 benchmark, comprehensive security scan, independent SI3 study, forced rollback, or live Swagger full-contract verification was carried out by the documentation review. The [submission index](../../../submission.md) records remaining boundaries.
