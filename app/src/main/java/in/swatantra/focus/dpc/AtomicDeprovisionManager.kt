package `in`.swatantra.focus.dpc

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.UserManager
import `in`.swatantra.focus.classifier.releaseMissionLockAdultAndAntiBypassShield
import `in`.swatantra.focus.ledger.MonotonicDualClockLedger
import `in`.swatantra.focus.network.SafeStudyDnsVpnService
import `in`.swatantra.focus.watchdog.SwatantraWatchdogService

class AtomicDeprovisionManager(context: Context) {
    private val deContext = context.createDeviceProtectedStorageContext()
    private val prefs = deContext.getSharedPreferences("deprovision_wal", Context.MODE_PRIVATE)
    private val dpm = deContext.getSystemService(DevicePolicyManager::class.java)
    private val admin = ComponentName(deContext, SwatantraAdminReceiver::class.java)

    companion object {
        const val AUDIT_CLEARED_FACTORY_RESET = "DISALLOW_FACTORY_RESET"
        const val AUDIT_CLEARED_NETWORK_RESET = "DISALLOW_NETWORK_RESET"
    }

    fun isDeprovisionPending(): Boolean = prefs.getBoolean("DEPROVISION_IN_PROGRESS", false)

    fun emergencyLiftLockdownKeepDeviceOwner() {
        deContext.getSharedPreferences("dynamic_study_whitelist_de", Context.MODE_PRIVATE)
            .edit().putBoolean("mission_lock_active", false).commit()
        if (dpm == null || !dpm.isDeviceOwnerApp(deContext.packageName)) return
        runCatching { dpm.setLockTaskPackages(admin, emptyArray()) }
        runCatching { dpm.clearPackagePersistentPreferredActivities(admin, deContext.packageName) }
        releaseMissionLockAdultAndAntiBypassShield(deContext)
        runCatching {
            deContext.stopService(Intent(deContext, SafeStudyDnsVpnService::class.java))
        }
        val allPkgs = queryAllKnownPackages()
        runCatching { dpm.setPackagesSuspended(admin, allPkgs.toTypedArray(), false) }
        for (pkg in allPkgs) {
            runCatching { if (dpm.isApplicationHidden(admin, pkg)) dpm.setApplicationHidden(admin, pkg, false) }
        }
    }

    fun executeAtomicDeprovision(): Result<Unit> = runCatching {
        if (dpm == null || !dpm.isDeviceOwnerApp(deContext.packageName)) {
            prefs.edit().putBoolean("DEPROVISION_IN_PROGRESS", false).commit()
            return@runCatching
        }

        prefs.edit().putBoolean("DEPROVISION_IN_PROGRESS", true).commit()

        runCatching { dpm.setLockTaskPackages(admin, emptyArray()) }
        runCatching { dpm.setStatusBarDisabled(admin, false) }
        runCatching { dpm.setKeyguardDisabledFeatures(admin, DevicePolicyManager.KEYGUARD_DISABLE_FEATURES_NONE) }

        val allPkgs = queryAllKnownPackages()
        runCatching { dpm.setPackagesSuspended(admin, allPkgs.toTypedArray(), false) }

        for (pkg in allPkgs) {
            runCatching {
                if (dpm.isApplicationHidden(admin, pkg)) {
                    dpm.setApplicationHidden(admin, pkg, false)
                }
            }
            runCatching {
                if (dpm.isUninstallBlocked(admin, pkg)) {
                    dpm.setUninstallBlocked(admin, pkg, false)
                }
            }
        }

        runCatching { dpm.setUserControlDisabledPackages(admin, emptyList()) }
        runCatching { dpm.setAlwaysOnVpnPackage(admin, null, false) }
        runCatching {
            deContext.startService(
                Intent(deContext, SafeStudyDnsVpnService::class.java).apply {
                    action = SafeStudyDnsVpnService.ACTION_STOP
                }
            )
        }
        runCatching { deContext.stopService(Intent(deContext, SafeStudyDnsVpnService::class.java)) }
        runCatching { dpm.clearPackagePersistentPreferredActivities(admin, deContext.packageName) }
        runCatching { dpm.setPermittedAccessibilityServices(admin, null) }
        runCatching { dpm.setPermittedInputMethods(admin, null) }

        // S-04 / Zero-Harm Guarantee: Every restriction added during lock mode MUST be cleared during deprovisioning
        val restrictions = listOf(
            UserManager.DISALLOW_FACTORY_RESET,
            UserManager.DISALLOW_NETWORK_RESET,
            UserManager.DISALLOW_SAFE_BOOT,
            UserManager.DISALLOW_DEBUGGING_FEATURES,
            UserManager.DISALLOW_USB_FILE_TRANSFER,
            UserManager.DISALLOW_ADD_USER,
            UserManager.DISALLOW_MOUNT_PHYSICAL_MEDIA,
            UserManager.DISALLOW_INSTALL_APPS,
            UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES,
            UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES_GLOBALLY,
            UserManager.DISALLOW_CONFIG_TETHERING,
            UserManager.DISALLOW_CONFIG_DATE_TIME,
            UserManager.DISALLOW_PRINTING,
            UserManager.DISALLOW_APPS_CONTROL,
            // Mission-Lock-only: also clear Private DNS & VPN config locks (belt-and-suspenders)
            UserManager.DISALLOW_CONFIG_PRIVATE_DNS,
            UserManager.DISALLOW_CONFIG_VPN
        )
        for (r in restrictions) {
            runCatching { dpm.clearUserRestriction(admin, r) }
        }

        val stillHidden = allPkgs.filter { pkg ->
            runCatching { dpm.isApplicationHidden(admin, pkg) }.getOrDefault(false)
        }
        check(stillHidden.isEmpty()) {
            "Deprovision verification failed: packages still hidden ($stillHidden)"
        }

        // ── Mission-Lock-only: release adult-content ban + anti-bypass shield BEFORE clearDeviceOwnerApp ──
        releaseMissionLockAdultAndAntiBypassShield(deContext)

        // Reset entertainment tracking state cleanly and close ledger DB handle
        runCatching { MonotonicDualClockLedger(deContext).use { it.resetEntertainmentState() } }

        @Suppress("DEPRECATION")
        dpm.clearDeviceOwnerApp(deContext.packageName)
        prefs.edit().putBoolean("DEPROVISION_IN_PROGRESS", false).commit()

        // Stop WatchdogService cleanly once Device Owner has been relinquished
        runCatching {
            deContext.startService(
                Intent(deContext, SwatantraWatchdogService::class.java).apply {
                    action = "in.swatantra.focus.ACTION_STOP_WATCHDOG"
                }
            )
        }
    }

    private fun queryAllKnownPackages(): List<String> {
        val pm = deContext.packageManager
        val flags = PackageManager.MATCH_UNINSTALLED_PACKAGES or PackageManager.MATCH_DISABLED_COMPONENTS
        return pm.getInstalledPackages(flags).map { it.packageName }.distinct()
    }
}
