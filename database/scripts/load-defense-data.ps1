param([switch]$AdminOnly)

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'demo-accounts.ps1')
$container = 'warehouse-slotting-defense-db'
$database = 'SELECT current_database();' |
    & docker exec -i $container sh -c 'psql -X -qAt -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB"'
if ($LASTEXITCODE -ne 0 -or $database -ne 'warehouse_slotting_defense') {
    throw 'This loader requires warehouse_slotting_defense in the dedicated defense container'
}

$mode = if ($AdminOnly) { 'admin' } else { 'defense' }
$null = Initialize-DemoAccounts -Container $container -Mode $mode
if ($AdminOnly) { return }

$root = Join-Path $PSScriptRoot '../seeds'
$guard = @'
DO $$
BEGIN
    IF current_database() <> 'warehouse_slotting_defense' THEN
        RAISE EXCEPTION 'This loader requires warehouse_slotting_defense';
    END IF;
END $$;
SET warehouse.omit_legacy_arrivals = 'on';
'@
$files = @('demo_data.sql', 'defense_stock.sql', 'prepare_putaway_demo.sql')
$sql = @($guard) + @($files | ForEach-Object { Get-Content -Raw -LiteralPath (Join-Path $root $_) })
$sql -join "`n" | docker exec -i $container sh -c 'psql -X -v ON_ERROR_STOP=1 -U $POSTGRES_USER -d warehouse_slotting_defense'
if ($LASTEXITCODE -ne 0) { throw 'Defense data load failed. Check PostgreSQL and Flyway output.' }
