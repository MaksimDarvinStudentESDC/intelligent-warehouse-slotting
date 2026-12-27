# P1.11 — Local deployment rollback rehearsal

Two complementary checks. The production deploy script and application code are
unchanged. Never run this fault injection on EC2 or on the existing local stand.

1. `run-deploy-contract.ps1` runs the **actual committed deploy-ec2.sh** (normalized
   to LF) inside a disposable Debian container. It uses fake docker/curl/sleep
   commands and no host Docker socket, host release directory, credentials,
   or network. Checks the success, startup-failure, and smoke-failure branches;
   asserts exit code and current-release pointer, plus previous compose invocation.
   This is a script control-flow contract check, NOT a real release rollback.
2. `run-rollback-drill.ps1` runs **real GHCR images** in a separate Compose project
   on port 5186. It starts A, inserts a committed marker in its dedicated test
   database, verifies both smoke endpoints, attempts B with a deliberately
   failing frontend healthcheck, and automatically reapplies A in a finally
   block. It verifies all three restored image references, the HTTP smoke
   responses and the persistent marker/volume. This is a local integration
   rehearsal of the recovery sequence, NOT execution of the production deploy
   script against EC2.

## Run (Windows PowerShell 5.1)

Extract into the repository root; the folder is docs/testing/rollback-drill.
Keep Docker Desktop running. There is no need to stop or modify any other stack.
Make sure enough disk/RAM is available for three extra services and pulls.

```powershell
cd C:\intelligent-warehouse-slotting
powershell -NoProfile -ExecutionPolicy Bypass -File "docs/testing/rollback-drill/run-deploy-contract.ps1"
powershell -NoProfile -ExecutionPolicy Bypass -File "docs/testing/rollback-drill/run-rollback-drill.ps1"
```

Defaults A = 58fe3a6 (resolved locally to full SHA), B =
31eb49a9c3b4db482820197ae11b0ca3df4eaf06. The script confirms ancestry,
no DB migration/init changes, a free loopback port and absence of an existing
drill project/volume. The two commits contain documentation/data-loader changes;
B is not an actually broken release. Failure is injected only by fault.yml.
The six image tags must already be published; if pulling fails, stop and check
GHCR access yourself (never paste tokens). No local services are changed if pull fails.

Expected contract markers: DEPLOY_CONTRACT_SUCCESS_PASS,
DEPLOY_CONTRACT_STARTUP_PASS, DEPLOY_CONTRACT_SMOKE_PASS,
DEPLOY_CONTRACT_ALL_PASS.

Expected rehearsal: release A healthy, release B startup nonzero with frontend
unhealthy, release A restored, /healthz HTTP 200, /api/auth/me HTTP 401 without
JWT, committed marker retained and same volume, DEPLOYMENT_ROLLBACK_DRILL_PASS.
HTTP 401 is intentional. The rehearsal records the elapsed interval from start of
candidate deployment to failure detection, from detection to verified recovery,
and the overall interval (local observed recovery, not a production SLA).
The data marker proves preservation of one committed marker, not general RPO=0.

## Evidence and cleanup

Each script prints a private folder under %USERPROFILE%/warehouse-rollback-evidence.
Keep the contract-summary.txt, contract.log, drill-summary.txt and reviewed
drill.log. Do not commit generated release-a.env/release-b.env (throwaway
credentials), database dumps, or other private files.

After PASS, the healthy A stack stays running at http://localhost:5186.
It is an empty drill database except for its probe and normal application
initialization, not the defense dataset. To stop it without deleting data:

```powershell
# Set the exact printed drill run directory, not the contract directory.
$runDir = "<printed drill evidence directory>"
docker compose -p warehouse-p111-rollback --project-directory "$runDir" --env-file "$runDir\release-a.env" -f "$runDir\compose.yml" stop
```

To remove the drill after reviewing all evidence, use the same explicit project/
file/environment arguments and `down` (without --volumes). The drill volume
remains; a repeat run requires a fresh dedicated project/volume or explicit
reviewed cleanup of ONLY the drill resources. Never run down -v for the main
or defense projects. On failure, preserve output, no false PASS is produced.


## Independent timed database restore

After the image rehearsal, stop only that drill project (as above) to free
resources. On the author workstation, the following script restores the
previously verified original defense archive to a separate, unnetworked
PostgreSQL container and volume. It checks the archive digest, expected image,
original admin role name, empty destination and exact audited snapshot before
reporting success; it stops the isolated container after verification.

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File "docs/testing/rollback-drill/run-db-restore-drill.ps1"
```

This script is deliberately specific to the author-run archive, source database,
image and snapshot guard. It requires the original private backup/manifest and
source container (read-only lookup of the admin role name), and refuses an
existing restore container/volume. It is not a generic production restore tool.
Do not delete the source or defense resources to rerun it. Retained test-only
resources can be removed separately after reviewing the evidence; validate their
identities first. Keep the private restore evidence away from the repository.

Observed on 2026-12-27: DATABASE_RESTORE_DRILL_PASS; provision to ready 7.09 s,
pg_restore 0.66 s, provision to verified restore 8.78 s, original data matched,
zero occupancy drift, application-role read PASS. This is a local DB-level
restore, not an actual EC2 cutover or production RTO/RPO guarantee.

## Final evidence and operations

- [Database backup and timed restore](database-restore-evidence.md)
- [Database restore console transcript](database-restore-transcript.txt)
- [Deployment rollback evidence](deployment-rollback-evidence.md)
- [Deployment rollback console transcript](deployment-rollback-transcript.txt)
- [Disaster recovery runbook](../../deployment/disaster-recovery-runbook.md)

The original and clean demonstration databases are distinct from the test-only
rollback and restore targets. Both local drill stacks were stopped after their
respective checks. Commit the reviewed evidence with the drill scripts and
verify CI for that exact commit; no new production fault injection is required.
