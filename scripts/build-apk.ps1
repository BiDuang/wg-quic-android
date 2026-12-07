<#
.SYNOPSIS
    End-to-end Windows build script: builds native libwgquic.so + Android APK.
.EXAMPLE
    .\scripts\build-apk.ps1
    .\scripts\build-apk.ps1 -BuildType Release -Abis @("arm64-v8a")
#>
param(
    [ValidateSet("Debug", "Release")]
    [string]$BuildType = "Debug",
    [string[]]$Abis = @("arm64-v8a", "armeabi-v7a", "x86_64"),
    [switch]$SkipNative
)

$ErrorActionPreference = "Stop"
$RepoRoot = Resolve-Path (Join-Path $PSScriptRoot "..")

if (-not $SkipNative) {
    & (Join-Path $PSScriptRoot "build-native.ps1") -Abis $Abis
}

# Prefer a Gradle 8.11-compatible JDK 17/21 when JAVA_HOME is unset.
if (-not $env:JAVA_HOME) {
    $jdkCandidates = @()
    $userJdks = Join-Path $env:USERPROFILE ".jdks"
    if (Test-Path $userJdks) {
        $jdkCandidates += (Get-ChildItem $userJdks -Directory | Where-Object { $_.Name -match "21|17" } | Sort-Object Name -Descending).FullName
    }
    $jdkCandidates += @(
        "C:\Program Files\Android\Android Studio\jbr",
        "D:\Apps\JetBrains\Android Studio\jbr"
    )
    foreach ($candidate in $jdkCandidates) {
        if ($candidate -and (Test-Path (Join-Path $candidate "bin\java.exe"))) {
            $env:JAVA_HOME = $candidate
            Write-Host "Using JAVA_HOME: $candidate" -ForegroundColor Cyan
            break
        }
    }
}

Push-Location $RepoRoot
try {
    $gradlew = Join-Path $RepoRoot "gradlew.bat"
    if (Test-Path $gradlew) {
        & $gradlew "assemble$BuildType"
    } elseif (Get-Command gradle -ErrorAction SilentlyContinue) {
        & gradle "assemble$BuildType"
    } else {
        throw "Neither gradlew.bat nor gradle was found. Open the project in Android Studio or run 'gradle wrapper' once."
    }
    if ($LASTEXITCODE -ne 0) {
        throw "Gradle assemble$BuildType failed."
    }
    $apkDir = Join-Path $RepoRoot "app\build\outputs\apk\$($BuildType.ToLower())"
    Write-Host "Build succeeded! APKs in: $apkDir" -ForegroundColor Green
} finally {
    Pop-Location
}
