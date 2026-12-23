param(
    [string]$Serial,
    [ValidateRange(1, 30)][int]$Passes = 8,
    [ValidateRange(30, 240)][int]$RefreshHz = 60,
    [string]$Label = 'scroll',
    [string]$OutputDirectory
)
$ErrorActionPreference = 'Stop'
$sdkPath = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } elseif ($env:ANDROID_SDK_ROOT) { $env:ANDROID_SDK_ROOT } else { "$env:LOCALAPPDATA\Android\Sdk" }
$adbPath = Join-Path $sdkPath 'platform-tools\adb.exe'
if (!(Test-Path $adbPath)) { throw 'Android SDK platform-tools/adb.exe was not found.' }
$adbTarget = @()
if ($Serial) { $adbTarget = @('-s', $Serial) }
function Invoke-Adb([string[]]$Arguments) {
    $output = & $adbPath @adbTarget @Arguments 2>&1
    if ($LASTEXITCODE -ne 0) { throw ($output -join "`n") }
    return $output
}
$devices = (Invoke-Adb -Arguments @('devices')) | Where-Object { $_ -match '^\S+\s+device$' }
if (@($devices).Count -eq 0) { throw 'No authorized Android device. Connect the phone with USB debugging and unlock it.' }
if (!$Serial -and @($devices).Count -gt 1) { throw 'Several devices are connected. Pass -Serial.' }

# Measure the user's open screen; never navigate through or change their files.
$window = Invoke-Adb -Arguments @('shell', 'dumpsys', 'window', 'windows')
if (!(($window -join "`n") -match '(mCurrentFocus|mFocusedApp)[^\n]*app\.cudbox\.android')) {
    throw 'Open CudBox and the file list or gallery to measure, then run this script again.'
}
$display = (Invoke-Adb -Arguments @('shell', 'wm', 'size')) -join "`n"
$sizes = [regex]::Matches($display, '(\d+)x(\d+)')
if (!$sizes.Count) { throw 'Cannot determine the screen size.' }
$deviceSize = $sizes[$sizes.Count - 1]
$width = [int]$deviceSize.Groups[1].Value
$height = [int]$deviceSize.Groups[2].Value
$x = [int]($width * 0.55)
$top = [int]($height * 0.32)
$bottom = [int]($height * 0.75)
if (!$OutputDirectory) { $OutputDirectory = Join-Path $PSScriptRoot '..\artifacts\performance' }
New-Item -ItemType Directory -Force -Path $OutputDirectory | Out-Null
$safeLabel = $Label -replace '[^a-zA-Z0-9_-]', '_'
$stamp = Get-Date -Format 'yyyyMMdd-HHmmss'
$prefix = Join-Path $OutputDirectory "$safeLabel-$stamp"
$package = Invoke-Adb -Arguments @('shell', 'dumpsys', 'package', 'app.cudbox.android')
$package | Select-String 'versionCode=|versionName=|pkgFlags=|privateFlags=' | Out-File "$prefix-package.txt" -Encoding utf8
Invoke-Adb -Arguments @('shell', 'dumpsys', 'gfxinfo', 'app.cudbox.android', 'reset') | Out-Null
for ($pass = 0; $pass -lt $Passes; $pass++) {
    $from = if ($pass % 2 -eq 0) { $bottom } else { $top }
    $to = if ($pass % 2 -eq 0) { $top } else { $bottom }
    Invoke-Adb -Arguments @('shell', 'input', 'touchscreen', 'swipe', "$x", "$from", "$x", "$to", '400') | Out-Null
}
$frames = Invoke-Adb -Arguments @('shell', 'dumpsys', 'gfxinfo', 'app.cudbox.android', 'framestats')
$frames | Out-File "$prefix-framestats.txt" -Encoding utf8
$header = $null
$durations = [System.Collections.Generic.List[double]]::new()
$missed = 0
$measured = 0
$fallbackBudgetMs = 1000.0 / $RefreshHz
foreach ($rawLine in $frames) {
    $line = "$rawLine".Trim()
    if ($line.StartsWith('Flags,IntendedVsync,')) { $header = $line.Split(','); continue }
    if (!$header -or $line -notmatch '^\d+,\d+,') { continue }
    $values = $line.Split(',')
    $intendedIndex = [array]::IndexOf($header, 'IntendedVsync')
    $completedIndex = [array]::IndexOf($header, 'FrameCompleted')
    $deadlineIndex = [array]::IndexOf($header, 'FrameDeadline')
    if ($completedIndex -lt 0 -or $values.Count -le $completedIndex -or $values[0] -ne '0') { continue }
    $intended = [double]$values[$intendedIndex]
    $completed = [double]$values[$completedIndex]
    if ($intended -le 0 -or $completed -lt $intended -or $completed -ge [long]::MaxValue) { continue }
    $duration = ($completed - $intended) / 1000000.0
    $durations.Add($duration)
    $measured++
    $budget = $fallbackBudgetMs
    if ($deadlineIndex -ge 0 -and $values.Count -gt $deadlineIndex) {
        $deadline = [double]$values[$deadlineIndex]
        if ($deadline -gt $intended -and $deadline -lt [long]::MaxValue) { $budget = ($deadline - $intended) / 1000000.0 }
    }
    if ($duration -gt $budget) { $missed++ }
}
if (!$measured) { throw "No usable rendered frames. Raw data saved to $prefix-framestats.txt" }
$ordered = @($durations | Sort-Object)
function Percentile([double]$p) { return [math]::Round($ordered[[math]::Min($ordered.Count - 1, [math]::Ceiling($p * $ordered.Count) - 1)], 2) }
$summary = [ordered]@{
    label = $Label
    measuredFrames = $measured
    missedDeadlineFrames = $missed
    missedDeadlinePercent = [math]::Round(100.0 * $missed / $measured, 2)
    frameTimeP50Ms = Percentile 0.50
    frameTimeP95Ms = Percentile 0.95
    frameTimeP99Ms = Percentile 0.99
    fallbackRefreshHz = $RefreshHz
    note = 'App rendering timestamps; not a system-wide FPS measurement. Compare the same phone, screen, data, refresh rate and cache state.'
}
$summary | ConvertTo-Json | Set-Content "$prefix-summary.json" -Encoding utf8
$summary | Format-List
Write-Output "Saved: $prefix-summary.json"
