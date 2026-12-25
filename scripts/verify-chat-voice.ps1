$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$run = [guid]::NewGuid().ToString('N')
$game = Join-Path $root "build/chat-voice-$run"
$log = Join-Path $game 'probe.log'
$init = Join-Path $PSScriptRoot 'chat-voice/probe.init.gradle'
Push-Location $root
try {
    New-Item -ItemType Directory -Path (Join-Path $game 'config') | Out-Null
    $utf8 = [Text.UTF8Encoding]::new($false)
    [IO.File]::WriteAllText((Join-Path $game 'config/aicompanion-client.toml'), @'
autonomousSpeech = false
windowsVoice = false
macosVoice = false
longTermMemory = false
diagnosticLogging = true
'@, $utf8)
    [IO.File]::WriteAllText((Join-Path $game 'options.txt'), @'
renderDistance:4
simulationDistance:5
maxFps:30
pauseOnLostFocus:false
onboardAccessibility:false
tutorialStep:none
lang:ru_ru
'@, $utf8)
    try {
        $ErrorActionPreference = 'Continue'
        & .\gradlew.bat --offline --console=plain --init-script $init "-PchatVoiceRun=$run" runClient *> $log
        $result = $LASTEXITCODE
    } finally {
        $ErrorActionPreference = 'Stop'
    }
    Select-String -LiteralPath $log -Pattern 'CHAT_VOICE_|BUILD (FAILED|SUCCESSFUL)|error:' | ForEach-Object { $_.Line }
    if ($result -ne 0 -or (Select-String -LiteralPath $log -Pattern 'CHAT_VOICE_FAILED' -Quiet) -or
        !(Select-String -LiteralPath $log -Pattern 'CHAT_VOICE_PASSED' -Quiet)) {
        throw "Chat and voice comparison failed. See $log"
    }
    # The two short requests must reach the model route even with no key in this offline fixture.
    $journal = Join-Path $game 'logs/aicompanion/companion-latest.jsonl'
    $events = Get-Content -LiteralPath $journal -Encoding utf8 | ForEach-Object { $_ | ConvertFrom-Json }
    $pair = @($events | Where-Object { $_.event -eq 'player_message' } | Select-Object -Last 2)
    if ($pair.Count -ne 2 -or $pair[0].source -ne 'text' -or $pair[1].source -ne 'voice_transcript' -or $pair[0].text -ne $pair[1].text) {
        throw "Missing chat or voice input. See $log"
    }
    foreach ($message in $pair) {
        $routes = @($events | Where-Object { $_.trace -eq $message.trace -and $_.event -eq 'message_route' })
        if ($routes.Count -ne 1 -or $routes[0].route -ne 'openrouter') {
            throw "Unexpected route for $($message.source). See $log"
        }
    }
    Write-Output "CHAT_VOICE_MODEL_ROUTE_MATCH"
} finally {
    Pop-Location
}
