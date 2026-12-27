# Windows PowerShell 5.1. Isolated real-image rollback rehearsal.
[CmdletBinding()]
param(
    [ValidatePattern('^[0-9a-f]{7,40}$')][string]$PreviousRef='58fe3a6',
    [ValidatePattern('^[0-9a-f]{7,40}$')][string]$CandidateRef='31eb49a9c3b4db482820197ae11b0ca3df4eaf06'
)
Set-StrictMode -Version Latest
$ErrorActionPreference='Stop'
$root=(Resolve-Path (Join-Path $PSScriptRoot '..\..\..')).Path
$project='warehouse-p111-rollback'
$port=5186
$registry='ghcr.io/maksimdarvinstudentesdc/intelligent-warehouse-slotting'
$runDir=Join-Path $env:USERPROFILE ('warehouse-rollback-evidence\'+(Get-Date -Format 'yyyyMMdd-HHmmss')+'-'+[Guid]::NewGuid().ToString('N').Substring(0,8))
$log=Join-Path $runDir 'drill.log'
$base=Join-Path $runDir 'compose.yml'
$faultFile=Join-Path $runDir 'fault.yml'
$envA=Join-Path $runDir 'release-a.env'
$envB=Join-Path $runDir 'release-b.env'
$summary=Join-Path $runDir 'drill-summary.txt'
$uri="http://127.0.0.1:$port"
function Read-Docker {
    param([string[]]$Arguments)
    $out=@(& docker @Arguments)
    if ($LASTEXITCODE -ne 0) { throw "Docker command failed: $($Arguments[0])" }
    return $out
}
function Run-Docker {
    param([string[]]$Arguments)
    $ErrorActionPreference='Continue'
    & docker @Arguments 2>&1 | ForEach-Object {
        "$_" | Add-Content -LiteralPath $log -Encoding UTF8
        Write-Host "$_"
    }
    return [int]$LASTEXITCODE
}
function Report {
    param([string]$Line)
    Write-Host $Line
    $Line | Add-Content -LiteralPath $log -Encoding UTF8
}
function Compose-Args {
    param([string]$EnvPath,[switch]$Fault)
    $cmd=@('compose','--project-name',$project,'--project-directory',$runDir,'--env-file',$EnvPath,'-f',$base)
    if ($Fault) { $cmd+=@('-f',$faultFile) }
    return $cmd
}
function Require-Up {
    param([string]$EnvPath)
    $cmd=@(Compose-Args -EnvPath $EnvPath)+@('up','-d','--no-build','--pull','never','--wait','--wait-timeout','180')
    if ((Run-Docker -Arguments $cmd) -ne 0) { throw "Healthy stack did not start: $EnvPath" }
}
function Get-Container {
    param([string]$Service,[string]$EnvPath)
    $cmd=@(Compose-Args -EnvPath $EnvPath)+@('ps','-a','-q',$Service)
    $ids=@(Read-Docker -Arguments $cmd)
    if ($ids.Count -ne 1 -or $ids[0] -notmatch '^[a-f0-9]{12,64}$') { throw "Expected one container for $Service" }
    $label=@(Read-Docker -Arguments @('inspect','--format','{{json .Config.Labels}}',$ids[0]))
    $labels=($label -join '') | ConvertFrom-Json
    if ($labels.'com.docker.compose.project' -ne $project) { throw 'Compose project guard failed' }
    return $ids[0]
}
function Assert-Images {
    param([string]$Sha,[string]$EnvPath)
    foreach ($service in @('postgres','backend','frontend')) {
        $cid=Get-Container -Service $service -EnvPath $EnvPath
        $img=@(Read-Docker -Arguments @('inspect','--format','{{.Config.Image}}',$cid))
        $imageId=@(Read-Docker -Arguments @('inspect','--format','{{.Image}}',$cid))
        $expected="${registry}-${service}:${Sha}"
        if ($img.Count -ne 1 -or $img[0] -ne $expected) { throw "Wrong image on $service" }
        Report "$service image=$($img[0]) imageId=$($imageId[0])"
    }
}
function Get-HttpStatus {
    param([string]$Path)
    try { return [int](Invoke-WebRequest -UseBasicParsing -Uri ($uri+$Path) -TimeoutSec 5 -ErrorAction Stop).StatusCode }
    catch {
        if ($_.Exception.Response) { return [int]$_.Exception.Response.StatusCode }
        return -1
    }
}
function Require-Smoke {
    for ($i=0; $i -lt 10; $i++) {
        $h=Get-HttpStatus -Path '/healthz'
        $a=Get-HttpStatus -Path '/api/auth/me'
        if ($h -eq 200 -and $a -eq 401) {
            Report 'Smoke PASS: /healthz=200; /api/auth/me=401'
            return
        }
        Start-Sleep -Seconds 2
    }
    throw "Smoke failed: healthz=$h auth=$a"
}
function Get-DatabaseValue {
    param([string]$Sql,[string]$EnvPath)
    $cid=Get-Container -Service 'postgres' -EnvPath $EnvPath
    $check=@(Read-Docker -Arguments @('exec',$cid,'psql','-X','-w','-qAt','-v','ON_ERROR_STOP=1','-U','rollback_admin','-d','warehouse_rollback_drill','-c','SELECT current_database();'))
    if ($check.Count -ne 1 -or $check[0] -ne 'warehouse_rollback_drill') { throw 'Database identity guard failed' }
    return @(Read-Docker -Arguments @('exec',$cid,'psql','-X','-w','-qAt','-v','ON_ERROR_STOP=1','-U','rollback_admin','-d','warehouse_rollback_drill','-c',$Sql))
}
function Get-DataVolume {
    param([string]$EnvPath)
    $cid=Get-Container -Service 'postgres' -EnvPath $EnvPath
    $mounts=(@(Read-Docker -Arguments @('inspect','--format','{{json .Mounts}}',$cid)) -join '') | ConvertFrom-Json
    $data=@($mounts | Where-Object { $_.Destination -eq '/var/lib/postgresql/data' -and $_.Type -eq 'volume' })
    if ($data.Count -ne 1 -or $data[0].Name -ne "${project}_pgdata") { throw 'Data volume guard failed' }
    return $data[0].Name
}
function New-Secret { return [Guid]::NewGuid().ToString('N')+[Guid]::NewGuid().ToString('N') }
Push-Location $root
try {
    $shaA=(& git rev-parse --verify "$PreviousRef^{commit}")
    if ($LASTEXITCODE -ne 0 -or $shaA -notmatch '^[0-9a-f]{40}$') { throw 'Previous commit unavailable' }
    $shaB=(& git rev-parse --verify "$CandidateRef^{commit}")
    if ($LASTEXITCODE -ne 0 -or $shaB -notmatch '^[0-9a-f]{40}$' -or $shaA -eq $shaB) { throw 'Candidate commit unavailable or same as previous' }
    & git merge-base --is-ancestor $shaA $shaB
    if ($LASTEXITCODE -ne 0) { throw 'Previous release is not an ancestor' }
    $migrationDiff=@(& git diff --name-only $shaA $shaB -- backend/src/main/resources/db/migration database/init database/Dockerfile)
    if ($LASTEXITCODE -ne 0 -or $migrationDiff.Count -gt 0) { throw 'Migration/DB initialization changes detected. Review compatibility before rollback.' }
    foreach ($key in @('DRILL_REGISTRY','DRILL_SHA','DRILL_ADMIN_PASSWORD','DRILL_APP_PASSWORD','DRILL_MIGRATOR_PASSWORD','DRILL_JWT_SECRET')) {
        if ($null -ne [Environment]::GetEnvironmentVariable($key,'Process')) { throw "Remove inherited $key before running" }
    }
    $containers=@(Read-Docker -Arguments @('ps','-aq','--filter',"label=com.docker.compose.project=$project"))
    $volumes=@(Read-Docker -Arguments @('volume','ls','--format','{{.Name}}'))
    $networks=@(Read-Docker -Arguments @('network','ls','-q','--filter',"label=com.docker.compose.project=$project"))
    if ($containers.Count -gt 0 -or $volumes -contains "${project}_pgdata" -or $networks.Count -gt 0) {
        throw 'Drill project already exists. Do not overwrite or delete it automatically.'
    }
    $listener=[System.Net.Sockets.TcpListener]::new([System.Net.IPAddress]::Loopback,$port)
    try { $listener.Start() } finally { $listener.Stop() }
    New-Item -ItemType Directory -Path $runDir | Out-Null
    Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'compose.yml') -Destination $base
    Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'fault.yml') -Destination $faultFile
    $creds=@("DRILL_REGISTRY=$registry","DRILL_ADMIN_PASSWORD=$(New-Secret)","DRILL_APP_PASSWORD=$(New-Secret)","DRILL_MIGRATOR_PASSWORD=$(New-Secret)","DRILL_JWT_SECRET=$(New-Secret)")
    @($creds+"DRILL_SHA=$shaA") | Set-Content -LiteralPath $envA -Encoding ASCII
    @($creds+"DRILL_SHA=$shaB") | Set-Content -LiteralPath $envB -Encoding ASCII
    Remove-Variable creds
    Report "Isolated project: $project; URL: $uri"
    Report "A=$shaA B=$shaB; DB migration/init diff: none"
    Report "Evidence directory: $runDir"
    foreach ($sha in @($shaA,$shaB)) {
        foreach ($service in @('postgres','backend','frontend')) {
            if ((Run-Docker -Arguments @('pull',"${registry}-${service}:${sha}")) -ne 0) {
                throw 'Published image pull failed. Authenticate to GHCR privately if required; no target started.'
            }
        }
    }
    Require-Up -EnvPath $envA
    Assert-Images -Sha $shaA -EnvPath $envA
    Require-Smoke
    $volumeA=Get-DataVolume -EnvPath $envA
    $probe='probe-'+[Guid]::NewGuid().ToString('N')
    $null=Get-DatabaseValue -EnvPath $envA -Sql "CREATE SCHEMA rollback_probe; CREATE TABLE rollback_probe.marker (token text PRIMARY KEY); INSERT INTO rollback_probe.marker VALUES ('$probe');"
    $before=@(Get-DatabaseValue -EnvPath $envA -Sql 'SELECT token FROM rollback_probe.marker;')
    if ($before.Count -ne 1 -or $before[0] -ne $probe) { throw 'Baseline persisted marker check failed' }
    Report "Baseline persisted marker=$probe; volume=$volumeA"
    $total=[Diagnostics.Stopwatch]::StartNew()
    $faultConfirmed=$false
    $detection=$null
    try {
        Report 'Deploy candidate B with deliberately failing frontend healthcheck'
        $cmd=@(Compose-Args -EnvPath $envB -Fault)+@('up','-d','--no-build','--pull','never','--wait','--wait-timeout','180')
        $candidateExit=Run-Docker -Arguments $cmd
        $totalAtFailure=$total.Elapsed.TotalSeconds
        $detection=[Diagnostics.Stopwatch]::StartNew()
        Report "Candidate up exit=$candidateExit"
        Assert-Images -Sha $shaB -EnvPath $envB
        $f=Get-Container -Service 'frontend' -EnvPath $envB
        $health=@(Read-Docker -Arguments @('inspect','--format','{{.State.Health.Status}}',$f))
        Report "Candidate frontend health=$($health[0])"
        $faultConfirmed=($candidateExit -ne 0 -and $health.Count -eq 1 -and $health[0] -eq 'unhealthy')
        if (-not $faultConfirmed) { Write-Warning 'Expected injected healthcheck failure not established' }
    }
    finally {
        if ($null -eq $detection) { $detection=[Diagnostics.Stopwatch]::StartNew() }
        Report 'Automatic rehearsal rollback: restore healthy release A (without fault override)'
        Require-Up -EnvPath $envA
        Assert-Images -Sha $shaA -EnvPath $envA
        Require-Smoke
        $volumeAfter=Get-DataVolume -EnvPath $envA
        $after=@(Get-DatabaseValue -EnvPath $envA -Sql 'SELECT token FROM rollback_probe.marker;')
        if ($volumeAfter -ne $volumeA -or $after.Count -ne 1 -or $after[0] -ne $probe) {
            throw 'Persisted marker or data volume did not survive rollback'
        }
        $detection.Stop()
        $total.Stop()
        Report 'Post-rollback persistent marker and volume: PASS'
    }
    if (-not $faultConfirmed) { throw 'Rehearsal restored A, but intended candidate failure was not established' }
    @('DEPLOYMENT_ROLLBACK_DRILL_PASS',
      "run_date=$(Get-Date -Format o)","release_a=$shaA","release_b=$shaB",
      "candidate_exit=$candidateExit",'candidate_frontend_health=unhealthy',
      'restored_release=A','smoke_healthz=200','smoke_auth_me=401',
      "persisted_probe=$probe",'marker_retained=true',"volume=$volumeA",
      ('candidate_to_detected_failure_seconds={0:F2}' -f $totalAtFailure),
      ('detection_to_verified_recovery_seconds={0:F2}' -f $detection.Elapsed.TotalSeconds),
      ('candidate_to_verified_recovery_seconds={0:F2}' -f $total.Elapsed.TotalSeconds),
      'Scope: isolated Compose rehearsal, injected healthcheck failure, no schema migration, no loss of single committed marker; not production RTO/RPO.') |
        Set-Content -LiteralPath $summary -Encoding UTF8
    Get-Content -LiteralPath $summary
    Write-Host "PASS. Healthy A retained at $uri. Keep $runDir private except drill-summary.txt and reviewed log."
}
catch {
    Write-Warning "Drill did not report PASS. Target (if created) is separate; inspect $runDir. Do not reset another stack."
    throw
}
finally { Pop-Location }
