# P1.11.1 / P1.11.4 — Database backup and restore evidence

Author-reported local execution, 2026-12-27. The original defense database and
the isolated clean demonstration database are distinct. The latter was restored
from the archive before its synthetic data transformation.

| Field | Observed value |
|---|---|
| Source container | warehouse-slotting-defense-db |
| Source database | warehouse_slotting_defense |
| Restore target container | warehouse-slotting-defense-clean-db |
| Restore target database | warehouse_slotting_defense_clean |
| Manifest time | 2026-12-27T14:06:39.0085893+02:00 |
| Archive | original-defense.dump |
| Bytes | 142683 |
| SHA-256 | 67D789B8E2B18ECB9547AC4F7F2439A354BB4AB4A26A96E1D22A26107C9AF153 |
| Recomputed SHA-256 | Exact match, True |
| Initial restore (before transformation) | Source snapshot guard passed; 34 products, 51 batches (29 placed + 22 awaiting), 29 movements, 661 outbound history rows |
| Post-transformation baseline | 33 products, 26 placed + 15 awaiting, 26 movements, 42 locations, 2454 history rows |
| Occupancy drift | 0 |
| Log markers | CLEAN_BASELINE_VALIDATION_PASSED; CLEAN_DATA_COMMITTED |
| Separate baseline validation | PASS (before UI mutations) |
| UI smoke | Catalog, locations, compatibility, classification, forecast, putaway and history verified on clean stand |
| Evidence-related commit | 31eb49a9c3b4db482820197ae11b0ca3df4eaf06 |
| CI for that commit | PASS (author reported) |

Private source location: `%USERPROFILE%/warehouse-defense-backups/20261227-140635-b316c7e4/`.
The dump and credential-bearing materials must not be committed. The source was
checked against the audited snapshot during the load and restoration was
successful. The demonstrated new dataset subsequently changed; it is not an
untouched restore. The archive is a logical snapshot, not WAL-based point-in-time recovery.
The initial run did not measure restore duration; the independent timed drill below does.


## Independent timed logical restore, 2026-12-27

Source: [author-provided reviewed console output](database-restore-transcript.txt).
The original archive above was independently restored into a new PostgreSQL
container with its own volume and no network or published port. The cleanup
seed was **not** applied. The restore script validated the archive hash and
size, manifest, empty target, image identity, exact audited original data
snapshot, and the application-role read. The separate target was stopped
successfully after verification; its volume was retained.

| Field | Observed value |
|---|---|
| Summary timestamp | 2026-12-27T15:45:54.9350759+02:00 |
| Container | warehouse-p111-restore-db |
| Database | warehouse_slotting_restore_drill |
| Volume | warehouse-p111-restore-pgdata |
| PostgreSQL image ID | sha256:006fe9e1694b2fb0823af39f37470fef1b2a2c4281766c9cb864a32dcefd6e86 |
| Original source guard SHA-256 | 6816AC2FB8990E92B69EECBF334E5A77DA2F1536512C8052D1D6F026E26B7790 |
| Snapshot guard | PASS |
| Products | 34 |
| Batches | 51 (29 placed, 22 awaiting) |
| Stock movements | 29 |
| Locations | 42 |
| Outbound history rows | 661 |
| Occupancy drift | 0 |
| Application-role read | PASS |
| Result | DATABASE_RESTORE_DRILL_PASS |

| Measured interval | Observed value |
|---|---:|
| Provision to ready (includes target identity/empty checks) | 7.09 s |
| pg_restore execution | 0.66 s |
| Provision to verified restore | 8.78 s |
| Backup manifest age at verification | 99.27 min |

The 8.78 s observation includes isolated provisioning, archive/guard copying,
archive integrity recheck, restore and validation. It excludes preflight checks,
image downloads, backend/frontend startup, production cutover and post-check
cleanup. The 0.66 s pg_restore is a nested interval, not an additional recovery
time. This small, local 142683-byte archive is not representative of a large
production database. The backup manifest age is the elapsed time between its
recorded creation and verification, not the age at a simulated failure or a
measured number of lost transactions. A verified logical snapshot does not
establish a production RPO or RTO guarantee. No full application restart on this
exact restored snapshot or production database cutover was performed in this drill.

Private run: `%USERPROFILE%/warehouse-rollback-evidence/restore-20261227-154545-b708ccbe/`.
The private archive, recovery credentials and unreviewed runtime evidence are not
committed. The audited guard is `database/seeds/defense-clean/assert-source.sql`;
the drill adapts only the target database name in its isolated copy.
