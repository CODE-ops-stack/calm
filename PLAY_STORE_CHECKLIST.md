# Google Play Store Release & Compliance Checklist (Swatantra v8.0)

## 1. Play Store Blockers Resolved in Codebase
- Removed `REQUEST_INSTALL_PACKAGES` & `REQUEST_DELETE_PACKAGES` (`FastOtaUpdater` now opens Google Play listing cleanly; `PackageInstaller` uninstall calls removed).
- Removed `USE_EXACT_ALARM` (monotonic timers now run inside `SwatantraWatchdogService` via `SystemClock.elapsedRealtime()`).
- Removed `QUERY_ALL_PACKAGES` (replaced with scoped `<queries>` for launchable apps, browsers, and VPN services).
- Removed `READ_PHONE_STATE`, `ANSWER_PHONE_CALLS`, `MANAGE_OWN_CALLS`, `SwatantraInCallService`, and `DirectBootCallScreener` from `AndroidManifest.xml` (avoids Default Dialer rejection).
- Replaced `FOREGROUND_SERVICE_SYSTEM_EXEMPTED` with Android 14/15 Play-compliant `specialUse` + `mediaPlayback` and explicit `PROPERTY_SPECIAL_USE_FGS_SUBTYPE` manifest explanations.
- Set `android:isAccessibilityTool="false"` in `lecture_inspector_config.xml` (strictly forbidden for non-disability apps).
- Added mandatory **Prominent In-App Disclosures** (`ProminentDisclosureDialog.kt`) with affirmative consent BEFORE prompting for Accessibility, Usage Access, Local DNS VPN, or optional Device Admin.
- Upgraded `SafeStudyDnsVpnService` into a zero-telemetry local `/32` + `/128` DNS firewall filtering adult domains + unfiltered DoH bypass endpoints and forwarding cleanly via `family.adguard-dns.com:853` (and protected `94.140.14.15:53` fallback).

## 2. Google Play Console Declarations Required Before Production Rollout
1. **Release Artifact:** Upload `app/build/outputs/bundle/release/app-release.aab` built by `./gradlew bundleRelease`.
2. **Play Console -> App Content -> Privacy Policy & Data Safety:**
   - Declare **zero off-device collection** of Accessibility text, screen activity, app inventory, or DNS queries (all processing stays in `DeviceProtectedStorage` on-device).
3. **Play Console -> App Content -> Sensitive Permissions (`AccessibilityService`):**
   - Check parental control / authorized focus guard functionality (do NOT declare disability accessibility tool).
   - Provide an **unlisted YouTube demo video** (<90 seconds) clearly showing:
     1) Prominent In-App Disclosure screen for Accessibility (`"I Agree & Enable Service"`)
     2) Navigating to Android Accessibility settings to turn Swatantra on
     3) Active Shorts/Reels closing + Urge Surfing intervention + Guardian / Lockbox unlock protection.
4. **Play Console -> App Content -> Foreground Service Permissions (`specialUse`):**
   - Declare `specialUse` for `SwatantraWatchdogService` (active Focus Lockbox countdown + offline brown/pink noise) and `SafeStudyDnsVpnService` (on-device `family.adguard-dns.com` DNS filtering) + upload a short screen recording showing the persistent ongoing notifications.
5. **Play Console -> App Content -> `VpnService` & Organization Account:**
   - Declare local on-device DNS firewall for parental/wellbeing adult filtering with zero traffic monetization or remote routing.
6. **Play Console -> App Content -> `PACKAGE_USAGE_STATS`:**
   - Declare Digital Wellbeing / Screen Time Limits & Insights.
7. **Store Listing Copy Requirement:**
   - Explicitly mention in the Play Store app description that **Swatantra Focus** uses Android's `AccessibilityService` API strictly on-device to close short-form feeds (Shorts/Reels/Spotlight), block explicit content, enforce app limits, and protect active Strict Lockboxes / Guardian Locks from impulsive uninstallation.
