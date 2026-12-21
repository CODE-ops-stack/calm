package `in`.swatantra.focus

import `in`.swatantra.focus.classifier.FocusBucketClassifier
import `in`.swatantra.focus.ledger.FocusSanctuaryStore
import `in`.swatantra.focus.ledger.FocusSchedule
import `in`.swatantra.focus.ledger.TimerMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Verifies all Regain-parity capabilities added natively on-device inside Swatantra Focus OS:
 * - TimerMode (Countdown, Pomodoro auto-break, Stopwatch)
 * - Smart Focus Schedules (same-day + overnight bedtime windows + day bitmasks)
 * - YouTube Study Mode allowlist matching & normalization
 * - Daily Focus Goal progress clamping
 * - Schedule-driven blocking in FocusBucketClassifier
 * - Home-screen Focus Widget manifest/layout wiring
 */
class RegainParityVerificationTest {

    private fun repoFile(vararg candidates: String): File =
        candidates.map(::File).firstOrNull { it.exists() } ?: File(candidates[0])

    @Test
    fun testFocusSchedulesSameDayAndOvernightWindows() {
        val morning = FocusSchedule(1L, "Morning Study", 6, 0, 8, 30, enabled = true, daysMask = 0b0011111) // Mon-Fri
        assertTrue("Mon 06:00 must be inside Morning Study", FocusSanctuaryStore.isWithinScheduleWindow(morning, 0, 6, 0))
        assertTrue("Fri 08:29 must be inside Morning Study", FocusSanctuaryStore.isWithinScheduleWindow(morning, 4, 8, 29))
        assertFalse("Fri 08:30 must be outside Morning Study", FocusSanctuaryStore.isWithinScheduleWindow(morning, 4, 8, 30))
        assertFalse("Sat 07:00 must be outside Mon-Fri schedule", FocusSanctuaryStore.isWithinScheduleWindow(morning, 5, 7, 0))
        assertFalse("Disabled schedule must never activate", FocusSanctuaryStore.isWithinScheduleWindow(morning.copy(enabled = false), 0, 7, 0))

        val bedtime = FocusSchedule(3L, "Bedtime Detox", 22, 30, 6, 0, enabled = true, daysMask = 127)
        assertTrue("23:15 must be inside overnight bedtime", FocusSanctuaryStore.isWithinScheduleWindow(bedtime, 0, 23, 15))
        assertTrue("05:59 must be inside overnight bedtime", FocusSanctuaryStore.isWithinScheduleWindow(bedtime, 1, 5, 59))
        assertFalse("06:00 must be outside overnight bedtime", FocusSanctuaryStore.isWithinScheduleWindow(bedtime, 1, 6, 0))
        assertFalse("14:00 must be outside overnight bedtime", FocusSanctuaryStore.isWithinScheduleWindow(bedtime, 1, 14, 0))
        assertEquals("06:05", FocusSanctuaryStore.formatScheduleTime(6, 5))
    }

    @Test
    fun testScheduleEnforcedByFocusBucketClassifier() {
        val (igBlocked, igReason) = FocusBucketClassifier.evaluateBlockDecision(
            pkg = "com.instagram.android",
            todayUsageMs = 0L,
            perAppLimitMins = 0,
            blockedPackages = emptySet(),
            sessionActive = false,
            strictLockActive = false,
            modeLabel = "Deep Work",
            subject = "Study",
            entLimitMins = 45,
            entExhausted = false,
            lectureImmunityEnabled = true,
            activeScheduleLabel = "Morning Deep Study",
        )
        assertTrue("Active schedule must block Instagram", igBlocked)
        assertTrue("Block reason must cite schedule label", igReason.contains("Morning Deep Study"))

        val (ytBlocked, _) = FocusBucketClassifier.evaluateBlockDecision(
            pkg = "com.google.android.youtube",
            todayUsageMs = 0L,
            perAppLimitMins = 0,
            blockedPackages = emptySet(),
            sessionActive = false,
            strictLockActive = false,
            modeLabel = "Deep Work",
            subject = "Study",
            entLimitMins = 45,
            entExhausted = false,
            lectureImmunityEnabled = true,
            activeScheduleLabel = "Morning Deep Study",
        )
        assertFalse("Active schedule must keep YouTube open when Lecture Immunity is ON", ytBlocked)
    }

    @Test
    fun testYouTubeStudyModeAllowlistAndDailyGoalProgress() {
        assertEquals("Physics Wallah", FocusSanctuaryStore.normalizeChannelName("  Physics|Wallah \n"))
        val channels = setOf("Physics Wallah", "3Blue1Brown", "Khan Academy")
        assertTrue(
            "Case-insensitive match must allow whitelisted channel",
            FocusSanctuaryStore.matchesYouTubeStudyAllowlist("Live now: physics wallah JEE batch", channels),
        )
        assertFalse(
            "Distracting entertainment video must not match allowlist",
            FocusSanctuaryStore.matchesYouTubeStudyAllowlist("Funny prank compilation 2026", channels),
        )
        assertEquals(0.5f, FocusSanctuaryStore.computeDailyGoalProgress(60, 120), 0.001f)
        assertEquals(1.0f, FocusSanctuaryStore.computeDailyGoalProgress(200, 120), 0.001f)
        assertEquals(0.0f, FocusSanctuaryStore.computeDailyGoalProgress(-10, 120), 0.001f)
        assertEquals(3, TimerMode.entries.size)
    }

    @Test
    fun testWidgetManifestAndZeroExtraPermissions() {
        val manifest = repoFile("app/src/main/AndroidManifest.xml", "src/main/AndroidManifest.xml").readText()
        assertTrue("Manifest must register SwatantraFocusWidget receiver", manifest.contains(".widget.SwatantraFocusWidget"))
        assertTrue("Manifest must handle APPWIDGET_UPDATE", manifest.contains("APPWIDGET_UPDATE"))
        assertFalse("Must not add SYSTEM_ALERT_WINDOW overlay permission unasked", manifest.contains("SYSTEM_ALERT_WINDOW"))
        assertTrue("Widget layout XML must exist", repoFile("app/src/main/res/layout/widget_swatantra_focus.xml", "src/main/res/layout/widget_swatantra_focus.xml").exists())
        assertTrue("Widget info XML must exist", repoFile("app/src/main/res/xml/swatantra_focus_widget_info.xml", "src/main/res/xml/swatantra_focus_widget_info.xml").exists())
    }
}
