<#
.SYNOPSIS
    Builds libwgquic.so for Android ABIs using Go 1.25+ and Android NDK.
.EXAMPLE
    .\scripts\build-native.ps1
    .\scripts\build-native.ps1 -Abis @("arm64-v8a") -ApiLevel 26
#>
param(
    [string[]]$Abis = @("arm64-v8a", "armeabi-v7a", "x86_64"),
    [int]$ApiLevel = 26,
    [string]$NdkPath = ""
)

$ErrorActionPreference = "Stop"

$RepoRoot = Resolve-Path (Join-Path $PSScriptRoot "..")
$WgQuicDir = Join-Path $RepoRoot "third_party\wg-quic"
$BridgeSrc = Join-Path $RepoRoot "native-bridge"
$StagedDir = Join-Path $WgQuicDir "cmd\wg-quic-android-jni"
$JniLibsOut = Join-Path $RepoRoot "app\src\main\jniLibs"

if (-not (Get-Command go -ErrorAction SilentlyContinue)) {
    throw "Go 1.25+ was not found on PATH. Install Go from https://go.dev/dl/ or via: winget install GoLang.Go"
}

if (-not (Test-Path (Join-Path $WgQuicDir "go.mod"))) {
    throw "third_party/wg-quic submodule is missing. Run: git submodule update --init --recursive"
}

function Resolve-NdkDir {
    param([string]$Explicit)
    if ($Explicit -and (Test-Path $Explicit)) { return $Explicit }
    foreach ($candidate in @($env:ANDROID_NDK_HOME, $env:ANDROID_NDK_ROOT, $env:NDK_HOME)) {
        if ($candidate -and (Test-Path $candidate)) { return $candidate }
    }
    $sdkCandidates = @(
        $env:ANDROID_HOME,
        $env:ANDROID_SDK_ROOT,
        (Join-Path $env:LOCALAPPDATA "Android\Sdk")
    )
    $localProps = Join-Path $RepoRoot "local.properties"
    if (Test-Path $localProps) {
        $sdkLine = Get-Content $localProps | Where-Object { $_ -match "^sdk\.dir=" } | Select-Object -First 1
        if ($sdkLine) {
            $parsedSdk = ($sdkLine -replace "^sdk\.dir=", "").Replace("\\", "\").Replace("\:", ":")
            $sdkCandidates += $parsedSdk
        }
    }
    $sdkCandidates = $sdkCandidates | Where-Object { $_ -and (Test-Path $_) } | Select-Object -Unique

    foreach ($sdk in $sdkCandidates) {
        $ndkParent = Join-Path $sdk "ndk"
        if (Test-Path $ndkParent) {
            $latest = Get-ChildItem $ndkParent -Directory | Sort-Object Name -Descending | Select-Object -First 1
            if ($latest) { return $latest.FullName }
        }
    }
    throw "Android NDK not found. Install NDK (Side by side) via Android Studio SDK Manager or set ANDROID_NDK_HOME."
}

$NdkDir = Resolve-NdkDir -Explicit $NdkPath
$ToolchainBin = Join-Path $NdkDir "toolchains\llvm\prebuilt\windows-x86_64\bin"
if (-not (Test-Path $ToolchainBin)) {
    throw "NDK LLVM toolchain not found at: $ToolchainBin"
}

$UpstreamVersionFile = Join-Path $WgQuicDir "VERSION"
$UpstreamVersion = if (Test-Path $UpstreamVersionFile) { (Get-Content $UpstreamVersionFile -Raw).Trim() } else { "dev" }
$BridgeVersion = "wg-quic-android/$UpstreamVersion-bridge"

Write-Host "Using Go:      $((go version))" -ForegroundColor Cyan
Write-Host "Using NDK:     $NdkDir" -ForegroundColor Cyan
Write-Host "Core Version:  $UpstreamVersion" -ForegroundColor Cyan

$AbiMap = @{
    "arm64-v8a"   = @{ GoArch = "arm64"; GoArm = "";  ClangPrefix = "aarch64-linux-android" }
    "armeabi-v7a" = @{ GoArch = "arm";   GoArm = "7"; ClangPrefix = "armv7a-linux-androideabi" }
    "x86_64"      = @{ GoArch = "amd64"; GoArm = "";  ClangPrefix = "x86_64-linux-android" }
}

if (Test-Path $StagedDir) {
    Remove-Item -Recurse -Force $StagedDir
}
New-Item -ItemType Directory -Force -Path $StagedDir | Out-Null

try {
    Copy-Item (Join-Path $BridgeSrc "android_bridge.go") $StagedDir
    Copy-Item (Join-Path $BridgeSrc "jni_shim.c") $StagedDir
    Copy-Item (Join-Path $BridgeSrc "jni_shim.h") $StagedDir

    Push-Location $WgQuicDir
    try {
        foreach ($abi in $Abis) {
            if (-not $AbiMap.ContainsKey($abi)) {
                throw "Unsupported ABI: $abi"
            }
            $spec = $AbiMap[$abi]
            $cc = Join-Path $ToolchainBin "$($spec.ClangPrefix)$ApiLevel-clang.cmd"
            if (-not (Test-Path $cc)) {
                throw "Clang wrapper not found: $cc"
            }

            $outDir = Join-Path $JniLibsOut $abi
            New-Item -ItemType Directory -Force -Path $outDir | Out-Null
            $outSo = Join-Path $outDir "libwgquic.so"

            Write-Host "Building libwgquic.so for $abi (GOARCH=$($spec.GoArch))..." -ForegroundColor Green

            $env:CGO_ENABLED = "1"
            $env:GOOS = "android"
            $env:GOARCH = $spec.GoArch
            if ($spec.GoArm) { $env:GOARM = $spec.GoArm } else { Remove-Item Env:GOARM -ErrorAction SilentlyContinue }
            $env:CC = $cc
            # 16KB page-size alignment for Android 15+ devices
            $env:CGO_LDFLAGS = "-Wl,-z,max-page-size=16384"

            & go build -buildmode=c-shared -trimpath -ldflags="-s -w -X main.bridgeVersion=$BridgeVersion" -o $outSo ./cmd/wg-quic-android-jni
            if ($LASTEXITCODE -ne 0) {
                throw "go build failed for $abi (exit code $LASTEXITCODE)"
            }
            # Remove generated C header next to .so
            $generatedHeader = Join-Path $outDir "libwgquic.h"
            if (Test-Path $generatedHeader) {
                Remove-Item -Force $generatedHeader
            }
            Write-Host "  -> $outSo" -ForegroundColor DarkGray
        }
    } finally {
        Pop-Location
        Remove-Item Env:CGO_ENABLED -ErrorAction SilentlyContinue
        Remove-Item Env:GOOS -ErrorAction SilentlyContinue
        Remove-Item Env:GOARCH -ErrorAction SilentlyContinue
        Remove-Item Env:GOARM -ErrorAction SilentlyContinue
        Remove-Item Env:CC -ErrorAction SilentlyContinue
        Remove-Item Env:CGO_LDFLAGS -ErrorAction SilentlyContinue
    }
} finally {
    if (Test-Path $StagedDir) {
        Remove-Item -Recurse -Force $StagedDir
    }
}

Write-Host "Native build completed successfully." -ForegroundColor Cyan
