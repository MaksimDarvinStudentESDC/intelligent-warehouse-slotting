# Earlier Release Candidate — verification summary

> **Later application changes:** see [post-polish release evidence](../ui-polish/README.md) for the 24 December follow-up. Every result and artifact below retains its original source revision.

**Source revision:** 3ed9ab23c0b454b9cfce4c50f3b0754f602eb875

**Branch:** main · **Verification date:** 24 December 2026

This report consolidates the author's final local test outputs and supplied CI/CD screenshots. Git checks reported a clean local worktree, origin/main at the same SHA, and zero ahead/behind commits before verification. Ten selected recent source, monitoring, documentation and demo seed files were confirmed present in HEAD. Documents added after this run do not change the identity of the source that was tested.

## Backend (local)

Command: mvn -B -ntp clean verify from backend; completed 24 December 2026 17:48:45 +02:00.

| Result | Value |
|---|---:|
| Test-class summaries | 58 |
| Tests | 382 |
| Failures / errors / skipped | 0 / 0 / 0 |
| Maven elapsed | 7 min 12 s |
| JaCoCo version | 0.8.14 |
| Classes analysed | 189 |
| Maven outcome | BUILD SUCCESS |
| JaCoCo line coverage gate (80%) | Passed |

The preserved [backend-build-summary.txt](backend-build-summary.txt) and [backend-test-classes.csv](backend-test-classes.csv) are extracted from the author-supplied Maven transcript. Individual Surefire XML and the full runtime transcript are not bundled in order to avoid copying logs and configuration inadvertently; the transcript hash is recorded for traceability. The author supplied the JaCoCo class CSV, retained unchanged as [jacoco.csv](jacoco.csv). Project-level coverage is computed by summing covered/missed counts across its 189 class rows, not averaging class percentages.

| Metric | Covered | Missed | Total | Coverage |
|---|---:|---:|---:|---:|
| Line | 2,557 | 224 | 2,781 | 91.95% |
| Branch | 1,237 | 280 | 1,517 | 81.54% |
| Instruction | 18,019 | 1,500 | 19,519 | 92.32% |
| Method | 693 | 70 | 763 | 90.83% |
| Complexity | 1,214 | 332 | 1,546 | 78.53% |

[Coverage aggregate CSV](jacoco-summary.csv). The 91.95% line coverage exceeds the project gate of 80% and NFR10's 70% coverage requirement. The CSV does not contain class coverage counters; 189 is the number of analysed classes, not the number of covered classes. The older 91.94% result belongs to its own earlier snapshot, not this run.

## Frontend (local)

Node 24.13.0, npm 11.6.2, Vitest 5.1.1 and Vite 6.4.6 were reported in the supplied console output.

| Check | Result |
|---|---|
| npm ci | 250 packages installed; 251 audited; zero vulnerabilities reported at that time |
| Vitest | 82/82, 13/13 test files; 48.20 s |
| ESLint | 0 errors; 3 react-refresh/only-export-components warnings |
| Production build | TypeScript + Vite successful; 14.00 s |
| JavaScript bundle | 525.08 kB minified; 161.58 kB gzip; Vite 500 kB warning |
| Playwright | 26/26, no failed/flaky/skipped; approximately 1 min |

The two Zod/Rollup comment annotations and bundle size warning do not prevent build completion; the three lint warnings are retained in the status, not presented as a warning-free lint run. The reported zero npm audit findings apply to that resolved lockfile and date.

Playwright includes 13 scenarios in two profiles (desktop Chromium and mobile Chromium): 8 accessibility, 8 authentication, 2 mobile navigation, 6 product catalogue, and 2 receiving workflow executions. Some test scenarios use mocked API responses. Accessibility evidence is limited to automated checks on covered pages/states, not full WCAG certification or a real-user SI3 study.

Screenshots: [accessibility](playwright-accessibility.webp), [authentication and navigation](playwright-auth-navigation.webp), [catalogue and receiving](playwright-catalog-receiving.webp).

Across local Maven, Vitest and Playwright runs, 382 + 82 + 26 = **490 successful test executions**. This aggregate counts Playwright desktop/mobile executions separately and is not a count of distinct test designs or additional CI runs.

## CI, publication and deployment

[GitHub Actions screenshot](github-actions-55.webp): Automated Tests #55, manually triggered on main at abbreviated commit 3ed9ab2, Success, duration 3 min 13 s, six artifacts shown. The author's local check tied this abbreviated commit to the full SHA above.

| Job | Screenshot status |
|---|---|
| Backend Java 25/JUnit/JaCoCo | Success |
| Frontend Vitest/build | Success |
| Playwright Chromium | Success |
| OpenAPI validation (Redocly) | Success |
| Dependency scan (Trivy) | Success |
| Publish PostgreSQL, backend and frontend images to GHCR | Success (3 jobs) |
| Publish CodePipeline deployment tag | Success |

The author supplied the workflow conditions showing publication and deployment from main, with the latter requiring the release flag. Trivy job success does not establish absence of vulnerability findings, because the scan's exit behavior and actual report matter. The OpenAPI job confirms its configured checks; it does not prove all runtime DTO fields and status codes.

[AWS CodePipeline screenshot](aws-codepipeline.webp) shows warehouse-demo-deploy Succeeded; deployed release description includes the full application SHA above. The author confirmed the EC2 SSH and UI checks had already been performed. No separate current container-inspection transcript was supplied here; this is author-confirmed runtime evidence in addition to the documented successful pipeline, not an independently inspected live host.

## Related reports and pending items

- [NFR2](../nfr2/README.md): historical runtime/progress observation plus release regression support.
- [NFR3](../nfr3/README.md): final Gitleaks reviewed findings, security test subsets and scope.
- [NFR9](../performance/nfr9/README.md): restored historical raw performance evidence; Partial, not measured on this release.
- At release regression time, SI3 was not measured by the browser tests. A separate [SI3 human assessment](../SI3-session.md) was subsequently conducted on 24 December: 2/2 general users met the threshold, 9/10 unassisted correct answers; exact study runtime SHA not captured.
- A release-specific forced rollback, live Swagger verification, complete defect retests, final submission archive and any outstanding acceptance checks remain separate. The successful pipeline is not a forced-rollback test.
- The full source SHA, CI run reference, and original evidence scope must be preserved if documentation commits subsequently change HEAD.

## Local reproduction

From the repository on the stated revision:

    cd backend
    mvn -B -ntp clean verify
    cd ../frontend
    npm ci
    npm test
    npm run lint
    npm run build
    npx playwright install chromium
    npx playwright test

Use the configured isolated test database/Docker as required. Save final reports, note the execution environment, and compare the build SHA. No production database or real user data should be used for regression fixtures.
