package `in`.swatantra.focus.classifier

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import `in`.swatantra.focus.ledger.FocusSanctuaryStore

enum class AppBucket(val label: String) {
    STUDY("Study & Docs"),
    UTILITY("Essential Utility"),
    BROWSER("Web Browser"),
    ENTERTAINMENT("Social & Entertainment"),
}

/**
 * Unified, Play-Store compliant classifier that does NOT require QUERY_ALL_PACKAGES.
 * Reuses curated study/entertainment signals from StrictPlayStoreAppVerifier.
 */
object FocusBucketClassifier {

    private val knownBrowsers = setOf(
        "com.android.chrome",
        "com.chrome.beta",
        "com.chrome.dev",
        "com.brave.browser",
        "org.mozilla.firefox",
        "org.mozilla.fenix",
        "com.sec.android.app.sbrowser",
        "com.microsoft.emmx",
        "com.opera.browser",
        "com.opera.mini.native",
        "com.duckduckgo.mobile.android",
        "com.kiwibrowser.browser",
        "com.UCMobile.intl",
        "com.vivaldi.browser",
    )

    private val shortFormAndSocialPackages = setOf(
        "com.instagram.android",
        "com.facebook.katana",
        "com.facebook.orca",
        "com.snapchat.android",
        "com.zhiliaoapp.musically",
        "com.ss.android.ugc.trill",
        "com.reddit.frontpage",
        "com.twitter.android",
        "in.mohalla.sharechat",
        "in.mohalla.video",
        "com.netflix.mediaclient",
        "com.amazon.avod.thirdpartyclient",
        "in.startv.hotstar",
        "com.jio.media.ondemand",
        "com.google.android.youtube",
        "com.spotify.music",
        "com.discord",
        "org.telegram.messenger",
        "tv.twitch.android.app",
    )

    private val coreUtilityPackages = setOf(
        "com.android.dialer",
        "com.google.android.dialer",
        "com.samsung.android.dialer",
        "com.android.contacts",
        "com.google.android.contacts",
        "com.whatsapp",
        "com.android.deskclock",
        "com.google.android.deskclock",
        "com.sec.android.app.clockpackage",
        "com.android.calculator2",
        "com.google.android.calculator",
        "com.android.camera",
        "com.google.android.GoogleCamera",
        "com.sec.android.app.camera",
        "com.android.settings",
        "com.google.android.apps.maps",
        "com.phonepe.app",
        "net.one97.paytm",
        "com.google.android.apps.nbu.paisa.user",
        "in.org.npci.upiapp",
    )

    fun isBrowserPackage(context: Context, pkg: String): Boolean {
        if (pkg in knownBrowsers) return true
        val browserIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")).apply {
            `package` = pkg
        }
        return runCatching {
            context.packageManager.queryIntentActivities(browserIntent, 0).isNotEmpty()
        }.getOrDefault(false)
    }

    fun classifyPackage(context: Context, pkg: String, customLabel: String? = null): AppBucket {
        val lower = pkg.lowercase()
        if (pkg == context.packageName || pkg in coreUtilityPackages) {
            return AppBucket.UTILITY
        }
        if (pkg in StrictPlayStoreAppVerifier.curatedStudyPackages) {
            return AppBucket.STUDY
        }
        if (isBrowserPackage(context, pkg)) {
            return AppBucket.BROWSER
        }

        val pm = context.packageManager
        val appInfo = runCatching { pm.getApplicationInfo(pkg, 0) }.getOrNull()
        val label = customLabel ?: runCatching {
            if (appInfo != null) pm.getApplicationLabel(appInfo).toString() else pkg
        }.getOrDefault(pkg)

        if (pkg in shortFormAndSocialPackages) {
            return AppBucket.ENTERTAINMENT
        }
        val installerPkg = runCatching {
            pm.getInstallSourceInfo(pkg).installingPackageName
        }.getOrDefault("com.android.vending")
        if (StrictPlayStoreAppVerifier.isStaticMetadataEducational(
                pkg = lower,
                appLabel = label,
                category = appInfo?.category ?: ApplicationInfo.CATEGORY_UNDEFINED,
                installer = installerPkg ?: "com.android.vending",
                hasBrowserActivity = false,
                hasVpnService = false,
            )
        ) {
            return AppBucket.STUDY
        }
        if (appInfo?.category in StrictPlayStoreAppVerifier.blacklistedCategories) {
            return AppBucket.ENTERTAINMENT
        }
        if (StrictPlayStoreAppVerifier.entertainmentTokens.any { lower.contains(it) || label.lowercase().contains(it) }) {
            return AppBucket.ENTERTAINMENT
        }
        return AppBucket.UTILITY
    }

    /**
     * Evaluates whether launching [pkg] should currently trigger Urge Surfing / Strict Block.
     * Note: YouTube & Instagram & Facebook are NOT blanket-blocked if only their Shorts/Reels feeds
     * are disabled, unless the user explicitly added the app to blockedPackages or exhausted its cap!
     */
    fun shouldBlockAppLaunchNow(
        pkg: String,
        store: FocusSanctuaryStore,
        todayUsageMs: Long,
    ): Pair<Boolean, String> {
        val session = store.syncAndGetFocusSession()
        val activeSchedule = store.getActiveScheduleNow()
        return evaluateBlockDecision(
            pkg = pkg,
            todayUsageMs = todayUsageMs,
            perAppLimitMins = store.getPerAppLimitMinutes(pkg),
            blockedPackages = store.getBlockedPackages(),
            sessionActive = session.active && !session.isBreakPhase,
            strictLockActive = session.strictLockbox || store.isMissionLockActive(),
            modeLabel = session.modeLabel,
            subject = session.subject,
            entLimitMins = store.legacyLedger.getEntertainmentLimitMinutes(),
            entExhausted = store.legacyLedger.isEntertainmentExhausted(),
            lectureImmunityEnabled = store.isLectureImmunityEnabled(),
            activeScheduleLabel = activeSchedule?.label,
        )
    }

    internal fun evaluateBlockDecision(
        pkg: String,
        todayUsageMs: Long,
        perAppLimitMins: Int,
        blockedPackages: Set<String>,
        sessionActive: Boolean,
        strictLockActive: Boolean,
        modeLabel: String,
        subject: String,
        entLimitMins: Int,
        entExhausted: Boolean,
        lectureImmunityEnabled: Boolean,
        activeScheduleLabel: String? = null,
    ): Pair<Boolean, String> {
        if (pkg in coreUtilityPackages) return false to ""

        if (perAppLimitMins > 0 && todayUsageMs >= perAppLimitMins * 60_000L) {
            return true to "Daily limit ($perAppLimitMins min) reached"
        }

        if (pkg in blockedPackages && (sessionActive || strictLockActive || activeScheduleLabel != null)) {
            val reason = if (activeScheduleLabel != null && !sessionActive && !strictLockActive) {
                "Scheduled focus: $activeScheduleLabel"
            } else {
                "Locked during $modeLabel ($subject)"
            }
            return true to reason
        }

        if (activeScheduleLabel != null && pkg in shortFormAndSocialPackages &&
            !(pkg == "com.google.android.youtube" && lectureImmunityEnabled)
        ) {
            return true to "Scheduled focus: $activeScheduleLabel"
        }

        val entCapEnforced = (entLimitMins > 0 && entExhausted) ||
            (entLimitMins <= 0 && strictLockActive)
        if (entCapEnforced && pkg in shortFormAndSocialPackages) {
            if (pkg == "com.google.android.youtube" && lectureImmunityEnabled) {
                return false to ""
            }
            return true to if (entLimitMins <= 0) {
                "Entertainment apps blocked during Strict Lockbox"
            } else {
                "Entertainment budget ($entLimitMins min) exhausted"
            }
        }
        return false to ""
    }
}
