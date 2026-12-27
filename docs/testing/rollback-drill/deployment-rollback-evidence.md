# P1.11.2–P1.11.4 — Deployment rollback evidence

Local author-run rehearsal, 2026-12-27. Source: [reviewed transcript](deployment-rollback-transcript.txt).
The contract test ran the committed Linux deployment script against mocked commands in a disposable
container; the integration test used actual GHCR image tags in an isolated Docker Compose
project (`warehouse-p111-rollback`, loopback port 5186). The production EC2 stack was not
used for fault injection. There was no migration/init change between the releases.

## Contract test

| Scenario | Marker |
|---|---|
| Successful deployment | DEPLOY_CONTRACT_SUCCESS_PASS |
| Startup failure | DEPLOY_CONTRACT_STARTUP_PASS |
| Smoke failure | DEPLOY_CONTRACT_SMOKE_PASS |
| Overall | DEPLOY_CONTRACT_ALL_PASS |

Private run: `%USERPROFILE%/warehouse-rollback-evidence/contract-20261227-152830-1bc945f9/`.

## Integration drill

| Field | Observed value |
|---|---|
| Release A (previous) | 58fe3a6047bddf666ecabe32b582b8ad0005704a |
| Release B (candidate) | 31eb49a9c3b4db482820197ae11b0ca3df4eaf06 |
| Candidate fault | Injected frontend healthcheck failure |
| Candidate compose up | Exit 1; unhealthy frontend |
| Restored release | A, all three previous image references and image IDs matched |
| Smoke before and after | /healthz = HTTP 200; /api/auth/me = HTTP 401 without a JWT |
| Persistent volume | warehouse-p111-rollback_pgdata |
| Committed marker | probe-7fd4c470ade6454e975c0c699af0b80e |
| Marker after rollback | Identical |
| Overall | DEPLOYMENT_ROLLBACK_DRILL_PASS |
| Summary timestamp | 2026-12-27T15:33:52.9016274+02:00 |

| Service | Image ID of release A before and after |
|---|---|
| PostgreSQL | sha256:006fe9e1694b2fb0823af39f37470fef1b2a2c4281766c9cb864a32dcefd6e86 |
| Backend | sha256:7b69db55995ef04de195f1437887512e87bf68ded8fa278de79bd788f19e5635 |
| Frontend | sha256:e16ae227b7c981e590eef2f3d7b9ac78d5a8bd83b7faffc53909b958814d1744 |

| Interval | Observed seconds |
|---|---:|
| Candidate start to detected failure | 40.19 |
| Detection to verified recovery | 61.28 |
| Candidate start to verified recovery | 101.48 |

The separately rounded intervals need not add exactly. The measured recovery includes
reapplication of release A, healthy stack, HTTP smoke and persisted marker check.
It is a local recovery observation, not an EC2 production SLA or proof of recovery
after an incompatible Flyway migration. Candidate B was a published healthy release
with an intentionally failing test healthcheck, not an actually faulty release.
The retained committed marker demonstrates no loss of that marker, not general RPO=0.

Private run: `%USERPROFILE%/warehouse-rollback-evidence/20261227-153028-f2f395d4/`.
The earlier logical DB restore is documented in [database-restore-evidence.md](database-restore-evidence.md).
The independent timed logical restore passed in 8.78 s from provision to verified
restore (0.66 s pg_restore); details and scope are recorded in the same database
restore evidence. These separate exercises are not additive production downtime.
