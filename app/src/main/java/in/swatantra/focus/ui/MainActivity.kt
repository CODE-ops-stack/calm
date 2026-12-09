package `in`.swatantra.focus.ui

import android.app.Activity
import android.app.AlertDialog
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.text.InputFilter
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import `in`.swatantra.focus.classifier.FourBucketClassifier
import `in`.swatantra.focus.classifier.StrictPlayStoreAppVerifier
import `in`.swatantra.focus.classifier.applyMissionLockAdultAndAntiBypassShield
import `in`.swatantra.focus.classifier.clampEntertainmentLimitMinutes
import `in`.swatantra.focus.dpc.AtomicDeprovisionManager
import `in`.swatantra.focus.dpc.ParentTotpAuthenticator
import `in`.swatantra.focus.dpc.SwatantraAdminReceiver
import `in`.swatantra.focus.ledger.MonotonicDualClockLedger
import `in`.swatantra.focus.watchdog.SwatantraWatchdogService
import java.security.MessageDigest
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class MainActivity : Activity() {

    companion object {
        const val MISSION_THEME_ID = "ON_A_MISSION_COMMAND_DECK_V7_1"
        const val TACTICAL_IF_THEN_DIRECTIVE_V7_1 = "TACTICAL_IF_THEN_DIRECTIVE_V7_1"
        const val PREFS_DIRECTIVES = "mission_directives_de"
        const val KEY_ACTIVE_DIRECTIVE = "active_if_then_directive"
        const val PREFS_STUDY = "dynamic_study_whitelist_de"
        const val KEY_STUDY_PKGS = "study_pkgs"
        const val KEY_STUDY_CONFIGURED = "study_apps_configured"
        const val KEY_MISSION_LOCK_ACTIVE = "mission_lock_active"
        const val KEY_ENTERTAINMENT_CAP = "entertainment_cap_minutes"

        val UNIVERSAL_IF_THEN_DIRECTIVES = listOf(
            "IF urge to browse hits -> THEN solve 2 practice questions now. Your big goal is waiting.",
            "IF stuck on a problem > 5m -> THEN write 1 known formula & test a simple case. Every mark counts.",
            "IF focus drops mid-lecture -> THEN pause & summarize the last 3 minutes on paper. Stay on mission."
        )
    }

    private val bgExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private var activeDialog: AlertDialog? = null
    private var hasAutoPromptedStudyPicker = false

    private lateinit var subHeader: TextView
    private lateinit var telemetryBanner: TextView
    private lateinit var uninstallTile: Button
    private lateinit var entertainmentCapTile: Button

    private fun runOnBg(task: () -> Unit) {
        if (isDestroyed || bgExecutor.isShutdown) return
        runCatching { bgExecutor.execute(task) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        hasAutoPromptedStudyPicker = savedInstanceState?.getBoolean("has_auto_prompted_picker", false) ?: false
        val deContext = createDeviceProtectedStorageContext()
        runCatching {
            deContext.startForegroundService(Intent(deContext, SwatantraWatchdogService::class.java))
        }

        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#0B0F17"))
            isFillViewport = true
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setBackgroundColor(Color.parseColor("#0B0F17"))
            setPadding(48, 48, 48, 48)
        }

        val header = TextView(this).apply {
            text = "SWATANTRA // ON A MISSION"
            textSize = 22f
            setTextColor(Color.parseColor("#10B981"))
            gravity = Gravity.CENTER_HORIZONTAL
        }

        subHeader = TextView(this).apply {
            textSize = 13f
            setTextColor(Color.parseColor("#94A3B8"))
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, 8, 0, 20)
        }
        refreshStatusBanner(deContext)

        telemetryBanner = TextView(this).apply {
            text = "TELEMETRY \u2022 SORTIE LOGGED: --m | COMMS SHIELD: --m / 60m (112 IMMUNE)"
            textSize = 13f
            setTextColor(Color.parseColor("#F59E0B"))
            setBackgroundColor(Color.parseColor("#161F30"))
            setPadding(24, 22, 24, 22)
            gravity = Gravity.CENTER_HORIZONTAL
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 0, 0, 20) }
            layoutParams = lp
        }

        val directivePrefs = deContext.getSharedPreferences(PREFS_DIRECTIVES, Context.MODE_PRIVATE)
        var activeDirective = directivePrefs.getString(KEY_ACTIVE_DIRECTIVE, UNIVERSAL_IF_THEN_DIRECTIVES[0])
            ?: UNIVERSAL_IF_THEN_DIRECTIVES[0]

        val directiveBanner = TextView(this).apply {
            text = "ARMED IF-THEN DIRECTIVE:\n$activeDirective"
            textSize = 12f
            setTextColor(Color.parseColor("#E2E8F0"))
            setBackgroundColor(Color.parseColor("#161F30"))
            setPadding(24, 20, 24, 20)
            gravity = Gravity.CENTER_HORIZONTAL
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 0, 0, 12) }
            layoutParams = lp
        }

        val cycleDirectiveTile = Button(this).apply {
            text = "[ARM IF-THEN DIRECTIVE] \u2022 Cycle Motivating Rule"
            textSize = 13f
            setBackgroundColor(Color.parseColor("#1E293B"))
            setTextColor(Color.parseColor("#F59E0B"))
            setPadding(24, 20, 24, 20)
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 0, 0, 16) }
            layoutParams = lp
            setOnClickListener {
                val currentIdx = UNIVERSAL_IF_THEN_DIRECTIVES.indexOf(activeDirective)
                val nextIdx = (currentIdx + 1) % UNIVERSAL_IF_THEN_DIRECTIVES.size
                activeDirective = UNIVERSAL_IF_THEN_DIRECTIVES[nextIdx]
                directivePrefs.edit().putString(KEY_ACTIVE_DIRECTIVE, activeDirective).commit()
                directiveBanner.text = "ARMED IF-THEN DIRECTIVE:\n$activeDirective"
                Toast.makeText(this@MainActivity, "If-Then Directive Armed", Toast.LENGTH_SHORT).show()
            }
        }

        fun createTile(label: String, bgHex: String, onClick: () -> Unit): Button {
            return Button(this).apply {
                text = label
                textSize = 14f
                setBackgroundColor(Color.parseColor(bgHex))
                setTextColor(Color.WHITE)
                setPadding(28, 28, 28, 28)
                val lp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(0, 0, 0, 16) }
                layoutParams = lp
                setOnClickListener { onClick() }
            }
        }

        val studyPrefs = deContext.getSharedPreferences(PREFS_STUDY, Context.MODE_PRIVATE)

        val selectStudyAppsTile = createTile("[SELECT MY STUDY APPS] \u2022 Choose Allowed Apps", "#0F766E") {
            showStudyAppSelector(deContext, engageLockAfterSave = false)
        }

        val studyTile = createTile("[ENGAGE MISSION LOCK] \u2022 Lock Phone & Open Study Apps", "#059669") {
            val configured = studyPrefs.getBoolean(KEY_STUDY_CONFIGURED, false)
            if (!configured) {
                showStudyAppSelector(deContext, engageLockAfterSave = true)
            } else {
                engageMissionLockAsync(deContext)
            }
        }

        // ── Entertainment Cap Tile (hidden during Mission Lock) ──
        val capOptions = listOf(0, 15, 30, 45)
        val savedCap = clampEntertainmentLimitMinutes(
            studyPrefs.getInt(KEY_ENTERTAINMENT_CAP, 0)
        )
        var currentCapIdx = capOptions.indexOfFirst { it >= savedCap }.takeIf { it >= 0 } ?: 0
        entertainmentCapTile = Button(this).apply {
            val cap = capOptions[currentCapIdx]
            text = if (cap == 0) "[ENTERTAINMENT CAP: 0 MIN (Fully Blocked)]"
                   else "[ENTERTAINMENT CAP: $cap MIN / day]"
            textSize = 14f
            setBackgroundColor(Color.parseColor("#1E3A5F"))
            setTextColor(Color.WHITE)
            setPadding(28, 28, 28, 28)
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 0, 0, 16) }
            layoutParams = lp
            setOnClickListener {
                currentCapIdx = (currentCapIdx + 1) % capOptions.size
                val chosen = capOptions[currentCapIdx]
                studyPrefs.edit().putInt(KEY_ENTERTAINMENT_CAP, chosen).commit()
                text = if (chosen == 0) "[ENTERTAINMENT CAP: 0 MIN (Fully Blocked)]"
                       else "[ENTERTAINMENT CAP: $chosen MIN / day]"
            }
        }

        val parkingTile = createTile("[TACTICAL INTERCEPT] \u2022 Park Urge / Doubt (10-Min Rule)", "#D97706") {
            startActivity(Intent(this, SafeUrlInterceptorActivity::class.java))
        }

        val wifiSettingsTile = createTile("[COMMS & UPLINK] \u2022 Safe Wi-Fi & Network Panel", "#1E293B") {
            runCatching {
                startActivity(Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY))
            }.onFailure {
                runCatching { startActivity(Intent(Settings.ACTION_WIFI_SETTINGS)) }
            }
        }

        val emergencyDialTile = createTile("[PRIORITY CHANNEL] \u2022 Family (3-Slot) & 112 Emergency", "#0F766E") {
            runCatching { startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:"))) }
        }

        val resetFamilyTile = createTile("[CHANGE FAMILY PIN & NUMBERS] \u2022 Parent Auth", "#1E293B") {
            showParentAuthDialog(deContext, mode = "RESET_FAMILY")
        }

        val safeDeprovisionTile = createTile("[MISSION STAND-DOWN] \u2022 Parent Dual-Key Unlock", "#334155") {
            showParentAuthDialog(deContext, mode = "UNLOCK_AND_DEPROVISION")
        }

        uninstallTile = Button(this).apply {
            text = "[UNINSTALL SWATANTRA]"
            textSize = 14f
            setBackgroundColor(Color.parseColor("#450A0A"))
            setTextColor(Color.parseColor("#EF4444"))
            setPadding(28, 28, 28, 28)
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 0, 0, 16) }
            layoutParams = lp
            setOnClickListener {
                val dpm = deContext.getSystemService(DevicePolicyManager::class.java)
                val isDO = dpm?.isDeviceOwnerApp(packageName) == true
                val pinConfigured = deContext.getSharedPreferences("call_engine_de", Context.MODE_PRIVATE)
                    .getString("family_pin_sha256", null) != null

                if (!isDO && !pinConfigured) {
                    launchSystemUninstall()
                } else {
                    showParentAuthDialog(deContext, mode = "UNINSTALL")
                }
            }
        }

        root.addView(header)
        root.addView(subHeader)
        root.addView(telemetryBanner)
        root.addView(directiveBanner)
        root.addView(cycleDirectiveTile)
        root.addView(selectStudyAppsTile)
        root.addView(entertainmentCapTile)
        root.addView(studyTile)
        root.addView(parkingTile)
        root.addView(wifiSettingsTile)
        root.addView(emergencyDialTile)
        root.addView(resetFamilyTile)
        root.addView(safeDeprovisionTile)
        root.addView(uninstallTile)
        scroll.addView(root)
        setContentView(scroll)

        refreshLockStateVisibility(deContext)
    }

    private fun refreshTelemetryBanner(deContext: Context) {
        runOnBg {
            val (studyMs, callMs) = runCatching {
                MonotonicDualClockLedger(deContext).use { ledger ->
                    ledger.recordHeartbeatTick(
                        isStudying = false,
                        isOnNonWhitelistedCall = false,
                        verifiedTlsOrGnssTimeMs = null
                    )
                }
            }.getOrDefault(Pair(0L, 0L))
            val studyMins = studyMs / 60_000L
            val callMins = callMs / 60_000L
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                telemetryBanner.text = "TELEMETRY \u2022 SORTIE LOGGED: ${studyMins}m | COMMS SHIELD: ${callMins}m / 60m (112 IMMUNE)"
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean("has_auto_prompted_picker", hasAutoPromptedStudyPicker)
    }

    override fun onResume() {
        super.onResume()
        val deContext = createDeviceProtectedStorageContext()
        refreshStatusBanner(deContext)
        refreshLockStateVisibility(deContext)
        refreshTelemetryBanner(deContext)

        val callPrefs = deContext.getSharedPreferences("call_engine_de", Context.MODE_PRIVATE)
        val familyLocked = callPrefs.getBoolean("family_numbers_locked", false)
        if (!familyLocked) {
            startActivity(
                Intent(this, FamilySetupActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
                }
            )
            return
        }

        val studyPrefs = deContext.getSharedPreferences(PREFS_STUDY, Context.MODE_PRIVATE)
        val isLocked = studyPrefs.getBoolean(KEY_MISSION_LOCK_ACTIVE, false)
        val isConfigured = studyPrefs.getBoolean(KEY_STUDY_CONFIGURED, false)

        val dpm = deContext.getSystemService(DevicePolicyManager::class.java)
        // CRITICAL: Only call startLockTask() when Device Owner is truly active!
        if (dpm?.isDeviceOwnerApp(deContext.packageName) == true && isLocked) {
            runOnBg {
                applyMissionLockAdultAndAntiBypassShield(deContext)
            }
            runCatching { startLockTask() }
        }

        // Beginning Study App Picker: Prompt automatically once right after family setup if not yet configured and not locked
        if (!isConfigured && !isLocked && !hasAutoPromptedStudyPicker) {
            hasAutoPromptedStudyPicker = true
            showStudyAppSelector(deContext, engageLockAfterSave = false)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        runCatching { activeDialog?.dismiss() }
        activeDialog = null
        bgExecutor.shutdown()
    }

    private fun showSafely(dialog: AlertDialog?) {
        if (isFinishing || isDestroyed) return
        runCatching { activeDialog?.dismiss() }
        activeDialog = dialog
        runCatching { dialog?.show() }
    }

    private fun refreshStatusBanner(deContext: Context) {
        val dpm = deContext.getSystemService(DevicePolicyManager::class.java)
        val isDeviceOwner = dpm?.isDeviceOwnerApp(deContext.packageName) == true
        val isLocked = deContext.getSharedPreferences(PREFS_STUDY, Context.MODE_PRIVATE)
            .getBoolean(KEY_MISSION_LOCK_ACTIVE, false)
        subHeader.text = when {
            isDeviceOwner && isLocked -> "MISSION LOCK ENGAGED \u2022 DISTRACTIONS SUSPENDED"
            isDeviceOwner -> "DEVICE OWNER: ACTIVE \u2022 READY FOR MISSION"
            else -> "DEVICE OWNER: INACTIVE \u2022 RUN ADB dpm set-device-owner"
        }
    }

    private fun refreshLockStateVisibility(deContext: Context) {
        val studyPrefs = deContext.getSharedPreferences(PREFS_STUDY, Context.MODE_PRIVATE)
        val isLocked = studyPrefs.getBoolean(KEY_MISSION_LOCK_ACTIVE, false)
        // Hide tiles that must not be accessible during active Mission Lock
        uninstallTile.visibility = if (isLocked) View.GONE else View.VISIBLE
        entertainmentCapTile.visibility = if (isLocked) View.GONE else View.VISIBLE
        val cap = clampEntertainmentLimitMinutes(studyPrefs.getInt(KEY_ENTERTAINMENT_CAP, 0))
        entertainmentCapTile.text = if (cap == 0) {
            "[ENTERTAINMENT CAP: 0 MIN (Fully Blocked)]"
        } else {
            "[ENTERTAINMENT CAP: $cap MIN / day]"
        }
    }

    private fun isEligibleStudyCandidate(pkg: String, pm: PackageManager, label: String = ""): Boolean {
        if (pkg == packageName) return false

        val browserIntent = Intent(Intent.ACTION_VIEW, Uri.parse("http://www.example.com")).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
            `package` = pkg
        }
        val isBrowser = runCatching { pm.queryIntentActivities(browserIntent, 0).isNotEmpty() }.getOrDefault(false)
        if (isBrowser) return false

        val vpnIntent = Intent("android.net.VpnService").apply {
            `package` = pkg
        }
        val isVpn = runCatching { pm.queryIntentServices(vpnIntent, 0).isNotEmpty() }.getOrDefault(false)
        if (isVpn) return false

        val pkgLower = pkg.lowercase()
        val labelLower = label.lowercase()
        if (pkgLower.contains("browser") || pkgLower.contains("vpn") || pkgLower.contains("proxy") ||
            pkgLower.contains("chrome") || pkgLower.contains("firefox") || pkgLower.contains("opera") ||
            pkgLower.contains("brave") || pkgLower.contains("ucbrowser")
        ) {
            return false
        }

        if (pkg in StrictPlayStoreAppVerifier.curatedStudyPackages) return true

        val category = runCatching { pm.getApplicationInfo(pkg, 0).category }.getOrDefault(-1)
        if (category in StrictPlayStoreAppVerifier.blacklistedCategories) return false

        if (StrictPlayStoreAppVerifier.entertainmentTokens.any { pkgLower.contains(it) || labelLower.contains(it) }) {
            return false
        }
        return true
    }

    private fun showStudyAppSelector(deContext: Context, engageLockAfterSave: Boolean) {
        Toast.makeText(this, "Scanning installed apps...", Toast.LENGTH_SHORT).show()
        runOnBg {
            val launcherIntent = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            }
            val resolved = runCatching {
                packageManager.queryIntentActivities(launcherIntent, 0)
            }.getOrDefault(emptyList())

            val candidates = resolved
                .mapNotNull { info ->
                    val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                    val label = runCatching { info.loadLabel(packageManager).toString() }.getOrDefault(pkg)
                    if (!isEligibleStudyCandidate(pkg, packageManager, label)) return@mapNotNull null
                    pkg to label
                }
                .distinctBy { it.first }
                .sortedBy { it.second.lowercase() }

            val studyPrefs = deContext.getSharedPreferences(PREFS_STUDY, Context.MODE_PRIVATE)
            val savedSet = studyPrefs.getStringSet(KEY_STUDY_PKGS, emptySet())?.toMutableSet() ?: mutableSetOf()

            val labels = candidates.map { it.second }.toTypedArray()
            val checked = BooleanArray(candidates.size) { idx -> candidates[idx].first in savedSet }

            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread

                val titleView = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(64, 48, 64, 16)
                    addView(TextView(this@MainActivity).apply {
                        text = "Select Study Apps for Lock Mode"
                        textSize = 18f
                        setTextColor(Color.parseColor("#10B981"))
                    })
                    addView(TextView(this@MainActivity).apply {
                        text = "Check the study apps you want to keep available during Mission Lock."
                        textSize = 12f
                        setTextColor(Color.parseColor("#94A3B8"))
                        setPadding(0, 8, 0, 0)
                    })
                }

                if (candidates.isEmpty()) {
                    val emptyDialog = AlertDialog.Builder(this@MainActivity)
                        .setCustomTitle(titleView)
                        .setMessage("No additional study apps found.\nCheck the study apps you want to keep available during Mission Lock.")
                        .setPositiveButton("CONFIRM STUDY APPS") { _, _ ->
                            runOnBg {
                                studyPrefs.edit()
                                    .putStringSet(KEY_STUDY_PKGS, emptySet())
                                    .putBoolean(KEY_STUDY_CONFIGURED, true)
                                    .commit()
                                if (engageLockAfterSave) {
                                    runOnUiThread innerUi@{
                                        if (isFinishing || isDestroyed) return@innerUi
                                        engageMissionLockAsync(deContext)
                                    }
                                }
                            }
                        }
                        .setNegativeButton("Cancel", null)
                        .create()
                    showSafely(emptyDialog)
                    return@runOnUiThread
                }

                val dialog = AlertDialog.Builder(this@MainActivity)
                    .setCustomTitle(titleView)
                    .setMultiChoiceItems(labels, checked) { _, which, isChecked ->
                        checked[which] = isChecked
                    }
                    .setPositiveButton("CONFIRM STUDY APPS") { _, _ ->
                        val chosen = candidates.indices
                            .filter { checked[it] }
                            .map { candidates[it].first }
                            .toSet()
                        runOnBg {
                            studyPrefs.edit()
                                .putStringSet(KEY_STUDY_PKGS, chosen)
                                .putBoolean(KEY_STUDY_CONFIGURED, true)
                                .commit()

                            val dpm = deContext.getSystemService(DevicePolicyManager::class.java)
                            val admin = ComponentName(deContext, SwatantraAdminReceiver::class.java)
                            if (dpm?.isDeviceOwnerApp(packageName) == true) {
                                val classifier = FourBucketClassifier(deContext)
                                val isLockedNow = studyPrefs.getBoolean(KEY_MISSION_LOCK_ACTIVE, false)
                                val lockAllowed = classifier.buildLockTaskAllowlist(chosen)
                                runCatching { dpm.setLockTaskPackages(admin, lockAllowed) }
                                runCatching { dpm.setPackagesSuspended(admin, (chosen + packageName).toTypedArray(), false) }
                                if (isLockedNow) {
                                    // Re-suspend any unchecked apps and refresh entertainment package list
                                    val updatedEnt = classifier.getEntertainmentPackagesToSuspend(chosen)
                                    deContext.getSharedPreferences("entertainment_prefs_de", Context.MODE_PRIVATE)
                                        .edit().putStringSet("entertainment_pkgs_to_suspend", updatedEnt.toSet()).commit()
                                    val exhausted = MonotonicDualClockLedger(deContext).use { it.isEntertainmentExhausted() }
                                    val allowedEnt = if (exhausted) emptySet() else updatedEnt.filterNot {
                                        classifier.isAlwaysBlockedBrowserOrVpn(it)
                                    }.toSet()
                                    runCatching { classifier.enforceFocusPolicy(chosen + "com.android.vending", allowedEnt) }
                                }
                            }

                            runOnUiThread innerUi@{
                                if (isFinishing || isDestroyed) return@innerUi
                                Toast.makeText(this@MainActivity, "Saved ${chosen.size} study app(s).", Toast.LENGTH_SHORT).show()
                                if (engageLockAfterSave) {
                                    engageMissionLockAsync(deContext)
                                }
                            }
                        }
                    }
                    .setNegativeButton("Cancel", null)
                    .create()
                showSafely(dialog)
            }
        }
    }

    private fun engageMissionLockAsync(deContext: Context) {
        val studyPrefs = deContext.getSharedPreferences(PREFS_STUDY, Context.MODE_PRIVATE)
        val configured = studyPrefs.getBoolean(KEY_STUDY_CONFIGURED, false)
        if (!configured) {
            showStudyAppSelector(deContext, engageLockAfterSave = true)
            return
        }

        val chosenStudySet = studyPrefs.getStringSet(KEY_STUDY_PKGS, emptySet()) ?: emptySet()
        subHeader.text = "ENGAGING MISSION LOCK..."

        runOnBg {
            val dpm = deContext.getSystemService(DevicePolicyManager::class.java)
            val isDeviceOwner = dpm?.isDeviceOwnerApp(deContext.packageName) == true

            if (isDeviceOwner) {
                // ── Mission-Lock-only adult-content ban + anti-bypass shield (applied FIRST) ──
                applyMissionLockAdultAndAntiBypassShield(deContext)

                val classifier = FourBucketClassifier(deContext)
                // Always persist safe suspendable entertainment packages list (strictly excluding core/WebView/IME/Dialer)
                val entertainmentPkgs = classifier.getEntertainmentPackagesToSuspend(chosenStudySet)
                deContext.getSharedPreferences("entertainment_prefs_de", Context.MODE_PRIVATE)
                    .edit().putStringSet("entertainment_pkgs_to_suspend", entertainmentPkgs.toSet()).commit()

                // ── Lock entertainment cap into the ledger ──
                val capMinutes = clampEntertainmentLimitMinutes(
                    studyPrefs.getInt(KEY_ENTERTAINMENT_CAP, 0)
                )
                val exhausted = MonotonicDualClockLedger(deContext).use { ledger ->
                    ledger.setEntertainmentDailyLimitMinutes(capMinutes)
                    ledger.isEntertainmentExhausted()
                }

                // Allow non-browser/non-VPN entertainment packages ONLY while sub-1h budget remains > 0
                val allowedEntertainment = if (exhausted) {
                    emptySet()
                } else {
                    entertainmentPkgs.filterNot { classifier.isAlwaysBlockedBrowserOrVpn(it) }.toSet()
                }

                val studySet = chosenStudySet + setOf("com.android.vending")
                runCatching { classifier.enforceFocusPolicy(studySet, allowedEntertainment) }
                studyPrefs.edit().putBoolean(KEY_MISSION_LOCK_ACTIVE, true).commit()

                // ── Immediately suspend entertainment pkgs if budget exhausted (e.g. 0 min default) ──
                if (exhausted && entertainmentPkgs.isNotEmpty()) {
                    val admin = ComponentName(deContext, SwatantraAdminReceiver::class.java)
                    runCatching {
                        dpm?.setPackagesSuspended(admin, entertainmentPkgs.toTypedArray(), true)
                    }
                }
            }

            val launchable = chosenStudySet.mapNotNull { pkg ->
                val launchIntent = packageManager.getLaunchIntentForPackage(pkg)?.apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                } ?: return@mapNotNull null
                val label = runCatching {
                    packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
                }.getOrDefault(pkg)
                label to launchIntent
            }.sortedBy { it.first.lowercase() }

            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                refreshLockStateVisibility(deContext)

                if (isDeviceOwner) {
                    runCatching { startLockTask() }
                    subHeader.text = "MISSION LOCK ENGAGED \u2022 DISTRACTIONS SUSPENDED"
                } else {
                    subHeader.text = "DEVICE OWNER INACTIVE \u2022 RUN ADB dpm set-device-owner"
                    Toast.makeText(
                        this@MainActivity,
                        "Device Owner is not active yet. Apps can still open, but full lock requires ADB provisioning.",
                        Toast.LENGTH_LONG
                    ).show()
                }

                if (launchable.isNotEmpty()) {
                    val labels = launchable.map { it.first }.toTypedArray()
                    val chooseDialog = AlertDialog.Builder(this@MainActivity)
                        .setTitle("Open Allowed Study App")
                        .setItems(labels) { _, which ->
                            runCatching { startActivity(launchable[which].second) }
                                .onFailure {
                                    Toast.makeText(this@MainActivity, "Unable to launch app.", Toast.LENGTH_SHORT).show()
                                }
                        }
                        .setNegativeButton("Stay on Command Deck", null)
                        .create()
                    showSafely(chooseDialog)
                } else {
                    Toast.makeText(this@MainActivity, "Tap [SELECT MY STUDY APPS] to choose apps first.", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun launchSystemUninstall() {
        runCatching {
            val uninstallIntent = Intent(Intent.ACTION_DELETE).apply {
                data = Uri.parse("package:$packageName")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(uninstallIntent)
        }.onFailure {
            Toast.makeText(
                this,
                "Device Owner cleared. Uninstall Swatantra from Settings > Apps.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun showParentAuthDialog(deContext: Context, mode: String) {
        val callPrefs = deContext.getSharedPreferences("call_engine_de", Context.MODE_PRIVATE)
        val studyPrefs = deContext.getSharedPreferences(PREFS_STUDY, Context.MODE_PRIVATE)
        val isResetOnly = (mode == "RESET_FAMILY")
        val isUninstall = (mode == "UNINSTALL")

        val dialogLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(56, 44, 56, 32)
            setBackgroundColor(Color.parseColor("#0B0F17"))
        }

        val guardTitle = TextView(this).apply {
            text = when {
                isResetOnly -> "RESET FAMILY PIN & NUMBERS"
                isUninstall -> "UNINSTALL SWATANTRA"
                else -> "PARENT DUAL-KEY UNLOCK"
            }
            textSize = 18f
            setTextColor(Color.parseColor(if (isUninstall) "#EF4444" else "#10B981"))
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, 0, 0, 8)
        }

        val guardSubtitle = TextView(this).apply {
            text = when {
                isResetOnly -> "Verify current Parent PIN, Google Authenticator Code, or Recovery Key to set new family numbers and PIN."
                isUninstall -> "Verify Parent PIN, live 6-Digit Google Authenticator Code, or Offline Recovery Key to deprovision and uninstall Swatantra."
                else -> "Verify Parent PIN, live 6-Digit Google Authenticator Code, or Offline Recovery Key to unlock and reset Swatantra."
            }
            textSize = 12f
            setTextColor(Color.parseColor("#94A3B8"))
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, 0, 0, 20)
        }

        val codeInput = EditText(this).apply {
            hint = "6-digit Parent PIN or Authenticator Code"
            setHintTextColor(Color.parseColor("#64748B"))
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            filters = arrayOf(InputFilter.LengthFilter(6))
            setTextColor(Color.parseColor("#E2E8F0"))
            setBackgroundColor(Color.parseColor("#161F30"))
            setPadding(28, 20, 28, 20)
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 0, 0, 12) }
            layoutParams = lp
        }

        val verifySixDigitButton = Button(this).apply {
            text = when {
                isResetOnly -> "VERIFY & RE-SETUP FAMILY LOCK"
                isUninstall -> "VERIFY & UNINSTALL SWATANTRA"
                else -> "VERIFY PIN / AUTHENTICATOR & UNLOCK"
            }
            textSize = 13f
            setBackgroundColor(Color.parseColor(if (isUninstall) "#7F1D1D" else "#059669"))
            setTextColor(Color.WHITE)
            setPadding(24, 24, 24, 24)
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 0, 0, 20) }
            layoutParams = lp
        }

        val recoveryLabel = TextView(this).apply {
            text = "Lost PIN & Parent Phone? Enter Offline Recovery Key:"
            textSize = 12f
            setTextColor(Color.parseColor("#F59E0B"))
            setPadding(0, 0, 0, 6)
        }

        val recoveryInput = EditText(this).apply {
            hint = "SWT-XXXX-XXXX-XXXX"
            setHintTextColor(Color.parseColor("#64748B"))
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
            setTextColor(Color.parseColor("#E2E8F0"))
            setBackgroundColor(Color.parseColor("#161F30"))
            setPadding(28, 18, 28, 18)
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 0, 0, 12) }
            layoutParams = lp
        }

        val verifyRecoveryButton = Button(this).apply {
            text = when {
                isResetOnly -> "VERIFY RECOVERY KEY & RE-SETUP"
                isUninstall -> "VERIFY RECOVERY KEY & UNINSTALL"
                else -> "VERIFY RECOVERY KEY & UNLOCK"
            }
            textSize = 13f
            setBackgroundColor(Color.parseColor("#334155"))
            setTextColor(Color.WHITE)
            setPadding(24, 22, 24, 22)
        }

        dialogLayout.addView(guardTitle)
        dialogLayout.addView(guardSubtitle)
        dialogLayout.addView(codeInput)
        dialogLayout.addView(verifySixDigitButton)
        dialogLayout.addView(recoveryLabel)
        dialogLayout.addView(recoveryInput)
        dialogLayout.addView(verifyRecoveryButton)

        val dialogScroll = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#0B0F17"))
            addView(dialogLayout)
        }

        val dialog = runCatching {
            AlertDialog.Builder(this)
                .setView(dialogScroll)
                .setCancelable(true)
                .create()
        }.getOrNull()

        fun clearFamilyCredentialsForReSetup() {
            callPrefs.edit()
                .remove("whitelisted_family_numbers")
                .remove("whitelisted_e164")
                .remove("family_pin_sha256")
                .remove("parent_totp_secret")
                .remove("parent_recovery_sha256")
                .putBoolean("family_numbers_locked", false)
                .commit()
        }

        fun onParentVerified() {
            runCatching { activeDialog?.dismiss() }
            activeDialog = null
            callPrefs.edit()
                .remove("auth_fail_count")
                .remove("auth_lockout_until_elapsed")
                .apply()

            if (isResetOnly) {
                // Keep existing credentials active until parent saves new values in FamilySetupActivity
                Toast.makeText(this, "Verified. Enter your new family numbers & PIN.", Toast.LENGTH_SHORT).show()
                startActivity(
                    Intent(this, FamilySetupActivity::class.java).apply {
                        putExtra(FamilySetupActivity.EXTRA_RE_SETUP, true)
                    }
                )
            } else {
                runCatching { stopLockTask() }
                runOnBg {
                    val deprovResult = AtomicDeprovisionManager(deContext).executeAtomicDeprovision()
                    val dpm = deContext.getSystemService(DevicePolicyManager::class.java)
                    val stillDeviceOwner = dpm?.isDeviceOwnerApp(deContext.packageName) == true
                    if (deprovResult.isSuccess || !stillDeviceOwner) {
                        studyPrefs.edit()
                            .putBoolean(KEY_MISSION_LOCK_ACTIVE, false)
                            .putBoolean(KEY_STUDY_CONFIGURED, false)
                            .remove(KEY_ENTERTAINMENT_CAP)
                            .commit()
                        clearFamilyCredentialsForReSetup()
                    }
                    runOnUiThread {
                        if (isFinishing || isDestroyed) return@runOnUiThread
                        refreshStatusBanner(deContext)
                        refreshLockStateVisibility(deContext)
                        if (stillDeviceOwner) {
                            Toast.makeText(
                                this@MainActivity,
                                "Deprovision incomplete; Device Owner still active.",
                                Toast.LENGTH_LONG
                            ).show()
                        } else if (isUninstall) {
                            launchSystemUninstall()
                        } else {
                            Toast.makeText(
                                this@MainActivity,
                                "Phone unlocked & family lock reset. Reopen Swatantra anytime to set a new PIN & numbers.",
                                Toast.LENGTH_LONG
                            ).show()
                            startActivity(Intent(this@MainActivity, FamilySetupActivity::class.java))
                        }
                    }
                }
            }
        }

        fun checkRateLimited(): Boolean {
            val now = SystemClock.elapsedRealtime()
            val lockUntil = callPrefs.getLong("auth_lockout_until_elapsed", 0L)
            return lockUntil > now && (lockUntil - now) <= 15_000L
        }

        fun recordAuthFailure() {
            val fails = callPrefs.getInt("auth_fail_count", 0) + 1
            val editor = callPrefs.edit()
            if (fails >= 5) {
                editor.putInt("auth_fail_count", 0)
                editor.putLong("auth_lockout_until_elapsed", SystemClock.elapsedRealtime() + 15_000L)
            } else {
                editor.putInt("auth_fail_count", fails)
            }
            editor.apply()
        }

        fun constantTimeEqualsHex(a: String, b: String?): Boolean {
            if (b == null) return false
            return MessageDigest.isEqual(a.toByteArray(Charsets.UTF_8), b.toByteArray(Charsets.UTF_8))
        }

        verifySixDigitButton.setOnClickListener {
            if (checkRateLimited()) {
                Toast.makeText(this, "Too many wrong attempts. Wait 15 seconds.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val entered = codeInput.text?.toString()?.trim().orEmpty()
            if (entered.length != 6 || !entered.all { it.isDigit() }) {
                Toast.makeText(this, "Enter a valid 6-digit PIN or Authenticator code.", Toast.LENGTH_SHORT).show()
                codeInput.text?.clear()
                return@setOnClickListener
            }
            val storedPinHash = callPrefs.getString("family_pin_sha256", null)
            val pinMatches = constantTimeEqualsHex(ParentTotpAuthenticator.sha256Hex(entered), storedPinHash)
            val storedTotpSecret = callPrefs.getString("parent_totp_secret", "").orEmpty()
            val totpMatches = ParentTotpAuthenticator.verifyTotpCode(storedTotpSecret, entered)

            if (pinMatches || totpMatches) {
                onParentVerified()
            } else {
                recordAuthFailure()
                Toast.makeText(this, "Invalid Parent PIN or Authenticator code. Access denied.", Toast.LENGTH_SHORT).show()
                codeInput.text?.clear()
            }
        }

        verifyRecoveryButton.setOnClickListener {
            if (checkRateLimited()) {
                Toast.makeText(this, "Too many wrong attempts. Wait 15 seconds.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val enteredRecovery = ParentTotpAuthenticator.normalizeRecoveryKey(recoveryInput.text?.toString().orEmpty())
            val storedRecoveryHash = callPrefs.getString("parent_recovery_sha256", null)
            if (enteredRecovery.isNotEmpty() &&
                constantTimeEqualsHex(ParentTotpAuthenticator.sha256Hex(enteredRecovery), storedRecoveryHash)
            ) {
                onParentVerified()
            } else {
                recordAuthFailure()
                Toast.makeText(this, "Invalid Recovery Key. Access denied.", Toast.LENGTH_SHORT).show()
                recoveryInput.text?.clear()
            }
        }

        showSafely(dialog)
    }
}
