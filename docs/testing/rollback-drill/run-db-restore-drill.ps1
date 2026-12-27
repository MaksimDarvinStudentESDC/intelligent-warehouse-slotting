# PowerShell 5.1. Measure a fresh restore of the already verified private archive.
[CmdletBinding()]
param(
    [string]$BackupDir=(Join-Path $env:USERPROFILE 'warehouse-defense-backups\20261227-140635-b316c7e4')
)
Set-StrictMode -Version Latest
$ErrorActionPreference='Stop'
$root=(Resolve-Path (Join-Path $PSScriptRoot '..\..\..')).Path
$source='warehouse-slotting-defense-db'
$target='warehouse-p111-restore-db'
$volume='warehouse-p111-restore-pgdata'
$db='warehouse_slotting_restore_drill'
$image='ghcr.io/maksimdarvinstudentesdc/intelligent-warehouse-slotting-postgres:58fe3a6047bddf666ecabe32b582b8ad0005704a'
$expected='67D789B8E2B18ECB9547AC4F7F2439A354BB4AB4A26A96E1D22A26107C9AF153'
$dump=Join-Path $BackupDir 'original-defense.dump'
$manifest=Join-Path $BackupDir 'backup-manifest.txt'
$guard=Join-Path $root 'database\seeds\defense-clean\assert-source.sql'
$runDir=Join-Path $env:USERPROFILE ('warehouse-rollback-evidence\restore-'+(Get-Date -Format 'yyyyMMdd-HHmmss')+'-'+[Guid]::NewGuid().ToString('N').Substring(0,8))
$log=Join-Path $runDir 'restore.log'
$privateEnv=Join-Path $runDir 'restore-private.env'
$guardCopy=Join-Path $runDir 'restore-assert-source.sql'
$summary=Join-Path $runDir 'restore-summary.txt'

function Docker-Read {
    param([string[]]$Arguments)
    $out=@(& docker @Arguments)
    if ($LASTEXITCODE -ne 0) { throw "Docker command failed: $($Arguments[0])" }
    return $out
}
function Docker-Run {
    param([string[]]$Arguments)
    $ErrorActionPreference='Continue'
    & docker @Arguments 2>&1 | ForEach-Object {
        "$_" | Add-Content -LiteralPath $log -Encoding UTF8
        Write-Host "$_"
    }
    if ($LASTEXITCODE -ne 0) { throw "Docker command failed: $($Arguments[0]) exit=$LASTEXITCODE" }
}
function Report {
    param([string]$Line)
    Write-Host $Line
    $Line | Add-Content -LiteralPath $log -Encoding UTF8
}
function New-Secret {
    return [Guid]::NewGuid().ToString('N')+[Guid]::NewGuid().ToString('N')
}
foreach ($file in @($dump,$manifest,$guard)) {
    if (-not (Test-Path -LiteralPath $file -PathType Leaf)) { throw "Missing $file" }
}
$hash=(Get-FileHash -LiteralPath $dump -Algorithm SHA256).Hash
if ($hash -ne $expected -or (Get-Item -LiteralPath $dump).Length -ne 142683) {
    throw 'Archive hash/length differs from the verified original; no restore attempted.'
}
$m=@{}
foreach ($line in Get-Content -LiteralPath $manifest) {
    if ($line -match '^([^=]+)=(.*)$') { $m[$Matches[1]]=$Matches[2] }
}
if ($m['source_container'] -ne $source -or $m['source_database'] -ne 'warehouse_slotting_defense' -or
    $m['sha256'] -ne $expected -or $m['backup'] -ne 'original-defense.dump') {
    throw 'Manifest guard failed.'
}
$backupTime=[DateTimeOffset]::Parse($m['created'],[Globalization.CultureInfo]::InvariantCulture)
$names=@(Docker-Read -Arguments @('ps','-a','--format','{{.Names}}'))
$volumes=@(Docker-Read -Arguments @('volume','ls','--format','{{.Name}}'))
if ($names -contains $target -or $volumes -contains $volume) {
    throw 'Existing restore drill container or volume. No overwrite or deletion.'
}
# Read only the original container's configured admin role NAME, never its secret.
$admins=@(Docker-Read -Arguments @('exec',$source,'sh','-ec','test x$POSTGRES_DB = xwarehouse_slotting_defense; echo $POSTGRES_USER'))
if ($admins.Count -ne 1 -or $admins[0] -notmatch '^[a-z_][a-z0-9_]*$') {
    throw 'Could not verify original database/admin role identity.'
}
$admin=$admins[0]
$imageIds=@(Docker-Read -Arguments @('image','inspect','--format','{{.Id}}',$image))
if ($imageIds.Count -ne 1 -or $imageIds[0] -ne 'sha256:006fe9e1694b2fb0823af39f37470fef1b2a2c4281766c9cb864a32dcefd6e86') {
    throw 'Verified PostgreSQL release A image unavailable or changed; no restore attempted.'
}
$utf8=[Text.UTF8Encoding]::new($false)
$guardText=[IO.File]::ReadAllText($guard)
$old="current_database() <> 'warehouse_slotting_defense_clean'"
$new="current_database() <> '$db'"
if ([regex]::Matches($guardText,[regex]::Escape($old)).Count -ne 1) { throw 'Unexpected snapshot assertion guard; review SQL.' }
New-Item -ItemType Directory -Path $runDir | Out-Null
[IO.File]::WriteAllText($guardCopy,$guardText.Replace($old,$new),$utf8)
$guardHash=(Get-FileHash -LiteralPath $guard -Algorithm SHA256).Hash
@("POSTGRES_DB=$db","POSTGRES_USER=$admin","POSTGRES_PASSWORD=$(New-Secret)",
  'DB_APP_USERNAME=warehouse_app',"DB_APP_PASSWORD=$(New-Secret)",
  'DB_MIGRATOR_USERNAME=warehouse_migrator',"DB_MIGRATOR_PASSWORD=$(New-Secret)") |
    Set-Content -LiteralPath $privateEnv -Encoding ASCII
Report "Isolated restore: $target ; database=$db ; volume=$volume ; no network/port"
Report "Verified backup=$hash ; bytes=142683 ; archive manifest time=$($backupTime.ToString('o'))"
Report "Evidence directory: $runDir"
$clock=[Diagnostics.Stopwatch]::StartNew()
$created=$false
try {
    Docker-Run -Arguments @('run','-d','--name',$target,'--label','warehouse.p111.restore=true',
        '--network','none','--memory','512m','--env-file',$privateEnv,
        '--mount',"type=volume,source=$volume,target=/var/lib/postgresql/data",$image)
    $created=$true
    $label=@(Docker-Read -Arguments @('inspect','--format','{{json .Config.Labels}}',$target))
    $labels=($label -join '') | ConvertFrom-Json
    if ($labels.'warehouse.p111.restore' -ne 'true') { throw 'Restore target label guard failed.' }
    $mode=@(Docker-Read -Arguments @('inspect','--format','{{.HostConfig.NetworkMode}}',$target))
    if ($mode.Count -ne 1 -or $mode[0] -ne 'none') { throw 'Restore target network guard failed.' }
    $mounts=(@(Docker-Read -Arguments @('inspect','--format','{{json .Mounts}}',$target)) -join '') | ConvertFrom-Json
    $data=@($mounts | Where-Object { $_.Destination -eq '/var/lib/postgresql/data' -and $_.Type -eq 'volume' })
    if ($data.Count -ne 1 -or $data[0].Name -ne $volume) { throw 'Restore target volume guard failed.' }
    $ready=$false
    for ($i=0; $i -lt 60; $i++) {
        & docker exec $target pg_isready -q -h 127.0.0.1 -U $admin -d $db
        if ($LASTEXITCODE -eq 0) { $ready=$true; break }
        Start-Sleep -Seconds 2
    }
    if (-not $ready) { throw 'Fresh restore PostgreSQL did not become ready.' }
    $id=@(Docker-Read -Arguments @('exec',$target,'psql','-X','-w','-qAt','-v','ON_ERROR_STOP=1','-U',$admin,'-d',$db,'-c','SELECT current_database();'))
    if ($id.Count -ne 1 -or $id[0] -ne $db) { throw 'Restore database identity guard failed.' }
    $empty=@(Docker-Read -Arguments @('exec',$target,'psql','-X','-w','-qAt','-v','ON_ERROR_STOP=1','-U',$admin,'-d',$db,'-c','SELECT count(*) FROM pg_tables WHERE schemaname = current_schema();'))
    if ($empty.Count -ne 1 -or $empty[0] -ne '0') { throw 'Restore database is not empty.' }
    $readySeconds=$clock.Elapsed.TotalSeconds
    Docker-Run -Arguments @('cp',$dump,"${target}:/tmp/original-defense.dump")
    Docker-Run -Arguments @('cp',$guardCopy,"${target}:/tmp/assert-source.sql")
    $inContainer=@(Docker-Read -Arguments @('exec',$target,'sha256sum','/tmp/original-defense.dump'))
    if ($inContainer.Count -ne 1 -or ($inContainer[0] -split '\s+')[0].ToUpperInvariant() -ne $expected) {
        throw 'Copied binary archive SHA256 differs.'
    }
    $restore=[Diagnostics.Stopwatch]::StartNew()
    Docker-Run -Arguments @('exec',$target,'pg_restore','-w','--clean','--if-exists','--exit-on-error','--single-transaction','-U',$admin,'-d',$db,'/tmp/original-defense.dump')
    $restore.Stop()
    $readOptions='PGOPTIONS=-c default_transaction_read_only=on'
    Docker-Run -Arguments @('exec','-e',$readOptions,$target,'psql','-X','-w','-v','ON_ERROR_STOP=1','-U',$admin,'-d',$db,'-f','/tmp/assert-source.sql')
    $sql='SELECT (SELECT count(*) FROM products) AS products, (SELECT count(*) FROM batches) AS batches, (SELECT count(*) FROM stock_movements) AS movements, (SELECT count(*) FROM locations) AS locations, (SELECT count(*) FROM outbound_history) AS history_rows, (SELECT count(*) FROM v_location_occupancy_drift) AS occupancy_drift;'
    Docker-Run -Arguments @('exec','-e',$readOptions,$target,'psql','-X','-w','-v','ON_ERROR_STOP=1','-U',$admin,'-d',$db,'-c',$sql)
    $app=@(Docker-Read -Arguments @('exec','-e',$readOptions,$target,'psql','-X','-w','-qAt','-v','ON_ERROR_STOP=1','-U',$admin,'-d',$db,'-c','SET ROLE warehouse_app; SELECT count(*) FROM products; RESET ROLE;'))
    if ($app.Count -ne 1 -or $app[0] -ne '34') { throw 'Restored application-role read check failed.' }
    $clock.Stop()
    $end=[DateTimeOffset]::Now
    @('DATABASE_RESTORE_DRILL_PASS',
        "run_date=$($end.ToString('o'))","source_backup_sha256=$hash",'source_backup_bytes=142683',
        "backup_manifest_time=$($backupTime.ToString('o'))","target_container=$target",
        "target_database=$db","target_volume=$volume","postgres_image_id=$($imageIds[0])",
        "original_snapshot_guard_sha256=$guardHash",'snapshot_guard=PASS',
        'products=34','batches=51','placed=29','awaiting=22','stock_movements=29','locations=42','history_rows=661','occupancy_drift=0',
        'application_role_read=PASS',
        ('provision_to_ready_seconds={0:F2}' -f $readySeconds),
        ('pg_restore_seconds={0:F2}' -f $restore.Elapsed.TotalSeconds),
        ('provision_to_verified_restore_seconds={0:F2}' -f $clock.Elapsed.TotalSeconds),
        ('manifest_age_at_verification_minutes={0:F2}' -f ($end-$backupTime).TotalMinutes),
        'Scope: fresh local PostgreSQL restore from verified logical archive; PostgreSQL ready, audited snapshot and app-role read verified; excludes image download, app startup and production cutover.',
        'Archive age is not proven data loss or a guaranteed production RPO.') |
        Set-Content -LiteralPath $summary -Encoding UTF8
    Get-Content -LiteralPath $summary
    # Remove the private archive in the clone, then stop only the isolated drill.
    Docker-Run -Arguments @('exec',$target,'rm','-f','/tmp/original-defense.dump','/tmp/assert-source.sql')
    Docker-Run -Arguments @('stop',$target)
    Write-Host "PASS. Isolated restore container stopped; retained volume. Evidence: $runDir"
}
catch {
    Write-Warning "Restore drill failed or cleanup failed. Evidence: $runDir. Original and clean defense stands were not modified."
    throw
}
finally {
    if (Test-Path -LiteralPath $privateEnv) { Remove-Item -LiteralPath $privateEnv -ErrorAction SilentlyContinue }
}
