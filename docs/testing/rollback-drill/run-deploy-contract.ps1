# Run the actual Git-tracked Linux release script against mocked commands in a
# disposable NO-NETWORK container. No Docker socket or host release dir is mounted.
[CmdletBinding()]
param()
$ErrorActionPreference='Stop'
$root=(Resolve-Path (Join-Path $PSScriptRoot '..\..\..')).Path
$source=Join-Path $root 'scripts\deploy-ec2.sh'
$harness=Join-Path $PSScriptRoot 'test-deploy-contract.sh'
$dir=Join-Path $env:USERPROFILE ('warehouse-rollback-evidence\contract-'+(Get-Date -Format 'yyyyMMdd-HHmmss')+'-'+[Guid]::NewGuid().ToString('N').Substring(0,8))
if (-not (Test-Path $source -PathType Leaf)) { throw 'deploy-ec2.sh not found' }
$head=& git -C $root rev-parse HEAD
if ($LASTEXITCODE -ne 0 -or $head -notmatch '^[0-9a-f]{40}$') { throw 'Git HEAD unavailable' }
& git -C $root diff --quiet HEAD -- scripts/deploy-ec2.sh
if ($LASTEXITCODE -ne 0) { throw 'deploy-ec2.sh differs from committed HEAD' }

New-Item -ItemType Directory -Path $dir | Out-Null
$encoding=[Text.UTF8Encoding]::new($false)
$scriptCopy=Join-Path $dir 'deploy-ec2.sh'
$testCopy=Join-Path $dir 'test-deploy-contract.sh'
$crlf=[string][char]13+[string][char]10
$lf=[string][char]10
[IO.File]::WriteAllText($scriptCopy,([IO.File]::ReadAllText($source).Replace($crlf,$lf)),$encoding)
[IO.File]::WriteAllText($testCopy,([IO.File]::ReadAllText($harness).Replace($crlf,$lf)),$encoding)
$hash=(Get-FileHash $scriptCopy -Algorithm SHA256).Hash
@("tested_commit=$head","normalized_deploy_script_sha256=$hash") | Set-Content (Join-Path $dir 'contract-summary.txt') -Encoding UTF8
$ErrorActionPreference='Continue'
$dockerArgs=@('run','--rm','--network','none','--cap-drop','ALL','--security-opt','no-new-privileges','--mount',"type=bind,source=$dir,target=/exercise,readonly",'debian:bookworm-slim','bash','/exercise/test-deploy-contract.sh')
& docker @dockerArgs 2>&1 | ForEach-Object { "$_" } | Tee-Object -FilePath (Join-Path $dir 'contract.log')
$code=$LASTEXITCODE
$ErrorActionPreference='Stop'
if ($code -ne 0 -or -not (Select-String -Path (Join-Path $dir 'contract.log') -Pattern '^DEPLOY_CONTRACT_ALL_PASS$' -Quiet)) {
    throw "Contract test failed, exit=$code; evidence: $dir"
}
'DEPLOY_CONTRACT_ALL_PASS' | Add-Content (Join-Path $dir 'contract-summary.txt') -Encoding UTF8
Write-Host "Contract evidence: $dir"
