[CmdletBinding()]
param(
    [string]$EvidenceCommit,
    [string]$RunUrl
)

Set-StrictMode -Version 2.0
$ErrorActionPreference = 'Stop'
$tested = '67ee81049b0112d24ecd00ac54596a377a3e0088'
$manual = 'e91ab3609be0204f15b05d41ec22d2d95a68e2b1'
$repository = 'MaksimDarvinStudentESDC/intelligent-warehouse-slotting'
$repoUrl = "https://github.com/$repository"
$qa = 'docs/testing/evidence/final-release/qa-retest'
$trace = 'docs/testing/traceability'

function Invoke-Git {
    param([string[]]$Arguments)
    $result = & git @Arguments
    if ($LASTEXITCODE -ne 0) { throw "Git command failed: $($Arguments[0])" }
    $result
}

function Add-CurrentLink {
    param([string]$Path, [string]$Marker, [string]$Text)
    if (-not (Test-Path -LiteralPath $Path -PathType Leaf)) {
        throw "Required historical document missing: $Path"
    }
    if (-not (Select-String -LiteralPath $Path -SimpleMatch $Marker -Quiet)) {
        Add-Content -LiteralPath $Path -Value ("`r`n`r`n" + $Text + "`r`n") -Encoding UTF8
    }
}

$root = [string](Invoke-Git -Arguments @('rev-parse','--show-toplevel'))
Push-Location -LiteralPath $root
try {
    # The evidence commit is the commit that first added the P1.9.4 README
    # on the current history, not whatever HEAD happens to be today.
    if (-not $EvidenceCommit) {
        $EvidenceCommit = [string](Invoke-Git -Arguments @('log','-1','--diff-filter=A','--format=%H','--',"$qa/README.md"))
    }
    if ($EvidenceCommit -notmatch '^[0-9a-fA-F]{40}$') {
        throw 'Evidence commit not found in current history. Supply its full SHA with -EvidenceCommit.'
    }
    $EvidenceCommit = [string](Invoke-Git -Arguments @('rev-parse',"$EvidenceCommit^{commit}"))

    & git merge-base --is-ancestor $tested $EvidenceCommit
    if ($LASTEXITCODE -ne 0) { throw 'The tested commit is not an ancestor of the evidence commit.' }
    & git merge-base --is-ancestor $EvidenceCommit HEAD
    if ($LASTEXITCODE -ne 0) { throw 'The evidence commit is not an ancestor of the current checkout.' }
    $manualDiff = @(Invoke-Git -Arguments @('diff','--name-only',$manual,$tested,'--','backend/src/main','backend/pom.xml','frontend','database'))
    if ($manualDiff.Count -ne 0) { throw 'Manual-to-automated source comparison is not empty. Investigate before finalizing.' }
    $evidenceDiff = @(Invoke-Git -Arguments @('diff','--name-only',$tested,$EvidenceCommit))
    if ($evidenceDiff.Count -eq 0) { throw 'No evidence changes were found.' }
    $nonDocs = @($evidenceDiff | Where-Object { $_ -notlike 'docs/testing/*' })
    if ($nonDocs.Count -gt 0) {
        throw "Unexpected non-testing-documentation changes: $($nonDocs -join ', ')"
    }

    $required = @('README.md','automated-test-summary.txt','backend-test-suites.csv',
        'frontend-summary.txt','jacoco.xml','jacoco-summary.csv','playwright-summary.txt',
        'playwright-summary.png','run-metadata.txt','manual-cycle-version-check.txt','.gitattributes')
    $manifest = @(Import-Csv -LiteralPath "$qa/sha256.csv")
    if ($manifest.Count -ne $required.Count) { throw 'Unexpected P1.9.4 checksum manifest size.' }
    foreach ($name in $required) {
        $entry = @($manifest | Where-Object { $_.File -ceq $name })
        if ($entry.Count -ne 1) { throw "Missing or duplicate manifest entry: $name" }
        $relative = "$qa/$name"
        if (-not (Test-Path -LiteralPath $relative -PathType Leaf)) { throw "Missing evidence: $relative" }
        $actual = (Get-FileHash -LiteralPath $relative -Algorithm SHA256).Hash
        if ($actual -ne $entry[0].SHA256) { throw "SHA-256 mismatch: $relative" }
        # The committed blob must also be exactly the checked local file.
        $localBlob = [string](Invoke-Git -Arguments @('hash-object','--no-filters','--',$relative))
        $committedBlob = [string](Invoke-Git -Arguments @('rev-parse',"${EvidenceCommit}:$relative"))
        if ($localBlob -ne $committedBlob) { throw "Committed file differs from the verified local bytes: $relative" }
    }
    foreach ($path in @("$qa/sha256.csv",'docs/testing/defect-log.md',
        'docs/testing/defect-log.csv','docs/testing/rollback-verification.md',
        'docs/testing/evidence/defects/backend-retest-extract.csv') +
        @(1..7 | ForEach-Object { 'docs/testing/manual-cycle/M{0:D2}.txt' -f $_ }) +
        @('docs/testing/manual-cycle/M04-topN-100.json')) {
        if (-not (Test-Path -LiteralPath $path -PathType Leaf)) { throw "Required evidence missing: $path" }
        $null = Invoke-Git -Arguments @('cat-file','-e',"${EvidenceCommit}:$path")
    }
    Write-Host "Verified local evidence and docs-only comparison: $EvidenceCommit" -ForegroundColor Green

    $run = $null
    $gh = Get-Command gh -ErrorAction SilentlyContinue
    $runPattern = '^https://github\.com/' + [regex]::Escape($repository) + '/actions/runs/(\d+)(?:/attempts/\d+)?/?$'
    if ($RunUrl -and $RunUrl -notmatch $runPattern) {
        throw 'Supply the exact GitHub Actions run-page URL for this repository.'
    }
    if ($gh) {
        try {
            if (-not $RunUrl) {
                $json = & gh run list --repo $repository --workflow automated-tests.yml --commit $EvidenceCommit --event push --limit 20 --json databaseId,headSha,headBranch,status,conclusion,url 2>$null
                if ($LASTEXITCODE -eq 0 -and $json) {
                    $candidates = @((($json -join "`n") | ConvertFrom-Json) | Where-Object {
                        $_.headSha -eq $EvidenceCommit -and $_.headBranch -eq 'main' -and $_.conclusion -eq 'success' -and $_.status -eq 'completed'
                    })
                    if ($candidates.Count -gt 0) { $RunUrl = [string]$candidates[0].url }
                }
            }
            if ($RunUrl -and $RunUrl -match $runPattern) {
                $runId = $Matches[1]
                $details = & gh run view $runId --repo $repository --json databaseId,headSha,headBranch,event,status,conclusion,url,workflowName,jobs,createdAt,updatedAt 2>$null
                if ($LASTEXITCODE -eq 0 -and $details) { $run = ($details -join "`n") | ConvertFrom-Json }
            }
        } catch {
            Write-Host 'GitHub CLI metadata unavailable; manual confirmation is required.' -ForegroundColor Yellow
        }
    }

    if (-not $RunUrl) {
        $RunUrl = (Read-Host 'Paste the successful automated-tests.yml run-page URL from GitHub').Trim()
    }
    if ($RunUrl -notmatch $runPattern) { throw 'Invalid or missing GitHub Actions run-page URL.' }
    $runId = $Matches[1]
    $verifiedBy = ''
    $jobLines = @()
    if ($null -ne $run) {
        if ($run.headSha -ne $EvidenceCommit -or $run.headBranch -ne 'main' -or
            $run.event -ne 'push' -or $run.status -ne 'completed' -or $run.conclusion -ne 'success' -or
            [string]$run.databaseId -ne $runId) {
            throw 'The GitHub CLI run metadata does not match the successful evidence-commit push.'
        }
        $RunUrl = [string]$run.url
        $verifiedBy = 'GitHub CLI: exact head SHA, main branch, push event, completed/success.'
        $jobLines = @($run.jobs | ForEach-Object {
            $name = ([string]$_.name).Replace('|','\|')
            "| $name | $($_.conclusion) |"
        })
    } else {
        Write-Host "Required full SHA: $EvidenceCommit" -ForegroundColor Yellow
        Write-Host "Open $RunUrl and verify automated-tests.yml, main, push, success, and the exact full SHA."
        $confirmation = Read-Host 'If all match, type YES'
        if ($confirmation -cne 'YES') { throw 'No matching successful CI run confirmed; CI record was not finalized.' }
        $verifiedBy = 'Author confirmed exact SHA, workflow, branch, push event and success on the supplied run page; CLI metadata unavailable.'
    }

    $record = @(
        '# GitHub Actions verification — final QA evidence'
        ''
        '- Workflow: automated-tests.yml'
        '- Event: push'
        '- Branch: main'
        '- Conclusion: SUCCESS'
        "- Recorded manual baseline: $manual"
        "- Locally tested commit: [$tested]($repoUrl/commit/$tested)"
        "- Evidence-only CI commit: [$EvidenceCommit]($repoUrl/commit/$EvidenceCommit)"
        "- Exact successful run: [$runId]($RunUrl)"
        "- Verification method: $verifiedBy"
        "- Record finalized: $(Get-Date -Format o)"
        '- Screenshot: [supplied successful run view](github-actions-summary.png). The screenshot itself does not display the full SHA or run ID.'
        ''
        '## Local integrity and source comparison'
        ''
        '- All 11 previously recorded SHA-256 values match the local files, and their Git blobs match the evidence commit.'
        '- M01–M07, full M04 JSON and historical defect/rollback records exist in that commit.'
        '- Manual-to-automated source comparison: no differences in backend/src/main, backend/pom.xml, frontend, database.'
        '- Automated-tested to evidence-only comparison: all changed paths belong to docs/testing/.'
        ''
        '## Observed workflow jobs'
        ''
        'The supplied screenshot shows green backend, Vitest/build, Playwright, Redocly, dependency scan, three GHCR jobs and CodePipeline artifact publication.'
    )
    if ($jobLines.Count -gt 0) {
        $record += @('','| Job (GitHub CLI) | Conclusion |','|---|---|') + $jobLines
    }
    $record += @('','CI job counts are not inferred from the screenshot. The successful CodePipeline publication does not independently establish completed EC2 deployment. The local 533-test result belongs to the locally tested commit.','')
    $record | Set-Content -LiteralPath "$trace/ci-verification.md" -Encoding UTF8

    Add-CurrentLink -Path 'docs/testing/defect-log.md' -Marker '## P1.9.5 final-candidate retest addendum' -Text @'
## P1.9.5 final-candidate retest addendum

For the subsequent 26 December verification, see the [final-candidate defect retest addendum](traceability/defect-retest-status.md) ([CSV](traceability/defect-retest-status.csv)). This supersedes the earlier *retest pending* statements to the extent explicitly verified there; the original register and historical CSV remain intact.
'@
    Add-CurrentLink -Path 'docs/testing/rollback-verification.md' -Marker '## P1.9.5 final rollback result' -Text @'
## P1.9.5 final rollback result

The 26 December 2026 final candidate `67ee81049b0112d24ecd00ac54596a377a3e0088` passed PlacementRollbackPostgresTest (1 test; zero failures, errors and skips). See the [final result and evidence](traceability/rollback-final-result.md). The earlier execution-pending statement is historical, not the current result.
'@

    $folder = (Resolve-Path -LiteralPath $trace).Path
    $prefix = $folder.TrimEnd([char[]]@('\','/')) + [IO.Path]::DirectorySeparatorChar
    Get-ChildItem -LiteralPath $folder -Recurse -File -Force |
        Where-Object { $_.FullName -ne (Join-Path $folder 'sha256.csv') } |
        Sort-Object FullName |
        ForEach-Object {
            [pscustomobject]@{
                File = $_.FullName.Substring($prefix.Length).Replace('\','/')
                SHA256 = (Get-FileHash -LiteralPath $_.FullName -Algorithm SHA256).Hash
            }
        } | Export-Csv -LiteralPath "$trace/sha256.csv" -NoTypeInformation -Encoding UTF8

    Write-Host 'P1.9.5 evidence traceability finalized. No commit or push was performed.' -ForegroundColor Green
    Write-Host "Evidence commit: $EvidenceCommit"
    Write-Host "GitHub Actions: $RunUrl"
    Write-Host 'Review git status and stage only docs/testing/traceability, defect-log.md, and rollback-verification.md.'
} finally {
    Pop-Location
}
