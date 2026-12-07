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

# Prefer Android Studio's bundled JBR (JDK 21) if JAVA_HOME is not set to a Gradle-compatible JDK.
$studioJbr = "C:\Program Files\Android\Android Studio\jbr"
if ((Test-Path $studioJbr) -and (-not $env:JAVA_HOME)) {
    $env:JAVA_HOME = $studioJbr
    Write-Host "Using Android Studio JBR: $studioJbr" -ForegroundColor Cyan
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
