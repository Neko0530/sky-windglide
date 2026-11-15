# Builds the signed, store-ready files into ..\dist :
#   SkyWindglide-<version>.aab   upload this one to Google Play
#   SkyWindglide-<version>.apk   for itch.io, Amazon, Samsung, or installing directly
#
# The first run creates your signing key (release.jks) and asks you to choose a
# password. Keep release.jks AND the password somewhere safe: without both you
# can never publish an update to the same app. The password is asked for each
# time and is never written to disk.

$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot

$jdk = Get-ChildItem "$env:LOCALAPPDATA\Programs\Java" -Directory -Filter 'jdk-21*' | Sort-Object Name | Select-Object -Last 1
if (-not $jdk) { throw "Java 21 not found under $env:LOCALAPPDATA\Programs\Java" }
$env:JAVA_HOME = $jdk.FullName
$env:Path = "$($jdk.FullName)\bin;$env:Path"

$buildTools = Get-ChildItem "$env:LOCALAPPDATA\Android\Sdk\build-tools" -Directory | Sort-Object Name | Select-Object -Last 1
if (-not $buildTools) { throw "Android build-tools not found under $env:LOCALAPPDATA\Android\Sdk" }
$apksigner = Join-Path $buildTools.FullName 'apksigner.bat'

# Google's public test ad ids earn nothing. Warn if the release build still uses them.
if (Select-String -Path 'app\src\release\res\values\ads.xml' -Pattern '3940256099942544' -Quiet) {
    Write-Host 'WARNING: app\src\release\res\values\ads.xml still holds Google TEST ad ids.' -ForegroundColor Yellow
    Write-Host '         This build will show test ads and earn nothing. Put in your AdMob ids before publishing.' -ForegroundColor Yellow
}

function Read-Password([string]$prompt) {
    $secure = Read-Host -Prompt $prompt -AsSecureString
    return [System.Net.NetworkCredential]::new('', $secure).Password
}

$alias = 'skywindglide'
$keystore = Join-Path $PSScriptRoot 'release.jks'
$newKey = -not (Test-Path $keystore)
if ($newKey) {
    Write-Host 'No signing key yet. Choose a password (6 or more characters) you will not lose.' -ForegroundColor Yellow
    $password = Read-Password 'New key password'
    if ($password.Length -lt 6) { throw 'The password needs at least 6 characters.' }
    if ((Read-Password 'Type it again') -cne $password) { throw 'The two passwords do not match.' }
} else {
    $password = Read-Password 'Signing key password'
}

$env:SKY_KS_PASS = $password
try {
    if ($newKey) {
        & keytool -genkeypair -keystore $keystore -alias $alias -keyalg RSA -keysize 2048 -validity 10000 `
            -storepass:env SKY_KS_PASS -dname 'CN=Sky Windglide'
        if ($LASTEXITCODE -ne 0) { throw 'keytool failed' }
        Write-Host "Created $keystore - back it up now, together with the password." -ForegroundColor Yellow
    }

    Write-Host 'Building...' -ForegroundColor Cyan
    & .\gradlew.bat --no-daemon -q assembleRelease bundleRelease
    if ($LASTEXITCODE -ne 0) { throw 'Gradle build failed' }

    $version = (Select-String -Path 'app\build.gradle' -Pattern "versionName '([^']+)'").Matches[0].Groups[1].Value
    $dist = Join-Path (Split-Path $PSScriptRoot -Parent) 'dist'
    New-Item -ItemType Directory -Force $dist | Out-Null
    $apk = Join-Path $dist "SkyWindglide-$version.apk"
    $aab = Join-Path $dist "SkyWindglide-$version.aab"

    Write-Host 'Signing...' -ForegroundColor Cyan
    & $apksigner sign --ks $keystore --ks-key-alias $alias --ks-pass env:SKY_KS_PASS --out $apk 'app\build\outputs\apk\release\app-release-unsigned.apk'
    if ($LASTEXITCODE -ne 0) { throw 'Signing the APK failed (wrong password?)' }
    Remove-Item "$apk.idsig" -ErrorAction SilentlyContinue
    & $apksigner verify $apk
    if ($LASTEXITCODE -ne 0) { throw 'APK signature check failed' }

    & jarsigner -keystore $keystore -storepass:env SKY_KS_PASS -sigalg SHA256withRSA -digestalg SHA-256 `
        -signedjar $aab 'app\build\outputs\bundle\release\app-release.aab' $alias | Out-Null
    if ($LASTEXITCODE -ne 0) { throw 'Signing the bundle failed' }
    & jarsigner -verify $aab | Out-Null
    if ($LASTEXITCODE -ne 0) { throw 'Bundle signature check failed' }

    Write-Host "Done." -ForegroundColor Green
    Write-Host "  Google Play : $aab"
    Write-Host "  Other stores: $apk"
} finally {
    Remove-Item Env:\SKY_KS_PASS -ErrorAction SilentlyContinue
}
