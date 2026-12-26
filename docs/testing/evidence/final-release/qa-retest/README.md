# Final QA Retest Evidence

## Execution metadata

- Test date: 2026-12-26
- Branch: main
- Tested commit: `67ee81049b0112d24ecd00ac54596a377a3e0088`
- Overall local result: PASS

## Automated testing results

| Test suite | Passed | Failed | Skipped |
|---|---:|---:|---:|
| Backend JUnit | 392 | 0 | 0 |
| Frontend Vitest | 115 | 0 | 0 |
| Playwright E2E | 26 | 0 | 0 |
| **Total** | **533** | **0** | **0** |

All backend coverage checks passed. The PostgreSQL rollback regression test passed.
Playwright reported zero flaky tests. ESLint and the production frontend build completed successfully.

| JaCoCo metric | Coverage |
|---|---:|
| Instruction | 92.38% |
| Branch | 81.57% |
| Line | 92.07% |
| Complexity | 78.79% |
| Method | 91.26% |
| Class | 96.84% |

Line coverage exceeded the 80% threshold. The configured JaCoCo coverage gate passed.

## Evidence files

- [Automated test summary](automated-test-summary.txt)
- [Backend test suites](backend-test-suites.csv)
- [Original JaCoCo XML](jacoco.xml)
- [JaCoCo coverage summary](jacoco-summary.csv)
- [Frontend summary](frontend-summary.txt)
- [Playwright summary](playwright-summary.txt)
- [Playwright screenshot](playwright-summary.png)
- [Execution metadata](run-metadata.txt)
- [Manual cycle version comparison](manual-cycle-version-check.txt)
- [SHA-256 checksums](sha256.csv)

## Manual regression testing

The manual regression cycle preceded the final automated test commit.

- Recorded manual testing baseline: `e91ab3609be0204f15b05d41ec22d2d95a68e2b1`
- Final automated testing commit: `67ee81049b0112d24ecd00ac54596a377a3e0088`

The recorded Git comparison showed no differences between these revisions in
the checked paths: `backend/src/main`, `backend/pom.xml`, `frontend`
and `database`. This is evidence of equivalence within the specified
source/configuration scope, not an independently verified runtime build SHA.

Related documentation:

- [Manual test evidence M01–M07](../../../manual-cycle/)
- [Defect log](../../../defect-log.md)
- [Rollback verification](../../../rollback-verification.md)

## Known non-blocking warnings

- Three ESLint react-refresh warnings.
- Rollup annotation warnings originating from Zod.
- Production JavaScript bundle exceeds 500 kB.

## Traceability and integrity

The evidence refers to the tested commit identified above, rather than
the subsequent evidence-only documentation commit.

Full execution logs and the original Playwright HTML report
are retained in the local QA evidence archive. The screenshot is a PNG
conversion of the supplied Playwright HTML report screenshot.

The SHA-256 manifest covers the evidence files in this directory, except
for the manifest itself. Existing file hashes were taken from the recorded
local QA manifest; hashes for the added files were calculated when preparing
this package. Verify all hashes against the extracted working tree before
committing. The directory's Git attributes preserve evidence bytes by
disabling text line-ending conversion.

CI execution status is recorded separately after publication.
