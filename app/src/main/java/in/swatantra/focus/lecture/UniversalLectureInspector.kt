package `in`.swatantra.focus.lecture

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Rect
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import `in`.swatantra.focus.classifier.FocusBucketClassifier
import `in`.swatantra.focus.ledger.FocusSanctuaryStore
import `in`.swatantra.focus.network.AdultDomainCatalog
import `in`.swatantra.focus.stats.UsageInsightsRepository
import `in`.swatantra.focus.ui.SafeUrlInterceptorActivity
import kotlin.math.max

/**
 * Play-Store compliant Behavioral & Short-Form Guard:
 * 1. Kills YouTube Shorts, Instagram Reels, Facebook Reels, and Snapchat Spotlight
 *    while preserving Lectures (>=35% viewport / study keywords) and DMs/utilities.
 * 2. Prevents impulse bypass or uninstall of active Strict Lockbox / Guardian Lock in Settings
 *    (zero interference when Strict Lock is OFF).
 * 3. Secondary browser URL & chrome://settings/security DoH-bypass guard under Adult Shield.
 * 4. Launches the Interactive Urge Surfing Wave & Thought Parking Lot on blocked app launches.
 */
class UniversalLectureInspector : AccessibilityService() {

    private lateinit var store: FocusSanctuaryStore
    private var lastInterceptElapsedMs: Long = 0L
    private var lastMidSessionCheckElapsedMs: Long = 0L
    private var lastMidSessionPkg: String = ""
    private var cachedUsageSnapshotAtMs: Long = 0L
    private var cachedUsageMap: Map<String, Long> = emptyMap()
    private var cachedHomePkg: String? = null

    private val shortFormViewIds = mapOf(
        "com.google.android.youtube" to listOf(
            "com.google.android.youtube:id/reel_recycler",
            "com.google.android.youtube:id/reel_watch_player",
            "com.google.android.youtube:id/shorts_pivot_button",
            "com.google.android.youtube:id/reel_player_page_container",
        ),
        "com.instagram.android" to listOf(
            "com.instagram.android:id/clips_viewer_view_pager",
            "com.instagram.android:id/clips_video_container",
        ),
        "com.facebook.katana" to listOf(
            "com.facebook.katana:id/reels_viewer",
        ),
    )

    private val browserUrlViewIds = listOf(
        "com.android.chrome:id/url_bar",
        "com.chrome.beta:id/url_bar",
        "com.brave.browser:id/url_bar",
        "com.microsoft.emmx:id/url_bar",
        "org.mozilla.firefox:id/mozac_browser_toolbar_url_view",
        "com.sec.android.app.sbrowser:id/location_bar_edit_text",
        "com.opera.browser:id/url_field",
        "com.duckduckgo.mobile.android:id/omnibarTextInput",
    )

    private val lectureKeywords = listOf(
        "lecture", "physics wallah", "pw ", "jee", "neet", "upsc", "gate ", "ncert",
        "oneshot", "one shot", "marathon", "class ", "chapter ", "theorem", "organic chemistry",
        "calculus", "programming", "kotlin", "python", "data structures", "algorithms", "khan academy",
    )

    private val settingsAndInstallerPackages = setOf(
        "com.android.settings",
        "com.google.android.packageinstaller",
        "com.android.packageinstaller",
        "com.miui.securitycenter",
        "com.samsung.android.lool",
        "com.android.vpndialogs",
    )

    private val exemptSystemPackages = setOf(
        "android",
        "com.android.systemui",
        "com.android.phone",
        "com.android.server.telecom",
        "com.google.android.dialer",
        "com.android.dialer",
        "com.samsung.android.dialer",
    )

    override fun onServiceConnected() {
        super.onServiceConnected()
        store = FocusSanctuaryStore(createDeviceProtectedStorageContext())
        resolveHomePackage()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        if (!::store.isInitialized) {
            store = FocusSanctuaryStore(createDeviceProtectedStorageContext())
        }

        val pkg = event.packageName?.toString() ?: return
        if (pkg == packageName || pkg in exemptSystemPackages || pkg == resolveHomePackage()) {
            return
        }

        val strictActive = store.isStrictLockActive()
        val anyLockActive = store.isAnyLockActive()
        val activeRoot = rootInActiveWindow
        val root = if (activeRoot?.packageName?.toString() == pkg) {
            activeRoot
        } else {
            runCatching {
                windows?.firstOrNull { it.root?.packageName?.toString() == pkg }?.root
            }.getOrNull() ?: activeRoot
        }

        // 1. Strict Mode Settings-Uninstall / Bypass Guard (ONLY when Strict/Guardian Lock is ON)
        if (strictActive && store.isStrictUninstallGuardEnabled() && pkg in settingsAndInstallerPackages) {
            val winRoot = root ?: event.source
            if (winRoot != null && isProtectedSettingsTargetVisible(pkg, winRoot)) {
                if (!tryConsumeInterceptCooldown(1_500L)) return
                val backOk = performGlobalAction(GLOBAL_ACTION_BACK)
                Log.i("SwatantraGuard", "Settings guard triggered on pkg=$pkg backOk=$backOk")
                launchIntervention(
                    mode = SafeUrlInterceptorActivity.MODE_STRICT_GUARD,
                    targetPkg = pkg,
                    reason = "Strict Lockbox active — unlock only after countdown or Guardian PIN",
                    skipCooldown = true,
                )
                return
            }
        }

        // 2. App Blocker & Daily Per-App Cap (triggers Interactive Urge Surfing Wave on launch & mid-session)
        val nowElapsed = android.os.SystemClock.elapsedRealtime()
        val isWindowState = event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        val isThrottledContentCheck = event.eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED &&
            (pkg != lastMidSessionPkg || nowElapsed - lastMidSessionCheckElapsedMs >= 6_000L)
        if (isWindowState || isThrottledContentCheck) {
            lastMidSessionCheckElapsedMs = nowElapsed
            lastMidSessionPkg = pkg
            val todayUsageMs = getCachedTodayUsage(pkg)
            val (blocked, reason) = FocusBucketClassifier.shouldBlockAppLaunchNow(pkg, store, todayUsageMs)
            if (blocked) {
                launchIntervention(
                    mode = SafeUrlInterceptorActivity.MODE_URGE_SURF,
                    targetPkg = pkg,
                    reason = reason,
                )
                return
            }
        }

        if (root == null) return

        // 3. Browser Adult URL, Custom Blocked Domains & chrome://settings/security Anti-Bypass Guard
        val adultShieldOn = store.isAdultShieldEnabled()
        val customDomains = store.getCustomBlockedDomains()
        if ((adultShieldOn || customDomains.isNotEmpty()) && FocusBucketClassifier.isBrowserPackage(this, pkg)) {
            if (inspectBrowserForAdultOrBypass(root, adultShieldOn, customDomains)) {
                if (!tryConsumeInterceptCooldown(1_500L)) return
                performGlobalAction(GLOBAL_ACTION_BACK)
                launchIntervention(
                    mode = SafeUrlInterceptorActivity.MODE_ADULT_SHIELD,
                    targetPkg = pkg,
                    reason = if (adultShieldOn) {
                        "Adult content, blocked site, or DNS bypass stopped by Swatantra Shield"
                    } else {
                        "Blocked website stopped by Swatantra Shield"
                    },
                    skipCooldown = true,
                )
                return
            }
        }

        // 4. Surgical Short-Form Feed Blocker with Lecture-Mode Immunity
        if (pkg in shortFormViewIds.keys || pkg == "com.snapchat.android") {
            val blockedShortForm = when (pkg) {
                "com.google.android.youtube" -> store.isYouTubeShortsBlocked() && isYouTubeShortsVisible(root)
                "com.instagram.android" -> store.isInstagramReelsBlocked() && isInstagramReelsVisible(root)
                "com.facebook.katana" -> store.isFacebookReelsBlocked() && isFacebookReelsVisible(root)
                "com.snapchat.android" -> store.isSnapchatSpotlightBlocked() && isSnapchatSpotlightVisible(root)
                else -> false
            }

            if (blockedShortForm && (!anyLockActive || !store.isLectureImmunityEnabled() || !isEducationalLectureViewport(root))) {
                if (!tryConsumeInterceptCooldown(1_500L)) return
                store.recordShortFormIntercepted()
                performGlobalAction(GLOBAL_ACTION_BACK)
                launchIntervention(
                    mode = SafeUrlInterceptorActivity.MODE_REELS_BLOCK,
                    targetPkg = pkg,
                    reason = "Short-form dopamine feed intercepted — stay focused on your lecture",
                    skipCooldown = true,
                )
                return
            }

            // 5. YouTube Study Mode: allow whitelisted study channels/lectures, block distracting feed
            if (pkg == "com.google.android.youtube" && store.isYouTubeStudyModeEnabled()) {
                val studyText = collectShallowText(root, maxNodes = 60)
                val allowedByChannel = FocusSanctuaryStore.matchesYouTubeStudyAllowlist(
                    studyText,
                    store.getYouTubeAllowedChannels(),
                )
                val isSearchOrLecture = allowedByChannel || isEducationalLectureViewport(root) ||
                    hasVisibleText(root, "Search YouTube") && !hasVisibleText(root, "Home")
                if (!isSearchOrLecture && hasVisibleText(root, "Subscriptions").not() &&
                    (hasVisibleText(root, "Home") || hasVisibleText(root, "For you") || hasVisibleText(root, "Trending"))
                ) {
                    if (!tryConsumeInterceptCooldown(1_500L)) return
                    store.recordShortFormIntercepted()
                    performGlobalAction(GLOBAL_ACTION_BACK)
                    launchIntervention(
                        mode = SafeUrlInterceptorActivity.MODE_REELS_BLOCK,
                        targetPkg = pkg,
                        reason = "YouTube Study Mode active — open a whitelisted study channel or lecture",
                        skipCooldown = true,
                    )
                }
            }
        }
    }

    override fun onInterrupt() = Unit

    private fun isYouTubeShortsVisible(root: AccessibilityNodeInfo): Boolean {
        val ids = shortFormViewIds["com.google.android.youtube"].orEmpty()
        for (id in ids) {
            val nodes = runCatching { root.findAccessibilityNodeInfosByViewId(id) }.getOrNull()
            if (!nodes.isNullOrEmpty() && nodes.any { it.isVisibleToUser }) {
                // Distinguish bottom Shorts tab button from active player only when inside reel viewer
                if (id.endsWith("shorts_pivot_button")) {
                    val selected = nodes.any { it.isSelected }
                    if (!selected) continue
                }
                return true
            }
        }
        return false
    }

    private fun isInstagramReelsVisible(root: AccessibilityNodeInfo): Boolean {
        val ids = shortFormViewIds["com.instagram.android"].orEmpty()
        for (id in ids) {
            val nodes = runCatching { root.findAccessibilityNodeInfosByViewId(id) }.getOrNull()
            if (!nodes.isNullOrEmpty() && nodes.any { it.isVisibleToUser }) {
                return true
            }
        }
        return false
    }

    private fun isFacebookReelsVisible(root: AccessibilityNodeInfo): Boolean {
        val ids = shortFormViewIds["com.facebook.katana"].orEmpty()
        for (id in ids) {
            val nodes = runCatching { root.findAccessibilityNodeInfosByViewId(id) }.getOrNull()
            if (!nodes.isNullOrEmpty() && nodes.any { it.isVisibleToUser }) {
                return true
            }
        }
        val reelsMarkers = runCatching { root.findAccessibilityNodeInfosByText("Reels") }.getOrNull()
        return !reelsMarkers.isNullOrEmpty() && hasSelectedFeedMarker(reelsMarkers)
    }

    private fun isSnapchatSpotlightVisible(root: AccessibilityNodeInfo): Boolean {
        val markers = runCatching { root.findAccessibilityNodeInfosByText("Spotlight") }.getOrNull()
        return !markers.isNullOrEmpty() && hasSelectedFeedMarker(markers)
    }

    private fun hasSelectedFeedMarker(nodes: List<AccessibilityNodeInfo>): Boolean {
        return nodes.any { it.isVisibleToUser && (it.isSelected || it.isChecked) }
    }

    private fun isEducationalLectureViewport(root: AccessibilityNodeInfo): Boolean {
        val textBlob = collectShallowText(root, maxNodes = 40).lowercase()
        if (lectureKeywords.any { textBlob.contains(it) }) return true

        val dm = resources.displayMetrics
        val screenHeight = max(1, dm.heightPixels)
        val screenWidth = max(1, dm.widthPixels)
        val playerNodes = runCatching {
            root.findAccessibilityNodeInfosByViewId("com.google.android.youtube:id/watch_player")
        }.getOrNull().orEmpty()
        for (node in playerNodes) {
            val rect = Rect()
            node.getBoundsInScreen(rect)
            val widthRatio = rect.width().toFloat() / screenWidth.toFloat()
            val heightRatio = rect.height().toFloat() / screenHeight.toFloat()
            if (widthRatio >= 0.70f && heightRatio >= 0.35f) return true
        }
        return false
    }

    private fun inspectBrowserForAdultOrBypass(
        root: AccessibilityNodeInfo,
        adultShieldOn: Boolean,
        customDomains: Set<String>,
    ): Boolean {
        for (id in browserUrlViewIds) {
            val urlNodes = runCatching { root.findAccessibilityNodeInfosByViewId(id) }.getOrNull() ?: continue
            for (node in urlNodes) {
                val urlText = node.text?.toString().orEmpty()
                if (urlText.isBlank()) continue
                if (adultShieldOn && AdultDomainCatalog.containsAdultUrlOrBypassPattern(urlText)) {
                    return true
                }
                if (AdultDomainCatalog.containsCustomBlockedDomain(urlText, customDomains)) {
                    return true
                }
            }
        }
        return false
    }

    private fun hasVisibleText(root: AccessibilityNodeInfo, needle: String): Boolean {
        val matches = runCatching { root.findAccessibilityNodeInfosByText(needle) }.getOrNull()
        return !matches.isNullOrEmpty() && matches.any { it.isVisibleToUser }
    }

    private fun isProtectedSettingsTargetVisible(pkg: String, root: AccessibilityNodeInfo): Boolean {
        if (pkg == "com.android.vpndialogs" && store.isAdultShieldEnabled()) {
            return true
        }
        val textBlob = collectShallowText(root, maxNodes = 220).lowercase()
        val mentionsSelf = hasVisibleText(root, "swatantra") || textBlob.contains("swatantra")
        val hasDangerAction = hasVisibleText(root, "uninstall") ||
            hasVisibleText(root, "force stop") ||
            hasVisibleText(root, "deactivate") ||
            hasVisibleText(root, "use swatantra") ||
            hasVisibleText(root, "disconnect") ||
            hasVisibleText(root, "erase") ||
            hasVisibleText(root, "factory data reset") ||
            textBlob.contains("uninstall") ||
            textBlob.contains("force stop") ||
            textBlob.contains("deactivate") ||
            textBlob.contains("use swatantra") ||
            textBlob.contains("disconnect") ||
            textBlob.contains("erase") ||
            textBlob.contains("factory data reset")
        if (mentionsSelf && hasDangerAction) return true

        if (store.isAdultShieldEnabled() && (hasVisibleText(root, "private dns") || textBlob.contains("private dns"))) {
            return true
        }
        return false
    }

    private fun collectShallowText(root: AccessibilityNodeInfo, maxNodes: Int): String {
        val sb = StringBuilder()
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var count = 0
        while (queue.isNotEmpty() && count < maxNodes) {
            val cur = queue.removeFirst()
            count++
            cur.text?.let { sb.append(it).append(' ') }
            cur.contentDescription?.let { sb.append(it).append(' ') }
            for (i in 0 until cur.childCount) {
                cur.getChild(i)?.let { queue.addLast(it) }
            }
        }
        return sb.toString()
    }

    private fun tryConsumeInterceptCooldown(cooldownMs: Long = 1_500L): Boolean {
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - lastInterceptElapsedMs < cooldownMs) return false
        lastInterceptElapsedMs = now
        return true
    }

    private fun launchIntervention(
        mode: String,
        targetPkg: String,
        reason: String,
        skipCooldown: Boolean = false,
    ) {
        if (!skipCooldown && !tryConsumeInterceptCooldown(1_200L)) return

        runCatching {
            val intent = Intent(this, SafeUrlInterceptorActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra(SafeUrlInterceptorActivity.EXTRA_MODE, mode)
                putExtra(SafeUrlInterceptorActivity.EXTRA_TARGET_PKG, targetPkg)
                putExtra(SafeUrlInterceptorActivity.EXTRA_REASON, reason)
            }
            startActivity(intent)
        }.onFailure {
            Log.w("SwatantraGuard", "launchIntervention failed: ${it.javaClass.simpleName}: ${it.message}")
        }
    }

    private fun getCachedTodayUsage(pkg: String): Long {
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - cachedUsageSnapshotAtMs > 6_000L) {
            cachedUsageMap = UsageInsightsRepository.getTodayUsageByPackage(this)
            cachedUsageSnapshotAtMs = now
        }
        return cachedUsageMap[pkg] ?: 0L
    }

    private fun resolveHomePackage(): String? {
        if (cachedHomePkg != null) return cachedHomePkg
        val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val resolved = runCatching {
            packageManager.resolveActivity(homeIntent, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
        }.getOrNull()
        // Never treat com.android.settings (FallbackHome during Direct Boot / visibility filtering)
        // or the OS chooser ("android") as the Home launcher, or Settings events would be ignored.
        if (resolved != null && resolved != "android" && resolved !in settingsAndInstallerPackages) {
            cachedHomePkg = resolved
            return resolved
        }
        return null
    }
}
