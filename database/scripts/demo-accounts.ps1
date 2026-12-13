function Initialize-DemoAccounts {
    param(
        [Parameter(Mandatory)][string]$Container,
        [Parameter(Mandatory)][ValidateSet('standard','defense','admin')][string]$Mode
    )

    $seed = Join-Path $PSScriptRoot '../seeds/demo_accounts.sql'
    $sql = "\set demo_account_mode $Mode" + "`n" + (Get-Content -Raw -LiteralPath $seed)
    $rows = $sql | & docker exec -i $Container sh -c 'psql -X -qAt -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB"'
    if ($LASTEXITCODE -ne 0) { throw 'Demo account creation failed' }

    $credentials = @{}
    foreach ($row in $rows) {
        if ($row -notmatch '^(demo_(?:operator|manager|planner|admin))\|([0-9a-f]{32})$') {
            throw 'Unexpected output while reading newly created demo accounts'
        }
        $credentials[$Matches[1]] = $Matches[2]
    }

    if ($credentials.Count -eq 0) {
        Write-Host 'No new demo accounts created. Existing credentials were kept.'
    } else {
        Write-Host 'Save these one-time demo credentials locally:'
        foreach ($login in ($credentials.Keys | Sort-Object)) {
            Write-Host ('  {0}: {1}' -f $login, $credentials[$login])
        }
    }

    return $credentials
}
