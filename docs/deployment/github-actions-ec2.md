# CI/CD to the EC2 demo

The existing Automated Tests workflow requires 80% backend line coverage, runs the
backend and frontend tests and validates OpenAPI. All four jobs must pass before
the workflow publishes the three Linux amd64 images to GHCR. Publishing is enabled
for pushes and manual runs on `feature/epic-6-experimental-evaluation`. Images are
tagged with the full Git SHA.

## Enable deployment

1. In AWS Systems Manager, verify that the demo EC2 instance is an online managed
   node in `eu-north-1`. Its instance profile needs the Systems Manager permissions,
   such as `AmazonSSMManagedInstanceCore`, and the SSM Agent must be running.
2. In AWS IAM, configure a GitHub OIDC provider and a deployment role. Restrict its
   trust policy to audience `sts.amazonaws.com` and subject
   `repo:MaksimDarvinStudentESDC/intelligent-warehouse-slotting:environment:warehouse-demo`.
   Give the role `ssm:SendCommand` for the demo instance and AWS-managed
   `AWS-RunShellScript` document and `ssm:GetCommandInvocation` to poll the command.
3. In GitHub, create the `warehouse-demo` environment and restrict its deployment
   branch to `feature/epic-6-experimental-evaluation`. Set environment variables
   `WAREHOUSE_AWS_ROLE_ARN` and `WAREHOUSE_EC2_INSTANCE_ID`. Set the **repository**
   variable `WAREHOUSE_AUTO_DEPLOY` to `true` when you are ready to deploy.
4. For private GHCR packages, authenticate Docker on the server as root, the
   account used by Systems Manager. Use an account with package read access and
   a token with `read:packages`. Pass the token directly to `sudo docker login ghcr.io
   --username YOUR_GITHUB_LOGIN --password-stdin`. Public packages allow anonymous pulls.
   Workflow publishing uses the built-in GitHub token.
5. Check out the deployment branch in GitHub Actions and run **Automated Tests**
   using **Run workflow**, or push a commit to the deployment branch.

The deploy script expects the existing Compose project named `warehouse` at
`/home/ubuntu/warehouse`. It reads the server's existing `.env` and uses the
existing volume and HTTPS proxy. It pulls all images before replacing containers
and checks both the frontend and the API through the frontend. A failed startup
or smoke test restores the previous Compose configuration and images. Flyway
database migrations are outside this rollback. Back up the database before
deploying migrations that are incompatible with the previous backend.

The first release falls back to the original host Compose configuration and
local images. Later releases use the last healthy deployment recorded under
`/var/lib/warehouse-deploy`. Keep the previous images available for rollback and
check disk space before the first deployment, especially on the demo's small
root volume.
