# Deployment rollback and database recovery runbook

## Scope and evidence

This runbook applies to the Compose-based warehouse deployment managed by
`scripts/deploy-ec2.sh`. Incompatible schema migrations and point-in-time recovery
are explicitly outside automatic image rollback. Execution by an authorized
operator requires a maintenance window where writes or service interruption are
expected. Local rehearsals must never replace a live/demo data volume.

Evidence:
- [Database backup and restore](../testing/rollback-drill/database-restore-evidence.md).
- [Deployment rollback rehearsal](../testing/rollback-drill/deployment-rollback-evidence.md).
- [Local rollback exercise instructions](../testing/rollback-drill/README.md).

The measured local image rollback recovered in 61.28 s after detection
(101.48 s from candidate deployment start). This is an observation, not an SLA.
The separate local logical restore of the 142683-byte verified archive took
8.78 s from provisioning to verified restore (7.09 s to ready, 0.66 s for
pg_restore). Its recorded backup manifest age at verification was 99.27 min,
not a measured data-loss interval. The results are single local observations
with different scopes; do not add them to estimate service downtime.
RTO is an agreed target for restoring service; RPO is the maximum acceptable
data-loss interval. Measurements in an isolated exercise do not establish production guarantees.

## 1. Before deployment

1. Confirm the change's CI status, full commit SHA, registry image availability,
   migration compatibility, free disk space and deployment authorization.
2. On the EC2 host, identify the active release via
   `sudo readlink -f /var/lib/warehouse-deploy/current`. Record its exact release SHA.
   A missing pointer means first deployment; inspect the original host Compose configuration.
3. Preserve the last healthy release manifests and its three images. Do not prune
   them until the rollback retention period has elapsed. Never expose the server .env.
4. Before migrations or risky changes, take and validate a logical database backup.
   Retain it outside the running database and securely copy it to a protected secondary
   location. Record the archive SHA-256, backup completion time, PostgreSQL version
   and application release SHA. The backup must be tested by restoring separately.

## 2. Logical backup (Linux EC2 host, authorized operator)

The following example assumes the existing warehouse Compose project and a valid
active release; abort if the pointer or manifests are missing/mismatched.
Run in a root/admin shell. Do not display passwords, .env, or dump contents.

```bash
set -euo pipefail
umask 077
project=/home/ubuntu/warehouse
active=$(readlink -f /var/lib/warehouse-deploy/current)
[[ "$active" =~ ^/var/lib/warehouse-deploy/[0-9a-f]{40}$ ]]
test -s "$active/compose.yml" && test -s "$active/images.yml"
compose=(docker compose --project-name warehouse --project-directory "$project"
  --env-file "$project/.env" -f "$active/compose.yml" -f "$active/images.yml")
backup_dir=/var/backups/warehouse
install -d -m 700 "$backup_dir"
backup=$(mktemp "$backup_dir/warehouse-$(date -u +%Y%m%dT%H%M%SZ)-XXXXXX.dump")
if ! "${compose[@]}" exec -T postgres sh -ec 'pg_dump -w -Fc -U "$POSTGRES_USER" -d "$POSTGRES_DB"' > "$backup"; then
  rm -f "$backup"
  echo "Backup failed" >&2
  exit 1
fi
test -s "$backup"
# Validate archive catalog using the installed PostgreSQL tooling.
"${compose[@]}" exec -T postgres pg_restore -l < "$backup" >/dev/null
sha256sum "$backup" > "$backup.sha256"
printf "release=%s\ncompleted_utc=%s\n" "${active##*/}" "$(date -u +%FT%TZ)" > "$backup.meta"
```

This Linux example preserves binary stdout with exec -T; in Windows PowerShell
5.1 use the existing dump-inside-container plus docker cp workflow instead of
binary stdout redirection. Restrict backup access because it includes account
hashes and application data. A successful archive listing is not a restore test.

## 3. Failed deployment: application rollback

- Inspect the failed deployment log, container states and health. Do not rerun
  deployment blindly. The existing deploy-ec2.sh attempts last-known-good
  Compose recovery after a failed startup or smoke check; a failed deployment
  still exits nonzero. Its original logic does not independently smoke-test the
  restored release, so verify recovery below.
- Confirm the previous release was compatible with the **current database schema**
  before any manual image rollback. If the candidate applied an incompatible
  migration, stop writes and prefer the database recovery path. Never try to
  undo migration history by deleting Flyway records.
- Verify independently on the host:

```bash
sudo readlink -f /var/lib/warehouse-deploy/current
curl --fail --silent --show-error --max-time 5 http://127.0.0.1:5173/healthz
curl --silent --show-error --max-time 5 -o /dev/null -w '%{http_code}\n' \
  http://127.0.0.1:5173/api/auth/me
```

Expect frontend HTTP 200 (body ok), auth HTTP 401 without a token; also inspect
all service states and configured images with the previous release Compose
manifests. Confirm authenticated UI read and a safe business-flow check where
appropriate. Record timestamps and do not claim restoration until checks pass.

If automatic recovery failed and rollback is safe, an authorized operator can
use the previous known healthy full SHA and its manifests to reapply it.
Use the same Compose project, env and volumes. Obtain the deployment lock
(`/var/lib/warehouse-deploy/lock`), coordinate with CI/CD to prevent concurrent
deployment, verify images are available, and run `up -d --no-build --pull never
--wait --wait-timeout 180` with that prior manifest pair. Verify all images,
smoke and business checks before pointing the current symlink to the verified
release under the lock. Stop/escalate if none of the previous releases work.
Never delete or replace the active database volume as part of image rollback.

## 4. Database recovery

1. Declare recovery, isolate writes, and preserve the failed/current database
   and available logs. If still accessible, capture a separate backup before
   manipulating service configuration.
2. Choose the most recent **verified, compatible** backup, confirm its recorded
   digest and record the potential recovery point. The current backup mechanism
   is logical pg_dump, not WAL/PITR; post-backup changes may not be recoverable.
3. Provision a fresh isolated PostgreSQL target with compatible major version,
   the required roles/permissions and its own volume. No public database port.
   Restore the archive to the fresh database with pg_restore, exit-on-error and
   single-transaction; keep the original volume intact.
4. Check schema/migration history, business record counts, referential integrity,
   placement/occupancy invariants and application-role privileges; start a
   compatible backend pointing to the restored database in isolation. Validate
   UI/API. No cleanup transformation of the recovered database unless authorized.
5. For actual cutover, explicitly approve any data loss and coordinate traffic,
   secrets, migrations, rollback of the connection change, and monitoring.
   Repoint the application only after validation; retain the old DB until
   acceptance and retention requirements are met. Do not run --clean against
   a running production/defense database.
6. Record failure time, recovery-point backup timestamp, verified service
   recovery time, known missing transactions if any, and actions taken.
   Archive sanitised evidence, not secrets or private dumps.

The local timed recovery script `docs/testing/rollback-drill/run-db-restore-drill.ps1`
uses the already validated 142683-byte archive and separate container
`warehouse-p111-restore-db`, database `warehouse_slotting_restore_drill`, and
volume `warehouse-p111-restore-pgdata`. It restores the audited original records
without applying the cleanup seed. It verifies the original audit SQL (adapted
only for the new target DB name), zero occupancy drift, and a read through
warehouse_app privileges. No source/demo write or published port is used.
The observed elapsed DB time includes provisioning, copying, restore and verification,
but excludes preflight/image download, application startup and production cutover.
The exact restored snapshot was verified at database level, not via a restarted
backend/frontend. A production recovery needs additional end-to-end checks. Backup age at recovery
is not itself a measured count of lost transactions.

## 5. Acceptance checklist

- [x] Logical backup and hash verification.
- [x] Isolated restore and audited data checks; application usable on clean copy.
- [x] Script contract: deployment success/startup failure/smoke failure.
- [x] Real-image local rollback: old release restored, smoke and persistent marker.
- [x] Timed local DB restore from the validated original archive: 8.78 s,
      original snapshot guard and application-role read PASS.

Repository acceptance: commit the reviewed evidence and scripts together,
then verify the GitHub Actions run for that exact documentation/test commit.
The actual release SHAs and database archive digest are already recorded in
the linked evidence; the documentation commit is distinct from those releases.

No production failure was intentionally induced; the EC2 instructions are an
operator procedure, not a record of an executed production recovery. Production RTO/RPO targets
and retention/backup schedules must be agreed operationally; no unsupported
numeric guarantees are asserted here.
