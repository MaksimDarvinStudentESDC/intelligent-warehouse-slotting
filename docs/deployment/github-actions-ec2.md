# CI/CD to the EC2 demo

The Automated Tests workflow runs on branch pushes, pull requests and manual dispatch. The backend enforces the 80% line coverage gate. Frontend unit/build and E2E tests, OpenAPI validation and dependency scanning are part of the CI job chain. The dependency and image scans report findings; their current exit-code settings are unchanged by the branch migration.

## Deployment source

Only a non-pull-request run on `refs/heads/main` is eligible to upload the verified backend JAR, publish the three Linux amd64 images to GHCR (postgres, backend, frontend) and publish the deployment tag. All five prerequisite CI jobs must complete successfully before image publication. Image tags use the full source commit SHA. Image publication must succeed before the deployment bundle is created.

The `publish-deployment-tag` job additionally requires the repository Actions variable `WAREHOUSE_CODEPIPELINE_RELEASES` to equal the string `true`. With it disabled, main still runs CI and publishes images but does not publish an automatic deployment tag. Feature branches still run CI without these three release steps once their workflow has been updated.

```mermaid
flowchart LR
    M[Push or manual run on main] --> CI[CI checks]
    CI --> GHCR[Three SHA-tagged GHCR images]
    GHCR --> G{Release variable enabled?}
    G -->|Yes| T[Deployment tag and bundle]
    G -->|No| N[No automatic deployment]
    T --> CP[AWS CodePipeline]
    CP --> EC2[EC2 Docker Compose]
```

The generated `warehouse-demo-<full-source-SHA>` tag points to a deployment-bundle commit whose parent is the source commit. The bundle contains the Compose file, deployment scripts and `deploy/release-sha`, not the complete application tree. The release step checks that the current branch still points to the source commit and skips creating an existing release tag.

## Switch the deployment branch safely

1. In GitHub Settings → Secrets and variables → Actions → Variables, temporarily set `WAREHOUSE_CODEPIPELINE_RELEASES` to `false`. Wait for any pre-existing release runs and pipeline executions to finish (or safely cancel unfinished release runs before they create a tag).
2. Commit and push the revised workflow and this document on main. Confirm CI and SHA-tagged image publication succeed, while Publish CodePipeline deployment tag is skipped.
3. Fast-forward the previously deploying `feature/epic-6-experimental-evaluation` branch to main if it has no divergent changes, and push it. This updates its branch-local workflow so future runs cannot publish release images or tags. Confirm tests run, and all release steps are skipped. Do not force-push or push stale deployment workflows on other branches.
4. In AWS CodePipeline, confirm the connected repository and the existing Git tag push filter (the release tag format above). The current mechanism consumes the tag's generated bundle, not a raw branch push. Do not replace the tag trigger with a main branch trigger; if the trigger is already correct, leave it unchanged. If it differs, review the actual configuration before enabling releases.
5. On EC2, ensure the existing database volume, credentials, GHCR read access and available disk capacity are intact. Record the current healthy release before enabling a new one.
6. Restore `WAREHOUSE_CODEPIPELINE_RELEASES=true`. In GitHub Actions, manually run Automated Tests on main (or push a new reviewed main commit). Verify successful image publication and the newly created deployment tag, then observe the CodePipeline execution triggered by that tag.

The workflow uses the built-in GitHub token for GHCR and deployment-tag publication. It does not directly invoke AWS through a GitHub environment or an OIDC deployment role. A historical GitHub-to-SSM setup is not required for this CodePipeline-based workflow. Do not change working AWS roles, connections or GHCR credentials merely to change the deployment branch.

## Verify the deployed revision

Use the tag suffix, the bundle's `deploy/release-sha` and the EC2 active-release symlink to correlate the source commit across GitHub Actions, CodePipeline and the running containers. The tag target commit itself differs from the original application source commit.

On the authorized EC2 host:

```bash
sudo readlink -f /var/lib/warehouse-deploy/current
sudo docker ps --format 'table {{.Names}}\t{{.Image}}\t{{.Status}}'
curl -fsS http://127.0.0.1:5173/healthz
curl -s -o /dev/null -w '%{http_code}\n' http://127.0.0.1:5173/api/auth/me
```

Expect the active directory and three running application image tags to match the full main source SHA, a successful frontend health check and HTTP 401 for the unauthenticated API check. Review the public HTTPS UI and verify login and a read-only application workflow separately.

## Deployment safety and rollback

The deploy script expects the existing Compose project named `warehouse` at `/home/ubuntu/warehouse`. It reads the existing `.env` and preserves the volume and HTTPS proxy. Images are pulled before containers are replaced; the smoke check validates frontend and API reachability. If startup or smoke checks fail, the script restores the previous Compose configuration and images. Flyway database changes are outside that rollback. Back up the database before deploying migrations that are incompatible with the previous backend.

The first release falls back to the original host Compose configuration and local images. Later releases use the last healthy deployment recorded under `/var/lib/warehouse-deploy`. Keep previous images available for rollback and check disk space. Turning off the release variable prevents new scheduled tag publication by subsequent workflow runs; it does not cancel already triggered AWS executions.
