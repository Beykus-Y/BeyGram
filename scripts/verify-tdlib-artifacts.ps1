[CmdletBinding()]
param(
    # Machine-readable record produced by docs/tdlib-reproducibility.md.
    # Defaults to docs/tdlib-artifacts.json next to this script's parent directory.
    [string]$Record,
    # Print detailed evidence even when every check passes.
    [switch]$Verbose_,
    # Also assert that the shipped native library still contains the strings the record relies on.
    [switch]$InspectBinaries
)

$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
if (-not $Record) { $Record = Join-Path $projectRoot 'docs\tdlib-artifacts.json' }

if (-not (Test-Path -LiteralPath $Record)) {
    throw "TDLib artifact record not found: $Record"
}

$spec = Get-Content -LiteralPath $Record -Raw | ConvertFrom-Json
$failures = [System.Collections.Generic.List[string]]::new()
$checks = [System.Collections.Generic.List[object]]::new()

function Add-Check {
    param([string]$Name, [bool]$Ok, [string]$Detail)
    $checks.Add([pscustomobject]@{ Check = $Name; Result = $(if ($Ok) { 'PASS' } else { 'FAIL' }); Detail = $Detail })
    if (-not $Ok) { $failures.Add("$Name - $Detail") }
}

# 1. Every recorded artifact must exist with the recorded SHA-256 and size.
foreach ($artifact in $spec.artifacts) {
    $path = Join-Path $projectRoot ($artifact.path -replace '/', '\')
    $label = $artifact.path
    if (-not (Test-Path -LiteralPath $path)) {
        Add-Check "present: $label" $false 'file is missing'
        continue
    }

    $item = Get-Item -LiteralPath $path
    Add-Check "size: $label" ($item.Length -eq [int64]$artifact.size) `
        "expected $($artifact.size), found $($item.Length)"

    $hash = (Get-FileHash -LiteralPath $path -Algorithm SHA256).Hash.ToLowerInvariant()
    Add-Check "sha256: $label" ($hash -eq $artifact.sha256) `
        "expected $($artifact.sha256), found $hash"
}

# 2. The packaged ABI set must still be the recorded one.
$jniRoot = Join-Path $projectRoot 'app\src\main\jniLibs'
$packaged = @()
if (Test-Path -LiteralPath $jniRoot) {
    $packaged = Get-ChildItem -LiteralPath $jniRoot -Directory |
        Where-Object { Test-Path -LiteralPath (Join-Path $_.FullName 'libtdjni.so') } |
        Select-Object -ExpandProperty Name | Sort-Object
}
$expectedAbis = @($spec.packagedAbis | Sort-Object)
Add-Check 'abis present' (($packaged -join ',') -eq ($expectedAbis -join ',')) `
    "expected $($expectedAbis -join ','), found $($packaged -join ',')"

if ($InspectBinaries) {
    $so = Get-ChildItem -LiteralPath $jniRoot -Recurse -Filter 'libtdjni.so' | Select-Object -First 1
    if (-not $so) {
        Add-Check 'binary inspection' $false 'no libtdjni.so to inspect'
    } else {
        # ASCII strings embedded in the ELF: the hard-coded version literal, the
        # generated GitCommitHash.cpp value, and the OpenSSL build string.
        $bytes = [System.IO.File]::ReadAllBytes($so.FullName)
        $text = [System.Text.Encoding]::ASCII.GetString($bytes)

        Add-Check 'version literal in native library' $text.Contains($spec.tdlib.version) `
            "expected the string '$($spec.tdlib.version)'"
        Add-Check 'commit hash placeholder in native library' $text.Contains($spec.tdlib.commitHash) `
            "expected the string '$($spec.tdlib.commitHash)'"

        $ndkFound = $text.Contains($spec.toolchain.ndkRelease) -and $text.Contains('Android')
        Add-Check 'NDK release marker in native library' $ndkFound `
            "expected '$($spec.toolchain.ndkRelease)' in .note.android.ident"

        $opensslNeedle = 'OpenSSL ' + $spec.openssl.version
        Add-Check 'OpenSSL version in native library' $text.Contains($opensslNeedle) `
            "expected '$opensslNeedle'"

        # Parse ELF64 header and all PT_LOAD segments for 16 KiB page-size alignment.
        $elfOk = $bytes.Length -ge 64 -and $bytes[0] -eq 0x7F -and $bytes[1] -eq 0x45 -and $bytes[2] -eq 0x4C -and $bytes[3] -eq 0x46 -and $bytes[4] -eq 2
        $eType = if ($elfOk) { [BitConverter]::ToUInt16($bytes, 16) } else { 0 }
        $eMachine = if ($elfOk) { [BitConverter]::ToUInt16($bytes, 18) } else { 0 }
        $ePhoff = if ($elfOk) { [BitConverter]::ToUInt64($bytes, 32) } else { 0 }
        $ePhentsize = if ($elfOk) { [BitConverter]::ToUInt16($bytes, 54) } else { 0 }
        $ePhnum = if ($elfOk) { [BitConverter]::ToUInt16($bytes, 56) } else { 0 }
        $loadCount = 0
        $alignOk = $elfOk -and $eType -eq 3 -and $eMachine -eq 183
        if ($alignOk) {
            for ($i = 0; $i -lt $ePhnum; $i++) {
                $off = [int]($ePhoff + [uint64]($i * $ePhentsize))
                if ($off + 56 -gt $bytes.Length) { $alignOk = $false; break }
                if ([BitConverter]::ToUInt32($bytes, $off) -eq 1) {
                    $loadCount++
                    $pOffset = [BitConverter]::ToUInt64($bytes, $off + 8)
                    $pVaddr = [BitConverter]::ToUInt64($bytes, $off + 16)
                    $pAlign = [BitConverter]::ToUInt64($bytes, $off + 48)
                    if ($pAlign -lt 0x4000 -or ($pOffset % 0x4000) -ne ($pVaddr % 0x4000)) {
                        $alignOk = $false
                        break
                    }
                }
            }
        }
        Add-Check 'ELF64 AArch64 16 KiB PT_LOAD alignment' ($alignOk -and $loadCount -gt 0) `
            "expected ET_DYN/AArch64 with all PT_LOAD segments aligned to 0x4000 (found $loadCount)"

        $jarFile = Join-Path $projectRoot 'app\libs\tdlib-java.jar'
        $jarOk = Test-Path -LiteralPath $jarFile
        $maxMajor = 0
        if ($jarOk) {
            Add-Type -AssemblyName System.IO.Compression.FileSystem
            $zip = [System.IO.Compression.ZipFile]::OpenRead($jarFile)
            try {
                foreach ($entry in $zip.Entries) {
                    if (-not $entry.FullName.EndsWith('.class')) { continue }
                    $s = $entry.Open()
                    $hdr = New-Object byte[] 8
                    $n = $s.Read($hdr, 0, 8)
                    $s.Dispose()
                    if ($n -lt 8 -or $hdr[0] -ne 0xCA -or $hdr[1] -ne 0xFE -or $hdr[2] -ne 0xBA -or $hdr[3] -ne 0xBE) {
                        $jarOk = $false; break
                    }
                    $maj = ([int]$hdr[6] -shl 8) -bor [int]$hdr[7]
                    if ($maj -gt $maxMajor) { $maxMajor = $maj }
                    if ($maj -gt 61) { $jarOk = $false; break }
                }
            } finally {
                $zip.Dispose()
            }
        }
        Add-Check 'tdlib-java.jar bytecode <= JDK 17 (61)' ($jarOk -and $maxMajor -gt 0) `
            "max class major version observed: $maxMajor"

        if ($Verbose_) {
            $offset = $text.IndexOf($spec.tdlib.commitHash)
            if ($offset -ge 0) {
                Write-Host ("commit hash placeholder at byte offset 0x{0:x}" -f $offset)
            }
        }
    }
}

$checks | Format-Table -AutoSize -Wrap | Out-String | Write-Host

if ($failures.Count -gt 0) {
    Write-Host "TDLib artifacts do NOT match docs/tdlib-artifacts.json ($($failures.Count) failure(s)):" -ForegroundColor Red
    $failures | ForEach-Object { Write-Host "  - $_" -ForegroundColor Red }
    Write-Host 'Re-read docs/tdlib-reproducibility.md before changing the recorded values: a rebuild must be intentional and paired with an app-wide check.'
    exit 1
}

Write-Host 'TDLib artifacts match docs/tdlib-artifacts.json.'
exit 0