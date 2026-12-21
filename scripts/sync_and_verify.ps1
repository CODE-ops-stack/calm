#Requires -Version 5.1
param(
    [switch]$Push
)
$ErrorActionPreference = "Continue"
$RepoUrl = "https://github.com/CODE-ops-stack/calm.git"

Write-Host "=== Swatantra v8.0 Play Store & Focus Sanctuary Build + Verification ===" -ForegroundColor Cyan

if (Test-Path ".\gradlew.bat") {
    Write-Host "[BUILD] Running .\gradlew.bat lintDebug testReleaseUnitTest assembleRelease bundleRelease..."
    Remove-Item "app\build\outputs\apk\release\app-release-unsigned.apk" -ErrorAction SilentlyContinue
    Remove-Item "app\build\outputs\bundle\release\app-release.aab" -ErrorAction SilentlyContinue
    .\gradlew.bat lintDebug testReleaseUnitTest assembleRelease bundleRelease -x extractReleaseVersionControlInfo --stacktrace *>&1 | Tee-Object -Variable buildOut
    $buildOut | Out-File -FilePath "error.log" -Encoding utf8
    if ($LASTEXITCODE -ne 0) {
        Write-Error "Gradle build failed with exit code $LASTEXITCODE. Halting."
        exit $LASTEXITCODE
    }

    $unsignedApk = "app\build\outputs\apk\release\app-release-unsigned.apk"
    $releaseAab = "app\build\outputs\bundle\release\app-release.aab"
    if (-not (Test-Path "dist")) { New-Item -ItemType Directory -Path "dist" -Force | Out-Null }

    if (Test-Path $unsignedApk) {
        $zipalign = "C:\Users\harsh\AppData\Local\Android\Sdk\build-tools\35.0.0\zipalign.exe"
        $apksigner = "C:\Users\harsh\AppData\Local\Android\Sdk\build-tools\35.0.0\apksigner.bat"
        $signedApk = "dist\swatantra-v8.0-play.apk"
        & $zipalign -v -p -f 4 $unsignedApk $signedApk | Out-Null
        if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

        $ksPass = if ($env:SWATANTRA_KS_PASS) { $env:SWATANTRA_KS_PASS } else { "Swatantra@710" }
        $keyPass = if ($env:SWATANTRA_KEY_PASS) { $env:SWATANTRA_KEY_PASS } else { $ksPass }
        & $apksigner sign --ks "swatantra-release.jks" --ks-pass "pass:$ksPass" --ks-key-alias "swatantra_key" --key-pass "pass:$keyPass" --min-sdk-version 24 --v1-signing-enabled false --v2-signing-enabled true --v3-signing-enabled true --v4-signing-enabled false $signedApk
        if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
        Remove-Item "$signedApk.idsig" -ErrorAction SilentlyContinue

        & $apksigner verify --verbose --min-sdk-version 24 --max-sdk-version 35 $signedApk
        if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

        # Verify critical Play Store & Focus Sanctuary classes/constants across ALL classes*.dex
        Add-Type -AssemblyName System.IO.Compression.FileSystem
        $zip = [System.IO.Compression.ZipFile]::OpenRead((Resolve-Path $signedApk))
        $dexBytesBuilder = New-Object System.Text.StringBuilder
        foreach ($dexEntry in ($zip.Entries | Where-Object { $_.FullName -match "^classes\d*\.dex$" })) {
            $ms = New-Object System.IO.MemoryStream
            $dexEntry.Open().CopyTo($ms)
            [void]$dexBytesBuilder.Append([System.Text.Encoding]::ASCII.GetString($ms.ToArray()))
            $ms.Dispose()
        }
        $ascii = $dexBytesBuilder.ToString()
        $requiredSymbols = @(
            "SwatantraApp", "SwatantraAdminReceiver", "AtomicDeprovisionManager",
            "FourBucketClassifier", "FocusBucketClassifier", "StrictPlayStoreAppVerifier",
            "FastOtaUpdater", "UniversalLectureInspector", "MonotonicDualClockLedger",
            "FocusSanctuaryStore", "FocusAudioEngine", "UsageInsightsRepository",
            "SwatantraWatchdogService", "SafeStudyDnsVpnService", "DnsPacketCodec",
            "AdultDomainCatalog", "MainActivity", "FamilySetupActivity",
            "SafeUrlInterceptorActivity", "DisclosureType", "SwatantraFocusWidget",
            "ParentTotpAuthenticator", "family.adguard-dns.com",
            "94.140.14.15", "clampEntertainmentLimitMinutes",
            "applyMissionLockAdultAndAntiBypassShield", "releaseMissionLockAdultAndAntiBypassShield"
        )
        $missing = 0
        foreach ($sym in $requiredSymbols) {
            $present = $ascii.Contains($sym)
            Write-Host "DEX_SYMBOL [$sym]: $present"
            if (-not $present) { $missing++ }
        }
        $zip.Dispose()
        if ($missing -gt 0) {
            Write-Error "Missing $missing required DEX symbols across classes*.dex!"
            exit 1
        }
    }

    if (Test-Path $releaseAab) {
        $distAab = "dist\swatantra-v8.0-play.aab"
        Copy-Item -Force $releaseAab $distAab
        Write-Host "[PLAY AAB] Generated: $distAab ($([math]::Round((Get-Item $distAab).Length / 1MB, 2)) MB)" -ForegroundColor Green
    }
}

if ($Push) {
    git branch -M main
    $remotes = git remote
    if ($remotes -notcontains "origin") { git remote add origin $RepoUrl } else { git remote set-url origin $RepoUrl }
    git add .
    git commit -m "feat: Swatantra v8.0 Play Store readiness, Adult DNS VPN, and Black & Yellow Compose UI"
    git push -u origin main
    git push origin main:master
    Write-Host "[SYNC COMPLETE] Pushed latest state to $RepoUrl (main & master)" -ForegroundColor Cyan
}
