package `in`.swatantra.focus.ledger

import android.content.Context
import android.os.SystemClock
import `in`.swatantra.focus.dpc.ParentTotpAuthenticator
import java.time.LocalDate
import java.time.LocalDateTime

enum class FocusPersona {
    SELF_FOCUS,
    GUARDIAN_LOCK,
}

enum class TimerMode(val label: String) {
    COUNTDOWN("Countdown"),
    POMODORO("Pomodoro"),
    STOPWATCH("Stopwatch"),
}

data class FocusSchedule(
    val id: Long,
    val label: String,
    val startHour: Int,
    val startMinute: Int,
    val endHour: Int,
    val endMinute: Int,
    val enabled: Boolean,
    val daysMask: Int = 127, // bit 0=Mon .. bit 6=Sun
)

enum class AmbientSoundMode(val title: String, val subtitle: String) {
    OFF("Silent Sanctuary", "Zero audio"),
    BROWN_NOISE("Brown Noise", "Deep low-frequency mask (-6dB/oct)"),
    PINK_NOISE("Pink Noise", "Balanced library acoustics"),
    WARM_RAIN("Warm Rain", "Natural storm modulation"),
}

data class ParkedThought(
    val id: Long,
    val triggerTag: String,
    val note: String,
    val wallTimeMs: Long,
)

data class FocusSessionState(
    val active: Boolean,
    val strictLockbox: Boolean,
    val modeLabel: String,
    val subject: String,
    val totalMs: Long,
    val remainingMs: Long,
    val lockboxRemainingMs: Long,
    val timerMode: TimerMode = TimerMode.COUNTDOWN,
    val isBreakPhase: Boolean = false,
    val stopwatchElapsedMs: Long = 0L,
    val pomodoroBreakMins: Int = 5,
)

/**
 * Unified Device-Protected state store for Swatantra Focus v8 (Play Store + Optional DO Dual Mode).
 * Coordinates monotonic timers, adult DNS policy, short-form toggles, custom limits,
 * behavioral psychology USP data, and Google Play Prominent Disclosure consents.
 */
class FocusSanctuaryStore(context: Context) {

    private val deContext: Context = context.createDeviceProtectedStorageContext()
    private val prefs = deContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val legacyStudyPrefs = deContext.getSharedPreferences("dynamic_study_whitelist_de", Context.MODE_PRIVATE)
    private val guardianPrefs = deContext.getSharedPreferences("call_engine_de", Context.MODE_PRIVATE)
    val legacyLedger = MonotonicDualClockLedger(deContext)

    companion object {
        private const val PREFS_NAME = "swatantra_sanctuary_v8_de"

        private const val KEY_ONBOARDING_DONE = "onboarding_done"
        private const val KEY_PERSONA = "focus_persona"

        // Prominent Disclosures (Play Store Mandatory Consent Records)
        private const val KEY_CONSENT_ACCESSIBILITY = "consent_accessibility_v1"
        private const val KEY_CONSENT_USAGE_STATS = "consent_usage_stats_v1"
        private const val KEY_CONSENT_VPN = "consent_vpn_v1"
        private const val KEY_CONSENT_DEVICE_ADMIN = "consent_device_admin_v1"

        // Protection Shields
        private const val KEY_ADULT_SHIELD = "adult_shield_always_on"
        private const val KEY_BLOCK_YT_SHORTS = "block_yt_shorts"
        private const val KEY_BLOCK_IG_REELS = "block_ig_reels"
        private const val KEY_BLOCK_FB_REELS = "block_fb_reels"
        private const val KEY_BLOCK_SNAP_SPOTLIGHT = "block_snap_spotlight"
        private const val KEY_LECTURE_IMMUNITY = "lecture_immunity"
        private const val KEY_STRICT_UNINSTALL_GUARD = "strict_uninstall_guard"
        private const val KEY_BLOCKED_PACKAGES = "blocked_packages"
        private const val KEY_CUSTOM_DOMAINS = "custom_blocked_domains"
        private const val KEY_APP_LIMITS = "per_app_limits_csv"

        // Monotonic Focus & Strict Lockbox Timer
        private const val KEY_FOCUS_ACTIVE = "focus_active"
        private const val KEY_FOCUS_STRICT = "focus_strict_lockbox"
        private const val KEY_FOCUS_MODE_LABEL = "focus_mode_label"
        private const val KEY_FOCUS_SUBJECT = "focus_subject"
        private const val KEY_FOCUS_TOTAL_MS = "focus_total_ms"
        private const val KEY_FOCUS_REMAINING_MS = "focus_remaining_ms"
        private const val KEY_FOCUS_LAST_ELAPSED = "focus_last_elapsed"
        private const val KEY_FOCUS_CREDITED_MINS = "focus_credited_mins"
        private const val KEY_LOCKBOX_REMAINING_MS = "lockbox_remaining_ms"
        private const val KEY_LOCKBOX_LAST_ELAPSED = "lockbox_last_elapsed"
        private const val KEY_AUDIO_MODE = "ambient_audio_mode"

        // Behavioral Psychology USP (Indistractable / Atomic Habits / Dopamine Nation)
        private const val KEY_HABIT_TRIGGER = "habit_if_trigger"
        private const val KEY_HABIT_ACTION = "habit_then_action"
        private const val KEY_PARKED_THOUGHTS = "parked_thoughts_lines"
        private const val KEY_URGES_SURFED = "urges_surfed_count"
        private const val KEY_URGES_BYPASSED = "urges_bypassed_count"
        private const val KEY_DNS_BLOCKS = "dns_adult_blocks_count"
        private const val KEY_REELS_BLOCKS = "reels_blocked_count"
        private const val KEY_MINUTES_RECLAIMED = "minutes_reclaimed_total"
        private const val KEY_SESSIONS_COMPLETED = "focus_sessions_completed"
        private const val KEY_STREAK_DAYS = "focus_streak_days"
        private const val KEY_LAST_ACTIVE_DAY = "last_active_epoch_day"
        private const val KEY_DAILY_FOCUS_PREFIX = "daily_focus_mins_"
        private const val KEY_DAILY_GOAL_MINS = "daily_focus_goal_mins"
        private const val KEY_SUBJECT_MINUTES = "subject_focus_mins_csv"
        private const val KEY_TIMER_MODE = "focus_timer_mode"
        private const val KEY_IS_BREAK_PHASE = "focus_is_break_phase"
        private const val KEY_STOPWATCH_ELAPSED_MS = "focus_stopwatch_elapsed_ms"
        private const val KEY_POMODORO_BREAK_MINS = "focus_pomodoro_break_mins"
        private const val KEY_FOCUS_SCHEDULES = "focus_schedules_lines"
        private const val KEY_YT_STUDY_MODE = "yt_study_mode_enabled"
        private const val KEY_YT_ALLOWED_CHANNELS = "yt_allowed_channels"

        internal fun isWithinScheduleWindow(
            schedule: FocusSchedule,
            dayIndexMonZero: Int,
            hour: Int,
            minute: Int,
        ): Boolean {
            if (!schedule.enabled) return false
            val cur = hour.coerceIn(0, 23) * 60 + minute.coerceIn(0, 59)
            val start = schedule.startHour.coerceIn(0, 23) * 60 + schedule.startMinute.coerceIn(0, 59)
            val end = schedule.endHour.coerceIn(0, 23) * 60 + schedule.endMinute.coerceIn(0, 59)
            if (start == end) return false
            val todayBit = 1 shl (dayIndexMonZero.mod(7))
            val prevBit = 1 shl ((dayIndexMonZero - 1).mod(7))
            return if (start < end) {
                (schedule.daysMask and todayBit) != 0 && cur in start until end
            } else {
                // Overnight schedule (e.g. 22:30 -> 06:00)
                val inLatePart = (schedule.daysMask and todayBit) != 0 && cur >= start
                val inEarlyPart = (schedule.daysMask and prevBit) != 0 && cur < end
                inLatePart || inEarlyPart
            }
        }

        internal fun formatScheduleTime(hour: Int, minute: Int): String =
            String.format(java.util.Locale.US, "%02d:%02d", hour.coerceIn(0, 23), minute.coerceIn(0, 59))

        internal fun normalizeChannelName(raw: String): String =
            raw.trim().replace("|", " ").replace("\n", " ").take(48)

        internal fun matchesYouTubeStudyAllowlist(textBlob: String, allowedChannels: Set<String>): Boolean {
            if (allowedChannels.isEmpty() || textBlob.isBlank()) return false
            val lower = textBlob.lowercase()
            return allowedChannels.any { channel ->
                val clean = channel.trim().lowercase()
                clean.length >= 2 && lower.contains(clean)
            }
        }

        internal fun computeDailyGoalProgress(todayMinutes: Int, goalMinutes: Int): Float {
            val safeGoal = goalMinutes.coerceAtLeast(15)
            return (todayMinutes.coerceAtLeast(0).toFloat() / safeGoal.toFloat()).coerceIn(0f, 1f)
        }

        internal data class FocusStepResult(
            val nextFocusRemMs: Long,
            val nextLockRemMs: Long,
            val nextCreditedMins: Int,
            val newlyEarnedMins: Int,
            val sessionJustFinished: Boolean,
            val lockJustExpired: Boolean,
        )

        internal fun computeTimerStep(
            active: Boolean,
            totalMs: Long,
            focusRemMs: Long,
            prevFocusElapsedMs: Long,
            lockRemMs: Long,
            prevLockElapsedMs: Long,
            prevCreditedMins: Int,
            nowElapsedMs: Long,
        ): FocusStepResult {
            val focusDelta = if (nowElapsedMs >= prevFocusElapsedMs) (nowElapsedMs - prevFocusElapsedMs).coerceAtLeast(0L) else 0L
            val lockDelta = if (nowElapsedMs >= prevLockElapsedMs) (nowElapsedMs - prevLockElapsedMs).coerceAtLeast(0L) else 0L

            var nextFocusRem = focusRemMs
            var nextCredited = prevCreditedMins
            var newlyEarned = 0
            var sessionFinished = false
            if (active) {
                nextFocusRem = (focusRemMs - focusDelta).coerceAtLeast(0L)
                val elapsedTotalMs = (totalMs - nextFocusRem).coerceAtLeast(0L)
                val totalWholeMinsEarned = (elapsedTotalMs / 60_000L).toInt()
                newlyEarned = (totalWholeMinsEarned - prevCreditedMins).coerceAtLeast(0)
                if (newlyEarned > 0) {
                    nextCredited = prevCreditedMins + newlyEarned
                }
                if (nextFocusRem == 0L) {
                    nextCredited = 0
                    sessionFinished = true
                }
            }

            var nextLockRem = lockRemMs
            var lockExpired = false
            if (lockRemMs > 0L) {
                nextLockRem = (lockRemMs - lockDelta).coerceAtLeast(0L)
                if (nextLockRem == 0L) {
                    lockExpired = true
                }
            }
            return FocusStepResult(
                nextFocusRemMs = nextFocusRem,
                nextLockRemMs = nextLockRem,
                nextCreditedMins = nextCredited,
                newlyEarnedMins = newlyEarned,
                sessionJustFinished = sessionFinished,
                lockJustExpired = lockExpired,
            )
        }

        internal fun nextUniqueThoughtId(nowWallMs: Long, existingIds: List<Long>): Long {
            val maxId = existingIds.maxOrNull() ?: 0L
            return maxOf(nowWallMs, maxId + 1L)
        }

        internal fun sanitizeHabitContract(ifTrigger: String, thenAction: String): Pair<String, String>? {
            val cleanIf = ifTrigger.trim().take(120)
            val cleanThen = thenAction.trim().take(120)
            return if (cleanIf.isEmpty() || cleanThen.isEmpty()) null else cleanIf to cleanThen
        }
    }

    // --- Onboarding & Persona ---

    fun isOnboardingDone(): Boolean = prefs.getBoolean(KEY_ONBOARDING_DONE, false)
    fun setOnboardingDone(done: Boolean) {
        prefs.edit().putBoolean(KEY_ONBOARDING_DONE, done).apply()
    }

    fun getPersona(): FocusPersona {
        val raw = prefs.getString(KEY_PERSONA, FocusPersona.SELF_FOCUS.name)
        return FocusPersona.entries.firstOrNull { it.name == raw } ?: FocusPersona.SELF_FOCUS
    }

    fun setPersona(persona: FocusPersona) {
        prefs.edit().putString(KEY_PERSONA, persona.name).apply()
    }

    // --- Prominent Disclosure Records ---

    fun hasAcceptedAccessibilityDisclosure(): Boolean = prefs.getBoolean(KEY_CONSENT_ACCESSIBILITY, false)
    fun setAcceptedAccessibilityDisclosure(accepted: Boolean) {
        prefs.edit().putBoolean(KEY_CONSENT_ACCESSIBILITY, accepted).apply()
    }

    fun hasAcceptedUsageStatsDisclosure(): Boolean = prefs.getBoolean(KEY_CONSENT_USAGE_STATS, false)
    fun setAcceptedUsageStatsDisclosure(accepted: Boolean) {
        prefs.edit().putBoolean(KEY_CONSENT_USAGE_STATS, accepted).apply()
    }

    fun hasAcceptedVpnDisclosure(): Boolean = prefs.getBoolean(KEY_CONSENT_VPN, false)
    fun setAcceptedVpnDisclosure(accepted: Boolean) {
        prefs.edit().putBoolean(KEY_CONSENT_VPN, accepted).apply()
    }

    fun hasAcceptedDeviceAdminDisclosure(): Boolean = prefs.getBoolean(KEY_CONSENT_DEVICE_ADMIN, false)
    fun setAcceptedDeviceAdminDisclosure(accepted: Boolean) {
        prefs.edit().putBoolean(KEY_CONSENT_DEVICE_ADMIN, accepted).apply()
    }

    // --- Guardian Credentials (Compatible with FamilySetupActivity) ---

    fun hasGuardianPinConfigured(): Boolean = guardianPrefs.getString("family_pin_sha256", null) != null

    fun verifyGuardianPinAndTotp(enteredPin: String, enteredTotp: String): Boolean {
        val storedPinHash = guardianPrefs.getString("family_pin_sha256", null) ?: return false
        val enteredHash = ParentTotpAuthenticator.sha256Hex(enteredPin.trim())
        if (!constantTimeEqualsHex(enteredHash, storedPinHash)) return false

        val secret = guardianPrefs.getString("parent_totp_secret", "").orEmpty()
        return secret.isBlank() || ParentTotpAuthenticator.verifyTotpCode(secret, enteredTotp)
    }

    fun verifyRecoveryKey(enteredRecovery: String): Boolean {
        val normalized = ParentTotpAuthenticator.normalizeRecoveryKey(enteredRecovery)
        if (normalized.isEmpty()) return false
        val storedHash = guardianPrefs.getString("parent_recovery_sha256", null) ?: return false
        return constantTimeEqualsHex(ParentTotpAuthenticator.sha256Hex(normalized), storedHash)
    }

    fun clearGuardianLockAndCredentials() {
        legacyStudyPrefs.edit().putBoolean("mission_lock_active", false).commit()
        guardianPrefs.edit()
            .remove("family_pin_sha256")
            .remove("parent_totp_secret")
            .remove("parent_recovery_sha256")
            .commit()
        setPersona(FocusPersona.SELF_FOCUS)
    }

    fun setMissionLockActive(active: Boolean) {
        legacyStudyPrefs.edit().putBoolean("mission_lock_active", active).commit()
    }

    fun isMissionLockActive(): Boolean = legacyStudyPrefs.getBoolean("mission_lock_active", false)

    // --- Shields & Surgical Feed Toggles ---

    fun isAdultShieldEnabled(): Boolean = prefs.getBoolean(KEY_ADULT_SHIELD, true)
    fun setAdultShieldEnabled(enabled: Boolean) {
        // Cannot weaken adult shield while strict lock or guardian lock is actively enforced
        if (!enabled && isStrictLockActive()) return
        prefs.edit().putBoolean(KEY_ADULT_SHIELD, enabled).apply()
    }

    fun isYouTubeShortsBlocked(): Boolean = prefs.getBoolean(KEY_BLOCK_YT_SHORTS, true)
    fun setYouTubeShortsBlocked(blocked: Boolean) {
        if (!blocked && isStrictLockActive()) return
        prefs.edit().putBoolean(KEY_BLOCK_YT_SHORTS, blocked).apply()
    }

    fun isInstagramReelsBlocked(): Boolean = prefs.getBoolean(KEY_BLOCK_IG_REELS, true)
    fun setInstagramReelsBlocked(blocked: Boolean) {
        if (!blocked && isStrictLockActive()) return
        prefs.edit().putBoolean(KEY_BLOCK_IG_REELS, blocked).apply()
    }

    fun isFacebookReelsBlocked(): Boolean = prefs.getBoolean(KEY_BLOCK_FB_REELS, true)
    fun setFacebookReelsBlocked(blocked: Boolean) {
        if (!blocked && isStrictLockActive()) return
        prefs.edit().putBoolean(KEY_BLOCK_FB_REELS, blocked).apply()
    }

    fun isSnapchatSpotlightBlocked(): Boolean = prefs.getBoolean(KEY_BLOCK_SNAP_SPOTLIGHT, true)
    fun setSnapchatSpotlightBlocked(blocked: Boolean) {
        if (!blocked && isStrictLockActive()) return
        prefs.edit().putBoolean(KEY_BLOCK_SNAP_SPOTLIGHT, blocked).apply()
    }

    fun isLectureImmunityEnabled(): Boolean = prefs.getBoolean(KEY_LECTURE_IMMUNITY, true)
    fun setLectureImmunityEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_LECTURE_IMMUNITY, enabled).apply()
    }

    fun isStrictUninstallGuardEnabled(): Boolean = prefs.getBoolean(KEY_STRICT_UNINSTALL_GUARD, true)
    fun setStrictUninstallGuardEnabled(enabled: Boolean) {
        if (!enabled && isStrictLockActive()) return
        prefs.edit().putBoolean(KEY_STRICT_UNINSTALL_GUARD, enabled).apply()
    }

    fun getBlockedPackages(): Set<String> = prefs.getStringSet(KEY_BLOCKED_PACKAGES, DEFAULT_DISTRACTION_PACKAGES)
        ?.toSet() ?: DEFAULT_DISTRACTION_PACKAGES

    fun setPackageBlocked(packageName: String, blocked: Boolean) {
        val current = getBlockedPackages().toMutableSet()
        if (blocked) {
            current.add(packageName)
        } else {
            // During active strict lockbox, users can harden focus (add) but not remove blocks
            if (isStrictLockActive()) return
            current.remove(packageName)
        }
        prefs.edit().putStringSet(KEY_BLOCKED_PACKAGES, current).apply()
    }

    fun getCustomBlockedDomains(): Set<String> = prefs.getStringSet(KEY_CUSTOM_DOMAINS, emptySet())
        ?.toSet() ?: emptySet()

    fun addCustomBlockedDomain(domain: String) {
        val clean = domain.trim().lowercase()
            .removePrefix("https://").removePrefix("http://").substringBefore('/')
        if (clean.length < 3 || '.' !in clean) return
        val next = getCustomBlockedDomains().toMutableSet().apply { add(clean) }
        prefs.edit().putStringSet(KEY_CUSTOM_DOMAINS, next).apply()
    }

    fun removeCustomBlockedDomain(domain: String) {
        if (isStrictLockActive()) return
        val next = getCustomBlockedDomains().toMutableSet().apply { remove(domain) }
        prefs.edit().putStringSet(KEY_CUSTOM_DOMAINS, next).apply()
    }

    fun getPerAppLimitMinutes(packageName: String): Int = getAllPerAppLimits()[packageName] ?: 0

    fun getAllPerAppLimits(): Map<String, Int> {
        val raw = prefs.getString(KEY_APP_LIMITS, "").orEmpty()
        if (raw.isBlank()) return emptyMap()
        val result = LinkedHashMap<String, Int>()
        raw.split(';').forEach { entry ->
            val sep = entry.indexOf('=')
            if (sep > 0) {
                val pkg = entry.substring(0, sep)
                val mins = entry.substring(sep + 1).toIntOrNull()?.coerceIn(0, 59) ?: 0
                if (mins > 0) result[pkg] = mins
            }
        }
        return result
    }

    fun setPerAppLimitMinutes(packageName: String, minutes: Int) {
        val next = getAllPerAppLimits().toMutableMap()
        val clamped = minutes.coerceIn(0, 59)
        if (clamped == 0) {
            if (isStrictLockActive()) return
            next.remove(packageName)
        } else {
            val prev = next[packageName]
            if (isStrictLockActive() && prev != null && clamped > prev) return
            next[packageName] = clamped
        }
        val serialized = next.entries.joinToString(";") { "${it.key}=${it.value}" }
        prefs.edit().putString(KEY_APP_LIMITS, serialized).apply()
    }

    // --- Monotonic Focus & Strict Lockbox Countdown ---

    fun startFocusSession(
        durationMinutes: Int,
        strictLockbox: Boolean,
        modeLabel: String,
        subject: String,
        audioMode: AmbientSoundMode,
        timerMode: TimerMode = TimerMode.COUNTDOWN,
        pomodoroBreakMins: Int = 5,
    ) {
        val safeMinutes = durationMinutes.coerceIn(5, 240)
        val safeBreakMins = pomodoroBreakMins.coerceIn(3, 20)
        val totalMs = safeMinutes * 60_000L
        val nowElapsed = SystemClock.elapsedRealtime()

        val editor = prefs.edit()
            .putBoolean(KEY_FOCUS_ACTIVE, true)
            .putBoolean(KEY_FOCUS_STRICT, strictLockbox)
            .putString(KEY_FOCUS_MODE_LABEL, modeLabel)
            .putString(KEY_FOCUS_SUBJECT, subject.ifBlank { "Deep Work" })
            .putString(KEY_TIMER_MODE, timerMode.name)
            .putBoolean(KEY_IS_BREAK_PHASE, false)
            .putInt(KEY_POMODORO_BREAK_MINS, safeBreakMins)
            .putLong(KEY_STOPWATCH_ELAPSED_MS, 0L)
            .putLong(KEY_FOCUS_TOTAL_MS, totalMs)
            .putLong(KEY_FOCUS_REMAINING_MS, totalMs)
            .putLong(KEY_FOCUS_LAST_ELAPSED, nowElapsed)
            .putInt(KEY_FOCUS_CREDITED_MINS, 0)
            .putString(KEY_AUDIO_MODE, audioMode.name)

        if (strictLockbox) {
            val existingLockRemaining = getLockboxRemainingMs(nowElapsed)
            val newLockMs = maxOf(existingLockRemaining, totalMs)
            editor.putLong(KEY_LOCKBOX_REMAINING_MS, newLockMs)
            editor.putLong(KEY_LOCKBOX_LAST_ELAPSED, nowElapsed)
            legacyStudyPrefs.edit().putBoolean("mission_lock_active", true).commit()
        }
        editor.commit()
    }

    fun stopNonStrictFocusSession() {
        val state = syncAndGetFocusSession()
        if (state.strictLockbox && state.lockboxRemainingMs > 0L) return
        if (isMissionLockActive() && hasGuardianPinConfigured()) return

        prefs.edit()
            .putBoolean(KEY_FOCUS_ACTIVE, false)
            .putBoolean(KEY_IS_BREAK_PHASE, false)
            .putLong(KEY_FOCUS_REMAINING_MS, 0L)
            .putLong(KEY_STOPWATCH_ELAPSED_MS, 0L)
            .putLong(KEY_LOCKBOX_REMAINING_MS, 0L)
            .putInt(KEY_FOCUS_CREDITED_MINS, 0)
            .putBoolean(KEY_FOCUS_STRICT, false)
            .commit()
    }

    /**
     * Advances monotonic timers safely across cold reboots (`elapsedRealtime` < previous sample).
     * Supports Countdown, Pomodoro auto-break, and Stopwatch count-up modes.
     */
    @Synchronized
    fun syncAndGetFocusSession(nowElapsed: Long = SystemClock.elapsedRealtime()): FocusSessionState {
        val active = prefs.getBoolean(KEY_FOCUS_ACTIVE, false)
        val strict = prefs.getBoolean(KEY_FOCUS_STRICT, false)
        val timerMode = TimerMode.entries.firstOrNull { it.name == prefs.getString(KEY_TIMER_MODE, TimerMode.COUNTDOWN.name) }
            ?: TimerMode.COUNTDOWN
        var isBreakPhase = prefs.getBoolean(KEY_IS_BREAK_PHASE, false)
        val breakMins = prefs.getInt(KEY_POMODORO_BREAK_MINS, 5).coerceIn(3, 20)
        var totalMs = prefs.getLong(KEY_FOCUS_TOTAL_MS, 25 * 60_000L)
        var focusRem = prefs.getLong(KEY_FOCUS_REMAINING_MS, 0L)
        var stopwatchElapsed = prefs.getLong(KEY_STOPWATCH_ELAPSED_MS, 0L)
        val prevFocusSample = prefs.getLong(KEY_FOCUS_LAST_ELAPSED, nowElapsed)
        var lockRem = prefs.getLong(KEY_LOCKBOX_REMAINING_MS, 0L)
        val prevLockSample = prefs.getLong(KEY_LOCKBOX_LAST_ELAPSED, nowElapsed)
        val prevCredited = prefs.getInt(KEY_FOCUS_CREDITED_MINS, 0)
        val subject = prefs.getString(KEY_FOCUS_SUBJECT, "Deep Work") ?: "Deep Work"

        var newlyEarnedMins = 0
        var sessionJustFinished = false
        var activeAfter = active
        val editor = prefs.edit()

        if (active && timerMode == TimerMode.STOPWATCH) {
            val delta = if (nowElapsed >= prevFocusSample) (nowElapsed - prevFocusSample).coerceAtLeast(0L) else 0L
            stopwatchElapsed += delta
            val wholeMins = (stopwatchElapsed / 60_000L).toInt()
            newlyEarnedMins = (wholeMins - prevCredited).coerceAtLeast(0)
            editor.putLong(KEY_FOCUS_LAST_ELAPSED, nowElapsed)
            editor.putLong(KEY_STOPWATCH_ELAPSED_MS, stopwatchElapsed)
            editor.putInt(KEY_FOCUS_CREDITED_MINS, prevCredited + newlyEarnedMins)
        } else {
            val step = computeTimerStep(
                active = active,
                totalMs = totalMs,
                focusRemMs = focusRem,
                prevFocusElapsedMs = prevFocusSample,
                lockRemMs = lockRem,
                prevLockElapsedMs = prevLockSample,
                prevCreditedMins = prevCredited,
                nowElapsedMs = nowElapsed,
            )

            if (active) {
                focusRem = step.nextFocusRemMs
                editor.putLong(KEY_FOCUS_LAST_ELAPSED, nowElapsed)
                if (!isBreakPhase) {
                    newlyEarnedMins = step.newlyEarnedMins
                }
                if (step.sessionJustFinished) {
                    if (timerMode == TimerMode.POMODORO && !isBreakPhase) {
                        // Transition smoothly into Pomodoro recovery break without releasing active lockbox
                        isBreakPhase = true
                        totalMs = breakMins * 60_000L
                        focusRem = totalMs
                        sessionJustFinished = true
                        editor.putBoolean(KEY_IS_BREAK_PHASE, true)
                        editor.putLong(KEY_FOCUS_TOTAL_MS, totalMs)
                        editor.putLong(KEY_FOCUS_REMAINING_MS, focusRem)
                        editor.putInt(KEY_FOCUS_CREDITED_MINS, 0)
                    } else {
                        val wasBreak = isBreakPhase
                        isBreakPhase = false
                        activeAfter = false
                        editor.putBoolean(KEY_IS_BREAK_PHASE, false)
                        editor.putBoolean(KEY_FOCUS_ACTIVE, false)
                        editor.putLong(KEY_FOCUS_REMAINING_MS, 0L)
                        editor.putInt(KEY_FOCUS_CREDITED_MINS, 0)
                        if (!wasBreak) sessionJustFinished = true
                    }
                } else {
                    editor.putLong(KEY_FOCUS_REMAINING_MS, focusRem)
                    editor.putInt(KEY_FOCUS_CREDITED_MINS, step.nextCreditedMins)
                }
            }

            if (lockRem > 0L) {
                lockRem = step.nextLockRemMs
                editor.putLong(KEY_LOCKBOX_LAST_ELAPSED, nowElapsed)
                editor.putLong(KEY_LOCKBOX_REMAINING_MS, lockRem)
                if (step.lockJustExpired) {
                    editor.putBoolean(KEY_FOCUS_STRICT, false)
                    legacyStudyPrefs.edit().putBoolean("mission_lock_active", false).commit()
                }
            }
        }

        if (active && timerMode == TimerMode.STOPWATCH && lockRem > 0L) {
            val lockDelta = if (nowElapsed >= prevLockSample) (nowElapsed - prevLockSample).coerceAtLeast(0L) else 0L
            lockRem = (lockRem - lockDelta).coerceAtLeast(0L)
            editor.putLong(KEY_LOCKBOX_LAST_ELAPSED, nowElapsed)
            editor.putLong(KEY_LOCKBOX_REMAINING_MS, lockRem)
            if (lockRem == 0L) {
                editor.putBoolean(KEY_FOCUS_STRICT, false)
                legacyStudyPrefs.edit().putBoolean("mission_lock_active", false).commit()
            }
        }
        editor.commit()

        if (newlyEarnedMins > 0) {
            addFocusMinutesToday(newlyEarnedMins)
            recordSubjectFocusMinutes(subject, newlyEarnedMins)
        }
        if (sessionJustFinished) {
            onFocusSessionCompleted()
        }

        return FocusSessionState(
            active = activeAfter && (timerMode == TimerMode.STOPWATCH || focusRem > 0L),
            strictLockbox = (strict && lockRem > 0L) || isMissionLockActive(),
            modeLabel = if (isBreakPhase) "Break" else (prefs.getString(KEY_FOCUS_MODE_LABEL, "Deep Work") ?: "Deep Work"),
            subject = subject,
            totalMs = totalMs,
            remainingMs = focusRem,
            lockboxRemainingMs = lockRem,
            timerMode = timerMode,
            isBreakPhase = isBreakPhase,
            stopwatchElapsedMs = stopwatchElapsed,
            pomodoroBreakMins = breakMins,
        )
    }

    private fun getLockboxRemainingMs(nowElapsed: Long): Long {
        val rem = prefs.getLong(KEY_LOCKBOX_REMAINING_MS, 0L)
        if (rem <= 0L) return 0L
        val prev = prefs.getLong(KEY_LOCKBOX_LAST_ELAPSED, nowElapsed)
        val delta = if (nowElapsed >= prev) (nowElapsed - prev).coerceAtLeast(0L) else 0L
        return (rem - delta).coerceAtLeast(0L)
    }

    fun isStrictLockActive(): Boolean {
        val state = syncAndGetFocusSession()
        return state.strictLockbox || isMissionLockActive()
    }

    fun isAnyLockActive(): Boolean {
        val state = syncAndGetFocusSession()
        return state.active || state.strictLockbox || isMissionLockActive()
    }

    fun forceUnlockForGuardianVerified() {
        prefs.edit()
            .putBoolean(KEY_FOCUS_ACTIVE, false)
            .putBoolean(KEY_FOCUS_STRICT, false)
            .putLong(KEY_FOCUS_REMAINING_MS, 0L)
            .putLong(KEY_LOCKBOX_REMAINING_MS, 0L)
            .putInt(KEY_FOCUS_CREDITED_MINS, 0)
            .commit()
        legacyStudyPrefs.edit().putBoolean("mission_lock_active", false).commit()
    }

    fun getAmbientAudioMode(): AmbientSoundMode {
        val raw = prefs.getString(KEY_AUDIO_MODE, AmbientSoundMode.OFF.name)
        return AmbientSoundMode.entries.firstOrNull { it.name == raw } ?: AmbientSoundMode.OFF
    }

    fun setAmbientAudioMode(mode: AmbientSoundMode) {
        prefs.edit().putString(KEY_AUDIO_MODE, mode.name).apply()
    }

    // --- Psychology USP Data & Insights ---

    fun getHabitContract(): Pair<String, String> {
        val trigger = prefs.getString(KEY_HABIT_TRIGGER, "I feel bored or stuck on a hard problem")
            ?: "I feel bored or stuck on a hard problem"
        val action = prefs.getString(KEY_HABIT_ACTION, "I will surf the urge for 60s and park my thought")
            ?: "I will surf the urge for 60s and park my thought"
        return trigger to action
    }

    fun saveHabitContract(ifTrigger: String, thenAction: String) {
        val clean = sanitizeHabitContract(ifTrigger, thenAction) ?: return
        prefs.edit()
            .putString(KEY_HABIT_TRIGGER, clean.first)
            .putString(KEY_HABIT_ACTION, clean.second)
            .apply()
    }

    @Synchronized
    fun addParkedThought(triggerTag: String, note: String) {
        val clean = note.trim().replace("\n", " ").replace("|", "/")
        if (clean.isEmpty()) return
        val existing = getParkedThoughts()
        val uniqueId = nextUniqueThoughtId(System.currentTimeMillis(), existing.map { it.id })
        val entry = "$uniqueId|${triggerTag.replace("|", "/")}|$clean"
        val serialized = (listOf(entry) + existing.take(49).map { "${it.id}|${it.triggerTag}|${it.note}" })
            .joinToString("\n")
        prefs.edit().putString(KEY_PARKED_THOUGHTS, serialized).commit()
    }

    fun getParkedThoughts(): List<ParkedThought> {
        val raw = prefs.getString(KEY_PARKED_THOUGHTS, "").orEmpty()
        if (raw.isBlank()) return emptyList()
        return raw.lines().mapNotNull { line ->
            val parts = line.split('|', limit = 3)
            if (parts.size < 3) null else {
                val id = parts[0].toLongOrNull() ?: return@mapNotNull null
                ParkedThought(id = id, triggerTag = parts[1], note = parts[2], wallTimeMs = id)
            }
        }
    }

    fun removeParkedThought(id: Long) {
        val kept = getParkedThoughts().filterNot { it.id == id }
        val serialized = kept.joinToString("\n") { "${it.id}|${it.triggerTag}|${it.note}" }
        prefs.edit().putString(KEY_PARKED_THOUGHTS, serialized).apply()
    }

    fun recordUrgeSurfed(minutesSaved: Int = 6) {
        prefs.edit()
            .putInt(KEY_URGES_SURFED, prefs.getInt(KEY_URGES_SURFED, 0) + 1)
            .putLong(KEY_MINUTES_RECLAIMED, prefs.getLong(KEY_MINUTES_RECLAIMED, 0L) + minutesSaved)
            .apply()
    }

    fun recordUrgeBypassed() {
        prefs.edit().putInt(KEY_URGES_BYPASSED, prefs.getInt(KEY_URGES_BYPASSED, 0) + 1).apply()
    }

    fun recordDnsDomainBlocked(domain: String) {
        if (domain.isBlank()) return
        prefs.edit().putLong(KEY_DNS_BLOCKS, prefs.getLong(KEY_DNS_BLOCKS, 0L) + 1L).apply()
    }

    fun recordShortFormIntercepted(minutesSaved: Int = 5) {
        prefs.edit()
            .putInt(KEY_REELS_BLOCKS, prefs.getInt(KEY_REELS_BLOCKS, 0) + 1)
            .putLong(KEY_MINUTES_RECLAIMED, prefs.getLong(KEY_MINUTES_RECLAIMED, 0L) + minutesSaved)
            .apply()
    }

    private fun onFocusSessionCompleted() {
        val todayEpochDay = LocalDate.now().toEpochDay()
        val lastDay = prefs.getLong(KEY_LAST_ACTIVE_DAY, -1L)
        val oldStreak = prefs.getInt(KEY_STREAK_DAYS, 0)
        // "Never Miss Twice" gentle atomic recovery: reset only if >2 days gap
        val nextStreak = when {
            lastDay == todayEpochDay -> maxOf(1, oldStreak)
            lastDay in (todayEpochDay - 2L) until todayEpochDay -> oldStreak + 1
            else -> 1
        }
        prefs.edit()
            .putInt(KEY_SESSIONS_COMPLETED, prefs.getInt(KEY_SESSIONS_COMPLETED, 0) + 1)
            .putLong(KEY_LAST_ACTIVE_DAY, todayEpochDay)
            .putInt(KEY_STREAK_DAYS, nextStreak)
            .apply()
    }

    private fun addFocusMinutesToday(minutes: Int) {
        if (minutes <= 0) return
        val todayEpochDay = LocalDate.now().toEpochDay()
        val dayKey = "$KEY_DAILY_FOCUS_PREFIX$todayEpochDay"
        prefs.edit()
            .putInt(dayKey, prefs.getInt(dayKey, 0) + minutes)
            .putLong(KEY_MINUTES_RECLAIMED, prefs.getLong(KEY_MINUTES_RECLAIMED, 0L) + minutes)
            .apply()
    }

    fun getLast7DaysFocusMinutes(): List<Pair<String, Int>> {
        val today = LocalDate.now()
        return (6 downTo 0).map { offset ->
            val date = today.minusDays(offset.toLong())
            val mins = prefs.getInt("$KEY_DAILY_FOCUS_PREFIX${date.toEpochDay()}", 0)
            date.dayOfWeek.name.take(3) to mins
        }
    }

    fun getUrgesSurfedCount(): Int = prefs.getInt(KEY_URGES_SURFED, 0)
    fun getUrgesBypassedCount(): Int = prefs.getInt(KEY_URGES_BYPASSED, 0)
    fun getDnsAdultBlocksCount(): Long = prefs.getLong(KEY_DNS_BLOCKS, 0L)
    fun getReelsBlockedCount(): Int = prefs.getInt(KEY_REELS_BLOCKS, 0)
    fun getMinutesReclaimedTotal(): Long = prefs.getLong(KEY_MINUTES_RECLAIMED, 0L)
    fun getSessionsCompletedCount(): Int = prefs.getInt(KEY_SESSIONS_COMPLETED, 0)
    fun getStreakDays(): Int = prefs.getInt(KEY_STREAK_DAYS, 0)

    // --- Daily Focus Goal & Subject-Wise Analytics (Regain Parity) ---

    fun getDailyFocusGoalMinutes(): Int = prefs.getInt(KEY_DAILY_GOAL_MINS, 120).coerceIn(15, 480)

    fun setDailyFocusGoalMinutes(minutes: Int) {
        prefs.edit().putInt(KEY_DAILY_GOAL_MINS, minutes.coerceIn(15, 480)).apply()
    }

    fun getTodayFocusMinutes(): Int {
        val dayKey = "$KEY_DAILY_FOCUS_PREFIX${LocalDate.now().toEpochDay()}"
        return prefs.getInt(dayKey, 0)
    }

    private fun recordSubjectFocusMinutes(subject: String, minutes: Int) {
        if (minutes <= 0) return
        val cleanSub = subject.trim().replace(";", " ").replace("=", " ").ifBlank { "Deep Work" }.take(32)
        val map = getSubjectFocusMinutesMap().toMutableMap()
        map[cleanSub] = (map[cleanSub] ?: 0) + minutes
        val serialized = map.entries
            .sortedByDescending { it.value }
            .take(15)
            .joinToString(";") { "${it.key}=${it.value}" }
        prefs.edit().putString(KEY_SUBJECT_MINUTES, serialized).apply()
    }

    fun getSubjectFocusMinutesMap(): Map<String, Int> {
        val raw = prefs.getString(KEY_SUBJECT_MINUTES, "").orEmpty()
        if (raw.isBlank()) return emptyMap()
        val out = LinkedHashMap<String, Int>()
        raw.split(';').forEach { entry ->
            val idx = entry.lastIndexOf('=')
            if (idx > 0) {
                val key = entry.substring(0, idx).trim()
                val valMins = entry.substring(idx + 1).toIntOrNull() ?: 0
                if (key.isNotEmpty() && valMins > 0) out[key] = valMins
            }
        }
        return out
    }

    // --- Smart Focus Schedules (Automated Study & Bedtime Windows) ---

    fun getFocusSchedules(): List<FocusSchedule> {
        val raw = prefs.getString(KEY_FOCUS_SCHEDULES, null)
        if (raw == null) {
            return DEFAULT_FOCUS_SCHEDULES
        }
        if (raw.isBlank()) return emptyList()
        return raw.lines().mapNotNull { line ->
            val p = line.split('|')
            if (p.size < 8) return@mapNotNull null
            FocusSchedule(
                id = p[0].toLongOrNull() ?: return@mapNotNull null,
                label = p[1],
                startHour = p[2].toIntOrNull() ?: 6,
                startMinute = p[3].toIntOrNull() ?: 0,
                endHour = p[4].toIntOrNull() ?: 8,
                endMinute = p[5].toIntOrNull() ?: 0,
                enabled = p[6] == "1",
                daysMask = p[7].toIntOrNull() ?: 127,
            )
        }
    }

    private fun saveFocusSchedules(items: List<FocusSchedule>) {
        val serialized = items.take(12).joinToString("\n") { s ->
            val cleanLabel = s.label.trim().replace("|", " ").replace("\n", " ").ifBlank { "Focus Block" }.take(32)
            "${s.id}|$cleanLabel|${s.startHour}|${s.startMinute}|${s.endHour}|${s.endMinute}|${if (s.enabled) "1" else "0"}|${s.daysMask}"
        }
        prefs.edit().putString(KEY_FOCUS_SCHEDULES, serialized).apply()
    }

    fun toggleFocusSchedule(id: Long, enabled: Boolean) {
        if (!enabled && isStrictLockActive()) return
        val next = getFocusSchedules().map { if (it.id == id) it.copy(enabled = enabled) else it }
        saveFocusSchedules(next)
    }

    fun addFocusSchedule(label: String, startHour: Int, startMinute: Int, endHour: Int, endMinute: Int) {
        val existing = getFocusSchedules()
        val nextId = (existing.maxOfOrNull { it.id } ?: 100L) + 1L
        val item = FocusSchedule(
            id = nextId,
            label = label.trim().ifBlank { "Study Window" }.take(32),
            startHour = startHour.coerceIn(0, 23),
            startMinute = startMinute.coerceIn(0, 59),
            endHour = endHour.coerceIn(0, 23),
            endMinute = endMinute.coerceIn(0, 59),
            enabled = true,
            daysMask = 127,
        )
        saveFocusSchedules(existing + item)
    }

    fun removeFocusSchedule(id: Long) {
        if (isStrictLockActive()) return
        saveFocusSchedules(getFocusSchedules().filterNot { it.id == id })
    }

    fun getActiveScheduleNow(now: LocalDateTime = LocalDateTime.now()): FocusSchedule? {
        val monZero = now.dayOfWeek.value - 1
        return getFocusSchedules().firstOrNull { isWithinScheduleWindow(it, monZero, now.hour, now.minute) }
    }

    // --- YouTube Study Mode (Whitelist Channels + Feed Guard) ---

    fun isYouTubeStudyModeEnabled(): Boolean = prefs.getBoolean(KEY_YT_STUDY_MODE, false)

    fun setYouTubeStudyModeEnabled(enabled: Boolean) {
        if (!enabled && isStrictLockActive()) return
        prefs.edit().putBoolean(KEY_YT_STUDY_MODE, enabled).apply()
    }

    fun getYouTubeAllowedChannels(): Set<String> =
        prefs.getStringSet(KEY_YT_ALLOWED_CHANNELS, DEFAULT_YT_STUDY_CHANNELS)?.toSet() ?: DEFAULT_YT_STUDY_CHANNELS

    fun addYouTubeAllowedChannel(channel: String) {
        val clean = normalizeChannelName(channel)
        if (clean.length < 2) return
        val next = getYouTubeAllowedChannels().toMutableSet().apply { add(clean) }
        prefs.edit().putStringSet(KEY_YT_ALLOWED_CHANNELS, next).apply()
    }

    fun removeYouTubeAllowedChannel(channel: String) {
        if (isStrictLockActive()) return
        val next = getYouTubeAllowedChannels().toMutableSet().apply { remove(channel) }
        prefs.edit().putStringSet(KEY_YT_ALLOWED_CHANNELS, next).apply()
    }

    private fun constantTimeEqualsHex(a: String, b: String): Boolean {
        if (a.length != b.length || a.isEmpty()) return false
        var diff = 0
        for (i in a.indices) {
            diff = diff or (a[i].code xor b[i].code)
        }
        return diff == 0
    }

    private val DEFAULT_DISTRACTION_PACKAGES = setOf(
        "com.zhiliaoapp.musically",
        "com.ss.android.ugc.trill",
        "in.mohalla.sharechat",
        "in.mohalla.video",
        "com.netflix.mediaclient",
    )

    private val DEFAULT_FOCUS_SCHEDULES = listOf(
        FocusSchedule(1L, "Morning Deep Study", 6, 0, 8, 30, enabled = false),
        FocusSchedule(2L, "Evening Revision", 18, 0, 21, 0, enabled = false),
        FocusSchedule(3L, "Bedtime Detox", 22, 30, 6, 0, enabled = false),
    )

    private val DEFAULT_YT_STUDY_CHANNELS = setOf(
        "Physics Wallah",
        "Khan Academy",
        "MIT OpenCourseWare",
        "3Blue1Brown",
        "NCERT",
        "Unacademy",
        "Gate Smashers",
        "Apna College",
        "Neso Academy",
    )
}
