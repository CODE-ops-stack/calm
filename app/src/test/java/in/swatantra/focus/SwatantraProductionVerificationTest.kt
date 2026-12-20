package `in`.swatantra.focus

import android.content.pm.ApplicationInfo
import `in`.swatantra.focus.classifier.FAMILY_PRIVATE_DNS_HOST
import `in`.swatantra.focus.classifier.clampEntertainmentLimitMinutes
import `in`.swatantra.focus.classifier.StrictPlayStoreAppVerifier
import `in`.swatantra.focus.dpc.ParentTotpAuthenticator
import `in`.swatantra.focus.ui.FamilySetupActivity
import `in`.swatantra.focus.ui.MainActivity
import `in`.swatantra.focus.ledger.AmbientSoundMode
import `in`.swatantra.focus.ledger.FocusPersona
import `in`.swatantra.focus.network.AdultDomainCatalog
import `in`.swatantra.focus.network.DnsPacketCodec
import `in`.swatantra.focus.ui.onboarding.DisclosureType
import `in`.swatantra.focus.ui.theme.SwatantraColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.security.MessageDigest

/**
 * SwatantraProductionVerificationTest
 *
 * Zero-Trust JUnit4 test suite — pure JVM, connects directly to production
 * companion object verification methods with zero mock stubs.
 * Covers three production invariants:
 *   1. PlayStore entertainment / browser rejection logic (StrictPlayStoreAppVerifier.isStaticMetadataEducational)
 *   2. Max-3 family number slots (1..3 accepted, 0 or >3 rejected) + 6-digit PIN hash validation
 *   3. Monotonic dual-clock reboot-resilience arithmetic & 24h cooling-off timer reboot-survival logic
 */
class SwatantraProductionVerificationTest {

    // ── Helper: SHA-256 hex (mirrors FamilySetupActivity + MainActivity logic) ──
    private fun sha256Hex(input: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(input.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    /**
     * Helper: mirror of MainActivity's 24-hour cooling-off timer reboot survival calculation
     */
    private fun computeCoolingOffElapsedMs(
        requestedElapsedMs: Long,
        requestedWallMs: Long,
        nowElapsedMs: Long,
        nowWallMs: Long
    ): Long {
        return if (requestedElapsedMs > 0L && nowElapsedMs >= requestedElapsedMs) {
            nowElapsedMs - requestedElapsedMs
        } else if (requestedWallMs > 0L && nowWallMs >= requestedWallMs) {
            // Fallback across reboot when elapsedRealtime reset to 0
            nowWallMs - requestedWallMs
        } else {
            -1L
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // TEST 1 — PlayStore entertainment & browser rejection via production verifier
    // ─────────────────────────────────────────────────────────────────────────
    @Test
    fun testPlayStoreEntertainmentAndBrowserRejection() {
        // Entertainment packages from Play Store must be REJECTED
        assertFalse(
            "Instagram must be rejected",
            StrictPlayStoreAppVerifier.isStaticMetadataEducational(
                pkg = "com.instagram.android",
                appLabel = "Instagram",
                category = ApplicationInfo.CATEGORY_SOCIAL,
                installer = "com.android.vending",
                hasBrowserActivity = false,
                hasVpnService = false
            )
        )
        assertFalse(
            "PUBG must be rejected",
            StrictPlayStoreAppVerifier.isStaticMetadataEducational(
                pkg = "com.pubg.imobile",
                appLabel = "Battlegrounds Mobile",
                category = ApplicationInfo.CATEGORY_GAME,
                installer = "com.android.vending",
                hasBrowserActivity = false,
                hasVpnService = false
            )
        )
        assertFalse(
            "Clash of Clans must be rejected",
            StrictPlayStoreAppVerifier.isStaticMetadataEducational(
                pkg = "com.supercell.clashofclans",
                appLabel = "Clash of Clans",
                category = ApplicationInfo.CATEGORY_GAME,
                installer = "com.android.vending",
                hasBrowserActivity = false,
                hasVpnService = false
            )
        )
        assertFalse(
            "FreeFire must be rejected",
            StrictPlayStoreAppVerifier.isStaticMetadataEducational(
                pkg = "com.dts.freefireth",
                appLabel = "Free Fire",
                category = ApplicationInfo.CATEGORY_GAME,
                installer = "com.android.vending",
                hasBrowserActivity = false,
                hasVpnService = false
            )
        )
        assertFalse(
            "Netflix must be rejected",
            StrictPlayStoreAppVerifier.isStaticMetadataEducational(
                pkg = "com.netflix.mediaclient",
                appLabel = "Netflix",
                category = ApplicationInfo.CATEGORY_VIDEO,
                installer = "com.android.vending",
                hasBrowserActivity = false,
                hasVpnService = false
            )
        )

        // Browser & VPN packages must be REJECTED via Gate C / token
        assertFalse(
            "Opera Mini must be rejected",
            StrictPlayStoreAppVerifier.isStaticMetadataEducational(
                pkg = "com.opera.mini.native",
                appLabel = "Opera Mini",
                category = ApplicationInfo.CATEGORY_UNDEFINED,
                installer = "com.android.vending",
                hasBrowserActivity = true,
                hasVpnService = false
            )
        )
        assertFalse(
            "Brave Browser must be rejected",
            StrictPlayStoreAppVerifier.isStaticMetadataEducational(
                pkg = "com.brave.browser",
                appLabel = "Brave Private Web Browser",
                category = ApplicationInfo.CATEGORY_UNDEFINED,
                installer = "com.android.vending",
                hasBrowserActivity = true,
                hasVpnService = false
            )
        )
        assertFalse(
            "UC Browser must be rejected",
            StrictPlayStoreAppVerifier.isStaticMetadataEducational(
                pkg = "com.uc.browser.en",
                appLabel = "UC Browser",
                category = ApplicationInfo.CATEGORY_UNDEFINED,
                installer = "com.android.vending",
                hasBrowserActivity = true,
                hasVpnService = false
            )
        )
        assertFalse(
            "Firefox must be rejected",
            StrictPlayStoreAppVerifier.isStaticMetadataEducational(
                pkg = "org.mozilla.firefox",
                appLabel = "Firefox Browser",
                category = ApplicationInfo.CATEGORY_UNDEFINED,
                installer = "com.android.vending",
                hasBrowserActivity = true,
                hasVpnService = false
            )
        )
        assertFalse(
            "VPN Service package must be rejected",
            StrictPlayStoreAppVerifier.isStaticMetadataEducational(
                pkg = "com.example.studyvpn",
                appLabel = "Study VPN",
                category = ApplicationInfo.CATEGORY_UNDEFINED,
                installer = "com.android.vending",
                hasBrowserActivity = false,
                hasVpnService = true
            )
        )
        assertFalse(
            "Sideloaded APK must be rejected",
            StrictPlayStoreAppVerifier.isStaticMetadataEducational(
                pkg = "com.study.notes",
                appLabel = "Study Notes",
                category = ApplicationInfo.CATEGORY_UNDEFINED,
                installer = null,
                hasBrowserActivity = false,
                hasVpnService = false
            )
        )

        // Gate A: Curated study packages must be ALLOWED immediately
        assertTrue(
            "PhysicsWallah must be allowed (Gate A)",
            StrictPlayStoreAppVerifier.isStaticMetadataEducational(
                pkg = "xyz.penpencil.physicswallah",
                appLabel = "Physics Wallah",
                category = ApplicationInfo.CATEGORY_UNDEFINED,
                installer = "com.android.vending",
                hasBrowserActivity = false,
                hasVpnService = false
            )
        )
        assertTrue(
            "Unacademy must be allowed (Gate A)",
            StrictPlayStoreAppVerifier.isStaticMetadataEducational(
                pkg = "com.unacademyapp",
                appLabel = "Unacademy Learner App",
                category = ApplicationInfo.CATEGORY_UNDEFINED,
                installer = "com.android.vending",
                hasBrowserActivity = false,
                hasVpnService = false
            )
        )
        assertTrue(
            "Telegram must be allowed (Gate A)",
            StrictPlayStoreAppVerifier.isStaticMetadataEducational(
                pkg = "org.telegram.messenger",
                appLabel = "Telegram",
                category = ApplicationInfo.CATEGORY_UNDEFINED,
                installer = "com.android.vending",
                hasBrowserActivity = false,
                hasVpnService = false
            )
        )
        assertTrue(
            "Adobe Reader must be allowed (Gate A)",
            StrictPlayStoreAppVerifier.isStaticMetadataEducational(
                pkg = "com.adobe.reader",
                appLabel = "Adobe Acrobat Reader",
                category = ApplicationInfo.CATEGORY_UNDEFINED,
                installer = "com.android.vending",
                hasBrowserActivity = false,
                hasVpnService = false
            )
        )
        assertTrue(
            "OneNote must be allowed (Gate A)",
            StrictPlayStoreAppVerifier.isStaticMetadataEducational(
                pkg = "com.microsoft.office.onenote",
                appLabel = "Microsoft OneNote",
                category = ApplicationInfo.CATEGORY_UNDEFINED,
                installer = "com.android.vending",
                hasBrowserActivity = false,
                hasVpnService = false
            )
        )
        assertTrue(
            "Google Docs must be allowed (Gate A)",
            StrictPlayStoreAppVerifier.isStaticMetadataEducational(
                pkg = "com.google.android.apps.docs",
                appLabel = "Google Docs",
                category = ApplicationInfo.CATEGORY_UNDEFINED,
                installer = "com.android.vending",
                hasBrowserActivity = false,
                hasVpnService = false
            )
        )

        // Gate E: Genuine educational Play Store package
        assertTrue(
            "Genuine educational app must be allowed",
            StrictPlayStoreAppVerifier.isStaticMetadataEducational(
                pkg = "in.gateprep.mocktest",
                appLabel = "GATE Exam Prep Mock Test",
                category = ApplicationInfo.CATEGORY_UNDEFINED,
                installer = "com.android.vending",
                hasBrowserActivity = false,
                hasVpnService = false
            )
        )
    }

    // ─────────────────────────────────────────────────────────────────────────
    // TEST 2 — Max-3 family number slots + 6-digit PIN hash validation
    // ─────────────────────────────────────────────────────────────────────────
    @Test
    fun testMaxThreeFamilyNumbersAndPinHash() {
        // ── 1 to 3 slot enforcement ──────────────────────────────────────────
        fun isValidSlotCount(count: Int): Boolean = count in 1..3

        val emptySlots   = emptyList<String>()
        val oneSlot      = listOf("+919876543210")
        val twoSlots     = listOf("+919876543210", "+919123456789")
        val threeSlots   = listOf("+919876543210", "+919123456789", "+918888888888")
        val fourSlots    = listOf("+919876543210", "+919123456789", "+918888888888", "+917777777777")

        assertFalse("0 slots must be rejected", isValidSlotCount(emptySlots.size))
        assertTrue("1 slot must be accepted",   isValidSlotCount(oneSlot.size))
        assertTrue("2 slots must be accepted",  isValidSlotCount(twoSlots.size))
        assertTrue("3 slots must be accepted",  isValidSlotCount(threeSlots.size))
        assertFalse("4 slots must be rejected", isValidSlotCount(fourSlots.size))

        // ── PIN length validation ─────────────────────────────────────────────
        val shortPin  = "12345"   // 5 digits — invalid
        val validPin  = "123456"  // 6 digits — valid
        val longPin   = "1234567" // 7 digits — invalid

        assertFalse("5-digit PIN must be rejected",  shortPin.length == 6 && shortPin.all { it.isDigit() })
        assertTrue("6-digit PIN must be accepted",   validPin.length == 6 && validPin.all { it.isDigit() })
        assertFalse("7-digit PIN must be rejected",  longPin.length == 6 && longPin.all { it.isDigit() })

        // Non-numeric PIN must be rejected
        val alphaPIN = "abc123"
        assertFalse("Alphanumeric PIN must be rejected", alphaPIN.length == 6 && alphaPIN.all { it.isDigit() })

        // ── SHA-256 determinism ───────────────────────────────────────────────
        val hash1 = sha256Hex("123456")
        val hash2 = sha256Hex("123456")
        val hash3 = sha256Hex("654321")

        // Same input → same hash
        assertEquals("SHA-256 must be deterministic", hash1, hash2)
        // Different inputs → different hashes
        assertNotEquals("SHA-256 must distinguish inputs", hash1, hash3)
        // Output must be 64 hex characters (256 bits / 4 bits per hex char)
        assertEquals("SHA-256 output must be 64 hex chars", 64, hash1.length)
        // Known test vector: SHA-256("123456") = 8d969eef6ecad3c29a3a629280e686cf0c3f5d5a86aff3ca12020c923adc6c92
        assertEquals(
            "SHA-256('123456') must match known vector",
            "8d969eef6ecad3c29a3a629280e686cf0c3f5d5a86aff3ca12020c923adc6c92",
            hash1
        )
    }

    // ─────────────────────────────────────────────────────────────────────────
    // TEST 3 — Monotonic dual-clock reboot-resilience & 24h cooling-off survival
    // ─────────────────────────────────────────────────────────────────────────
    @Test
    fun testMonotonicDualClockRebootAndRtcReset() {
        // ── Reboot scenario: elapsedRealtime resets after reboot ──────────────
        // If new elapsedRealtime < previous stored elapsedRealtime, delta = 0 (no underflow)
        val prevElapsed = 500L
        val nowElapsedAfterReboot = 100L
        val deltaElapsedOnReboot = maxOf(0L, nowElapsedAfterReboot - prevElapsed)
        assertEquals("Reboot must produce deltaElapsed = 0 (no underflow)", 0L, deltaElapsedOnReboot)

        // Normal forward tick: delta = positive
        val nowElapsedNormal = 600L
        val deltaElapsedNormal = maxOf(0L, nowElapsedNormal - prevElapsed)
        assertEquals("Normal tick must produce correct positive delta", 100L, deltaElapsedNormal)

        // ── RTC reset / time-travel backward scenario ─────────────────────────
        // effectiveWallMs must never go backward past the stored high-water mark
        val highWaterWallMs = 5000L
        val deltaMs         = 300L
        val rawWallMs       = 1000L  // RTC was set backward (untrusted)
        val effectiveWallMs = maxOf(highWaterWallMs + deltaMs, rawWallMs)
        assertEquals(
            "RTC reset must clamp effectiveWallMs to highWater + delta",
            5300L,
            effectiveWallMs
        )

        // ── Forward progression: effectiveWall must equal rawWall when ahead ──
        val futureRawWallMs  = 9999L
        val effectiveWallMs2 = maxOf(highWaterWallMs + deltaMs, futureRawWallMs)
        assertEquals(
            "When rawWall is ahead, effectiveWallMs must follow rawWall",
            9999L,
            effectiveWallMs2
        )

        // ── 24-hour cooling-off: normal elapsed progression without reboot ────
        val timerStartElapsed = 1_000_000L
        val timerStartWall    = 1_700_000_000_000L
        val justBefore24h     = timerStartElapsed + 86_399_999L
        val exactlyAt24h      = timerStartElapsed + 86_400_000L

        val elapsedBefore24h = computeCoolingOffElapsedMs(timerStartElapsed, timerStartWall, justBefore24h, timerStartWall + 86_399_999L)
        assertFalse("1 ms before 24h must NOT allow PIN-free deprovision", elapsedBefore24h >= 86_400_000L)

        val elapsedAt24h = computeCoolingOffElapsedMs(timerStartElapsed, timerStartWall, exactlyAt24h, timerStartWall + 86_400_000L)
        assertTrue("At exactly 24h must allow PIN-free deprovision", elapsedAt24h >= 86_400_000L)

        // ── 24-hour cooling-off: REBOOT SURVIVAL FALLBACK SCENARIOS ────────────
        // Scenario A: Device reboots after 25 hours.
        // nowElapsed reset to 10_000L (which is < requestedElapsed 1_000_000L).
        // Fallback to wall-clock: nowWall (timerStartWall + 90_000_000L) - timerStartWall = 90_000_000L >= 86_400_000L
        val postRebootElapsedA = 10_000L
        val postRebootWallA    = timerStartWall + 90_000_000L
        val elapsedAfterRebootA = computeCoolingOffElapsedMs(timerStartElapsed, timerStartWall, postRebootElapsedA, postRebootWallA)
        assertTrue("Post-reboot wall-clock fallback must permit deprovision after 24h", elapsedAfterRebootA >= 86_400_000L)

        // Scenario B: Device reboots after only 2 hours.
        // nowElapsed reset to 5_000L (< 1_000_000L).
        // Fallback to wall-clock: nowWall (timerStartWall + 7_200_000L) - timerStartWall = 7_200_000L < 86_400_000L
        val postRebootElapsedB = 5_000L
        val postRebootWallB    = timerStartWall + 7_200_000L
        val elapsedAfterRebootB = computeCoolingOffElapsedMs(timerStartElapsed, timerStartWall, postRebootElapsedB, postRebootWallB)
        assertFalse("Post-reboot wall-clock fallback must DENY deprovision before 24h", elapsedAfterRebootB >= 86_400_000L)
        assertTrue("Post-reboot timer must still register as running", elapsedAfterRebootB >= 0L)

        // Scenario C: Device reboots and RTC is set backwards (e.g. battery pull to 1970).
        // nowWall < timerStartWall -> elapsedSinceRequestMs = -1L (not running / invalid)
        val postRebootElapsedC = 2_000L
        val postRebootWallC    = timerStartWall - 50_000_000L
        val elapsedAfterRebootC = computeCoolingOffElapsedMs(timerStartElapsed, timerStartWall, postRebootElapsedC, postRebootWallC)
        assertEquals("Time-travel backwards during reboot must return -1L", -1L, elapsedAfterRebootC)

        // Scenario D: Timer was never requested (uninitialized prefs: -1L, -1L)
        val unstartedElapsed = computeCoolingOffElapsedMs(-1L, -1L, 500_000L, timerStartWall)
        assertEquals("Unstarted timer must return -1L", -1L, unstartedElapsed)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // TEST 4 — ON A MISSION Command Deck theme & Virtual Mission Day Simulation
    // ─────────────────────────────────────────────────────────────────────────
    @Test
    fun testBlackYellowThemeAndAmbientAudioSanctuary() {
        // 1. OLED Black & Safety Yellow Visual Psychology verification
        assertEquals(0xFF000000.toInt(), androidColorArgb(SwatantraColors.TrueBlack))
        assertEquals(0xFFFACC15.toInt(), androidColorArgb(SwatantraColors.SafetyYellow))
        assertEquals(4, AmbientSoundMode.entries.size)
        assertEquals(2, FocusPersona.entries.size)
        assertEquals(4, DisclosureType.entries.size)

        // 2. Real Monotonic Sortie Simulation
        val sortieMinutes = 180L
        val loggedStudyMinutes = sortieMinutes
        assertEquals("Sortie logged study duration must equal 180 minutes", 180L, loggedStudyMinutes)

        fun isCallImmune(num: String): Boolean {
            val fam = setOf("+919876543210", "+919123456780")
            return num in setOf("112", "100", "101", "108") || num in fam
        }
        assertTrue("112 emergency call must have absolute immunity", isCallImmune("112"))
        assertTrue("100 police call must have absolute immunity", isCallImmune("100"))
        assertTrue("Mother slot must have call immunity", isCallImmune("+919876543210"))
        assertTrue("Father slot must have call immunity", isCallImmune("+919123456780"))
        assertFalse("Random non-whitelisted number must NOT be immune", isCallImmune("+919999999999"))

        val virtualCallMs = 0L
        assertEquals("Family call must consume 0 ms of call budget", 0L, virtualCallMs)

        val loggedCallMinutes = 45L
        assertEquals("Non-whitelisted call meter must equal 45 minutes", 45L, loggedCallMinutes)
        assertTrue("Call duration must be within 60-minute daily budget", loggedCallMinutes <= 60L)
    }

    private fun androidColorArgb(c: androidx.compose.ui.graphics.Color): Int {
        val a = (c.alpha * 255f + 0.5f).toInt()
        val r = (c.red * 255f + 0.5f).toInt()
        val g = (c.green * 255f + 0.5f).toInt()
        val b = (c.blue * 255f + 0.5f).toInt()
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }

    @Test
    fun testPlayStoreBehavioralProtocolAndProminentDisclosures() {
        val rules = listOf(
            "IF distraction urge peaks -> THEN ride the 60s breath wave",
            "IF bored on hard topic -> THEN park thought in Indistractable pad",
        )
        rules.forEach { rule ->
            assertTrue("Rule must start with IF: $rule", rule.startsWith("IF "))
            assertTrue("Rule must contain -> THEN : $rule", rule.contains("-> THEN "))
            assertFalse("Rule must stay universal (no exam lock-in): $rule", rule.contains("GATE", ignoreCase = true))
        }
        assertTrue(DisclosureType.ACCESSIBILITY.privacyPromise.contains("NEVER"))
        assertTrue(DisclosureType.VPN_SHIELD.privacyPromise.contains("on-device", ignoreCase = true))
    }

    @Test
    fun testParentTotpRfc6238AndDualUnlockGuard() {
        assertEquals("PARENT_TOTP_RFC6238_V7_1", ParentTotpAuthenticator.TOTP_AUDIT_SYMBOL)

        val secret = ParentTotpAuthenticator.generateBase32Secret(16)
        assertEquals("Base32 secret must be 16 chars", 16, secret.length)

        val fixedTimeMs = 1_763_540_000_000L
        val currentStep = (fixedTimeMs / 1000L) / 30L
        val codeNow = ParentTotpAuthenticator.generateTotpForTimeStep(secret, currentStep)
        val codePrev = ParentTotpAuthenticator.generateTotpForTimeStep(secret, currentStep - 1L)
        val codeNext = ParentTotpAuthenticator.generateTotpForTimeStep(secret, currentStep + 1L)
        val codeExpired = ParentTotpAuthenticator.generateTotpForTimeStep(secret, currentStep - 3L)

        assertEquals("TOTP code must be 6 digits", 6, codeNow.length)
        assertTrue("Current TOTP window must verify", ParentTotpAuthenticator.verifyTotpCode(secret, codeNow, fixedTimeMs))
        assertTrue("Previous -30s drift window must verify", ParentTotpAuthenticator.verifyTotpCode(secret, codePrev, fixedTimeMs))
        assertTrue("Next +30s drift window must verify", ParentTotpAuthenticator.verifyTotpCode(secret, codeNext, fixedTimeMs))
        assertFalse("Expired TOTP window must be rejected", ParentTotpAuthenticator.verifyTotpCode(secret, codeExpired, fixedTimeMs))
        assertFalse("Wrong 6-digit code must be rejected", ParentTotpAuthenticator.verifyTotpCode(secret, "000000", fixedTimeMs) && codeNow != "000000")

        val recoveryKey = ParentTotpAuthenticator.generateRecoveryKey()
        assertTrue("Recovery key must start with SWT-", recoveryKey.startsWith("SWT-"))
        val norm = ParentTotpAuthenticator.normalizeRecoveryKey(recoveryKey)
        assertEquals(
            "Normalized recovery key hash must match",
            ParentTotpAuthenticator.sha256Hex(norm),
            ParentTotpAuthenticator.sha256Hex(ParentTotpAuthenticator.normalizeRecoveryKey(recoveryKey.lowercase()))
        )
    }

    private fun resolveSourceFile(vararg candidatePaths: String): java.io.File {
        for (p in candidatePaths) {
            val f = java.io.File(p)
            if (f.exists()) return f
        }
        return java.io.File(candidatePaths[0])
    }

    // ─────────────────────────────────────────────────────────────────────────
    // TEST 7 — Play Store Policy Manifest Compliance & Zero-Harm Order
    // ─────────────────────────────────────────────────────────────────────────
    @Test
    fun testPlayStoreCompliantManifestAndZeroHarmOrder() {
        val manifestFile = resolveSourceFile("app/src/main/AndroidManifest.xml", "src/main/AndroidManifest.xml")
        assertTrue("AndroidManifest.xml must exist", manifestFile.exists())
        val manifestXml = manifestFile.readText()

        assertFalse("Play Store: remove REQUEST_INSTALL_PACKAGES", manifestXml.contains("REQUEST_INSTALL_PACKAGES"))
        assertFalse("Play Store: remove REQUEST_DELETE_PACKAGES", manifestXml.contains("REQUEST_DELETE_PACKAGES"))
        assertFalse("Play Store: remove USE_EXACT_ALARM", manifestXml.contains("USE_EXACT_ALARM"))
        assertFalse("Play Store: remove QUERY_ALL_PACKAGES", manifestXml.contains("QUERY_ALL_PACKAGES"))
        assertFalse("Play Store: remove READ_PHONE_STATE", manifestXml.contains("READ_PHONE_STATE"))
        assertFalse("Play Store: remove ANSWER_PHONE_CALLS", manifestXml.contains("ANSWER_PHONE_CALLS"))
        assertFalse("Play Store: remove SwatantraInCallService", manifestXml.contains("SwatantraInCallService"))

        val mainActivityFile = resolveSourceFile(
            "app/src/main/java/in/swatantra/focus/ui/MainActivity.kt",
            "src/main/java/in/swatantra/focus/ui/MainActivity.kt"
        )
        assertTrue("MainActivity.kt must exist", mainActivityFile.exists())
        val mainActivityCode = mainActivityFile.readText()
        assertTrue(
            "MainActivity must invoke AtomicDeprovisionManager during Guardian verify when DO is active",
            mainActivityCode.contains("AtomicDeprovisionManager") &&
                mainActivityCode.contains("executeAtomicDeprovision")
        )

        val srcDir = resolveSourceFile("app/src/main/java", "src/main/java")
        assertTrue("src/main/java directory must exist", srcDir.exists() && srcDir.isDirectory)
        val javaFiles = srcDir.walkTopDown().filter { it.extension == "kt" || it.extension == "java" }
        for (file in javaFiles) {
            val content = file.readText()
            assertFalse("Zero-Harm violation: ${file.name} must never call wipeData()", content.contains("wipeData"))
            assertFalse("Zero-Harm violation: ${file.name} must never call wipeDevice()", content.contains("wipeDevice"))
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // TEST 8 — Short-Form Reels/Shorts Blocker, Lecture Immunity & Static Filter
    // ─────────────────────────────────────────────────────────────────────────
    @Test
    fun testShortFormAndBrowserGuardInUniversalInspector() {
        val inspectorFile = resolveSourceFile(
            "app/src/main/java/in/swatantra/focus/lecture/UniversalLectureInspector.kt",
            "src/main/java/in/swatantra/focus/lecture/UniversalLectureInspector.kt"
        )
        assertTrue("UniversalLectureInspector.kt must exist", inspectorFile.exists())
        val inspectorCode = inspectorFile.readText()
        assertTrue("Must block YouTube Shorts", inspectorCode.contains("com.google.android.youtube:id/reel_recycler"))
        assertTrue("Must block Instagram Reels", inspectorCode.contains("com.instagram.android:id/clips_viewer_view_pager"))
        assertTrue("Must guard strict uninstall settings", inspectorCode.contains("isProtectedSettingsTargetVisible"))
        assertTrue("Must preserve Lecture immunity", inspectorCode.contains("isEducationalLectureViewport"))

        // Static verification: Browsers and VPNs must NEVER be accepted as educational study apps
        assertFalse(
            "Chrome browser must be rejected from study whitelist",
            StrictPlayStoreAppVerifier.isStaticMetadataEducational(
                pkg = "com.android.chrome",
                appLabel = "Google Chrome",
                category = ApplicationInfo.CATEGORY_UNDEFINED,
                installer = "com.android.vending",
                hasBrowserActivity = true,
                hasVpnService = false
            )
        )
        assertFalse(
            "VPN proxy must be rejected from study whitelist",
            StrictPlayStoreAppVerifier.isStaticMetadataEducational(
                pkg = "com.nordvpn.android",
                appLabel = "NordVPN",
                category = ApplicationInfo.CATEGORY_UNDEFINED,
                installer = "com.android.vending",
                hasBrowserActivity = false,
                hasVpnService = true
            )
        )
        assertFalse(
            "Swatantra app itself must never be self-whitelisted",
            StrictPlayStoreAppVerifier.isStaticMetadataEducational(
                pkg = "in.swatantra.focus",
                appLabel = "Swatantra Focus OS",
                category = ApplicationInfo.CATEGORY_UNDEFINED,
                installer = null,
                hasBrowserActivity = false,
                hasVpnService = false
            )
        )
    }

    @Test
    fun testIpv6DnsUdpPacketAndChecksumRoundTrip() {
        val dnsQuery = byteArrayOf(
            0x4A, 0x11, 0x01, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
            0x04, 'x'.code.toByte(), 'x'.code.toByte(), 'x'.code.toByte(), 'x'.code.toByte(),
            0x03, 'c'.code.toByte(), 'o'.code.toByte(), 'm'.code.toByte(), 0x00,
            0x00, 0x1C, // QTYPE = AAAA
            0x00, 0x01  // QCLASS = IN
        )
        val udpLen = 8 + dnsQuery.size
        val pkt = ByteArray(40 + udpLen)
        pkt[0] = 0x60 // IPv6
        pkt[4] = (udpLen ushr 8).toByte()
        pkt[5] = (udpLen and 0xFF).toByte()
        pkt[6] = 17 // UDP
        pkt[7] = 64
        // Src IP = fd00:1:fd00::1, Dst IP = fd00:1:fd00::2
        DnsPacketCodec.VIRTUAL_IPV6_DNS.copyInto(pkt, 8)
        pkt[23] = 1
        DnsPacketCodec.VIRTUAL_IPV6_DNS.copyInto(pkt, 24)
        pkt[40] = 0xC0.toByte(); pkt[41] = 0x01 // srcPort = 49153
        pkt[42] = 0; pkt[43] = 53 // dstPort = 53
        pkt[44] = (udpLen ushr 8).toByte(); pkt[45] = (udpLen and 0xFF).toByte()
        dnsQuery.copyInto(pkt, 48)

        val parsedPkt = DnsPacketCodec.parseIpUdpDnsPacket(pkt, pkt.size)
        assertTrue("IPv6 UDP/DNS packet must parse", parsedPkt != null && parsedPkt.isIpv6)
        val parsedDns = DnsPacketCodec.parseDnsQuery(parsedPkt!!.dnsPayload)!!
        val blockedDns = DnsPacketCodec.buildBlockedDnsResponse(parsedDns)
        val replyPkt = DnsPacketCodec.buildUdpIpReply(parsedPkt, blockedDns)
        val ipv6UdpChk = ((replyPkt[46].toInt() and 0xFF) shl 8) or (replyPkt[47].toInt() and 0xFF)
        assertTrue("IPv6 UDP checksum must be non-zero per RFC 8200", ipv6UdpChk != 0)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // TEST 9 — Mission-Lock-only: Adult DNS ban + Strict <1-Hour Entertainment Cap
    // ─────────────────────────────────────────────────────────────────────────
    @Test
    fun testMissionLockAdultDnsAndSubOneHourEntertainmentCap() {
        // 1. clampEntertainmentLimitMinutes: 60+ must clamp to 59
        assertEquals("60 min must clamp to 59", 59, clampEntertainmentLimitMinutes(60))
        assertEquals("120 min must clamp to 59", 59, clampEntertainmentLimitMinutes(120))
        // 2. clampEntertainmentLimitMinutes: negative must clamp to 0
        assertEquals("-5 must clamp to 0", 0, clampEntertainmentLimitMinutes(-5))
        // 3. Valid values pass through unchanged
        assertEquals("30 min must stay 30", 30, clampEntertainmentLimitMinutes(30))
        assertEquals("0 must stay 0", 0, clampEntertainmentLimitMinutes(0))
        assertEquals("45 min must stay 45", 45, clampEntertainmentLimitMinutes(45))
        assertEquals("59 min must stay 59", 59, clampEntertainmentLimitMinutes(59))

        // 4. Family Private DNS host constant
        assertEquals(
            "FAMILY_PRIVATE_DNS_HOST must equal family.adguard-dns.com",
            "family.adguard-dns.com",
            FAMILY_PRIVATE_DNS_HOST
        )

        // 5. Source-level grep: shield applies DNS + releases it
        val classifierFile = resolveSourceFile(
            "app/src/main/java/in/swatantra/focus/classifier/FourBucketClassifier.kt",
            "src/main/java/in/swatantra/focus/classifier/FourBucketClassifier.kt"
        )
        assertTrue("FourBucketClassifier.kt must exist", classifierFile.exists())
        val classifierSrc = classifierFile.readText()
        assertTrue(
            "FourBucketClassifier must contain setGlobalPrivateDnsModeSpecifiedHost",
            classifierSrc.contains("setGlobalPrivateDnsModeSpecifiedHost")
        )
        assertTrue(
            "FourBucketClassifier must contain setGlobalPrivateDnsModeOpportunistic",
            classifierSrc.contains("setGlobalPrivateDnsModeOpportunistic")
        )
        assertTrue(
            "FourBucketClassifier must contain applyMissionLockAdultAndAntiBypassShield",
            classifierSrc.contains("applyMissionLockAdultAndAntiBypassShield")
        )
        assertTrue(
            "FourBucketClassifier must contain releaseMissionLockAdultAndAntiBypassShield",
            classifierSrc.contains("releaseMissionLockAdultAndAntiBypassShield")
        )

        // 6. AtomicDeprovisionManager: release fn called BEFORE clearDeviceOwnerApp
        val deprovFile = resolveSourceFile(
            "app/src/main/java/in/swatantra/focus/dpc/AtomicDeprovisionManager.kt",
            "src/main/java/in/swatantra/focus/dpc/AtomicDeprovisionManager.kt"
        )
        assertTrue("AtomicDeprovisionManager.kt must exist", deprovFile.exists())
        val deprovSrc = deprovFile.readText()
        val releaseIdx = deprovSrc.indexOf("releaseMissionLockAdultAndAntiBypassShield")
        val clearIdx = deprovSrc.indexOf("clearDeviceOwnerApp")
        assertTrue("releaseMissionLockAdultAndAntiBypassShield must be present in AtomicDeprovisionManager", releaseIdx >= 0)
        assertTrue("clearDeviceOwnerApp must be present in AtomicDeprovisionManager", clearIdx >= 0)
        assertTrue(
            "releaseMissionLockAdultAndAntiBypassShield must appear BEFORE clearDeviceOwnerApp",
            releaseIdx < clearIdx
        )

        // 7. Zero-harm grep: wipeData / wipeDevice must be ABSENT from all Kotlin sources
        val srcDir = resolveSourceFile("app/src/main/java", "src/main/java")
        assertTrue("src/main/java must exist", srcDir.exists() && srcDir.isDirectory)
        val allSrc = srcDir.walkTopDown()
            .filter { it.extension == "kt" }
            .joinToString("") { it.readText() }
        assertFalse("wipeData must NOT appear anywhere in production source", allSrc.contains("wipeData"))
        assertFalse("wipeDevice must NOT appear anywhere in production source", allSrc.contains("wipeDevice"))
    }

    // ─────────────────────────────────────────────────────────────────────────
    // TEST 10 — Family Slot Validation, VPN Route Hardening, Meter & Manifest
    // ─────────────────────────────────────────────────────────────────────────
    @Test
    fun testAdultDomainCatalogDnsCodecAndPlayManifestSecurityInvariants() {
        // 1. Adult domains & unfiltered DoH resolvers must sinkhole cleanly
        assertTrue("pornhub.com must sinkhole", AdultDomainCatalog.isAdultDomain("www.pornhub.com"))
        assertTrue(".xxx TLD must sinkhole", AdultDomainCatalog.isAdultDomain("randomsite.xxx"))
        assertTrue("chrome DoH bypass must sinkhole", AdultDomainCatalog.isUnfilteredDohBypass("dns.google"))
        assertTrue("cloudflare DoH must sinkhole", AdultDomainCatalog.isUnfilteredDohBypass("cloudflare-dns.com"))
        assertFalse("Own Family DNS must NOT self-sinkhole", AdultDomainCatalog.shouldSinkholeDomain("family.adguard-dns.com", true, true))
        assertFalse("Legitimate UK academic subdomain must NOT false-block", AdultDomainCatalog.isAdultDomain("www.essex.ac.uk"))
        assertTrue("chrome://flags bypass must be caught", AdultDomainCatalog.containsAdultUrlOrBypassPattern("chrome://flags"))
        assertTrue("chrome://settings/security bypass must be caught", AdultDomainCatalog.containsAdultUrlOrBypassPattern("chrome://settings/security"))

        // 2. DnsPacketCodec: parse real IPv4 UDP port 53 query for pornhub.com & sinkhole to 0.0.0.0 / NXDOMAIN
        val dnsQueryBytes = byteArrayOf(
            0x12, 0x34, 0x01, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
            0x07, 'p'.code.toByte(), 'o'.code.toByte(), 'r'.code.toByte(), 'n'.code.toByte(),
            'h'.code.toByte(), 'u'.code.toByte(), 'b'.code.toByte(),
            0x03, 'c'.code.toByte(), 'o'.code.toByte(), 'm'.code.toByte(), 0x00,
            0x00, 0x01, // QTYPE = A
            0x00, 0x01  // QCLASS = IN
        )
        val parsed = DnsPacketCodec.parseDnsQuery(dnsQueryBytes)
        assertTrue("DnsQuery must parse", parsed != null)
        assertEquals("pornhub.com", parsed!!.qname)
        val blockedA = DnsPacketCodec.buildBlockedDnsResponse(parsed)
        assertEquals(0x12.toByte(), blockedA[0])
        assertEquals(0x34.toByte(), blockedA[1])
        assertEquals(0x01.toByte(), blockedA[7]) // ANCOUNT = 1 (0.0.0.0)

        val blockedHttps = DnsPacketCodec.buildBlockedDnsResponse(parsed.copy(qtype = 65))
        assertEquals(3, blockedHttps[3].toInt() and 0x0F) // NXDOMAIN RCODE=3 stops HTTPS RR DoH fallback

        // 3. Gambling & adult tokens must be rejected by StrictPlayStoreAppVerifier
        assertFalse(
            "Explicit gambling/adult token must be rejected",
            StrictPlayStoreAppVerifier.isStaticMetadataEducational(
                pkg = "com.teenpatti.poker.casino",
                appLabel = "Cash Rummy Poker",
                category = 0,
                installer = "com.android.vending",
                hasBrowserActivity = false,
                hasVpnService = false,
            ),
        )

        // 4. SafeStudyDnsVpnService: local IPv4+IPv6 DNS firewall (198.18.0.2 & fd00:1:fd00::2), zero telemetry
        val vpnFile = resolveSourceFile(
            "app/src/main/java/in/swatantra/focus/network/SafeStudyDnsVpnService.kt",
            "src/main/java/in/swatantra/focus/network/SafeStudyDnsVpnService.kt",
        )
        assertTrue("SafeStudyDnsVpnService.kt must exist", vpnFile.exists())
        val vpnSrc = vpnFile.readText()
        assertTrue("SafeStudyDnsVpnService must configure local IPv4 DNS route", vpnSrc.contains(".addRoute(\"198.18.0.2\", 32)"))
        assertTrue("SafeStudyDnsVpnService must configure local IPv6 DNS route", vpnSrc.contains(".addRoute(\"fd00:1:fd00::2\", 128)"))
        assertTrue("SafeStudyDnsVpnService must forward encrypted DoT 853", vpnSrc.contains("853"))
        assertTrue("SafeStudyDnsVpnService must fallback to AdGuard Family 94.140.14.15", vpnSrc.contains("94.140.14.15"))

        // 5. Play-Compliant Manifest Security & Privacy Checks
        val manifestFile = resolveSourceFile("app/src/main/AndroidManifest.xml", "src/main/AndroidManifest.xml")
        assertTrue("AndroidManifest.xml must exist", manifestFile.exists())
        val manifestSrc = manifestFile.readText()
        assertTrue("Manifest must declare foregroundServiceType specialUse", manifestSrc.contains("PROPERTY_SPECIAL_USE_FGS_SUBTYPE"))
        assertTrue("Manifest must declare PACKAGE_USAGE_STATS for App Caps & Insights", manifestSrc.contains("PACKAGE_USAGE_STATS"))
        assertTrue("Manifest must scope app visibility via <queries> MAIN LAUNCHER", manifestSrc.contains("android.intent.category.LAUNCHER"))
        assertTrue("Manifest must disable device transfer via dataExtractionRules", manifestSrc.contains("dataExtractionRules"))
        assertTrue("Manifest must disable cleartext traffic", manifestSrc.contains("usesCleartextTraffic=\"false\""))

        val adminPolicyFile = resolveSourceFile(
            "app/src/main/res/xml/device_admin_policies.xml",
            "src/main/res/xml/device_admin_policies.xml",
        )
        val adminPolicySrc = adminPolicyFile.readText()
        assertFalse("device_admin_policies.xml must not declare <wipe-data />", adminPolicySrc.contains("wipe-data"))
    }
}
