# Final testing traceability — P1.9.5

This index supplements (does not overwrite) the immutable [P1.9.4 QA evidence](../evidence/final-release/qa-retest/README.md).

- [Requirement, test and evidence matrix](traceability-matrix.md) ([CSV](traceability-matrix.csv))
- [Five defect retests and QA/build findings](defect-retest-status.md) ([CSV](defect-retest-status.csv))
- [Verified rollback regression](rollback-final-result.md)
- [Selected final-run regression results](final-retest-extract.txt)
- [CI verification and exact revision chain](ci-verification.md)
- [Original screenshots and their provenance](screenshots/README.md)

Manual recorded baseline: `e91ab3609be0204f15b05d41ec22d2d95a68e2b1`. Final local automated test commit: `67ee81049b0112d24ecd00ac54596a377a3e0088`. The following evidence-only commit is identified from Git history by the finalizer; the run is checked through GitHub CLI if available, otherwise by recording the author's explicit matching-SHA confirmation and exact successful run URL. The matrix distinguishes original response JSON, screenshot transcriptions and author-reported follow-up. It does not invent missing request or response bodies.

## One-time finalization

From repository root, run in Windows PowerShell 5.1:

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File "docs/testing/traceability/finalize-traceability.ps1"
```

The script verifies the existing QA manifest, all 7 manual protocols and the docs-only revision chain; resolves the evidence commit; retrieves successful CI metadata using authenticated GitHub CLI when available; otherwise prompts for the exact run URL and SHA confirmation. It writes the final CI record, adds dated cross-references to the historical defect and rollback documents, and generates checksums for this new folder. It does not commit, push, change application code or overwrite the P1.9.4 evidence. Review the changes before staging.

The separate formal testing report is updated in P1.9.6. M02 UI details and the exact missing HTTP/latency/origin evidence remain limited as documented; no new tests are claimed.
