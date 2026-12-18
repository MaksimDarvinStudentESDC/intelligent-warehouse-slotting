#requires -Version 5.1
[CmdletBinding()]
param(
    [ValidateRange(1024,65535)][int]$Port = 5175,
    [ValidateRange(120,1800)][int]$TimeoutSeconds = 360,
    [switch]$CheckOnly
)
Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
$PSNativeCommandUseErrorActionPreference = $false
$root = Split-Path $PSScriptRoot -Parent
foreach ($required in 'docker-compose.yml','backend/Dockerfile','frontend/Dockerfile','database/Dockerfile') {
    if (!(Test-Path -LiteralPath (Join-Path $root $required) -PathType Leaf)) {
        throw "Missing $required in $root. Extract the docker folder directly into the project root."
    }
}
$run = [guid]::NewGuid().ToString('N').Substring(0,12)
$project = "warehouse-nfr-test-$run"
$database = 'warehouse_slotting_nfr'
$volume = "${project}_warehouse_postgres_data"
$url = "http://127.0.0.1:$Port"
$report = Join-Path $PSScriptRoot "nfr-reports/$project.txt"
$changes = @{}
$started = $false
$failed = $false
$stage = 'initialization'
function Record-Result([string]$Line) {
    Write-Host $Line
    Add-Content -LiteralPath $report -Value $Line -Encoding UTF8
}
function Require-Condition($Value,[string]$Message) {
    if (!$Value) { throw $Message }
}
function Set-RunVariable([string]$Key,[string]$Value) {
    if (!$changes.ContainsKey($Key)) { $changes[$Key] = [Environment]::GetEnvironmentVariable($Key,'Process') }
    [Environment]::SetEnvironmentVariable($Key,$Value,'Process')
}
function New-RandomValue {
    $b = New-Object byte[] 32
    $rng = [Security.Cryptography.RandomNumberGenerator]::Create()
    try { $rng.GetBytes($b) } finally { $rng.Dispose() }
    [Convert]::ToBase64String($b)
}
function Invoke-LocalDocker([string[]]$Arguments) {
    $lines = & $docker --host $endpoint @Arguments
    if ($LASTEXITCODE -ne 0) { throw "Docker failed at $stage (exit $LASTEXITCODE)" }
    $lines
}
function Invoke-NfrCompose([string[]]$Arguments) {
    Invoke-LocalDocker ($compose + $Arguments)
}
function Read-Database([string]$Query) {
    $cmd = $compose + @('exec','-T','postgres','psql','-X','-qAt','-v','ON_ERROR_STOP=1','-U','warehouse_admin','-d',$database)
    $out = $Query | & $docker --host $endpoint @cmd
    if ($LASTEXITCODE -ne 0) { throw "SQL failed at $stage" }
    ($out -join "`n").Trim()
}
function Confirm-Ownership {
    $label = Invoke-LocalDocker @('volume','inspect','--format','{{json .Labels}}',$volume) | ConvertFrom-Json
    Require-Condition ($label.'com.docker.compose.project' -ceq $project -and $label.'com.docker.compose.volume' -ceq 'warehouse_postgres_data') 'Unexpected volume owner'
    $db = (Invoke-LocalDocker @('inspect',"$project-db") | Out-String | ConvertFrom-Json)
    Require-Condition ($db.Config.Labels.'com.docker.compose.project' -ceq $project -and $db.Config.Labels.'com.docker.compose.service' -ceq 'postgres') 'Unexpected DB container'
    Require-Condition (@($db.Mounts).Count -eq 1 -and $db.Mounts[0].Name -ceq $volume -and $db.Mounts[0].Destination -eq '/var/lib/postgresql/data') 'Unexpected data mount'
}
function Confirm-Ready {
    Confirm-Ownership
    $web = Invoke-WebRequest -UseBasicParsing -Uri "$url/" -TimeoutSec 15 -MaximumRedirection 0
    Require-Condition ($web.StatusCode -eq 200 -and $web.Content -match 'Warehouse Slotting') 'Unexpected frontend'
    $spec = Invoke-NfrCompose @('exec','-T','backend','curl','-fsS','--max-time','10','http://127.0.0.1:8080/openapi.yaml')
    Require-Condition (($spec -join "`n") -match '(?m)^openapi: 3[.]0[.]3') 'Unexpected API specification'
    $sql = @'
SELECT current_database(), (SELECT count(*) FROM pg_roles WHERE rolname IN ('warehouse_owner','warehouse_app','warehouse_migrator')),
 (SELECT string_agg(version, ',' ORDER BY installed_rank) FROM flyway_schema_history WHERE success AND type='SQL'),
 (SELECT count(*) FROM flyway_schema_history WHERE NOT success),
 (SELECT count(*) FROM strategy_configs WHERE is_default),
 (SELECT count(*) FROM strategy_configs WHERE is_default AND strategy_code='weighted_score'
  AND w_distance=0.50 AND w_class=0.20 AND w_shelf_life=0.15 AND w_density=0.15),
 (SELECT count(*) FROM information_schema.tables WHERE table_schema='public'
  AND table_name IN ('users','warehouses','products','batches','locations','stock_movements'));
'@
    $state = Read-Database $sql
    Require-Condition ($state -ceq "$database|3|1,2,3,4,5,6,7,8,9|0|1|1|6") "Unexpected database state: $state"
    Record-Result "PASS frontend, API, roles, V1-V9, W1, six core tables ($state)"
}
function Confirm-Login {
    $body = @{login=$login;password=$password} | ConvertTo-Json -Compress
    $auth = Invoke-RestMethod -Uri "$url/api/auth/login" -Method Post -Body $body -ContentType 'application/json' -TimeoutSec 15 -MaximumRedirection 0
    $me = Invoke-RestMethod -Uri "$url/api/auth/me" -Headers @{Authorization="Bearer $($auth.accessToken)"} -TimeoutSec 15 -MaximumRedirection 0
    Require-Condition ($me.login -ceq $login -and $me.role -eq 'operator') 'User verification failed'
    Record-Result 'PASS authenticated operator through frontend proxy'
}
New-Item -ItemType Directory -Force -Path (Split-Path $report) | Out-Null
Record-Result "UTC $([DateTime]::UtcNow.ToString('o')) | $project | $url | volume $volume"
try {
    $stage = 'local Docker preflight'
    Require-Condition ($Port -notin @(5173,5432,5433,5434,5435,8080,8081,9091)) 'Port reserved for existing warehouse environments'
    $docker = (Get-Command docker -CommandType Application | Select-Object -First 1).Source
    Require-Condition (!$env:DOCKER_HOST -and !$env:DOCKER_CONTEXT -and !$env:DOCKER_TLS_VERIFY -and !$env:BUILDX_BUILDER -and !$env:BUILDKIT_HOST) 'Docker connection or builder override detected. Use a clean local terminal.'
    $endpoint = & $docker context inspect --format '{{.Endpoints.docker.Host}}'
    Require-Condition ($LASTEXITCODE -eq 0 -and $endpoint -cin @('npipe:////./pipe/docker_engine','npipe:////./pipe/dockerDesktopLinuxEngine','unix:///var/run/docker.sock')) 'Select a local Docker Desktop Linux context'
    $osType = Invoke-LocalDocker @('info','--format','{{.OSType}}')
    Require-Condition ($osType -eq 'linux') 'Linux containers required'
    $version = Invoke-LocalDocker @('compose','version','--short')
    Require-Condition ($version -match '^v?(\d+\.\d+\.\d+)' -and [version]$Matches[1] -ge [version]'2.24.4') 'Compose 2.24.4+ required'
    Record-Result "Local endpoint $endpoint | Compose $version"
    foreach ($item in @(Get-ChildItem Env:COMPOSE_*)) { Set-RunVariable $item.Name '' }
    Set-RunVariable 'COMPOSE_DISABLE_ENV_FILE' '1'
    Set-RunVariable 'BUILDX_BUILDER' 'default'
    foreach ($line in Get-Content -LiteralPath (Join-Path $PSScriptRoot '.env.nfr.example')) {
        if ($line -match '^(POSTGRES_DB|POSTGRES_ADMIN_USER|DB_APP_USERNAME|DB_MIGRATOR_USERNAME|SPRING_PROFILES_ACTIVE|JWT_EXPIRATION_SECONDS)=(.+)$') {
            Set-RunVariable $Matches[1] $Matches[2]
        }
    }
    foreach ($key in 'JWT_SECRET','POSTGRES_ADMIN_PASSWORD','DB_APP_PASSWORD','DB_MIGRATOR_PASSWORD') { Set-RunVariable $key (New-RandomValue) }
    Set-RunVariable 'NFR_PORT' "$Port"
    Set-RunVariable 'NFR_PROJECT' $project
    Set-RunVariable 'IMAGE_TAG' $project
    $compose = @('compose','--project-directory',$root,'--project-name',$project,'--env-file',(Join-Path $PSScriptRoot '.env.nfr.example'),'-f',(Join-Path $root 'docker-compose.yml'),'-f',(Join-Path $PSScriptRoot 'docker-compose.nfr.yml'))
    $stage = 'isolation checks'
    $config = Invoke-NfrCompose @('config','--format','json') | Out-String | ConvertFrom-Json
    $svc = $config.services
    Require-Condition ($config.name -ceq $project -and ($svc.PSObject.Properties.Name | Sort-Object) -join ',' -eq 'backend,frontend,postgres') 'Unexpected project or services'
    Require-Condition ($svc.postgres.container_name -ceq "$project-db" -and $svc.postgres.environment.POSTGRES_DB -ceq $database -and $svc.backend.environment.DB_URL -ceq "jdbc:postgresql://postgres:5432/$database") 'DB isolation failed'
    Require-Condition ($config.volumes.warehouse_postgres_data.name -ceq $volume -and @($config.volumes.PSObject.Properties).Count -eq 1) 'Volume isolation failed'
    foreach ($resource in @($config.networks.PSObject.Properties) + @($config.volumes.PSObject.Properties)) {
        Require-Condition ($resource.Value.name -ceq "${project}_$($resource.Name)" -and !($resource.Value.PSObject.Properties['external']) -and !($resource.Value.PSObject.Properties['driver_opts'])) 'Shared storage or network detected'
    }
    foreach ($name in 'postgres','backend','frontend') {
        $service = $svc.$name
        Require-Condition ($service.image -ceq "warehouse-slotting-${name}:$project") 'Image isolation failed'
        if ($name -ne 'postgres') { Require-Condition (!$service.PSObject.Properties['volumes'] -and !$service.PSObject.Properties['container_name']) 'Unexpected mount or container name' }
        if ($name -ne 'frontend') { Require-Condition (!$service.PSObject.Properties['ports']) 'Unexpected exposed port' }
    }
    $mount = $svc.postgres.volumes
    Require-Condition (@($mount).Count -eq 1 -and $mount[0].type -eq 'volume' -and $mount[0].source -eq 'warehouse_postgres_data' -and $mount[0].target -eq '/var/lib/postgresql/data') 'Unexpected DB storage'
    $pub = $svc.frontend.ports
    Require-Condition (@($pub).Count -eq 1 -and $pub[0].host_ip -eq '127.0.0.1' -and $pub[0].published -eq "$Port" -and $pub[0].target -eq 8080) 'Port isolation failed'
    foreach ($cmd in @('ps -a --format {{.Names}}','volume ls --format {{.Name}}','network ls --format {{.Name}}','image ls --format {{.Repository}}:{{.Tag}}',("ps -aq --filter label=com.docker.compose.project=$project"))) {
        $found = @(Invoke-LocalDocker ($cmd.Split(' ')))
        Require-Condition (!($found -match $project) -and (!($cmd -like '*--filter*') -or !$found.Count)) 'Existing NFR resources detected'
    }
    $listener = [Net.Sockets.TcpListener]::new([Net.IPAddress]::Loopback,$Port)
    try { $listener.Start() } finally { $listener.Stop() }
    Record-Result 'PASS isolated configuration and free port'
    if ($CheckOnly) { Record-Result 'CHECK ONLY. No deployment or restart performed.' }
    else {
        $stage = 'NFR11 build and startup'
        $clock = [Diagnostics.Stopwatch]::StartNew()
        $started = $true
        Invoke-NfrCompose @('up','--build','--pull','never','--wait','--wait-timeout',"$TimeoutSeconds")
        Confirm-Ready
        $users = Read-Database 'SELECT count(*) FROM users;'
        Require-Condition ($users -eq '0') 'Unexpected initial accounts'
        Record-Result "PASS NFR11 infrastructure in $([math]::Round($clock.Elapsed.TotalSeconds,2)) s including build. Initial users: $users. No preconfigured login."
        $stage = 'isolated persistence fixture'
        $login = "nfr_$run"
        $password = [guid]::NewGuid().ToString('N')
        $fixture = @"
BEGIN;
CREATE EXTENSION IF NOT EXISTS pgcrypto;
INSERT INTO users(login,full_name,password_hash,role) VALUES ('$login','NFR Operator',crypt('$password',gen_salt('bf',10)),'operator');
INSERT INTO warehouses(name) VALUES ('$login');
COMMIT;
"@
        Read-Database $fixture | Out-Null
        $snapshot = "SELECT (SELECT id FROM users WHERE login='$login'),(SELECT id FROM warehouses WHERE name='$login'),(SELECT count(*) FROM users),(SELECT count(*) FROM warehouses),(SELECT max(installed_rank) FROM flyway_schema_history);"
        $before = Read-Database $snapshot
        Require-Condition ($before -match '^\d+\|\d+\|1\|1\|9$') 'Invalid control data'
        Confirm-Login
        $stage = 'NFR5 stop and restart'
        Invoke-NfrCompose @('stop')
        $clock.Restart()
        Invoke-NfrCompose @('up','--no-build','--no-recreate','--pull','never','--wait','--wait-timeout',"$TimeoutSeconds")
        Confirm-Ready
        Confirm-Login
        $after = Read-Database $snapshot
        Require-Condition ($before -ceq $after) 'Persistence check failed'
        Record-Result "PASS NFR5 start to verified readiness $([math]::Round($clock.Elapsed.TotalSeconds,2)) s. User ID | warehouse ID | users | warehouses | migration rank: $before -> $after"
    }
} catch {
    $failed = $true
    Record-Result "FAIL at $stage. Inspect the console locally."
    Write-Warning $_.Exception.Message
} finally {
    if ($started) {
        try {
            $stage = 'cleanup'
            # Only the fresh run is eligible. Never delete a volume using a wildcard.
            $names = @(Invoke-LocalDocker @('volume','ls','--format','{{.Name}}'))
            if ($names -contains $volume) {
                $owner = Invoke-LocalDocker @('volume','inspect','--format','{{json .Labels}}',$volume) | ConvertFrom-Json
                Require-Condition ($owner.'com.docker.compose.project' -ceq $project -and $owner.'com.docker.compose.volume' -ceq 'warehouse_postgres_data') 'Cleanup blocked: volume ownership mismatch'
            }
            Invoke-NfrCompose @('down','--timeout','45')
            if ($names -contains $volume) { Invoke-LocalDocker @('volume','rm',$volume) | Out-Null }
            Record-Result 'Cleanup completed for this run. Image tags and build cache retained.'
        } catch {
            $failed = $true
            Record-Result 'Cleanup incomplete. Review only the project ID above.'
            Write-Warning $_.Exception.Message
        }
    }
    foreach ($key in $changes.Keys) { [Environment]::SetEnvironmentVariable($key,$changes[$key],'Process') }
    Write-Host "Report: $report"
}
if ($failed) { throw "NFR check failed. See $report" }
