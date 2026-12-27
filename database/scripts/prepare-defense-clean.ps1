# Windows PowerShell 5.1 / PowerShell 7
[CmdletBinding()]
param()

Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
$root = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
$source = 'warehouse-slotting-defense-db'
$target = 'warehouse-slotting-defense-clean-db'
$project = 'warehouse-defense-clean'
$volume = 'warehouse_defense_clean_data'
$compose = Join-Path $root 'docker-compose.defense-clean.yml'
$envFile = Join-Path $root '.env'
$seedDir = Join-Path $root 'database\seeds\defense-clean'
$runId = (Get-Date -Format 'yyyyMMdd-HHmmss') + '-' + [Guid]::NewGuid().ToString('N').Substring(0,8)
$backupDir = Join-Path $env:USERPROFILE "warehouse-defense-backups\$runId"
$sourceTmp = "/tmp/warehouse-defense-$runId.dump"
$targetTmp = "/tmp/warehouse-defense-$runId"
$backup = Join-Path $backupDir 'original-defense.dump'

function Invoke-Docker {
    param([Parameter(Mandatory=$true)][string[]]$Arguments)
    & docker @Arguments
    if ($LASTEXITCODE -ne 0) { throw "Docker command failed: $($Arguments[0]) (exit $LASTEXITCODE)" }
}
function Get-DbIdentity {
    param([string]$Container)
    $result = @(Invoke-Docker -Arguments @('exec', $Container, 'sh', '-ec',
        'psql -X -w -qAt -v ON_ERROR_STOP=1 -U $POSTGRES_USER -d $POSTGRES_DB -c ''SELECT current_database(), current_user;'''))
    if ($result.Count -ne 1) { throw 'Unexpected database identity response.' }
    return $result[0].Trim()
}

if (-not (Get-Command docker -ErrorAction SilentlyContinue)) { throw 'Start Docker Desktop first.' }
foreach ($path in @($compose, $envFile, (Join-Path $root 'database\init\01-init-roles.sh'),
                    (Join-Path $seedDir 'load.sql'), (Join-Path $seedDir 'assert-source.sql'),
                    (Join-Path $seedDir 'validate.sql'))) {
    if (-not (Test-Path -LiteralPath $path -PathType Leaf)) { throw "Missing file: $path" }
}
Push-Location $root
try {
    $sourceIdentity = Get-DbIdentity -Container $source
    if ($sourceIdentity -notmatch '^warehouse_slotting_defense\|[^|]+$') {
        throw 'Refusing to use anything other than the original dedicated defense database.'
    }

    $existingContainers = @(Invoke-Docker -Arguments @('ps', '-a', '--format', '{{.Names}}'))
    $existingVolumes = @(Invoke-Docker -Arguments @('volume', 'ls', '--format', '{{.Name}}'))
    if ($existingContainers -contains $target -or $existingVolumes -contains $volume) {
        throw 'Clean target container/volume already exists. No overwrite or automatic deletion is allowed. See database/DEFENSE-CLEAN.md.'
    }
    $composeArgs = @('compose','-p',$project,'--env-file',$envFile,'-f',$compose)
    Invoke-Docker -Arguments ($composeArgs + @('config','--quiet'))

    New-Item -ItemType Directory -Path $backupDir -ErrorAction Stop | Out-Null
    Write-Host "Backing up original QA database to $backup" -ForegroundColor Cyan
    try {
        # pg_dump writes binary data inside Linux; docker cp preserves binary bytes in PS 5.1.
        Invoke-Docker -Arguments @('exec', $source, 'sh', '-ec',
            'umask 077; export PGOPTIONS=''-c default_transaction_read_only=on''; pg_dump -w -Fc -U $POSTGRES_USER -d $POSTGRES_DB -f $1; pg_restore -l $1 >/dev/null',
            'backup', $sourceTmp)
        Invoke-Docker -Arguments @('cp', "${source}:${sourceTmp}", $backup)
        if ((Get-Item -LiteralPath $backup).Length -le 0) { throw 'Backup file is empty.' }
    }
    finally {
        & docker exec $source rm -f $sourceTmp
        if ($LASTEXITCODE -ne 0) { Write-Warning 'Temporary source dump could not be removed.' }
    }
    $sha = (Get-FileHash -LiteralPath $backup -Algorithm SHA256).Hash
    @("source_container=$source", "source_database=warehouse_slotting_defense",
      "target_container=$target", "target_database=warehouse_slotting_defense_clean",
      "created=$(Get-Date -Format o)", "backup=original-defense.dump", "sha256=$sha") |
        Set-Content -LiteralPath (Join-Path $backupDir 'backup-manifest.txt') -Encoding UTF8
    Write-Host "Backup SHA256: $sha" -ForegroundColor Green

    Invoke-Docker -Arguments ($composeArgs + @('up','-d','--wait','--wait-timeout','120'))
    $targetIdentity = Get-DbIdentity -Container $target
    if ($targetIdentity -ne ($sourceIdentity -replace '^warehouse_slotting_defense\|','warehouse_slotting_defense_clean|')) {
        throw 'Target identity/administrator differs from source; verify .env. No restore was attempted.'
    }
    $labelsJson = @(Invoke-Docker -Arguments @('inspect','--format','{{json .Config.Labels}}',$target))
    $labels = ($labelsJson -join "`n") | ConvertFrom-Json
    if ($labels.'com.docker.compose.project' -ne $project) { throw 'Target Compose project guard failed.' }
    $empty = @(Invoke-Docker -Arguments @('exec',$target,'sh','-ec',
        'psql -X -w -qAt -v ON_ERROR_STOP=1 -U $POSTGRES_USER -d $POSTGRES_DB -c ''SELECT count(*) FROM pg_tables WHERE schemaname = $$public$$;'''))
    if ($empty.Count -ne 1 -or $empty[0].Trim() -ne '0') { throw 'Target is not an empty database. No restore was attempted.' }
    if ((Get-FileHash -LiteralPath $backup -Algorithm SHA256).Hash -ne $sha) { throw 'Backup hash changed.' }

    Invoke-Docker -Arguments @('exec',$target,'mkdir','-m','700',$targetTmp)
    try {
        Invoke-Docker -Arguments @('cp',$backup,"${target}:${targetTmp}/original.dump")
        # No --create: database ownership/roles initialized by the existing init script.
        # --clean is confined to the verified empty target only.
        Invoke-Docker -Arguments @('exec',$target,'sh','-ec',
            'test x$POSTGRES_DB = xwarehouse_slotting_defense_clean; pg_restore -w --clean --if-exists --exit-on-error --single-transaction -U $POSTGRES_USER -d $POSTGRES_DB $1',
            'restore',"$targetTmp/original.dump")
        Invoke-Docker -Arguments @('exec',$target,'sh','-ec',
            'psql -X -w -q -v ON_ERROR_STOP=1 -U $POSTGRES_USER -d $POSTGRES_DB -c ''SET ROLE warehouse_app; SELECT count(*) AS restored_products FROM products; RESET ROLE;''')
        Write-Host 'Original database restored into isolated clone.' -ForegroundColor Green

        foreach ($file in @('load.sql','assert-source.sql','validate.sql')) {
            Invoke-Docker -Arguments @('cp',(Join-Path $seedDir $file),"${target}:${targetTmp}/$file")
        }
        # The SQL itself checks the exact target DB and audited source shape.
        Invoke-Docker -Arguments @('exec',$target,'sh','-ec',
            'test x$POSTGRES_DB = xwarehouse_slotting_defense_clean; psql -X -w -v ON_ERROR_STOP=1 -U $POSTGRES_USER -d $POSTGRES_DB -f $1',
            'load',"$targetTmp/load.sql") |
            Tee-Object -FilePath (Join-Path $backupDir 'load-validation.log')
    }
    finally {
        & docker exec $target rm -rf $targetTmp
        if ($LASTEXITCODE -ne 0) { Write-Warning 'Temporary target files could not be removed.' }
    }
    Write-Host 'Clean dataset prepared and committed successfully.' -ForegroundColor Green
    Write-Host "Evidence and private backup: $backupDir"
    Write-Host 'JDBC: jdbc:postgresql://localhost:5436/warehouse_slotting_defense_clean'
}
catch {
    Write-Warning 'Preparation stopped. Original defense database has not been edited. Keep the backup; inspect the clean target before retrying.'
    throw
}
finally { Pop-Location }
