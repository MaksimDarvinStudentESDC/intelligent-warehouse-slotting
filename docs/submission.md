# Submission review · 16 December 2026 (SI3 follow-up: 24 December 2026)

This source package combines project archive (21) with the verified OpenAPI patch. Extract into a fresh directory. See the [launch instructions](../README.md) before configuring a new local environment. Existing databases and credentials are outside this package.

| P0 | Evidence and scope |
|---|---|
| 1 · API | [OpenAPI](api/openapi.yaml) covers 34 method/path pairs. The classpath copy matches. Redocly flags missing license metadata. |
| 2 · Tests | [Backend report](testing/evidence/p0-backend/README.md) records 327 passes, zero skips and 86.37% line coverage against the 80% build gate. |
| 3 · Concurrency | [NFR7](requirements/placement-traceability.md) passed for competing transactions. |
| 4 · Deployment | Deferred. Fresh Compose startup and restart timing remain unverified for this package. |
| 5 · Usability | As of 16 December, no participants had been assessed. Follow-up on 24 December: [SI3 assessment](testing/evidence/SI3-session.md), 2/2 participants met the 4/5 threshold; 9/10 independent correct answers. Small non-domain sample, Q5 evidence moderator-reported. |
| 6 · Secrets | Local environment files, repository history, logs, backups and generated builds excluded. Offline pattern scanning and comparison against local configuration found no matching live credentials. CI fixtures and example credentials are for isolated use only. |
| 7 · Documentation | Updated launch overview, current workflows, W1 defaults and verification status. Dated historical measurements retain their original scope. |
| 8 · Packaging | Source, migrations, demo fixtures, CI configuration and reports included. Dependencies must be installed during setup. |

## Interpretation

[MEDIUM results](README.md) are the primary validation. The [follow-up](experiment/exploratory-follow-up.md) describes the incomplete LARGE series. SI2 checks explanation presence. The separate [SI3 human evaluation](testing/evidence/SI3-session.md) supports explanation comprehension in the two assessed users, not generalization to warehouse operators. The frozen experiment outcome remains Partially achieved. The archive excludes Git history, so a history audit is outside the scope of this review.
