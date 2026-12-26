# GitHub Actions verification — final QA evidence

- Workflow: automated-tests.yml
- Event: push
- Branch: main
- Conclusion: SUCCESS
- Recorded manual baseline: e91ab3609be0204f15b05d41ec22d2d95a68e2b1
- Locally tested commit: [67ee81049b0112d24ecd00ac54596a377a3e0088](https://github.com/MaksimDarvinStudentESDC/intelligent-warehouse-slotting/commit/67ee81049b0112d24ecd00ac54596a377a3e0088)
- Evidence-only CI commit: [130ba59c8a0ec76cc5d3b981f5a4b799d8ce3549](https://github.com/MaksimDarvinStudentESDC/intelligent-warehouse-slotting/commit/130ba59c8a0ec76cc5d3b981f5a4b799d8ce3549)
- Exact successful run: [51990005064](https://github.com/MaksimDarvinStudentESDC/intelligent-warehouse-slotting/actions/runs/51990005064)
- Verification method: Author confirmed exact SHA, workflow, branch, push event and success on the supplied run page; CLI metadata unavailable.
- Record finalized: 2026-12-26T20:36:03.5015369+02:00
- Screenshot: [supplied successful run view](github-actions-summary.png). The screenshot itself does not display the full SHA or run ID.

## Local integrity and source comparison

- All 11 previously recorded SHA-256 values match the local files, and their Git blobs match the evidence commit.
- M01–M07, full M04 JSON and historical defect/rollback records exist in that commit.
- Manual-to-automated source comparison: no differences in backend/src/main, backend/pom.xml, frontend, database.
- Automated-tested to evidence-only comparison: all changed paths belong to docs/testing/.

## Observed workflow jobs

The supplied screenshot shows green backend, Vitest/build, Playwright, Redocly, dependency scan, three GHCR jobs and CodePipeline artifact publication.

CI job counts are not inferred from the screenshot. The successful CodePipeline publication does not independently establish completed EC2 deployment. The local 533-test result belongs to the locally tested commit.

