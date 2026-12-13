param(
    [ValidateSet('Test','Development')][string]$Environment = 'Test',
    [string]$ApiBaseUrl,
    [switch]$AccountsOnly
)
$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'demo-accounts.ps1')
$container = 'warehouse-slotting-init-test-db'
$api = 'http://localhost:8081'
if ($Environment -eq 'Development') {
    $container = 'warehouse-slotting-db'
    $api = 'http://localhost:8080'
    if ((Read-Host 'Seed the development database? Type YES') -cne 'YES') { throw 'Cancelled' }
}
if ($ApiBaseUrl) { $api = $ApiBaseUrl.TrimEnd('/') }
$seed = Join-Path $PSScriptRoot '../seeds/demo_data.sql'
function Invoke-DbQuery([string]$Sql) {
    $result = ($Sql.TrimEnd().TrimEnd(';') + ';') |
        & docker exec -i $container sh -c 'psql -X -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB" -At'
    if ($LASTEXITCODE -ne 0) { throw 'Database query failed' }
    return ($result -join "`n").Trim()
}
$version = Invoke-DbQuery "SELECT version FROM public.flyway_schema_history WHERE success AND version IS NOT NULL ORDER BY installed_rank DESC LIMIT 1"
if ($version -notmatch '^\d+$' -or [int]$version -lt 6) { throw 'Expected Flyway V6 or later. Start the matching backend first.' }
$credentials = Initialize-DemoAccounts -Container $container -Mode standard
if ($AccountsOnly) { return }
Write-Host "Target: $container / $api. Stop other writers before seeding."
# SQL file is ASCII, so Windows PowerShell 5.1 pipeline encoding is safe.
Get-Content -Raw -LiteralPath $seed | & docker exec -i $container sh -c 'psql -X -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB"'
if ($LASTEXITCODE -ne 0) { throw 'Demo SQL failed' }
$wid = [long](Invoke-DbQuery "SELECT id FROM public.warehouses WHERE name='DEMO - Main Warehouse' AND kind='live'")
$existing = Invoke-DbQuery "SELECT count(*) FROM public.classification_runs WHERE warehouse_id=$wid AND window_start=DATE '2026-11-21' AND window_end=DATE '2026-11-30'"
if ($existing -eq '0') {
    $plannerPassword = $credentials['demo_planner']
    if (-not $plannerPassword) {
        $securePassword = Read-Host 'Existing demo_planner password for classification' -AsSecureString
        $plannerPassword = [System.Net.NetworkCredential]::new('', $securePassword).Password
    }
    $login = Invoke-RestMethod -Method Post -Uri "$api/api/auth/login" -ContentType 'application/json' -Body (@{login='demo_planner';password=$plannerPassword} | ConvertTo-Json)
    if (-not $login.accessToken) { throw 'Planner login did not return a token' }

    $body = @{warehouseId=$wid;windowStart='2026-11-21';windowEnd='2026-11-30'} | ConvertTo-Json
    $run = Invoke-RestMethod -Method Post -Uri "$api/api/classifications/run" -ContentType 'application/json' -Headers @{Authorization="Bearer $($login.accessToken)"} -Body $body
    Write-Host "Classification run: $($run.runId)"
    if ((Invoke-DbQuery "SELECT count(*) FROM public.classification_runs WHERE warehouse_id=$wid AND window_start=DATE '2026-11-21' AND window_end=DATE '2026-11-30'") -eq '0') { throw 'Classification not found in target database. Check backend DB_URL.' }
} else { Write-Host 'Classification window already exists; skipping duplicate run.' }
Write-Host "Demo data ready. Warehouse ID: $wid"
