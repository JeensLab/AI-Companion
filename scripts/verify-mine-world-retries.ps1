param(
    [string]$RunName=('mine-world-retries-'+(Get-Date -Format 'yyyyMMdd-HHmmss')),
    [string]$BranchCommit='HEAD',
    [string]$BaseCommit='origin/main',
    [string[]]$Seeds=@(),
    [string[]]$Scenarios=@(),
    [string]$SummaryPath='',
    [ValidateRange(1,20)][int]$Repetitions=8,
    [switch]$Night
)
$ErrorActionPreference='Stop'
[Console]::OutputEncoding=[Text.UTF8Encoding]::new($false)
$root=Split-Path -Parent $PSScriptRoot
$diagnostics=Join-Path $root 'build/diagnostics'
New-Item -ItemType Directory -Force -Path $diagnostics | Out-Null
if($RunName -notmatch '^mine-world-retries-[A-Za-z0-9-]+$'){throw 'Use a mine-world-retries-* run name'}
$Seeds=@($Seeds | ForEach-Object {$_ -split ','} | ForEach-Object {$_.Trim()} | Where-Object {$_})
$Scenarios=@($Scenarios | ForEach-Object {$_ -split ','} | ForEach-Object {$_.Trim()} | Where-Object {$_})

function Resolve-Commit([string]$revision){
    $previousErrorActionPreference=$ErrorActionPreference
    $resolveExit=0
    try {
        $ErrorActionPreference='Continue'
        $sha=(& git -C $root rev-parse --verify "$revision^{commit}" 2>$null)
        $resolveExit=$LASTEXITCODE
    } finally {
        $ErrorActionPreference=$previousErrorActionPreference
    }
    if($resolveExit -ne 0 -or -not $sha){throw "Unknown commit: $revision"}
    return ([string]$sha).Trim()
}

function Get-Pairs(){
    $pairs=@()
    $fromSummary=$false
    if($Seeds.Count -gt 0 -and $Scenarios.Count -gt 0){
        foreach($pairSeed in $Seeds){
            if($pairSeed -notmatch '^-?[0-9]+$'){throw 'Seed must be a number'}
            foreach($pairScenario in $Scenarios){
                $pairs+=[ordered]@{seed=$pairSeed;scenario=$pairScenario}
            }
        }
    }elseif($SummaryPath){
        $fromSummary=$true
        $summary=Get-Content -Raw -LiteralPath $SummaryPath | ConvertFrom-Json
        foreach($seedRun in @($summary.seeds)){
            foreach($result in @($seedRun.results)){
                if($result.verdict -eq 'PASS'){continue}
                if($result.scenario -eq 'deepdark' -and $result.verdict -eq 'SKIPPED'){continue}
                $pairs+=[ordered]@{seed=[string]$seedRun.seed;scenario=[string]$result.scenario}
            }
        }
    }else{
        throw 'Pass failed pairs with -Seeds and -Scenarios, or a series JSON with -SummaryPath'
    }
    if($pairs.Count -eq 0){throw 'No failed pairs to repeat'}
    $seen=@{}
    $unique=@()
    foreach($pair in $pairs){
        $key="$($pair.seed)|$($pair.scenario)"
        if(-not $seen.ContainsKey($key)){$seen[$key]=$true;$unique+=$pair}
    }
    if($fromSummary -and $unique.Count -gt 3){throw "Summary has $($unique.Count) failed pairs; the retry limit is 3"}
    return $unique
}

function Get-FailureCause($record){
    if($record.verdict -ne 'FAIL'){return ''}
    $reason=if($record.reason){[string]$record.reason}else{'(no reason)'}
    return (($reason.Trim() -replace '-?\d+','#') -replace '\s+',' ').Trim()
}

function Format-Cell([string]$value){
    return ($value -replace '\|','\|' -replace '\r?\n',' ').Trim()
}

$branchSha=Resolve-Commit $BranchCommit
$baseSha=Resolve-Commit $BaseCommit
$pairs=@(Get-Pairs)
$requiredRepetitions=8
$threshold=6
$shortRun=($Repetitions -ne $requiredRepetitions)
$pwshCommand=Get-Command pwsh -ErrorAction SilentlyContinue
if(-not $pwshCommand){$pwshCommand=Get-Command powershell -ErrorAction SilentlyContinue}
if(-not $pwshCommand){throw 'PowerShell executable not found'}
$pwshPath=$pwshCommand.Source
$tempRoot=Join-Path ([IO.Path]::GetTempPath()) "$RunName-worktrees"
if(Test-Path -LiteralPath $tempRoot){throw "Worktree directory already exists: $tempRoot"}
try {
    New-Item -ItemType Directory -Path $tempRoot -ErrorAction Stop | Out-Null
} catch {
    throw "Could not create worktree directory: $tempRoot ($($_.Exception.Message))"
}
$branchWorktree=Join-Path $tempRoot 'branch'
$baseWorktree=Join-Path $tempRoot 'base'
$worktrees=@()
$records=@()
$pairResults=@()
$allAccepted=$true
$cleanupErrors=@()

function Invoke-Attempt([string]$side,[string]$worktree,[string]$commit,[int]$pairIndex,[string]$attemptSeed,[string]$attemptScenario,[int]$attemptNumber){
    $runId="mine-world-retry-$pairIndex-$side-$attemptNumber"
    $script=Join-Path $worktree 'scripts/verify-mine-world.ps1'
    if(-not (Test-Path -LiteralPath $script)){throw "Missing mine-world script in $side worktree"}
    $attemptLog=Join-Path $diagnostics "$RunName-$runId.log"
    $psArgs=@('-NoProfile','-File',$script,'-RunName',$runId,'-Seed',$attemptSeed,'-Scenarios',$attemptScenario)
    if($Night){$psArgs+='-Night'}
    $exitCode=0
    $previousErrorActionPreference=$ErrorActionPreference
    try {
        $ErrorActionPreference='Continue'
        & $pwshPath @psArgs *> $attemptLog
        $exitCode=$LASTEXITCODE
    } finally {
        $ErrorActionPreference=$previousErrorActionPreference
    }
    $summary=Join-Path $worktree "build/diagnostics/$runId-summary.json"
    $verdict='ERROR'
    $deaths=0
    $reason="no verdict summary (exit $exitCode)"
    if(Test-Path -LiteralPath $summary){
        $data=Get-Content -Raw -LiteralPath $summary | ConvertFrom-Json
        $finals=@($data.results | Where-Object {$_.verdict -ne 'PREPARED'})
        $final=if($finals.Count -gt 0){$finals[$finals.Count-1]}else{$null}
        if($final){
            $verdict=[string]$final.verdict
            if($final.detail -and $null -ne $final.detail.deaths){$deaths=[int]$final.detail.deaths}
            if($final.detail -and $final.detail.reason){$reason=[string]$final.detail.reason}
            elseif($final.line){$reason=[string]$final.line}
        }
    }elseif(Test-Path -LiteralPath $attemptLog){
        $tail=@(Get-Content -LiteralPath $attemptLog -Tail 3) -join ' '
        if($tail){$reason=$tail}
    }
    $keptLog=''
    $worktreeDiagnostics=Join-Path $worktree 'build/diagnostics'
    if($verdict -ne 'PASS'){
        if(Test-Path -LiteralPath $attemptLog){$keptLog=Split-Path -Leaf $attemptLog}
        if(Test-Path -LiteralPath $worktreeDiagnostics){
            foreach($file in @(Get-ChildItem -LiteralPath $worktreeDiagnostics -File -Filter "$runId-*" -ErrorAction SilentlyContinue)){
                Copy-Item -LiteralPath $file.FullName -Destination (Join-Path $diagnostics "$RunName-$($file.Name)") -Force -ErrorAction SilentlyContinue
            }
        }
    }elseif(Test-Path -LiteralPath $attemptLog){
        Remove-Item -LiteralPath $attemptLog -Force -ErrorAction SilentlyContinue
    }
    if(Test-Path -LiteralPath $worktreeDiagnostics){
        foreach($file in @(Get-ChildItem -LiteralPath $worktreeDiagnostics -File -Filter "$runId-*" -ErrorAction SilentlyContinue)){
            Remove-Item -LiteralPath $file.FullName -Force -ErrorAction SilentlyContinue
        }
    }
    $runDir=Join-Path $worktree "run/$runId"
    if(Test-Path -LiteralPath $runDir){Remove-Item -LiteralPath $runDir -Recurse -Force -ErrorAction SilentlyContinue}
    return [ordered]@{side=$side;commit=$commit;seed=$attemptSeed;scenario=$attemptScenario;attempt=$attemptNumber;repeat=$null;verdict=$verdict;counted=($verdict -in @('PASS','FAIL'));deaths=$deaths;reason=$reason;log=$keptLog}
}

try {
    $addExit=0
    $previousErrorActionPreference=$ErrorActionPreference
    try {
        $ErrorActionPreference='Continue'
        & git -C $root worktree add --detach $branchWorktree $branchSha | Out-Null
        $addExit=$LASTEXITCODE
    } finally {
        $ErrorActionPreference=$previousErrorActionPreference
    }
    if($addExit -ne 0){throw "Could not create branch worktree at $branchSha"}
    $worktrees+=$branchWorktree
    $addExit=0
    $previousErrorActionPreference=$ErrorActionPreference
    try {
        $ErrorActionPreference='Continue'
        & git -C $root worktree add --detach $baseWorktree $baseSha | Out-Null
        $addExit=$LASTEXITCODE
    } finally {
        $ErrorActionPreference=$previousErrorActionPreference
    }
    if($addExit -ne 0){throw "Could not create base worktree at $baseSha"}
    $worktrees+=$baseWorktree
    Write-Output "Branch $BranchCommit -> $branchSha"
    Write-Output "Base $BaseCommit -> $baseSha"
    if($shortRun){Write-Output "Diagnostic run: $Repetitions repetitions instead of $requiredRepetitions; no retries verdict"}
    Write-Output "Repetitions $Repetitions; required $requiredRepetitions; threshold $threshold/$requiredRepetitions passes per side; pairs $($pairs.Count)"
    $pairIndex=0
    foreach($pair in $pairs){
        $pairIndex++
        Write-Output "PAIR seed=$($pair.seed) scenario=$($pair.scenario)"
        $sideResults=@{}
        foreach($sideSpec in @([ordered]@{name='branch';worktree=$branchWorktree;commit=$branchSha},[ordered]@{name='base';worktree=$baseWorktree;commit=$baseSha})){
            $side=$sideSpec.name
            $sideWorktree=$sideSpec.worktree
            $sideCommit=$sideSpec.commit
            $counted=@()
            $retryCounts=[ordered]@{ERROR=0;SETUP_FAILED=0;UNPROVEN=0;SKIPPED=0}
            $attempt=0
            $maximumAttempts=$Repetitions*4
            while($counted.Count -lt $Repetitions -and $attempt -lt $maximumAttempts){
                $attempt++
                $record=Invoke-Attempt $side $sideWorktree $sideCommit $pairIndex $pair.seed $pair.scenario $attempt
                if($record.counted){
                    $record.repeat=$counted.Count+1
                    $counted+=$record
                    Write-Output ("  {0} counted {1}/{2}: {3} (deaths {4})" -f $side,$counted.Count,$Repetitions,$record.verdict,$record.deaths)
                }else{
                    if(-not $retryCounts.Contains($record.verdict)){$retryCounts[$record.verdict]=0}
                    $retryCounts[$record.verdict]=[int]$retryCounts[$record.verdict]+1
                    Write-Output ("  {0} retry {1}: {2}" -f $side,$attempt,$record.verdict)
                }
                $records+=$record
            }
            $failures=@($counted | Where-Object {$_.verdict -eq 'FAIL'})
            $deathSum=0
            foreach($item in $counted){$deathSum+=[int]$item.deaths}
            $causes=@($failures | ForEach-Object {Get-FailureCause $_} | Sort-Object -Unique)
            $sideResults[$side]=[ordered]@{
                commit=$sideSpec.commit
                counted=$counted.Count
                passes=@($counted | Where-Object {$_.verdict -eq 'PASS'}).Count
                fails=$failures.Count
                deaths=$deathSum
                causes=$causes
                retryVerdicts=$retryCounts
                unresolved=($counted.Count -lt $Repetitions)
            }
        }
        $branch=$sideResults.branch
        $base=$sideResults.base
        $newCauses=@($branch.causes | Where-Object {$_ -notin @($base.causes)})
        $accepted=(-not $shortRun) -and ($branch.counted -eq $requiredRepetitions) -and ($base.counted -eq $requiredRepetitions) -and ($branch.passes -ge $threshold) -and ($base.passes -ge $threshold) -and ($branch.passes -ge $base.passes) -and ($branch.deaths -le $base.deaths) -and ($newCauses.Count -eq 0)
        if(-not $accepted){$allAccepted=$false}
        $pairResults+=[ordered]@{
            seed=$pair.seed;scenario=$pair.scenario
            branchCommit=$branchSha;baseCommit=$baseSha
            branch=$branch;base=$base
            threshold=$threshold;newCauses=$newCauses;accepted=$accepted
        }
        Write-Output ("PAIR RESULT seed={0} scenario={1} accepted={2}" -f $pair.seed,$pair.scenario,$accepted)
    }
} finally {
    foreach($worktree in $worktrees){
        if(-not $worktree){continue}
        $removeOutput=@()
        $removeExit=0
        $previousErrorActionPreference=$ErrorActionPreference
        try {
            $ErrorActionPreference='Continue'
            $removeOutput=@(& git -C $root worktree remove $worktree 2>&1)
            $removeExit=$LASTEXITCODE
        } finally {
            $ErrorActionPreference=$previousErrorActionPreference
        }
        if($removeExit -ne 0){
            $cleanupErrors+="Could not remove worktree ${worktree}: $($removeOutput -join ' ')"
        }
    }
    if($cleanupErrors.Count -eq 0 -and (Test-Path -LiteralPath $tempRoot)){
        $remaining=@(Get-ChildItem -LiteralPath $tempRoot -Force -ErrorAction SilentlyContinue)
        if($remaining.Count -eq 0){
            Remove-Item -LiteralPath $tempRoot -Force -ErrorAction SilentlyContinue
        }else{
            $cleanupErrors+="Worktree directory is not empty: $tempRoot"
        }
    }
    if($cleanupErrors.Count -gt 0){
        Write-Warning ("Left temporary worktrees under ${tempRoot}: " + ($cleanupErrors -join '; '))
    }
}

$summaryFile=Join-Path $diagnostics "$RunName.json"
$report=[ordered]@{
    run=$RunName;branchCommit=$BranchCommit;baseCommit=$BaseCommit;branchSha=$branchSha;baseSha=$baseSha
    repetitions=$Repetitions;requiredRepetitions=$requiredRepetitions;diagnostic=$shortRun;threshold=$threshold;pairs=$pairResults
    records=@($records);ok=$allAccepted;cleanupErrors=@($cleanupErrors)
}
[IO.File]::WriteAllText($summaryFile,(ConvertTo-Json -InputObject $report -Depth 12),[Text.UTF8Encoding]::new($false))

Write-Output ''
Write-Output 'Counted verdicts (only PASS/FAIL count toward the threshold):'
foreach($side in @('branch','base')){
    $summary=$pairResults | ForEach-Object { $_[$side] }
    Write-Output ("  {0}: PASS={1} FAIL={2}" -f $side,(@($summary | ForEach-Object {$_.passes}) | Measure-Object -Sum).Sum,(@($summary | ForEach-Object {$_.fails}) | Measure-Object -Sum).Sum)
}
Write-Output 'Retry verdicts (not counted, rerun):'
foreach($side in @('branch','base')){
    $totals=[ordered]@{ERROR=0;SETUP_FAILED=0;UNPROVEN=0;SKIPPED=0}
    foreach($pairResult in $pairResults){
        $counts=$pairResult[$side].retryVerdicts
        foreach($key in @($totals.Keys)){$totals[$key]=[int]$totals[$key]+[int]$counts[$key]}
    }
    $parts=@($totals.Keys | ForEach-Object {"$_=$($totals[$_])"})
    Write-Output ("  {0}: {1}" -f $side,($parts -join ' '))
}
Write-Output ''
Write-Output '| Сид | Сценарий | Коммит ветки | Коммит базы | Проходы ветка/база | Смерти ветка/база | Причины провала ветка | Причины провала база | Принята |'
Write-Output '| --- | --- | --- | --- | --- | --- | --- | --- | --- |'
foreach($pairResult in $pairResults){
    $branchCauses=if(@($pairResult.branch.causes).Count){Format-Cell (@($pairResult.branch.causes) -join '; ')}else{'—'}
    $baseCauses=if(@($pairResult.base.causes).Count){Format-Cell (@($pairResult.base.causes) -join '; ')}else{'—'}
    Write-Output ("| {0} | {1} | {2} | {3} | {4}/{5} | {6}/{7} | {8} | {9} | {10} |" -f (Format-Cell $pairResult.seed),(Format-Cell $pairResult.scenario),$pairResult.branchCommit,$pairResult.baseCommit,$pairResult.branch.passes,$pairResult.base.passes,$pairResult.branch.deaths,$pairResult.base.deaths,$branchCauses,$baseCauses,$(if($pairResult.accepted){'да'}else{'нет'}))
}
Write-Output ''
Write-Output ("Summary {0}" -f $summaryFile)
$cleanupSuffix=if($cleanupErrors.Count -gt 0){" worktree cleanup failed: $($cleanupErrors -join '; ')"}else{''}
if($shortRun){
    Write-Output ("RETRIES DIAGNOSTIC (not a verdict): repetitions {0}/{1}{2}" -f $Repetitions,$requiredRepetitions,$cleanupSuffix)
    exit 1
}
if($allAccepted -and $cleanupErrors.Count -eq 0){Write-Output 'RETRIES ACCEPTED';exit 0}
if($allAccepted){Write-Output ("RETRIES ACCEPTED; worktree cleanup failed: {0}" -f ($cleanupErrors -join '; '));exit 1}
Write-Output ("RETRIES REJECTED{0}" -f $cleanupSuffix);exit 1
