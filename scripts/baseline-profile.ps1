#!/usr/bin/env pwsh
<#
.SYNOPSIS
    Generates the BeyGram Baseline Profile on a connected physical device (#1119).

.DESCRIPTION
    Runs the profile-producing instrumentation test of :macrobenchmark against the release-like `benchmark` build type
    of :app, then copies the produced `baseline-prof.txt` into `app/src/main/`, where AGP packages it into the APK for
    `profileinstaller`.

    Only a file produced by *this* run of*this* variant is accepted: the script records the start time and rejects
    anything older, so a stale result or the profile of another flavour can never be copied. Nothing is written when the
    run produced no profile or too few entries: a hand-written or empty profile is worse than none.

    The benchmark build type has its own application id (`<package>.benchmark`), so the benchmark never installs over
    Dev or Stable and never touches the owner's session.

.EXAMPLE
    ./scripts/baseline-profile.ps1 -Flavor dev
    ./scripts/baseline-profile.ps1 -Flavor prod -Serial R58M1234567
    ./scripts/baseline-profile.ps1 -ApkPath app/build/outputs/apk/prodRelease/app-prod-release.apk   # only verify
#>
[CmdletBinding()]
param(
    [ValidateSet('dev', 'prod')]
    [string]$Flavor = 'dev',
    [string]$Serial,
    # Keep the previous profile as a sibling file instead of deleting it.
    [switch]$KeepPrevious,
    # Verify an existing release APK instead of generating a profile.
    [string]$ApkPath
)

$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
$appDir = Join-Path $projectRoot 'app'
$destination = Join-Path $appDir 'src/main/baseline-prof.txt'
$variant = "${Flavor}Benchmark"
$outputRoots = @(
    (Join-Path $projectRoot 'macrobenchmark/build/outputs/connected_android_test_additional_output'),
    (Join-Path $projectRoot 'macrobenchmark/build/outputs/androidTest-results/connected')
)

function Assert-BaselineProfileInApk([string]$Path) {
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $zip = [System.IO.Compression.ZipFile]::OpenRead($Path)
    try {
        foreach ($name in @('assets/dexopt/baseline.prof', 'assets/dexopt/baseline.profm')) {
            $entry = $zip.GetEntry($name)
            if (-not $entry -or $entry.Length -le 0) { throw "Missing or empty $name in $Path" }
            Write-Host "OK: $name in $Path ($($entry.Length) bytes)."
        }
        Write-Host 'Presence may come from library rules; verify generated app methods with SDK profgen.'
    } finally {
        $zip.Dispose()
    }
}

if ($ApkPath) {
    if (-not (Test-Path -LiteralPath $ApkPath)) { throw "APK not found: $ApkPath" }
    Assert-BaselineProfileInApk (Resolve-Path $ApkPath).Path
    exit 0
}

$gradeFlavor = if ($Flavor -eq 'dev') { 'Dev' } else { 'Prod' }
$gradlew = if ($IsWindows -or $env:OS -eq 'Windows_NT') {
    Join-Path $projectRoot 'gradlew.bat'
} else {
    Join-Path $projectRoot 'gradlew'
}

if (-not $env:JAVA_HOME) {
    $jbr = 'C:\Program Files\Android\Android Studio\jbr'
    if (Test-Path -LiteralPath $jbr) { $env:JAVA_HOME = $jbr }
}

$adb = (Get-Command adb -CommandType Application -ErrorAction SilentlyContinue).Source
if (-not $adb) {
    $sdk = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } else { $env:ANDROID_SDK_ROOT }
    if (-not $sdk -and ($IsWindows -or $env:OS -eq 'Windows_NT') -and $env:LOCALAPPDATA) {
        $sdk = Join-Path $env:LOCALAPPDATA 'Android/Sdk'
    }
    if ($sdk) {
        $adbName = if ($IsWindows -or $env:OS -eq 'Windows_NT') { 'adb.exe' } else { 'adb' }
        $adb = Join-Path $sdk "platform-tools/$adbName"
    }
}
if (-not $adb -or -not (Test-Path -LiteralPath $adb)) { throw 'adb not found in PATH or Android SDK.' }

# Gradle may discover every device. Validate the sole serial instead of filtering the list in this script.
$devices = @(& $adb devices | Select-String -Pattern '\sdevice$' | ForEach-Object { ($_ -split '\s+')[0] })
if ($devices.Count -ne 1 -or ($Serial -and $devices[0] -ne $Serial) -or $devices[0] -match '^emulator-') {
    throw 'The signed-in generator requires exactly one approved physical test device. See docs for the offline emulator fixture.'
}
Write-Host "Target device: $($devices[0])"
$targetPackage = if ($Flavor -eq 'dev') { 'com.beykus.beygram.dev.benchmark' } else { 'com.beykus.beygram.benchmark' }
$startedAt = [DateTime]::UtcNow
& $gradlew ":macrobenchmark:connected${gradeFlavor}BenchmarkAndroidTest" `
    '-Pandroid.testInstrumentationRunnerArguments.class=com.beykus.beygram.macrobenchmark.BaselineProfileGenerator#generateBaselineProfile' `
    "-Pandroid.testInstrumentationRunnerArguments.targetPackage=$targetPackage" `
    '--console=plain'
if ($LASTEXITCODE -ne 0) { throw "Baseline Profile generation failed (gradle exit $LASTEXITCODE)." }

# Only the freshly generated signed-in result can be promoted by this script.
$generated = Get-ChildItem -Path $outputRoots -Recurse -Filter '*baseline-prof.txt' -ErrorAction SilentlyContinue |
    Where-Object { $_.LastWriteTimeUtc -ge $startedAt } |
    Where-Object { $_.FullName -match [regex]::Escape($variant) -and $_.Name -notmatch 'synthetic-chat' } |
    Sort-Object LastWriteTimeUtc -Descending |
    Select-Object -First 1
if (-not $generated) {
    throw "No fresh signed-in baseline profile found for $variant. Nothing was copied."
}

$lines = (Get-Content -LiteralPath $generated.FullName | Where-Object { $_.Trim().Length -gt 0 }).Count
if ($lines -lt 100) {
    throw "The produced profile has only $lines entries, which means the run barely exercised the app. Do not commit it."
}

if ((Test-Path -LiteralPath $destination) -and $KeepPrevious) {
    Copy-Item -LiteralPath $destination -Destination "$destination.previous" -Force
}

Copy-Item -LiteralPath $generated.FullName -Destination $destination -Force
Write-Host "Baseline Profile written to $destination ($lines entries, run started $($startedAt.ToString('s')))."
Write-Host "Verify it is packaged: ./scripts/baseline-profile.ps1 -ApkPath app/build/outputs/apk/${Flavor}Release/app-${Flavor}-release.apk"
Write-Host 'Measure before/after with the startup benchmark; never claim an improvement without the numbers.'
