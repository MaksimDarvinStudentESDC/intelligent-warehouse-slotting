# NFR11 and NFR5 — isolated Docker Desktop verification

Run from the repository root in a new PowerShell 5.1 or 7 session with local Docker Desktop (Linux containers, Compose 2.24.4+). Use the local Docker context without remote daemon or separate builder connection variables. Initial builds require registry, Maven Central and npm access. Do not run a resource-intensive build during a defense demonstration on the same laptop.

## Run

Ensure `docker/.env.nfr.example` and `docker/docker-compose.nfr.yml` are present. The template contains public configuration only; never copy real secrets into it. No change to the main .env, demo setup or running containers is required.

Check configuration without building or starting:

```powershell
powershell.exe -NoProfile -File .\docker\test-nfr-deployment.ps1 -CheckOnly
```

Full verification, including isolation checks:

```powershell
powershell.exe -NoProfile -File .\docker\test-nfr-deployment.ps1
```

Use `pwsh` instead of `powershell.exe` for PowerShell 7. If Windows blocks the downloaded script, review it first, then use Unblock-File only on that script. If 5175 is occupied, use `-Port 5176`; `-TimeoutSeconds 600` increases readiness waiting time. Downloads and builds can take longer.

## Isolation

- The runner combines the main Compose file and NFR overlay using explicit paths and a unique project, `warehouse-nfr-test-<id>`. Do not launch the overlay manually. The source and Dockerfiles are shared; database container name, image tags, port and restart policy differ. Restart is disabled to expose startup failures.
- It checks local Docker connectivity, collisions and project labels, the effective Compose model, JDBC address, internal networks, volume and the only published loopback port. Port 5173 is not inherited. Each run generates new passwords and a JWT secret, which are not written to reports.
- Cleanup attempts to stop and remove only the test project, including after a build failure. Named-volume deletion checks both Compose ownership labels and uses the exact volume name. Global cleanup is not performed; image tags and cache remain. After abnormal interruption, inspect only resources matching the ID recorded at the start of the report and verify ownership before manual removal.
- Run only trusted source. The build uses disk, memory and CPU; Git push, AWS, SSH and the defense database are not needed.

## Acceptance and reporting

1. NFR11: a single Compose up with a full build and a fresh volume must reach ready services. Checks cover application HTML, backend OpenAPI, database roles, six core tables, exact V1–V9 sequence, migration success and the sole active W1 profile. Timing starts at build initiation and ends after verification.
2. First login: a fresh warehouse has no users. The report records this before creating control data. Infrastructure success does not imply immediate operator login without provisioning.
3. After the NFR11 check, the script creates a temporary operator with a BCrypt hash using pgcrypto and a control warehouse in warehouse_slotting_nfr. Login and current-user checks go through Nginx.
4. NFR5: after Compose stop, restart the same containers using `up --no-build --no-recreate --wait`. Timing begins after stop. Verify health, login, identifiers, control-record counts and migration status. BA specifies no separate restart threshold in seconds; defense availability is checked separately.
5. Preserve the local `docker/nfr-reports/warehouse-nfr-test-<id>.txt` with PASS NFR11, PASS NFR5 and cleanup result. CheckOnly is not startup evidence. On FAIL, examine the last step and console. Do not publish complete Docker inspect/config output or environment variables.

When executing from `docker/`, use `.	est-nfr-deployment.ps1` with the same parameters. Local reports are ignored by Git. Keep curated evidence separately after reviewing it for confidential data.
