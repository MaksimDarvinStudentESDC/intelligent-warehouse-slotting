# GitHub Actions → GHCR → AWS CodePipeline → EC2

## Release flow

The workflow is defined in [automated-tests.yml](../../.github/workflows/automated-tests.yml). The release path runs for non-pull-request executions on main; the CodePipeline release-tag job also requires the repository variable WAREHOUSE_CODEPIPELINE_RELEASES to be true. The main-branch conditions were confirmed by the author on 24 December 2026.

```mermaid
flowchart LR
  A[GitHub main] --> B[Backend / frontend / Playwright / OpenAPI / Trivy]
  B --> C[Publish 3 SHA-tagged GHCR images]
  C --> D[Publish deployment tag]
  D --> E[AWS CodePipeline]
  E --> F[EC2 deploy script]
  F --> G[Compose and health checks]
```

| Stage | Implementation |
|---|---|
| Backend | Java 25, Maven verify, JUnit and JaCoCo; validated JAR artifact is used by the CI runtime image |
| Frontend | Node 22, npm ci, Vitest and build |
| Browser | Playwright Chromium profiles |
| Contract | Redocly validates the OpenAPI specification |
| Dependencies and images | Trivy reports; exit-code 0 is configured, so job success is not a zero-vulnerability assertion |
| Image publishing | PostgreSQL, backend and frontend to GHCR with the application commit SHA |
| Release bundle | Tag warehouse-demo-APPLICATION_SHA; bundle includes docker-compose.yml, deploy/release-sha and deployment scripts. The release commit references the tested application commit. Publication checks that the branch has not advanced. |
| Deployment | AWS CodePipeline consumes the release bundle; external AWS source/stage/IAM configuration is maintained outside the repository. |

The five prerequisite jobs must succeed before image publication. Image publication must succeed before the deployment bundle is published.

## EC2 runtime

The repository includes [codepipeline-deploy.sh](../../scripts/codepipeline-deploy.sh) and [deploy-ec2.sh](../../scripts/deploy-ec2.sh). The first reads the release SHA marker and avoids redeploying an already applied release. The second serializes deployments using a lock, reads the server's environment file, pulls the SHA-tagged images, starts the Compose project and checks service health and the frontend proxy. The health checks include the frontend /healthz and the expected unauthenticated 401 response from /api/auth/me on the loopback listener.

An unsuccessful deployment attempts to restore the previous Compose release. This is a deployment recovery mechanism, not a database migration rollback guarantee; forced rollback evidence is separate. Credentials, GHCR access configuration and TLS reverse-proxy settings belong to the host configuration, not the repository. Do not copy the host .env into an application release.

See [containerization](containerization.md) for network boundaries and resource limits.

## Recorded release verification

On 24 December 2026, [Automated Tests #55 and AWS evidence](../testing/evidence/final-release/README.md) recorded:
 
- Application SHA 3ed9ab23c0b454b9cfce4c50f3b0754f602eb875 on main; manual workflow dispatch, Success, 3 min 13 s.
- Five prerequisite jobs, three GHCR jobs and the deployment-tag job succeeded.
- AWS CodePipeline warehouse-demo-deploy Succeeded; the release description includes the same application SHA.
- The author confirmed EC2 SSH and UI checks had already been completed.

These are results of the recorded application release, not evidence that a later documentation commit was deployed. The exact deployed application SHA must be checked when verifying a new release. No independent live AWS/SSH inspection or forced rollback was performed for this documentation review.

## Verify another release

1. Confirm the intended commit on main and the release flag before triggering a deployment.
2. Inspect GitHub Actions prerequisite jobs, artifacts, published SHA tags and the release-tag job. Inspect Trivy findings, not just status.
3. Check CodePipeline execution and the application SHA in its release description.
4. On the authorized EC2 host, verify the deployed SHA, Compose health, HTTPS and the intended UI using the existing secure access method.
5. Record the SHA, date, CI run, deployment outcome and any failed/recovered stages. Avoid capturing secrets or authentication headers.

See [security architecture](../security.md) and [monitoring instructions](../../monitoring/README.md).

## Post-polish deployment follow-up — 24 December 2026

On 25 December the author supplied matching HEAD and origin/main tracking SHA `992fe813e854317d9a45f60483477c39ce58d420` on main. The [GitHub Actions screenshot](../testing/evidence/ui-polish/github-actions-992fe81.webp) shows a push-triggered `automated-tests.yml` run on `992fe81`, Success, duration 3 min 12 s, six artifacts, and successful backend, frontend, Playwright, Redocly, dependency-scan, three image publication jobs and CodePipeline tag publication. The [AWS screenshot](../testing/evidence/ui-polish/aws-codepipeline-992fe81.webp) shows Source and EC2 Deploy succeeded in execution `13e82e32-049d-481e-bc52-167e781c8b26`; source deployment commit `1da5be55` contains the full application SHA in its release description. The GitHub run number/URL is not visible in the supplied crop. The historical #55 evidence remains attached to its earlier revision. No fresh forced rollback or independent live EC2 inspection is claimed. Playwright now uses port 4175 instead of reusing the normal frontend on 5173. [Post-polish release evidence](../testing/evidence/ui-polish/README.md).
