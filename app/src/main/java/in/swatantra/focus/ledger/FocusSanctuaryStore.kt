package `in`.swatantra.focus.ledger

import android.content.Context
import android.os.SystemClock
import `in`.swatantra.focus.dpc.ParentTotpAuthenticator
import java.time.LocalDate

enum class FocusPersona {
    SELF_FOCUS,
    GUARDIAN_LOCK,
}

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
    ) {
        val safeMinutes = durationMinutes.coerceIn(5, 240)
        val totalMs = safeMinutes * 60_000L
        val nowElapsed = SystemClock.elapsedRealtime()

        val editor = prefs.edit()
            .putBoolean(KEY_FOCUS_ACTIVE, true)
            .putBoolean(KEY_FOCUS_STRICT, strictLockbox)
            .putString(KEY_FOCUS_MODE_LABEL, modeLabel)
            .putString(KEY_FOCUS_SUBJECT, subject.ifBlank { "Deep Work" })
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
            .putLong(KEY_FOCUS_REMAINING_MS, 0L)
            .putLong(KEY_LOCKBOX_REMAINING_MS, 0L)
            .putInt(KEY_FOCUS_CREDITED_MINS, 0)
            .putBoolean(KEY_FOCUS_STRICT, false)
            .commit()
    }

    /**
     * Advances monotonic timers safely across cold reboots (`elapsedRealtime` < previous sample).
     * Never extends timers unexpectedly or allows wall-clock rollback bypasses.
     */
    @Synchronized
    fun syncAndGetFocusSession(nowElapsed: Long = SystemClock.elapsedRealtime()): FocusSessionState {
        val active = prefs.getBoolean(KEY_FOCUS_ACTIVE, false)
        val strict = prefs.getBoolean(KEY_FOCUS_STRICT, false)
        val totalMs = prefs.getLong(KEY_FOCUS_TOTAL_MS, 25 * 60_000L)
        var focusRem = prefs.getLong(KEY_FOCUS_REMAINING_MS, 0L)
        val prevFocusSample = prefs.getLong(KEY_FOCUS_LAST_ELAPSED, nowElapsed)
        var lockRem = prefs.getLong(KEY_LOCKBOX_REMAINING_MS, 0L)
        val prevLockSample = prefs.getLong(KEY_LOCKBOX_LAST_ELAPSED, nowElapsed)

        val step = computeTimerStep(
            active = active,
            totalMs = totalMs,
            focusRemMs = focusRem,
            prevFocusElapsedMs = prevFocusSample,
            lockRemMs = lockRem,
            prevLockElapsedMs = prevLockSample,
            prevCreditedMins = prefs.getInt(KEY_FOCUS_CREDITED_MINS, 0),
            nowElapsedMs = nowElapsed,
        )

        val editor = prefs.edit()
        if (active) {
            focusRem = step.nextFocusRemMs
            editor.putLong(KEY_FOCUS_LAST_ELAPSED, nowElapsed)
            editor.putLong(KEY_FOCUS_REMAINING_MS, focusRem)
            editor.putInt(KEY_FOCUS_CREDITED_MINS, step.nextCreditedMins)
            if (step.sessionJustFinished) {
                editor.putBoolean(KEY_FOCUS_ACTIVE, false)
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
        editor.commit()

        if (step.newlyEarnedMins > 0) {
            addFocusMinutesToday(step.newlyEarnedMins)
        }
        if (step.sessionJustFinished) {
            onFocusSessionCompleted()
        }

        return FocusSessionState(
            active = active && focusRem > 0L,
            strictLockbox = (strict && lockRem > 0L) || isMissionLockActive(),
            modeLabel = prefs.getString(KEY_FOCUS_MODE_LABEL, "Deep Work") ?: "Deep Work",
            subject = prefs.getString(KEY_FOCUS_SUBJECT, "Deep Work") ?: "Deep Work",
            totalMs = totalMs,
            remainingMs = focusRem,
            lockboxRemainingMs = lockRem,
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
}
