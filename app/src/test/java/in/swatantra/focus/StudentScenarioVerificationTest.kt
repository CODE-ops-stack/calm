package `in`.swatantra.focus

import `in`.swatantra.focus.classifier.FocusBucketClassifier
import `in`.swatantra.focus.classifier.clampEntertainmentLimitMinutes
import `in`.swatantra.focus.dpc.ParentTotpAuthenticator
import `in`.swatantra.focus.ledger.AmbientSoundMode
import `in`.swatantra.focus.ledger.FocusSanctuaryStore
import `in`.swatantra.focus.network.AdultDomainCatalog
import `in`.swatantra.focus.ui.theme.SwatantraColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * StudentScenarioVerificationTest
 *
 * Automated JVM JUnit4 scenario suite simulating 3 distinct student personas
 * across Swatantra v8.0's goal, focus timer, strict lockbox, Guardian auth,
 * entertainment cap, custom domain, Lecture Immunity, and R4 Zero-Harm flows.
 */
class StudentScenarioVerificationTest {

    private fun resolveRepoFile(vararg candidates: String): File {
        for (path in candidates) {
            val f = File(path)
            if (f.exists()) return f
        }
        return File(candidates[0])
    }

    // ─────────────────────────────────────────────────────────────────────────
    // STUDENT AGENT 1: Goal, Habit Contract, Thought Parking, Focus Progression & Brown Noise
    // ─────────────────────────────────────────────────────────────────────────
    @Test
    fun testStudent1GoalHabitThoughtParkAndUnclampedFocusProgression() {
        // 1. Habit contract rejects blank inputs and sanitizes valid inputs
        assertNull(
            "Blank IF trigger must be rejected",
            FocusSanctuaryStore.sanitizeHabitContract("   ", "Take 3 deep breaths"),
        )
        assertNull(
            "Blank THEN action must be rejected",
            FocusSanctuaryStore.sanitizeHabitContract("Feel bored", "   "),
        )
        val validHabit = FocusSanctuaryStore.sanitizeHabitContract(
            "  I feel stuck on Organic Chemistry  ",
            "  Park thought and surf urge for 60s  ",
        )
        assertNotNull("Valid habit contract must be accepted", validHabit)
        assertEquals("I feel stuck on Organic Chemistry", validHabit!!.first)

        // 2. Monotonic unique IDs prevent collision when two thoughts are parked in same millisecond
        val sameWallMs = 1_765_000_000_000L
        val id1 = FocusSanctuaryStore.nextUniqueThoughtId(sameWallMs, emptyList())
        val id2 = FocusSanctuaryStore.nextUniqueThoughtId(sameWallMs, listOf(id1))
        val id3 = FocusSanctuaryStore.nextUniqueThoughtId(sameWallMs, listOf(id1, id2))
        assertNotEquals("Rapid parked thoughts must never collide on ID", id1, id2)
        assertTrue("IDs must advance monotonically", id3 > id2 && id2 > id1)

        // 3. Normal 1s ticks accumulate whole focus minutes accurately without truncation loss or double-counting
        val totalMs = 25 * 60_000L // 25m Pomodoro
        var focusRem = totalMs
        var prevElapsed = 10_000L
        var creditedMins = 0
        var totalLoggedMins = 0

        // Simulate 1500 ticks of 1s each
        for (sec in 1..1500) {
            val nowElapsed = 10_000L + sec * 1000L
            val step = FocusSanctuaryStore.computeTimerStep(
                active = true,
                totalMs = totalMs,
                focusRemMs = focusRem,
                prevFocusElapsedMs = prevElapsed,
                lockRemMs = 0L,
                prevLockElapsedMs = nowElapsed,
                prevCreditedMins = creditedMins,
                nowElapsedMs = nowElapsed,
            )
            focusRem = step.nextFocusRemMs
            prevElapsed = nowElapsed
            creditedMins = step.nextCreditedMins
            totalLoggedMins += step.newlyEarnedMins
            if (sec < 1500) {
                assertFalse("Session must not finish before 25m", step.sessionJustFinished)
            } else {
                assertTrue("Session must finish at 25m", step.sessionJustFinished)
            }
        }
        assertEquals("25m session must credit exactly 25 minutes (zero truncation, zero double-count)", 25, totalLoggedMins)

        // 4. >2m Doze / screen-off gap (15 minutes = 900s) advances cleanly without 120s clamp
        val jumpStep = FocusSanctuaryStore.computeTimerStep(
            active = true,
            totalMs = 50 * 60_000L,
            focusRemMs = 50 * 60_000L,
            prevFocusElapsedMs = 1_000L,
            lockRemMs = 50 * 60_000L,
            prevLockElapsedMs = 1_000L,
            prevCreditedMins = 0,
            nowElapsedMs = 1_000L + 15 * 60_000L,
        )
        assertEquals("15m jump must advance remaining focus to 35m", 35 * 60_000L, jumpStep.nextFocusRemMs)
        assertEquals("15m jump must advance remaining lockbox to 35m", 35 * 60_000L, jumpStep.nextLockRemMs)
        assertEquals("15m jump must credit 15 minutes", 15, jumpStep.newlyEarnedMins)

        // 5. Cold reboot (nowElapsed < prevElapsed) produces delta=0 (never underflows or extends)
        val rebootStep = FocusSanctuaryStore.computeTimerStep(
            active = true,
            totalMs = 50 * 60_000L,
            focusRemMs = 35 * 60_000L,
            prevFocusElapsedMs = 901_000L,
            lockRemMs = 35 * 60_000L,
            prevLockElapsedMs = 901_000L,
            prevCreditedMins = 15,
            nowElapsedMs = 5_000L,
        )
        assertEquals("Reboot must preserve 35m remaining without underflow", 35 * 60_000L, rebootStep.nextFocusRemMs)

        // 6. Brown Noise ambient mode & HoldToCommitButton stale-closure fix check
        assertEquals("Brown Noise", AmbientSoundMode.BROWN_NOISE.title)
        val componentsSrc = resolveRepoFile(
            "app/src/main/java/in/swatantra/focus/ui/components/SwatantraComponents.kt",
            "src/main/java/in/swatantra/focus/ui/components/SwatantraComponents.kt",
        ).readText()
        assertTrue(
            "HoldToCommitButton must wrap onCommit with rememberUpdatedState",
            componentsSrc.contains("rememberUpdatedState(onCommit)"),
        )
    }

    // ─────────────────────────────────────────────────────────────────────────
    // STUDENT AGENT 2: Guardian-Locked Exam Student (Strict Lockbox, Expiry, PIN/TOTP/Recovery)
    // ─────────────────────────────────────────────────────────────────────────
    @Test
    fun testStudent2GuardianStrictLockboxExpiryAndAuthMatrix() {
        // 1. Timed Strict Lockbox expires cleanly after 50m without permanent Guardian lockout
        val expiredLockStep = FocusSanctuaryStore.computeTimerStep(
            active = true,
            totalMs = 50 * 60_000L,
            focusRemMs = 50 * 60_000L,
            prevFocusElapsedMs = 1_000L,
            lockRemMs = 50 * 60_000L,
            prevLockElapsedMs = 1_000L,
            prevCreditedMins = 0,
            nowElapsedMs = 1_000L + 50 * 60_000L,
        )
        assertEquals(0L, expiredLockStep.nextFocusRemMs)
        assertEquals(0L, expiredLockStep.nextLockRemMs)
        assertTrue("Session must finish at 50m", expiredLockStep.sessionJustFinished)
        assertTrue("Timed lockbox must signal expiry cleanly", expiredLockStep.lockJustExpired)

        // 2. FocusSanctuaryStore must clear mission_lock_active unconditionally on lockJustExpired
        val storeSrc = resolveRepoFile(
            "app/src/main/java/in/swatantra/focus/ledger/FocusSanctuaryStore.kt",
            "src/main/java/in/swatantra/focus/ledger/FocusSanctuaryStore.kt",
        ).readText()
        assertFalse(
            "SP-1 regression check: mission_lock_active clear must NOT be gated on !hasGuardianPinConfigured()",
            storeSrc.contains("if (!hasGuardianPinConfigured()) {\n                    legacyStudyPrefs"),
        )

        // 3. CommandDeckScreen must expose Guardian PIN/TOTP release even if !session.active when strictLockbox=true
        val commandDeckSrc = resolveRepoFile(
            "app/src/main/java/in/swatantra/focus/ui/screens/CommandDeckScreen.kt",
            "src/main/java/in/swatantra/focus/ui/screens/CommandDeckScreen.kt",
        ).readText()
        assertTrue(
            "CommandDeckScreen must render Guardian release button when strictLockbox=true even if !session.active",
            commandDeckSrc.contains("if (session.strictLockbox)") &&
                commandDeckSrc.contains("Guardian PIN / TOTP Emergency Release"),
        )

        // 4. GuardianScreen must prevent Self-Focus Strict Lockbox bypass
        val guardianSrc = resolveRepoFile(
            "app/src/main/java/in/swatantra/focus/ui/screens/GuardianScreen.kt",
            "src/main/java/in/swatantra/focus/ui/screens/GuardianScreen.kt",
        ).readText()
        assertTrue(
            "GuardianScreen must disable Guardian setup button during active Self-Focus lockbox",
            guardianSrc.contains("enabled = !(isStrictLockActive && !hasGuardianPin)"),
        )

        // 5. Wrong/valid PIN, live RFC 6238 TOTP & lowercase recovery key verification
        val secret = ParentTotpAuthenticator.generateBase32Secret(16)
        val nowMs = 1_765_000_000_000L
        val step = (nowMs / 1000L) / 30L
        val validTotp = ParentTotpAuthenticator.generateTotpForTimeStep(secret, step)
        val storedPinHash = ParentTotpAuthenticator.sha256Hex("123456")

        assertNotEquals("Wrong PIN hash must fail", storedPinHash, ParentTotpAuthenticator.sha256Hex("000000"))
        assertEquals("Valid PIN hash must match", storedPinHash, ParentTotpAuthenticator.sha256Hex("123456"))
        assertTrue("Valid live TOTP must verify", ParentTotpAuthenticator.verifyTotpCode(secret, validTotp, nowMs))
        assertFalse("Wrong TOTP must fail", ParentTotpAuthenticator.verifyTotpCode(secret, "999999", nowMs) && validTotp != "999999")

        val recovery = ParentTotpAuthenticator.generateRecoveryKey()
        val storedRecHash = ParentTotpAuthenticator.sha256Hex(ParentTotpAuthenticator.normalizeRecoveryKey(recovery))
        val enteredRecHash = ParentTotpAuthenticator.sha256Hex(ParentTotpAuthenticator.normalizeRecoveryKey(recovery.lowercase()))
        assertEquals("Lowercase recovery key must normalize and verify", storedRecHash, enteredRecHash)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // STUDENT AGENT 3: Distraction & Escape-Attempt Student (<1h Cap, Per-App Limit, Custom Domains, Lecture Immunity, Urge Credit)
    // ─────────────────────────────────────────────────────────────────────────
    @Test
    fun testStudent3EntertainmentCapPerAppLimitsCustomDomainsAndUrgeCredit() {
        // 1. Entertainment Cap <1h enforcement
        assertEquals(59, clampEntertainmentLimitMinutes(90))

        // 15m cap exhausted must block Instagram even when Instagram is NOT in explicit blockedPackages
        val (igBlocked, igReason) = FocusBucketClassifier.evaluateBlockDecision(
            pkg = "com.instagram.android",
            todayUsageMs = 0L,
            perAppLimitMins = 0,
            blockedPackages = setOf("com.netflix.mediaclient"),
            sessionActive = false,
            strictLockActive = false,
            modeLabel = "Deep Work",
            subject = "Physics",
            entLimitMins = 15,
            entExhausted = true,
            lectureImmunityEnabled = true,
        )
        assertTrue("Exhausted 15m entertainment cap must block Instagram", igBlocked)
        assertTrue("Block reason must reference Entertainment budget", igReason.contains("Entertainment budget"))

        // 0m Hard Blocked during Strict Lockbox must block Reddit/Instagram, while preserving YouTube when Lecture Immunity is ON
        val (ytImmuneBlocked, _) = FocusBucketClassifier.evaluateBlockDecision(
            pkg = "com.google.android.youtube",
            todayUsageMs = 0L,
            perAppLimitMins = 0,
            blockedPackages = emptySet(),
            sessionActive = true,
            strictLockActive = true,
            modeLabel = "Deep Work",
            subject = "Calculus",
            entLimitMins = 0,
            entExhausted = true,
            lectureImmunityEnabled = true,
        )
        assertFalse("YouTube must stay open for lectures when Lecture Immunity is ON and not explicitly blanket-blocked", ytImmuneBlocked)

        val (ytNoImmunityBlocked, _) = FocusBucketClassifier.evaluateBlockDecision(
            pkg = "com.google.android.youtube",
            todayUsageMs = 0L,
            perAppLimitMins = 0,
            blockedPackages = emptySet(),
            sessionActive = true,
            strictLockActive = true,
            modeLabel = "Deep Work",
            subject = "Calculus",
            entLimitMins = 0,
            entExhausted = true,
            lectureImmunityEnabled = false,
        )
        assertTrue("YouTube must be blocked under 0m Strict Lockbox when Lecture Immunity is OFF", ytNoImmunityBlocked)

        // 2. Per-app daily limit enforcement (e.g., 15m/day reached)
        val (limitBlocked, limitReason) = FocusBucketClassifier.evaluateBlockDecision(
            pkg = "com.discord",
            todayUsageMs = 16 * 60_000L,
            perAppLimitMins = 15,
            blockedPackages = emptySet(),
            sessionActive = false,
            strictLockActive = false,
            modeLabel = "Deep Work",
            subject = "Study",
            entLimitMins = 45,
            entExhausted = false,
            lectureImmunityEnabled = true,
        )
        assertTrue("Per-app 15m daily limit must block Discord at 16m", limitBlocked)
        assertTrue(limitReason.contains("Daily limit (15 min) reached"))

        // 3. Essential utilities (Dialer/Calculator) must never be blocked
        val (dialerBlocked, _) = FocusBucketClassifier.evaluateBlockDecision(
            pkg = "com.google.android.dialer",
            todayUsageMs = 999_999L,
            perAppLimitMins = 5,
            blockedPackages = setOf("com.google.android.dialer"),
            sessionActive = true,
            strictLockActive = true,
            modeLabel = "Deep Work",
            subject = "Exam",
            entLimitMins = 0,
            entExhausted = true,
            lectureImmunityEnabled = false,
        )
        assertFalse("Essential dialer utility must never be blocked", dialerBlocked)

        // 4. Custom blocked domains work in both DNS sinkhole & Accessibility browser URL inspection
        val customDomains = setOf("reddit.com", "twitch.tv")
        assertTrue(
            "DNS catalog must sinkhole custom domain subdomain old.reddit.com",
            AdultDomainCatalog.shouldSinkholeDomain(
                rawHost = "old.reddit.com",
                adultShieldActive = false,
                strictFocusActive = false,
                customBlockedHosts = customDomains,
            ),
        )
        assertTrue(
            "Accessibility browser check must catch https://www.reddit.com/r/all",
            AdultDomainCatalog.containsCustomBlockedDomain("https://www.reddit.com/r/all", customDomains),
        )
        assertFalse(
            "Unblocked educational domain ncert.nic.in must pass",
            AdultDomainCatalog.containsCustomBlockedDomain("https://ncert.nic.in/textbook.php", customDomains),
        )

        // 5. SafeUrlInterceptorActivity only credits Urge Surfed on MODE_URGE_SURF / MODE_REELS_BLOCK and supports recovery key
        val interceptorSrc = resolveRepoFile(
            "app/src/main/java/in/swatantra/focus/ui/SafeUrlInterceptorActivity.kt",
            "src/main/java/in/swatantra/focus/ui/SafeUrlInterceptorActivity.kt",
        ).readText()
        assertTrue(
            "SafeUrlInterceptorActivity must gate recordUrgeSurfed to MODE_URGE_SURF / MODE_REELS_BLOCK",
            interceptorSrc.contains("if (currentMode.value == MODE_URGE_SURF || currentMode.value == MODE_REELS_BLOCK)"),
        )
        assertTrue(
            "SafeUrlInterceptorActivity must support verifyRecoveryKey and emergencyLiftLockdownKeepDeviceOwner",
            interceptorSrc.contains("verifyRecoveryKey") &&
                interceptorSrc.contains("emergencyLiftLockdownKeepDeviceOwner"),
        )
    }

    // ─────────────────────────────────────────────────────────────────────────
    // R4 SAFETY, THEME, CRON SLOTS & QA SCRIPT INVARIANTS
    // ─────────────────────────────────────────────────────────────────────────
    @Test
    fun testR4SafetyThemeCronAndQaScriptInvariants() {
        // 1. Black & Yellow Material 3 colors preserved
        assertEquals(0xFF000000L, (SwatantraColors.TrueBlack.value shr 32).toLong() and 0xFFFFFFFFL)
        assertEquals(0xFFFACC15L, (SwatantraColors.SafetyYellow.value shr 32).toLong() and 0xFFFFFFFFL)

        // 2. Zero wipeData / wipeDevice in app/src/main and device_admin_policies.xml
        val mainSrcDir = resolveRepoFile("app/src/main", "src/main")
        mainSrcDir.walkTopDown().filter { it.isFile && (it.extension == "kt" || it.extension == "java" || it.extension == "xml") }
            .forEach { file ->
                val text = file.readText()
                assertFalse("R4 Zero-Harm violation: wipeData in ${file.name}", text.contains("wipeData", ignoreCase = true))
                assertFalse("R4 Zero-Harm violation: wipeDevice in ${file.name}", text.contains("wipeDevice", ignoreCase = true))
            }

        // 3. 4 daily IST cron slots unaltered in .github/workflows/swatantra-qa-emulator.yml
        val workflowFile = resolveRepoFile(
            ".github/workflows/swatantra-qa-emulator.yml",
            "../.github/workflows/swatantra-qa-emulator.yml",
        )
        assertTrue("Workflow file must exist", workflowFile.exists())
        val workflowTxt = workflowFile.readText()
        assertTrue("05:00 IST cron must remain", workflowTxt.contains("'30 23 * * *'"))
        assertTrue("12:00 IST cron must remain", workflowTxt.contains("'30 6 * * *'"))
        assertTrue("16:00 IST cron must remain", workflowTxt.contains("'30 10 * * *'"))
        assertTrue("20:00 IST cron must remain", workflowTxt.contains("'30 14 * * *'"))

        // 4. qa_agent_runner.sh has v8.0 APK & zero stale v7.1 XML selectors
        val qaScript = resolveRepoFile("scripts/qa_agent_runner.sh", "../scripts/qa_agent_runner.sh")
        assertTrue("scripts/qa_agent_runner.sh must exist", qaScript.exists())
        val qaTxt = qaScript.readText()
        assertTrue("qa_agent_runner.sh must reference dist/swatantra-v8.0-play.apk", qaTxt.contains("dist/swatantra-v8.0-play.apk"))
        val staleSelectors = listOf(
            "Select Study Apps for Lock Mode",
            "CONFIRM STUDY APPS",
            "SWATANTRA // ON A MISSION",
            "LOCK FAMILY NUMBERS",
            "UNINSTALL SWATANTRA",
            "MISSION STAND-DOWN",
            "TACTICAL INTERCEPT",
            "PRIORITY CHANNEL",
            "ARM IF-THEN DIRECTIVE",
            "SELECT MY STUDY APPS",
            "CHANGE FAMILY PIN",
            "swatantra-v7.1-release.apk",
        )
        for (stale in staleSelectors) {
            assertFalse("Stale v7.1 selector '$stale' must not remain in qa_agent_runner.sh", qaTxt.contains(stale))
        }

        // 5. Android 11+ package visibility regression check: HOME launcher query lives inside <queries>,
        //    and UniversalLectureInspector never ignores com.android.settings as FallbackHome.
        val manifestTxt = resolveRepoFile("app/src/main/AndroidManifest.xml", "src/main/AndroidManifest.xml").readText()
        val queriesBlock = manifestTxt.substringAfter("<queries>").substringBefore("</queries>")
        assertTrue(
            "<queries> must declare CATEGORY_HOME so resolveHomePackage() resolves the real launcher",
            queriesBlock.contains("android.intent.category.HOME"),
        )
        val inspectorTxt = resolveRepoFile(
            "app/src/main/java/in/swatantra/focus/lecture/UniversalLectureInspector.kt",
            "src/main/java/in/swatantra/focus/lecture/UniversalLectureInspector.kt",
        ).readText()
        assertTrue(
            "UniversalLectureInspector must never cache settingsAndInstallerPackages as home",
            inspectorTxt.contains("resolved !in settingsAndInstallerPackages"),
        )
    }
}
