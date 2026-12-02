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
        'warehouse-slotting-backend:local'
        'warehouse-slotting-frontend:baseline'
        'warehouse-slotting-frontend:local'
        'postgres:17-alpine'
        'warehouse-slotting-postgres:local'
    )
    Invoke-Docker image inspect --format '{{.RepoTags}} {{.Os}}/{{.Architecture}} {{.Size}} bytes' @images
    'Build without layer cache (s): {0:F2}' -f $build.Elapsed.TotalSeconds
    'Cold start to healthy (s): {0:F2}' -f $start.Elapsed.TotalSeconds
    Invoke-Docker compose ps
}
finally {
    Pop-Location
}
