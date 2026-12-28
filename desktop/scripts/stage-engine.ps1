# Stage the Torrential engine binary as a Tauri sidecar (Windows).
#
# Usage:
#   desktop/scripts/stage-engine.ps1                       # download the current host's release
#   desktop/scripts/stage-engine.ps1 -Archive <path>       # .tar.gz / .tgz / .zip engine release archive
#   desktop/scripts/stage-engine.ps1 -Binary <path>        # raw torrential.exe
#
# Environment:
#   TORRENTIAL_TAG     release tag to download (e.g. v0.9.3); default: latest
#   TORRENTIAL_REPO    GitHub owner/repo of engine releases (default: nexxeln/torrential)
#   TORRENTIAL_TARGET  override the detected Tauri target triple
#
# Result: desktop/src-tauri/binaries/torrential-<target-triple>.exe

[CmdletBinding(DefaultParameterSetName = "Download")]
param(
    [Parameter(ParameterSetName = "Archive")]
    [string]$Archive,

    [Parameter(ParameterSetName = "Binary")]
    [string]$Binary
)

$ErrorActionPreference = "Stop"
Set-StrictMode -Version Latest

function Fail([string]$Message) {
    Write-Error "stage-engine: $Message"
    exit 1
}

function Write-Info([string]$Message) {
    Write-Host "stage-engine: $Message"
}

$ScriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$DesktopDir = Split-Path -Parent $ScriptDir
$BinDir = Join-Path $DesktopDir "src-tauri\binaries"

if ($env:TORRENTIAL_TARGET) {
    $Target = $env:TORRENTIAL_TARGET
} else {
    $arch = [System.Runtime.InteropServices.RuntimeInformation]::OSArchitecture
    $os = if ($env:OS -eq "Windows_NT") { "Windows" } else { "Other" }
    if ($os -ne "Windows") { Fail "this script stages the Windows sidecar; run it on Windows (or set TORRENTIAL_TARGET)" }
    switch ("$arch") {
        "X64" { $Target = "x86_64-pc-windows-msvc" }
        default { Fail "unsupported Windows architecture '$arch' (x64 only)" }
    }
}

switch ($Target) {
    "x86_64-pc-windows-msvc" {
        $ArchiveName = "torrential-x86_64-pc-windows-msvc.zip"
        $EngineMember = "torrential.exe"
        $ExeSuffix = ".exe"
    }
    "aarch64-apple-darwin" {
        $ArchiveName = "torrential-aarch64-apple-darwin.tar.gz"
        $EngineMember = "torrential"
        $ExeSuffix = ""
    }
    "x86_64-unknown-linux-gnu" {
        $ArchiveName = "torrential-x86_64-unknown-linux-musl.tar.gz"
        $EngineMember = "torrential"
        $ExeSuffix = ""
    }
    default { Fail "no engine release mapping for target triple '$Target'" }
}

$SidecarName = "torrential-$Target$ExeSuffix"
$SidecarPath = Join-Path $BinDir $SidecarName

function Get-Sha256([string]$Path) {
    return (Get-FileHash -Algorithm SHA256 -Path $Path).Hash.ToLowerInvariant()
}

function Assert-Checksum([string]$File, [string]$ChecksumFile) {
    if (-not (Test-Path -LiteralPath $ChecksumFile -PathType Leaf)) {
        Fail "checksum file not found: $ChecksumFile"
    }
    $line = Get-Content -LiteralPath $ChecksumFile -TotalCount 1
    if (-not $line) { Fail "checksum file is empty: $ChecksumFile" }
    $expected = ($line.Trim() -split '\s+')[0].ToLowerInvariant()
    $actual = Get-Sha256 $File
    if ($expected -ne $actual) {
        Fail "sha256 mismatch for $(Split-Path -Leaf $File) (expected $expected, got $actual)"
    }
    Write-Info "sha256 verified for $(Split-Path -Leaf $File)"
}

function Get-File([string]$Url, [string]$Destination) {
    $oldProgress = $ProgressPreference
    $ProgressPreference = "SilentlyContinue"
    try {
        Invoke-WebRequest -Uri $Url -OutFile $Destination -UseBasicParsing -MaximumRedirection 5
    } finally {
        $ProgressPreference = $oldProgress
    }
}

function Expand-Engine([string]$ArchivePath, [string]$Destination) {
    New-Item -ItemType Directory -Force -Path $Destination | Out-Null
    if ($ArchivePath -like "*.zip") {
        Expand-Archive -LiteralPath $ArchivePath -DestinationPath $Destination -Force
    } elseif ($ArchivePath -like "*.tar.gz" -or $ArchivePath -like "*.tgz") {
        & tar -xzf $ArchivePath -C $Destination
        if ($LASTEXITCODE -ne 0) { Fail "tar failed to extract $ArchivePath" }
    } else {
        Fail "unsupported archive type: $ArchivePath (expected .zip, .tar.gz, or .tgz)"
    }
    $found = Get-ChildItem -LiteralPath $Destination -Recurse -File -Filter $EngineMember |
        Select-Object -First 1
    if (-not $found) { Fail "archive $(Split-Path -Leaf $ArchivePath) does not contain $EngineMember" }
    return $found.FullName
}

$TempDir = Join-Path ([System.IO.Path]::GetTempPath()) ("torrential-stage-" + [System.Guid]::NewGuid().ToString("N"))
New-Item -ItemType Directory -Force -Path $TempDir | Out-Null

try {
    $EngineSource = $null

    if ($PSCmdlet.ParameterSetName -eq "Binary") {
        if (-not (Test-Path -LiteralPath $Binary -PathType Leaf)) { Fail "path not found: $Binary" }
        $EngineSource = (Resolve-Path -LiteralPath $Binary).Path
    } elseif ($PSCmdlet.ParameterSetName -eq "Archive") {
        if (-not (Test-Path -LiteralPath $Archive -PathType Leaf)) { Fail "path not found: $Archive" }
        $archivePath = (Resolve-Path -LiteralPath $Archive).Path
        $checksumPath = "$archivePath.sha256"
        if (Test-Path -LiteralPath $checksumPath -PathType Leaf) {
            Assert-Checksum $archivePath $checksumPath
        } else {
            Write-Info "no $archivePath.sha256 found; skipping checksum verification"
        }
        $EngineSource = Expand-Engine $archivePath (Join-Path $TempDir "extract")
    } else {
        $repo = if ($env:TORRENTIAL_REPO) { $env:TORRENTIAL_REPO } else { "nexxeln/torrential" }
        $tag = $env:TORRENTIAL_TAG
        $baseUrl = if ($tag) {
            "https://github.com/$repo/releases/download/$tag"
        } else {
            "https://github.com/$repo/releases/latest/download"
        }
        $archiveUrl = "$baseUrl/$ArchiveName"
        $archivePath = Join-Path $TempDir $ArchiveName
        Write-Info "downloading $archiveUrl"
        try {
            Get-File $archiveUrl $archivePath
        } catch {
            Fail "could not download $archiveUrl. Check that a release exists for this platform (set TORRENTIAL_TAG to a published tag), or pass -Archive/-Binary."
        }
        $checksumPath = "$archivePath.sha256"
        try {
            Get-File "$archiveUrl.sha256" $checksumPath
        } catch {
            Fail "could not download the checksum $archiveUrl.sha256 for $ArchiveName"
        }
        Assert-Checksum $archivePath $checksumPath
        $EngineSource = Expand-Engine $archivePath (Join-Path $TempDir "extract")
    }

    New-Item -ItemType Directory -Force -Path $BinDir | Out-Null
    $tempDest = "$SidecarPath.new"
    Copy-Item -LiteralPath $EngineSource -Destination $tempDest -Force
    Move-Item -LiteralPath $tempDest -Destination $SidecarPath -Force
    Write-Info "staged $SidecarPath"
} finally {
    if (Test-Path -LiteralPath $TempDir) {
        Remove-Item -LiteralPath $TempDir -Recurse -Force -ErrorAction SilentlyContinue
    }
}
