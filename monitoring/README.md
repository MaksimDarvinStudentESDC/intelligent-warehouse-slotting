# Warehouse Slotting monitoring

The monitoring stack runs separately from the application. Docker Compose stores data in named volumes. Reuse the same monitoring project name when updating to preserve existing volumes and the Grafana password.

## Local verification on Windows

Run the following from the repository root in PowerShell. If the application uses an explicit Compose project name, reuse that name in all application commands.

```powershell
docker compose up -d --wait
$app = docker compose config --format json | ConvertFrom-Json
$env:WAREHOUSE_APP_PROJECT = $app.name
$env:WAREHOUSE_APP_NETWORK = $app.networks.frontend.name
Set-Location monitoring
```

For a new installation, set GRAFANA_ADMIN_PASSWORD in the local monitoring .env. Keep the existing Grafana password when updating. Start the stack under the existing project name if already created.

```powershell
docker compose -p warehouse-monitoring-local config --quiet
docker compose -p warehouse-monitoring-local up -d
docker compose -p warehouse-monitoring-local ps
```

Open [Grafana](http://127.0.0.1:3001), sign in as admin and wait for up = 1 in Warehouse Slotting Backend. Linux host metrics are verified separately on EC2.

## Tracing (Tempo)

The monitoring stack also includes Warehouse Tempo, a private OTLP HTTP receiver and trace data source. See [distributed tracing](../docs/architecture/distributed-tracing.md) for sampling, local and EC2 verification, trace-to-log correlation, resource requirements and limitations. Preserve the existing monitoring project and volumes when updating.

## Metrics and logs on EC2

Update the monitoring directory on EC2 without replacing its existing .env. Compose defines the standard application names. Set WAREHOUSE_APP_PROJECT and WAREHOUSE_APP_NETWORK in .env if custom names are used.

```bash
cd ~/monitoring
df -h /
umask 077
if [ ! -e .env ]; then
  printf 'GRAFANA_ADMIN_PASSWORD=%s\n' "$(openssl rand -hex 24)" > .env
fi
chmod 600 .env
sudo docker compose -p warehouse-monitoring --profile linux-host config --quiet
sudo docker compose -p warehouse-monitoring --profile linux-host up -d
sudo docker compose -p warehouse-monitoring --profile linux-host ps
```

Open an SSH tunnel to Grafana port 3001 and the Warehouse Host dashboard. After several scrape intervals, CPU, memory and EC2 root-disk usage appear. Grafana binds to loopback; other monitoring services remain inside the Compose network.

Alloy reads backend stdout/stderr through the Docker API. Docker socket access grants broad privileges even with a :ro bind mount. Run the stack only on a trusted Docker host. Collection is filtered by backend project and service labels. Loki retains logs for 72 hours.

## Log search verification

Request recommendations in the UI. In Grafana open Explore → Warehouse Loki and select Last 15 minutes:

```logql
{service="warehouse-backend"} | json | event="recommendation.calculation"
```

Copy request_id from a log entry and append the filter `| request_id="VALUE"`. For CSV import and placement confirmation use csv_import.submission and placement.confirmation respectively. JSON is parsed at query time; request_id remains a log record field.

## Alert verification

The rule fires when Prometheus cannot scrape backend metrics for one minute. By default Alertmanager sends a webhook to the local alert-receiver, which logs firing and resolved statuses.

On the **local** environment only, after up = 1 appears, switch to the application root and temporarily stop only the backend:

```powershell
docker compose stop backend
docker compose -f monitoring/docker-compose.yml -p warehouse-monitoring-local logs -f alert-receiver
```

After firing appears, exit the log viewer with Ctrl+C and run docker compose start backend. Repeat the log query and wait for resolved. Allow several minutes for each transition.

For external delivery, set ALERT_WEBHOOK_URL_FILE to the absolute path of a local file containing the recipient HTTPS URL that accepts Alertmanager JSON. Store it outside the repository, ensure the Alertmanager container user can read it and recreate only alertmanager. Receipt at the destination verifies external delivery; the default webhook verifies internal alert propagation.

## External AWS HTTPS alert

The documented external check uses Route 53 Health Check with CloudWatch and SNS, outside EC2, so that instance unavailability can also be detected. It checks Nginx → frontend over HTTPS. API health is monitored separately through Actuator and post-deployment checks. AWS permissions are required; review [Health Check pricing](https://aws.amazon.com/route53/pricing/) before creating paid resources.

1. In AWS Console open Route 53 → Health checks → Create health check.
2. Select Endpoint, IP address, HTTPS, the current authorized demo endpoint's public IP, port 443 and path /healthz. Use the standard interval with failure threshold 3 and name warehouse-demo-https. Do not assume a historical public IP is still assigned.
3. Configure an unhealthy notification through an SNS topic and confirmed email subscription. If the form has no alert option, find HealthCheckStatus under CloudWatch → Metrics → Route 53 in US East (N. Virginia), create an alarm for a value below 1 and notify SNS.
4. Wait for Healthy. For a controlled notification check, temporarily set the health-check path to /api/auth/me (returns 401 without authentication), wait for ALARM and receipt, then restore /healthz and verify recovery to Healthy. The application remains running. Perform this check only with the intended demo health check and authorization.

## Stop

In monitoring/, run `docker compose -p PROJECT_NAME --profile linux-host stop` using the existing project name. Data remains in the volumes.
