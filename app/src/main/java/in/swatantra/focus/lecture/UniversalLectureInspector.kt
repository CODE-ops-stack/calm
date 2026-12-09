package `in`.swatantra.focus.lecture

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.graphics.Rect
import android.media.AudioManager
import android.os.SystemClock
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import `in`.swatantra.focus.classifier.FourBucketClassifier
import `in`.swatantra.focus.dpc.SwatantraAdminReceiver

class UniversalLectureInspector : AccessibilityService() {

    private val blockedShortFormViewIds = setOf(
        "com.google.android.youtube:id/reel_recycler",
        "com.google.android.youtube:id/reel_watch_player",
        "com.google.android.youtube:id/shorts_pivot_button"
    )

    private val blockedResetTexts = listOf(
        "Factory data reset",
        "Erase all data",
        "*2767*3855#",
        "*#*#7780#*#*"
    )

    override fun onServiceConnected() {
        super.onServiceConnected()
        serviceInfo = (serviceInfo ?: AccessibilityServiceInfo()).apply {
            flags = flags or
                AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS or
                AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
            notificationTimeout = 1500L
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val root = rootInActiveWindow ?: return
        val pkg = (event?.packageName ?: root.packageName)?.toString()
        if (!pkg.isNullOrBlank()) {
            val deContext = createDeviceProtectedStorageContext()
            val entPrefs = deContext.getSharedPreferences("entertainment_prefs_de", Context.MODE_PRIVATE)
            val nowElapsed = SystemClock.elapsedRealtime()
            val editor = entPrefs.edit()
                .putString("last_fg_pkg", pkg)
                .putLong("last_fg_elapsed_ms", nowElapsed)

            val studyPrefs = deContext.getSharedPreferences("dynamic_study_whitelist_de", Context.MODE_PRIVATE)
            val isLocked = studyPrefs.getBoolean("mission_lock_active", false)
            if (isLocked) {
                val entertainmentPkgs = entPrefs.getStringSet("entertainment_pkgs_to_suspend", emptySet()) ?: emptySet()
                val studyPkgs = studyPrefs.getStringSet("study_pkgs", emptySet()) ?: emptySet()
                if (pkg in studyPkgs && !containsBlockedDistractionNode(root) && isVerifiedActiveLectureSession(studyPkgs)) {
                    editor.putLong("last_verified_lecture_elapsed_ms", nowElapsed)
                }
                if (pkg in entertainmentPkgs) {
                    val limitMins = entPrefs.getInt("entertainment_limit_minutes", 0)
                    val usedMs = entPrefs.getLong("entertainment_used_elapsed_ms", 0L)
                    if (limitMins <= 0 || usedMs >= limitMins * 60_000L) {
                        val dpm = deContext.getSystemService(DevicePolicyManager::class.java)
                        val admin = ComponentName(deContext, SwatantraAdminReceiver::class.java)
                        if (dpm?.isDeviceOwnerApp(deContext.packageName) == true) {
                            runCatching { dpm.setPackagesSuspended(admin, arrayOf(pkg), true) }
                            runCatching { dpm.setLockTaskPackages(admin, FourBucketClassifier(deContext).buildLockTaskAllowlist(studyPkgs)) }
                        }
                        performGlobalAction(GLOBAL_ACTION_HOME)
                        editor.apply()
                        return
                    } else if (entPrefs.getLong("entertainment_last_sample_elapsed_ms", -1L) <= 0L) {
                        editor.putLong("entertainment_last_sample_elapsed_ms", nowElapsed)
                    }
                } else {
                    editor.putLong("entertainment_last_sample_elapsed_ms", -1L)
                }
            }
            editor.apply()
        }

        if (containsBlockedDistractionNode(root)) {
            performGlobalAction(GLOBAL_ACTION_BACK)
        }
    }

    override fun onInterrupt() {}

    fun isVerifiedActiveLectureSession(studyPackages: Set<String>): Boolean {
        val audioManager = getSystemService(AudioManager::class.java) ?: return false
        if (!audioManager.isMusicActive) return false

        val interactiveWindows = windows ?: return false
        val displayMetrics = resources.displayMetrics
        val totalScreenArea = (displayMetrics.widthPixels * displayMetrics.heightPixels).coerceAtLeast(1)

        var foregroundStudyArea = 0
        for (window in interactiveWindows) {
            if (window.isInPictureInPictureMode) return false
            if (window.type == AccessibilityWindowInfo.TYPE_APPLICATION) {
                val pkg = window.root?.packageName?.toString() ?: continue
                val bounds = Rect()
                window.getBoundsInScreen(bounds)
                val area = bounds.width() * bounds.height()

                if (pkg in studyPackages) {
                    if (window.root != null && containsBlockedDistractionNode(window.root)) {
                        return false
                    }
                    foregroundStudyArea = maxOf(foregroundStudyArea, area)
                }
            }
        }

        val coverageRatio = foregroundStudyArea.toDouble() / totalScreenArea.toDouble()
        return coverageRatio >= 0.35
    }

    private fun containsBlockedDistractionNode(root: AccessibilityNodeInfo): Boolean {
        // Inspect for YouTube Shorts distraction view IDs
        for (viewId in blockedShortFormViewIds) {
            if (root.findAccessibilityNodeInfosByViewId(viewId).isNotEmpty()) return true
        }
        // Inspect for Settings/Dialer factory reset triggers & USSD backdoor codes
        for (resetText in blockedResetTexts) {
            if (root.findAccessibilityNodeInfosByText(resetText).isNotEmpty()) return true
        }
        return false
    }

    companion object {
        fun ensureAccessibilityServiceBound(context: Context) {
            val deContext = context.createDeviceProtectedStorageContext()
            val dpm = deContext.getSystemService(DevicePolicyManager::class.java) ?: return
            val admin = ComponentName(deContext, SwatantraAdminReceiver::class.java)
            if (!dpm.isDeviceOwnerApp(deContext.packageName)) return

            val flatComponent = ComponentName(deContext, UniversalLectureInspector::class.java).flattenToString()
            val current = runCatching {
                Settings.Secure.getString(
                    deContext.contentResolver,
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
                )
            }.getOrNull() ?: ""

            if (!current.contains(flatComponent)) {
                val updated = if (current.isBlank()) flatComponent else "$current:$flatComponent"
                runCatching { dpm.setSecureSetting(admin, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, updated) }
                runCatching { dpm.setSecureSetting(admin, Settings.Secure.ACCESSIBILITY_ENABLED, "1") }
            }
        }
    }
}
