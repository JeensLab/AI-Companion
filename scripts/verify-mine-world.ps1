param(
    [string]$RunName=('mine-world-'+(Get-Date -Format 'yyyyMMdd-HHmmss')),
    [string[]]$Seeds=@('20261031','314159','7'),
    [string]$Seed='',
    [string[]]$Scenarios=@('descent','void','void-2','void-3','void-4','void-5','lava','mobs','water','retreat','come','restart','deepdark'),
    [switch]$Night
)
$ErrorActionPreference='Stop'
[Console]::OutputEncoding=[Text.UTF8Encoding]::new($false)
$allScenarios=@('descent','void','void-2','void-3','void-4','void-5','lava','mobs','water','retreat','come','restart','deepdark')
$Scenarios=@($Scenarios | ForEach-Object {$_ -split ','} | ForEach-Object {$_.Trim()} | Where-Object {$_})
$Seeds=@($Seeds | ForEach-Object {$_ -split ','} | ForEach-Object {$_.Trim()} | Where-Object {$_})
$diagnostic=$PSBoundParameters.ContainsKey('Seed') -or $PSBoundParameters.ContainsKey('Scenarios')
if($diagnostic){
    $runSeeds=@(if($Seed){$Seed}elseif($Seeds.Count -gt 0){$Seeds[0]}else{'20261031'})
    $runScenarios=$Scenarios
}else{
    $runSeeds=$Seeds
    $runScenarios=$allScenarios
}
$taskRoot=Split-Path -Parent $PSScriptRoot
if($RunName -notmatch '^mine-world-[A-Za-z0-9-]+$'){throw 'Use a new mine-world-* test directory name'}
if($runSeeds.Count -eq 0){throw 'At least one seed is required'}
if($runScenarios.Count -eq 0){throw 'At least one scenario is required'}
if(-not $diagnostic -and $runSeeds.Count -ne 3){throw 'Series needs exactly three seeds; use -Seed for a single diagnostic run'}
foreach($candidate in $runSeeds){if($candidate -notmatch '^-?[0-9]+$'){throw 'Seed must be a number'}}
if(-not $env:JAVA_HOME){
    $taskGradleHome=if($env:GRADLE_USER_HOME){$env:GRADLE_USER_HOME}else{Join-Path $HOME '.gradle'}
    $taskJdk=Get-ChildItem -LiteralPath (Join-Path $taskGradleHome 'jdks') -Directory -Filter '*-21-*' -ErrorAction SilentlyContinue | Select-Object -First 1
    if($taskJdk){$env:JAVA_HOME=$taskJdk.FullName}
}
$taskDiagnostics=Join-Path $taskRoot 'build/diagnostics'
New-Item -ItemType Directory -Force -Path $taskDiagnostics | Out-Null
$taskStart=Get-Date
$taskStopGraceSeconds=60
$taskStageLimitSeconds=1200
$taskScanLimitSeconds=1800
$excludedScenarios=@('deepdark')

function New-Props([string]$seed){
    return "online-mode=false`nserver-port=0`nlevel-type=minecraft:normal`nlevel-seed=$seed`nspawn-protection=0`nmax-tick-time=-1`nview-distance=4`nsimulation-distance=4`nspawn-monsters=true`nspawn-animals=true`nspawn-npcs=false`ngenerate-structures=true`n"
}

function New-Context([string]$seed,[string]$runName){
    $taskRun=Join-Path $taskRoot "run/$runName"
    if(Test-Path -LiteralPath $taskRun){throw 'Test directory already exists; never overwrite an existing world'}
    return [ordered]@{seed=$seed;runName=$runName;taskRun=$taskRun;diagnostics=$taskDiagnostics;summary=(Join-Path $taskDiagnostics "$runName-summary.json");props=(New-Props $seed);results=@();finals=@();started=(Get-Date)}
}

function Write-Dir([string]$dir,[string]$props){
    New-Item -ItemType Directory -Path $dir | Out-Null
    [IO.File]::WriteAllText((Join-Path $dir 'eula.txt'),'eula=true',[Text.UTF8Encoding]::new($false))
    [IO.File]::WriteAllText((Join-Path $dir 'server.properties'),($props+"difficulty=normal`n"),[Text.UTF8Encoding]::new($false))
}

# The server of a stage sometimes spins forever in its stop (vanilla ChunkMap unload loop) after the verdict is written, so the
# stage is watched: a grace period after the verdict, plus a hard limit for a stage that never gets that far.
function Get-StageServers([datetime]$since){
    $marker=Join-Path $taskRoot 'build\moddev\mineWorldServerRunVmArgs.txt'
    @(Get-CimInstance Win32_Process -Filter "Name='java.exe'" | Where-Object {
        $_.CommandLine -and $_.CreationDate -ge $since -and $_.CommandLine.Replace('\\','\').Replace('/','\').IndexOf($marker,[StringComparison]::OrdinalIgnoreCase) -ge 0 })
}

function Test-StageDone([string]$stage,[string]$json,[string]$log){
    if($stage -ne 'scan'){return (Test-Path -LiteralPath $json)}
    try {
        $stream=[IO.File]::Open($log,'Open','Read','ReadWrite,Delete')
        try {return ([IO.StreamReader]::new($stream)).ReadToEnd().Contains('MINE_WORLD_SCAN_DONE')} finally {$stream.Dispose()}
    } catch {return $false}
}

function Stop-Stage($proc,[datetime]$since){
    foreach($server in Get-StageServers $since){Stop-Process -Id $server.ProcessId -ErrorAction SilentlyContinue}
    if(-not $proc.WaitForExit(120000)){& taskkill.exe /PID $proc.Id /T /F | Out-Null; $null=$proc.WaitForExit(10000)}
}

function Invoke-Stage($ctx,[string]$name,[string]$dir,[string]$stage,[string]$scenario){
    $log=Join-Path $ctx.diagnostics "$($ctx.runName)-$name-$stage.txt"
    $json=Join-Path $ctx.taskRun "$dir/mine-world-$stage.json"
    $gradle=Join-Path $taskRoot 'gradlew.bat'
    $began=Get-Date
    $nightArg=if($Night){" `"-PmineWorldNight=true`""}else{''}
    $proc=Start-Process -FilePath $env:ComSpec -WorkingDirectory $taskRoot -NoNewWindow -PassThru -ArgumentList "/s /d /c `"`"$gradle`" --offline `"-PmineWorldDirectory=run/$($ctx.runName)/$dir`" `"-PmineWorldStage=$stage`" `"-PmineWorldScenario=$scenario`"$nightArg runMineWorldServer > `"$log`" 2>&1`""
    $null=$proc.Handle
    $limit=if($stage -eq 'scan'){$taskScanLimitSeconds}else{$taskStageLimitSeconds}
    $doneAt=$null
    $hung=''
    while(-not $proc.WaitForExit(2000)){
        $now=Get-Date
        if($null -eq $doneAt -and (Test-StageDone $stage $json $log)){$doneAt=$now}
        if(($now-$began).TotalSeconds -gt $limit){$hung=" [stage timed out after $limit s, killed]";break}
        if($doneAt -and ($now-$doneAt).TotalSeconds -gt $taskStopGraceSeconds -and @(Get-StageServers $began).Count -gt 0){$hung=' [server hung on stop, killed]';break}
    }
    if($hung){Stop-Stage $proc $began}
    $exit=$proc.ExitCode
    $text=[IO.File]::ReadAllText($log)
    $saved=$text.Contains('All dimensions are saved')
    $marks=[regex]::Matches($text,"MINE_WORLD_(PASS|FAIL|UNPROVEN|SETUP_FAILED|SKIPPED|ERROR|PREPARED) scenario=$scenario [^\r\n]*")
    $verdict=if($marks.Count -gt 0){$marks[$marks.Count-1].Groups[1].Value}else{'ERROR'}
    # The restart stage must leave a saved world for the resume stage to load.
    if($hung -and $stage -eq 'prepare' -and $verdict -eq 'PREPARED'){$verdict='ERROR'}
    $line=if($marks.Count -gt 0){$marks[$marks.Count-1].Value -replace '^MINE_WORLD_[A-Z_]+',"MINE_WORLD_$verdict"}else{"no verdict line, gradle exit $exit, see $log"}
    $detail=if(Test-Path -LiteralPath $json){ConvertFrom-Json ([IO.File]::ReadAllText($json))}else{$null}
    if($detail){$hazard=if($null -eq $detail.hazardMet){'n/a'}else{"$($detail.hazardMet)".ToLower()}; $line="MINE_WORLD_$verdict scenario=$scenario stage=$stage hazardMet=$hazard climbs=$($detail.climbs) goalBlocked=$($detail.goalBlocked) floorRefusals=$($detail.floorRefusals) stairStops=$($detail.stairStops) day=$($detail.day) newStairs=$($detail.newStairs) deaths=$($detail.deaths) ticks=$($detail.gameTicks) wall=$($detail.wallSeconds)s reason=`"$($detail.reason)`""}
    $line+=$hung
    if($verdict -ne 'SKIPPED' -and -not $saved -and $verdict -ne 'SETUP_FAILED'){$line+=' [world was not saved cleanly]'}
    return [ordered]@{scenario=$scenario;stage=$stage;verdict=$verdict;line=$line;exitCode=$exit;saved=$saved;killed=$hung.Trim();log=$log;detail=$detail}
}

function Save-Summary($ctx,[string]$mode){
    $report=[ordered]@{run=$ctx.runName;seed=$ctx.seed;mode=$mode;started=$ctx.started.ToString('o');wallSeconds=[int]((Get-Date)-$ctx.started).TotalSeconds;results=@($ctx.results)}
    [IO.File]::WriteAllText($ctx.summary,(ConvertTo-Json -InputObject $report -Depth 8),[Text.UTF8Encoding]::new($false))
}

function Invoke-SeedRun($ctx,[string[]]$scenarios,[string]$mode){
    Write-Dir (Join-Path $ctx.taskRun 'scan') $ctx.props
    $taskScan=Invoke-Stage $ctx 'scan' 'scan' 'scan' 'scan'
    $taskScanText=[IO.File]::ReadAllText($taskScan.log)
    if(-not $taskScanText.Contains('MINE_WORLD_SCAN_DONE') -or -not $taskScan.saved){
        Get-Content -LiteralPath $taskScan.log -Tail 40
        throw 'World scan failed'
    }
    ([regex]::Matches($taskScanText,'MINE_WORLD_(SITE|SCAN_DONE)[^\r\n]*') | ForEach-Object {$_.Value}) | Write-Output
    foreach($taskScenario in $scenarios){
        $taskDir=$taskScenario
        Write-Dir (Join-Path $ctx.taskRun $taskDir) $ctx.props
        Copy-Item -LiteralPath (Join-Path $ctx.taskRun 'scan/world') -Destination (Join-Path $ctx.taskRun "$taskDir/world") -Recurse
        Copy-Item -LiteralPath (Join-Path $ctx.taskRun 'scan/sites.properties') -Destination (Join-Path $ctx.taskRun "$taskDir/sites.properties")
        $taskStages=if($taskScenario -eq 'restart'){@('prepare','resume')}else{@('run')}
        $taskFinal=$null
        foreach($taskStage in $taskStages){
            $taskOne=Invoke-Stage $ctx $taskScenario $taskDir $taskStage $taskScenario
            $ctx.results+=$taskOne
            $taskFinal=$taskOne
            if($taskStage -eq 'prepare' -and $taskOne.verdict -eq 'PREPARED'){continue}
            break
        }
        $ctx.finals+=$taskFinal
        Save-Summary $ctx $mode
        Write-Output ("{0,-9} {1}" -f $taskFinal.verdict,$taskFinal.line)
    }
}

function Get-SeedOutcome($ctx){
    $badFinals=@($ctx.finals | Where-Object {$_.verdict -in @('FAIL','UNPROVEN','SETUP_FAILED','ERROR')})
    $credited=@($ctx.finals | Where-Object {$_.scenario -notin $excludedScenarios})
    $creditedPasses=@($credited | Where-Object {$_.verdict -eq 'PASS'})
    $skippedUnexpected=@($credited | Where-Object {$_.verdict -eq 'SKIPPED'})
    $excludedBad=@($ctx.finals | Where-Object {$_.scenario -in $excludedScenarios -and $_.verdict -notin @('PASS','SKIPPED')})
    $counts=@($ctx.finals | Group-Object {$_.verdict} | ForEach-Object {"$($_.Name)=$($_.Count)"})
    $passes=@($ctx.finals | Where-Object {$_.verdict -eq 'PASS'})
    $met=@($passes | Where-Object {$_.detail -and $_.detail.hazardMet -eq $true}).Count
    $avoided=@($passes | Where-Object {$_.detail -and $_.detail.hazardMet -eq $false}).Count
    $counts+="PASS-hazard-met=$met PASS-hazard-avoided=$avoided PASS-no-hazard=$($passes.Count-$met-$avoided)"
    return [ordered]@{
        seed=$ctx.seed;run=$ctx.runName;summary=$ctx.summary
        expected=$credited.Count;passes=$creditedPasses.Count;ok=($badFinals.Count -eq 0 -and $skippedUnexpected.Count -eq 0 -and $excludedBad.Count -eq 0 -and $creditedPasses.Count -eq $credited.Count)
        bad=@($badFinals | ForEach-Object {$_.scenario});skippedUnexpected=@($skippedUnexpected | ForEach-Object {$_.scenario})
        excludedBad=@($excludedBad | ForEach-Object {$_.scenario});counts=$counts
        results=@($ctx.finals | ForEach-Object {[ordered]@{scenario=$_.scenario;verdict=$_.verdict;deaths=if($_.detail){$_.detail.deaths}else{$null};reason=if($_.detail){$_.detail.reason}else{$_.line}}})
    }
}

$seriesRuns=@()
$seriesPassCount=0
$seriesExpectedTotal=0
$seriesRequiredTotal=36
try {
    foreach($seriesSeed in $runSeeds){
        $seedRunName=if($diagnostic){$RunName}else{"$RunName-$seriesSeed"}
        if($seedRunName -notmatch '^mine-world-[A-Za-z0-9-]+$'){throw 'Use a new mine-world-* test directory name'}
        $ctx=New-Context $seriesSeed $seedRunName
        $mode=if($diagnostic){'diagnostic'}else{'series'}
        Write-Output ("RUN seed=$seriesSeed mode=$mode run=$seedRunName")
        Push-Location $taskRoot
        try { Invoke-SeedRun $ctx $runScenarios $mode } finally { Pop-Location }
        Save-Summary $ctx $mode
        $outcome=Get-SeedOutcome $ctx
        if($diagnostic){
            Write-Output ("TOTAL {0} in {1} s; summary {2}" -f ($outcome.counts -join ' '),[int]((Get-Date)-$ctx.started).TotalSeconds,$ctx.summary)
            if($outcome.skippedUnexpected.Count -gt 0){Write-Output ("SKIPPED not allowed: {0}" -f ($outcome.skippedUnexpected -join ','))}
            if($outcome.excludedBad.Count -gt 0){Write-Output ("Excluded scenario failed: {0}" -f ($outcome.excludedBad -join ','))}
            if($outcome.ok){Write-Output ("DIAGNOSTIC PASS: {0}/{1} credited scenarios (not a series verdict)" -f $outcome.passes,$outcome.expected);exit 0}
            Write-Output 'DIAGNOSTIC RED';exit 1
        }
        $seriesRuns+=$outcome
        $seriesPassCount+=$outcome.passes
        $seriesExpectedTotal+=$outcome.expected
        Write-Output ("TOTAL seed=$seriesSeed {0} in {1} s; summary {2}" -f ($outcome.counts -join ' '),[int]((Get-Date)-$ctx.started).TotalSeconds,$ctx.summary)
        if($outcome.skippedUnexpected.Count -gt 0){Write-Output ("SEED $seriesSeed SKIPPED not allowed: {0}" -f ($outcome.skippedUnexpected -join ','))}
        if($outcome.passes -ne $outcome.expected){Write-Output ("SEED $seriesSeed PASS {0}/{1}; expected {1}/{1}" -f $outcome.passes,$outcome.expected)}
    }
} finally {
    if(-not $diagnostic){
        $seriesOk=($seriesRuns.Count -eq $runSeeds.Count) -and ($seriesExpectedTotal -eq $seriesRequiredTotal) -and ($seriesPassCount -eq $seriesRequiredTotal) -and (@($seriesRuns | Where-Object {-not $_.ok}).Count -eq 0)
        $seriesReport=[ordered]@{run=$RunName;mode='series';started=$taskStart.ToString('o');wallSeconds=[int]((Get-Date)-$taskStart).TotalSeconds;seeds=@($seriesRuns);passCount=$seriesPassCount;expectedTotal=$seriesExpectedTotal;requiredTotal=$seriesRequiredTotal;ok=$seriesOk}
        $seriesSummary=Join-Path $taskDiagnostics "$RunName-series-summary.json"
        [IO.File]::WriteAllText($seriesSummary,(ConvertTo-Json -InputObject $seriesReport -Depth 10),[Text.UTF8Encoding]::new($false))
    }
}
if(-not $diagnostic){
    Write-Output ("SERIES PASS {0}/{1} (12 per seed, deepdark excluded); summary {2}" -f $seriesPassCount,$seriesRequiredTotal,(Join-Path $taskDiagnostics "$RunName-series-summary.json"))
    if($seriesOk){Write-Output ("SERIES GREEN {0}/{1}" -f $seriesPassCount,$seriesRequiredTotal);exit 0}
    Write-Output 'SERIES RED';exit 1
}
