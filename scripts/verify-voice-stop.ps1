$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$run = [guid]::NewGuid().ToString('N')
$game = Join-Path $root "build/voice-stop-$run"
$log = Join-Path $game 'probe.log'
$init = Join-Path $PSScriptRoot 'voice-stop/probe.init.gradle'
Push-Location $root
try {
    New-Item -ItemType Directory -Path (Join-Path $game 'config') | Out-Null
    $utf8 = [Text.UTF8Encoding]::new($false)
    [IO.File]::WriteAllText((Join-Path $game 'config/aicompanion-client.toml'), @'
autonomousSpeech = false
windowsVoice = false
macosVoice = false
longTermMemory = false
'@, $utf8)
    [IO.File]::WriteAllText((Join-Path $game 'options.txt'), @'
renderDistance:4
simulationDistance:4
maxFps:30
pauseOnLostFocus:false
onboardAccessibility:false
tutorialStep:none
lang:ru_ru
'@, $utf8)
    try {
        $ErrorActionPreference = 'Continue'
        & .\gradlew.bat --offline --console=plain --init-script $init "-PvoiceStopRun=$run" runClient *> $log
        $result = $LASTEXITCODE
    } finally {
        $ErrorActionPreference = 'Stop'
    }
    Select-String -LiteralPath $log -Pattern 'VOICE_STOP_|BUILD (FAILED|SUCCESSFUL)|error:' | ForEach-Object { $_.Line }
    if ($result -ne 0 -or !(Select-String -LiteralPath $log -Pattern 'VOICE_STOP_PASSED' -Quiet)) {
        throw "Voice stop regression failed. See $log"
    }
} finally {
    Pop-Location
}
