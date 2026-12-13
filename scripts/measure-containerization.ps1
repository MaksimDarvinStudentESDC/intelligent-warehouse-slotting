$ErrorActionPreference = 'Stop'

function Invoke-Docker {
    & docker @args
    if ($LASTEXITCODE -ne 0) {
        throw "Docker command failed: docker $args"
    }
}

Push-Location (Join-Path $PSScriptRoot '..')
try {
    Invoke-Docker compose config --quiet
    $runtimeImages = @(Invoke-Docker compose config --images)
    $baseImages = @(
        foreach ($file in 'backend/Dockerfile', 'frontend/Dockerfile', 'database/Dockerfile') {
            Get-Content $file | ForEach-Object {
                if ($_ -match '^FROM\s+(\S+@sha256:[0-9a-f]{64})(?:\s|$)') { $Matches[1] }
            }
        }
    ) | Sort-Object -Unique
    foreach ($image in $baseImages) {
        Invoke-Docker pull $image
    }
    $postgresBase = (Get-Content database/Dockerfile -TotalCount 1) -replace '^FROM\s+', ''
    $build = [System.Diagnostics.Stopwatch]::StartNew()
    Invoke-Docker compose build --no-cache
    $build.Stop()

    Invoke-Docker build --target baseline --tag warehouse-slotting-backend:baseline backend
    Invoke-Docker build --target baseline --tag warehouse-slotting-frontend:baseline frontend

    Invoke-Docker compose stop
    $start = [System.Diagnostics.Stopwatch]::StartNew()
    Invoke-Docker compose up --detach --no-build --force-recreate --wait --wait-timeout 180
    $start.Stop()

    $images = @(
        'warehouse-slotting-backend:baseline'
        'warehouse-slotting-frontend:baseline'
        $postgresBase
    ) + $runtimeImages
    Invoke-Docker image inspect --format '{{.RepoTags}} {{.Os}}/{{.Architecture}} {{.Size}} bytes' @images
    'Build without layer cache (s): {0:F2}' -f $build.Elapsed.TotalSeconds
    'Cold start to healthy (s): {0:F2}' -f $start.Elapsed.TotalSeconds
    Invoke-Docker compose ps
    $containers = @(Invoke-Docker compose ps -q)
    Invoke-Docker stats --no-stream --format 'table {{.Name}}	{{.CPUPerc}}	{{.MemUsage}}' @containers
}
finally {
    Pop-Location
}
