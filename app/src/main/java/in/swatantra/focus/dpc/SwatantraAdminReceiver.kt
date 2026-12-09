package `in`.swatantra.focus.dpc

import android.Manifest
import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.UserManager
import `in`.swatantra.focus.classifier.FourBucketClassifier
import `in`.swatantra.focus.classifier.applyMissionLockAdultAndAntiBypassShield
import `in`.swatantra.focus.ledger.MonotonicDualClockLedger
import `in`.swatantra.focus.ui.MainActivity
import `in`.swatantra.focus.watchdog.SwatantraWatchdogService

class SwatantraAdminReceiver : DeviceAdminReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val deContext = context.createDeviceProtectedStorageContext()
        // T-06: Start systemExempted WatchdogService on Line 1 before the 20s boot timeout
        runCatching {
            deContext.startForegroundService(Intent(deContext, SwatantraWatchdogService::class.java))
        }

        val action = intent.action
        val pendingResult = goAsync()
        Thread {
            try {
                val dpm = deContext.getSystemService(DevicePolicyManager::class.java) ?: return@Thread
                val admin = ComponentName(deContext, SwatantraAdminReceiver::class.java)

                if (dpm.isDeviceOwnerApp(deContext.packageName)) {
                    // Grant essential runtime permissions silently while Device Owner is active
                    val perms = buildList {
                        add(Manifest.permission.READ_PHONE_STATE)
                        add(Manifest.permission.ANSWER_PHONE_CALLS)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            add(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    }
                    for (perm in perms) {
                        runCatching {
                            dpm.setPermissionGrantState(
                                admin,
                                deContext.packageName,
                                perm,
                                DevicePolicyManager.PERMISSION_GRANT_STATE_GRANTED
                            )
                        }
                    }

                    runCatching {
                        dpm.addUserRestriction(admin, UserManager.DISALLOW_FACTORY_RESET)
                        dpm.addUserRestriction(admin, UserManager.DISALLOW_NETWORK_RESET)
                        dpm.addUserRestriction(admin, UserManager.DISALLOW_SAFE_BOOT)
                        dpm.addUserRestriction(admin, UserManager.DISALLOW_ADD_USER)
                        dpm.addUserRestriction(admin, UserManager.DISALLOW_CONFIG_DATE_TIME)
                    }

                    // Immediately re-engage Mission Lock shield after cold boot or OTA update
                    val studyPrefs = deContext.getSharedPreferences("dynamic_study_whitelist_de", Context.MODE_PRIVATE)
                    val isLocked = studyPrefs.getBoolean("mission_lock_active", false)
                    if (isLocked && (action == Intent.ACTION_LOCKED_BOOT_COMPLETED ||
                            action == Intent.ACTION_BOOT_COMPLETED ||
                            action == Intent.ACTION_MY_PACKAGE_REPLACED ||
                            action == "in.swatantra.focus.ACTION_OTA_STATUS")
                    ) {
                        applyMissionLockAdultAndAntiBypassShield(deContext)
                        val studySet = studyPrefs.getStringSet("study_pkgs", emptySet()) ?: emptySet()
                        val entPrefs = deContext.getSharedPreferences("entertainment_prefs_de", Context.MODE_PRIVATE)
                        val entertainmentPkgs = entPrefs.getStringSet("entertainment_pkgs_to_suspend", emptySet()) ?: emptySet()
                        val exhausted = MonotonicDualClockLedger(deContext).use { it.isEntertainmentExhausted() }
                        val utilityApps = if (exhausted) emptySet() else entertainmentPkgs
                        runCatching { FourBucketClassifier(deContext).enforceFocusPolicy(studySet, utilityApps) }
                    }

                    if (action == Intent.ACTION_MY_PACKAGE_REPLACED || action == "in.swatantra.focus.ACTION_OTA_STATUS") {
                        runCatching { dpm.addUserRestriction(admin, UserManager.DISALLOW_INSTALL_APPS) }
                        val homeIntent = Intent(deContext, MainActivity::class.java).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                        }
                        runCatching { deContext.startActivity(homeIntent) }
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }.start()
    }
}
