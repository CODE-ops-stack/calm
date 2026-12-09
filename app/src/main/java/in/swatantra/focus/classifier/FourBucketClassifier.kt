package `in`.swatantra.focus.classifier

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.provider.Settings
import android.os.UserManager
import android.webkit.WebView
import `in`.swatantra.focus.dpc.SwatantraAdminReceiver
import `in`.swatantra.focus.network.SafeStudyDnsVpnService
import `in`.swatantra.focus.ui.MainActivity
import `in`.swatantra.focus.ui.SafeUrlInterceptorActivity

// ── Mission-Lock-only Adult Content Ban + Strict <1-Hour Entertainment Cap ──

/** Strictly less than 1 hour (60 min is forbidden). */
const val MAX_ENTERTAINMENT_LIMIT_MINUTES = 59

/** Family Private DNS host used to ban adult content when Mission Lock is ON. */
const val FAMILY_PRIVATE_DNS_HOST = "family.adguard-dns.com"

/**
 * Clamps an entertainment limit to the valid range 0..59 minutes (never >= 60).
 * Mission-Lock-only: only called when Mission Lock is being engaged.
 */
fun clampEntertainmentLimitMinutes(requestedMinutes: Int): Int =
    requestedMinutes.coerceIn(0, MAX_ENTERTAINMENT_LIMIT_MINUTES)

/**
 * Helper to determine whether running inside an Android Virtual Device / Emulator.
 */
fun isEmulatorEnvironment(): Boolean {
    return android.os.Build.FINGERPRINT.startsWith("generic") ||
           android.os.Build.FINGERPRINT.contains("emulator") ||
           android.os.Build.HARDWARE.contains("ranchu") ||
           android.os.Build.HARDWARE.contains("goldfish") ||
           android.os.Build.MODEL.contains("sdk_gphone") ||
           android.os.Build.MODEL.contains("Emulator") ||
           android.os.Build.MODEL.contains("Android SDK built for") ||
           android.os.Build.PRODUCT.contains("sdk_gphone") ||
           android.os.Build.PRODUCT.contains("emulator") ||
           android.os.Build.PRODUCT.contains("sdk") ||
           android.os.Build.PRODUCT.contains("google_sdk") ||
           (android.os.Build.MANUFACTURER.contains("Google") && android.os.Build.BRAND.startsWith("generic")) ||
           android.os.Build.BRAND.startsWith("generic") ||
           android.os.Build.DEVICE.startsWith("generic")
}

/**
 * Applies OS-level adult-content ban + anti-bypass shield.
 * MUST only be called when Mission Lock is ON.
 * All DPM calls are wrapped in isolated runCatching — zero crash risk.
 */
fun applyMissionLockAdultAndAntiBypassShield(context: Context) {
    val dpm = context.getSystemService(DevicePolicyManager::class.java) ?: return
    val admin = ComponentName(
        context, SwatantraAdminReceiver::class.java
    )
    if (!dpm.isDeviceOwnerApp(context.packageName)) return

    var dnsRes = runCatching {
        dpm.setGlobalPrivateDnsModeSpecifiedHost(admin, FAMILY_PRIVATE_DNS_HOST)
    }.getOrDefault(-1)

    if (dnsRes != DevicePolicyManager.PRIVATE_DNS_SET_NO_ERROR) {
        runCatching {
            Thread.sleep(500)
            dnsRes = dpm.setGlobalPrivateDnsModeSpecifiedHost(admin, FAMILY_PRIVATE_DNS_HOST)
        }
    }

    if (isEmulatorEnvironment()) {
        val currentSpec = runCatching {
            Settings.Global.getString(context.contentResolver, "private_dns_specifier")
        }.getOrNull()
        if (currentSpec.isNullOrEmpty() || currentSpec == "null") {
            runCatching {
                dpm.setGlobalSetting(admin, "private_dns_mode", "hostname")
                dpm.setGlobalSetting(admin, "private_dns_specifier", FAMILY_PRIVATE_DNS_HOST)
            }
            runCatching {
                Settings.Global.putString(
                    context.contentResolver,
                    "private_dns_mode",
                    "hostname"
                )
                Settings.Global.putString(
                    context.contentResolver,
                    "private_dns_specifier",
                    FAMILY_PRIVATE_DNS_HOST
                )
            }
        }
    }
    val lockRestrictions = listOf(
        UserManager.DISALLOW_CONFIG_PRIVATE_DNS,
        UserManager.DISALLOW_CONFIG_VPN,
        UserManager.DISALLOW_SAFE_BOOT,
        UserManager.DISALLOW_ADD_USER,
        UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES,
        UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES_GLOBALLY
    )
    for (restriction in lockRestrictions) {
        runCatching { dpm.addUserRestriction(admin, restriction) }
    }
}

/**
 * Releases the adult-content ban + anti-bypass shield.
 * MUST be called on Mission Lock OFF / deprovision — BEFORE clearDeviceOwnerApp().
 * All DPM calls are wrapped in isolated runCatching — zero crash risk.
 */
fun releaseMissionLockAdultAndAntiBypassShield(context: Context) {
    val dpm = context.getSystemService(DevicePolicyManager::class.java) ?: return
    val admin = ComponentName(
        context, SwatantraAdminReceiver::class.java
    )
    if (!dpm.isDeviceOwnerApp(context.packageName)) return

    val lockRestrictions = listOf(
        UserManager.DISALLOW_CONFIG_PRIVATE_DNS,
        UserManager.DISALLOW_CONFIG_VPN,
        UserManager.DISALLOW_SAFE_BOOT,
        UserManager.DISALLOW_ADD_USER,
        UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES,
        UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES_GLOBALLY
    )
    for (restriction in lockRestrictions) {
        runCatching { dpm.clearUserRestriction(admin, restriction) }
    }
    runCatching { dpm.setGlobalPrivateDnsModeOpportunistic(admin) }
    runCatching {
        dpm.setGlobalSetting(admin, "private_dns_mode", "opportunistic")
        dpm.setGlobalSetting(admin, "private_dns_specifier", "")
    }
    runCatching {
        Settings.Global.putString(
            context.contentResolver,
            "private_dns_mode",
            "opportunistic"
        )
        Settings.Global.putString(
            context.contentResolver,
            "private_dns_specifier",
            ""
        )
    }
}

class FourBucketClassifier(context: Context) {
    private val deContext = context.createDeviceProtectedStorageContext()
    private val dpm = deContext.getSystemService(DevicePolicyManager::class.java)
    private val admin = ComponentName(deContext, SwatantraAdminReceiver::class.java)

    companion object {
        const val AUDIT_ENFORCED_FACTORY_RESET = "DISALLOW_FACTORY_RESET"
        const val AUDIT_ENFORCED_NETWORK_RESET = "DISALLOW_NETWORK_RESET"
    }

    private val immutableSystemCore = setOf(
        "android",
        "com.android.systemui",
        "com.android.settings",
        "com.android.phone",
        "com.android.server.telecom",
        "com.android.dialer",
        "com.google.android.dialer",
        "com.samsung.android.incallui",
        "com.samsung.android.dialer",
        "com.android.providers.settings",
        "com.android.providers.downloads",
        "com.android.providers.telephony",
        "com.android.providers.media",
        "com.google.android.gms",
        "com.google.android.gsf",
        "com.google.android.webview",
        "com.android.webview",
        "com.miui.securitycenter",
        "com.miui.powerkeeper",
        "com.xiaomi.finddevice",
        "com.coloros.safecenter",
        "com.oplus.safecenter",
        "com.vivo.abe",
        "com.vivo.permissionmanager"
    )

    private val oemFloatingWindowEscapes = setOf(
        "com.samsung.android.app.cocktailbarservice",
        "com.samsung.android.sidegesturepad",
        "com.miui.freeform",
        "com.miui.touchassistant",
        "com.google.android.googlequicksearchbox",
        "moe.shizuku.privileged.api",
        "com.draco.ladb",
        "com.rosan.dhizuku"
    )

    fun resolveProtectedCore(): Set<String> {
        val activeWebViewPkg = runCatching {
            WebView.getCurrentWebViewPackage()?.packageName
        }.getOrNull()
        val activeDialerPkg = runCatching {
            deContext.packageManager.resolveActivity(
                Intent(Intent.ACTION_DIAL, Uri.parse("tel:")),
                0
            )?.activityInfo?.packageName
        }.getOrNull()
        val activeImePkg = runCatching {
            val imeComponent = Settings.Secure.getString(
                deContext.contentResolver,
                Settings.Secure.DEFAULT_INPUT_METHOD
            )
            imeComponent?.substringBefore('/')?.takeIf { it.isNotBlank() }
        }.getOrNull()

        return buildSet {
            addAll(immutableSystemCore)
            add(deContext.packageName)
            add("com.android.vending")
            if (!activeWebViewPkg.isNullOrBlank()) add(activeWebViewPkg)
            if (!activeDialerPkg.isNullOrBlank()) add(activeDialerPkg)
            if (!activeImePkg.isNullOrBlank()) add(activeImePkg)
        }
    }

    fun buildLockTaskAllowlist(
        whitelistedStudyApps: Set<String>,
        utilityApps: Set<String> = emptySet()
    ): Array<String> {
        val activeDialerPkg = runCatching {
            deContext.packageManager.resolveActivity(
                Intent(Intent.ACTION_DIAL, Uri.parse("tel:")),
                0
            )?.activityInfo?.packageName
        }.getOrNull()

        return buildSet {
            addAll(whitelistedStudyApps)
            addAll(utilityApps)
            add(deContext.packageName)
            add("com.android.server.telecom")
            add("com.android.dialer")
            add("com.google.android.dialer")
            add("com.samsung.android.dialer")
            add("com.samsung.android.incallui")
            add("com.android.vending")
            if (!activeDialerPkg.isNullOrBlank()) add(activeDialerPkg)
        }.toTypedArray()
    }

    fun isAlwaysBlockedBrowserOrVpn(pkg: String): Boolean {
        if (pkg in oemFloatingWindowEscapes) return true
        val pm = deContext.packageManager
        val browserIntent = Intent(Intent.ACTION_VIEW, Uri.parse("http://www.example.com")).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
            `package` = pkg
        }
        val isBrowser = runCatching { pm.queryIntentActivities(browserIntent, 0).isNotEmpty() }.getOrDefault(false)
        if (isBrowser) return true

        val vpnIntent = Intent("android.net.VpnService").apply {
            `package` = pkg
        }
        val isVpn = runCatching { pm.queryIntentServices(vpnIntent, 0).isNotEmpty() }.getOrDefault(false)
        if (isVpn) return true

        val lower = pkg.lowercase()
        return lower.contains("browser") || lower.contains("vpn") || lower.contains("proxy") ||
            lower.contains("chrome") || lower.contains("firefox") || lower.contains("opera") ||
            lower.contains("brave") || lower.contains("ucbrowser")
    }

    /**
     * Returns all suspendable non-study user/distraction apps, excluding immutable system core,
     * active WebView, active IME keyboard, Dialers, Swatantra itself, and essential vendor services.
     */
    fun getEntertainmentPackagesToSuspend(whitelistedStudyApps: Set<String>): List<String> {
        val protectedCore = resolveProtectedCore()
        val installed = runCatching {
            deContext.packageManager.getInstalledPackages(0).map { it.packageName }
        }.getOrDefault(emptyList())

        return installed.filter { pkg ->
            pkg !in protectedCore &&
            pkg !in whitelistedStudyApps &&
            (pkg in oemFloatingWindowEscapes || !isEssentialSystemPackage(pkg))
        }
    }

    fun enforceFocusPolicy(whitelistedStudyApps: Set<String>, utilityApps: Set<String>) {
        if (dpm == null || !dpm.isDeviceOwnerApp(deContext.packageName)) return

        val protectedCore = resolveProtectedCore()

        val lockTaskAllowed = buildLockTaskAllowlist(whitelistedStudyApps, utilityApps)
        runCatching { dpm.setLockTaskPackages(admin, lockTaskAllowed) }

        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
            runCatching {
                val features = DevicePolicyManager.LOCK_TASK_FEATURE_SYSTEM_INFO or
                    DevicePolicyManager.LOCK_TASK_FEATURE_NOTIFICATIONS or
                    DevicePolicyManager.LOCK_TASK_FEATURE_BLOCK_ACTIVITY_START_IN_TASK
                dpm.setLockTaskFeatures(admin, features)
            }
        }

        val installed = runCatching {
            deContext.packageManager.getInstalledPackages(0).map { it.packageName }
        }.getOrDefault(emptyList())

        val toSuspend = installed.filter { pkg ->
            pkg !in protectedCore &&
            pkg !in whitelistedStudyApps &&
            (isAlwaysBlockedBrowserOrVpn(pkg) ||
                (pkg !in utilityApps && (pkg in oemFloatingWindowEscapes || !isEssentialSystemPackage(pkg))))
        }
        val toUnsuspend = ((whitelistedStudyApps + utilityApps + protectedCore)
            .filterNot { it != deContext.packageName && isAlwaysBlockedBrowserOrVpn(it) })
            .toList()

        runCatching { dpm.setPackagesSuspended(admin, toUnsuspend.toTypedArray(), false) }
        runCatching { dpm.setPackagesSuspended(admin, toSuspend.toTypedArray(), true) }

        runCatching {
            val webFilter = IntentFilter(Intent.ACTION_VIEW).apply {
                addCategory(Intent.CATEGORY_DEFAULT)
                addCategory(Intent.CATEGORY_BROWSABLE)
                addDataScheme("http")
                addDataScheme("https")
            }
            dpm.addPersistentPreferredActivity(
                admin,
                webFilter,
                ComponentName(deContext, SafeUrlInterceptorActivity::class.java)
            )
        }

        runCatching {
            val homeFilter = IntentFilter(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_HOME)
                addCategory(Intent.CATEGORY_DEFAULT)
            }
            dpm.addPersistentPreferredActivity(
                admin,
                homeFilter,
                ComponentName(deContext, MainActivity::class.java)
            )
        }

        runCatching {
            // lockdownEnabled = false: Always-On occupies the OS VPN slot (combined with DISALLOW_CONFIG_VPN)
            // without cutting off internet for study apps outside the sinkholed keyboard IME list.
            dpm.setAlwaysOnVpnPackage(admin, deContext.packageName, false)
        }

        runCatching { dpm.setUserControlDisabledPackages(admin, listOf(deContext.packageName)) }

        // 4-Layer Zero-Harm Anti-Reset Shield during locked focus
        val focusRestrictions = buildList {
            add(UserManager.DISALLOW_FACTORY_RESET)
            add(UserManager.DISALLOW_NETWORK_RESET)
            add(UserManager.DISALLOW_SAFE_BOOT)
            add(UserManager.DISALLOW_ADD_USER)
            add(UserManager.DISALLOW_CONFIG_DATE_TIME)
            add(UserManager.DISALLOW_PRINTING)
            add(UserManager.DISALLOW_APPS_CONTROL)
            // Keep ADB alive ONLY on disposable Android Emulator so automated ADB QA can verify LockTask & Stand-Down
            if (!isEmulatorEnvironment()) {
                add(UserManager.DISALLOW_DEBUGGING_FEATURES)
            }
        }
        for (restriction in focusRestrictions) {
            runCatching { dpm.addUserRestriction(admin, restriction) }
        }
    }

    private fun isEssentialSystemPackage(pkg: String): Boolean {
        return pkg.startsWith("com.android.providers.") ||
               pkg.startsWith("com.samsung.android.knox") ||
               pkg.startsWith("com.qualcomm.") ||
               pkg.startsWith("com.mediatek.")
    }
}
