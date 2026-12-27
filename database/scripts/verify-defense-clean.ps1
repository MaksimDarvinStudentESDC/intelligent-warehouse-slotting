# Strict baseline verification before UI mutations (on the same UTC day as preparation).
[CmdletBinding()]
param()

Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
$target = 'warehouse-slotting-defense-clean-db'
$validation = (Resolve-Path (Join-Path $PSScriptRoot '..\seeds\defense-clean\validate.sql')).Path
$temp = '/tmp/verify-defense-clean-' + [Guid]::NewGuid().ToString('N') + '.sql'

$labelsJson = & docker inspect --format '{{json .Config.Labels}}' $target
if ($LASTEXITCODE -ne 0) { throw 'Target container not found.' }
$labels = $labelsJson | ConvertFrom-Json
if ($labels.'com.docker.compose.project' -ne 'warehouse-defense-clean') {
    throw 'Clean Compose target guard failed.'
}
try {
    & docker cp $validation "${target}:${temp}"
    if ($LASTEXITCODE -ne 0) { throw 'Copying validation script failed.' }
    & docker exec $target sh -ec 'test x$POSTGRES_DB = xwarehouse_slotting_defense_clean; export PGOPTIONS=''-c default_transaction_read_only=on -c timezone=UTC -c search_path=public,pg_catalog''; psql -X -w -v ON_ERROR_STOP=1 --single-transaction -U $POSTGRES_USER -d $POSTGRES_DB -f $1' 'verify' $temp
    if ($LASTEXITCODE -ne 0) { throw 'Clean baseline verification failed.' }
}
finally {
    & docker exec $target rm -f $temp
    if ($LASTEXITCODE -ne 0) { Write-Warning 'Temporary verification file could not be removed.' }
}
