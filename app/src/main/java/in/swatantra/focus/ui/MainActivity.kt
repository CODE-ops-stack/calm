package `in`.swatantra.focus.ui

import android.Manifest
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import `in`.swatantra.focus.classifier.applyMissionLockAdultAndAntiBypassShield
import `in`.swatantra.focus.dpc.AtomicDeprovisionManager
import `in`.swatantra.focus.dpc.SwatantraAdminReceiver
import `in`.swatantra.focus.ledger.FocusPersona
import `in`.swatantra.focus.ledger.FocusSanctuaryStore
import `in`.swatantra.focus.ledger.TimerMode
import `in`.swatantra.focus.widget.SwatantraFocusWidget
import `in`.swatantra.focus.lecture.UniversalLectureInspector
import `in`.swatantra.focus.network.SafeStudyDnsVpnService
import `in`.swatantra.focus.ota.FastOtaUpdater
import `in`.swatantra.focus.stats.ManagedAppInfo
import `in`.swatantra.focus.stats.UsageInsightsRepository
import `in`.swatantra.focus.ui.onboarding.DisclosureType
import `in`.swatantra.focus.ui.onboarding.OnboardingScreen
import `in`.swatantra.focus.ui.onboarding.ProminentDisclosureDialog
import `in`.swatantra.focus.ui.screens.CommandDeckScreen
import `in`.swatantra.focus.ui.screens.GuardianScreen
import `in`.swatantra.focus.ui.screens.InsightsScreen
import `in`.swatantra.focus.ui.screens.ShieldsScreen
import `in`.swatantra.focus.ui.theme.SwatantraColors
import `in`.swatantra.focus.ui.theme.SwatantraTheme
import `in`.swatantra.focus.watchdog.SwatantraWatchdogService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

enum class SanctuaryTab(val label: String) {
    FOCUS("FOCUS"),
    SHIELDS("SHIELDS"),
    INSIGHTS("INSIGHTS"),
    GUARD("GUARD"),
}

class MainActivity : ComponentActivity() {

    private lateinit var store: FocusSanctuaryStore
    private val uiRefreshBump = mutableIntStateOf(0)
    private var hasPromptedNotifications = false

    private val notificationPermissionLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        uiRefreshBump.intValue++
    }

    private val vpnConsentLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (VpnService.prepare(this) == null) {
            startDnsShieldService()
        }
        uiRefreshBump.intValue++
    }

    private val genericSettingsLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        uiRefreshBump.intValue++
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = FocusSanctuaryStore(createDeviceProtectedStorageContext())

        setContent {
            SwatantraTheme {
                SwatantraRootApp()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        uiRefreshBump.intValue++
        if (store.isAdultShieldEnabled() || store.isAnyLockActive()) {
            SwatantraWatchdogService.syncNow(this)
            if (VpnService.prepare(this) == null) {
                startDnsShieldService()
            }
        }
    }

    @OptIn(ExperimentalComposeUiApi::class)
    @Composable
    private fun SwatantraRootApp() {
        val refreshTick = uiRefreshBump.intValue
        var ticker by remember { mutableIntStateOf(0) }
        var onboardingDone by remember { mutableStateOf(store.isOnboardingDone()) }
        var currentTab by remember { mutableStateOf(SanctuaryTab.FOCUS) }
        var pendingDisclosure by remember { mutableStateOf<DisclosureType?>(null) }
        var showGuardianUnlockDialog by remember { mutableStateOf(false) }

        var installedApps by remember { mutableStateOf<List<ManagedAppInfo>>(emptyList()) }

        LaunchedEffect(refreshTick) {
            installedApps = withContext(Dispatchers.IO) {
                UsageInsightsRepository.getLaunchableManagedApps(this@MainActivity)
            }
        }

        LaunchedEffect(Unit) {
            while (true) {
                delay(1000L)
                ticker++
            }
        }

        // Recompute live snapshots smoothly
        val session = remember(ticker, refreshTick) { store.syncAndGetFocusSession() }
        val accessibilityOn = remember(ticker, refreshTick) { isAccessibilityServiceEnabled() }
        val usageStatsOn = remember(ticker, refreshTick) { UsageInsightsRepository.hasUsageStatsPermission(this@MainActivity) }
        val vpnOn = remember(ticker, refreshTick) { SafeStudyDnsVpnService.isVpnActive }
        val dpm = remember { getSystemService(DevicePolicyManager::class.java) }
        val adminComponent = remember { ComponentName(this@MainActivity, SwatantraAdminReceiver::class.java) }
        val deviceAdminActive = remember(refreshTick, ticker) { runCatching { dpm?.isAdminActive(adminComponent) == true }.getOrDefault(false) }
        val deviceOwnerActive = remember(refreshTick, ticker) { runCatching { dpm?.isDeviceOwnerApp(packageName) == true }.getOrDefault(false) }

        val requestVpnFlow: () -> Unit = {
            if (store.hasAcceptedVpnDisclosure()) {
                launchVpnConsent()
            } else {
                pendingDisclosure = DisclosureType.VPN_SHIELD
            }
        }
        val requestAccessibilityFlow: () -> Unit = {
            if (store.hasAcceptedAccessibilityDisclosure()) {
                genericSettingsLauncher.launch(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            } else {
                pendingDisclosure = DisclosureType.ACCESSIBILITY
            }
        }
        val requestUsageFlow: () -> Unit = {
            if (store.hasAcceptedUsageStatsDisclosure()) {
                genericSettingsLauncher.launch(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
            } else {
                pendingDisclosure = DisclosureType.USAGE_STATS
            }
        }
        val requestDeviceAdminFlow: () -> Unit = {
            if (deviceAdminActive) {
                runCatching { dpm?.removeActiveAdmin(adminComponent) }
                uiRefreshBump.intValue++
            } else if (store.hasAcceptedDeviceAdminDisclosure()) {
                launchDeviceAdminPrompt(adminComponent)
            } else {
                pendingDisclosure = DisclosureType.DEVICE_ADMIN
            }
            Unit
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .semantics { testTagsAsResourceId = true },
        ) {
        if (!onboardingDone) {
            OnboardingScreen(
                selectedPersona = store.getPersona(),
                vpnEnabled = vpnOn,
                accessibilityEnabled = accessibilityOn,
                usageStatsEnabled = usageStatsOn,
                onSelectPersona = {
                    store.setPersona(it)
                    uiRefreshBump.intValue++
                },
                onRequestVpn = requestVpnFlow,
                onRequestAccessibility = requestAccessibilityFlow,
                onRequestUsageStats = requestUsageFlow,
                onOpenGuardianSetup = {
                    genericSettingsLauncher.launch(Intent(this@MainActivity, FamilySetupActivity::class.java))
                },
                onFinishOnboarding = {
                    store.setOnboardingDone(true)
                    onboardingDone = true
                    requestNotificationPermissionIfNeeded()
                    SwatantraWatchdogService.syncNow(this@MainActivity)
                },
            )
        } else {
            Scaffold(
                containerColor = SwatantraColors.TrueBlack,
                topBar = {
                    TopSanctuaryBar(
                        isStrictLock = session.strictLockbox,
                        isAdultShield = store.isAdultShieldEnabled(),
                    )
                },
                bottomBar = {
                    BlackYellowBottomBar(
                        currentTab = currentTab,
                        onSelectTab = { currentTab = it },
                    )
                },
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(SwatantraColors.TrueBlack)
                        .padding(innerPadding),
                ) {
                    when (currentTab) {
                        SanctuaryTab.FOCUS -> {
                            val (habitIf, habitThen) = store.getHabitContract()
                            val activeSched = remember(ticker, refreshTick) { store.getActiveScheduleNow() }
                            CommandDeckScreen(
                                session = session,
                                adultShieldActive = store.isAdultShieldEnabled(),
                                entertainmentCapMinutes = store.legacyLedger.getEntertainmentLimitMinutes(),
                                entertainmentUsedMs = store.legacyLedger.getEntertainmentUsedElapsedMs(),
                                streakDays = store.getStreakDays(),
                                audioMode = store.getAmbientAudioMode(),
                                habitTrigger = habitIf,
                                habitAction = habitThen,
                                activeScheduleLabel = activeSched?.label,
                                onStartSession = { mins, strict, label, subject, audio, mode ->
                                    requestNotificationPermissionIfNeeded()
                                    store.startFocusSession(mins, strict, label, subject, audio, timerMode = mode)
                                    if (strict) applyMissionLockAdultAndAntiBypassShield(this@MainActivity)
                                    SwatantraWatchdogService.syncNow(this@MainActivity)
                                    SwatantraFocusWidget.updateAll(this@MainActivity)
                                    if (VpnService.prepare(this@MainActivity) == null) startDnsShieldService()
                                    uiRefreshBump.intValue++
                                },
                                onStopNonStrictSession = {
                                    store.stopNonStrictFocusSession()
                                    SwatantraWatchdogService.syncNow(this@MainActivity)
                                    SwatantraFocusWidget.updateAll(this@MainActivity)
                                    uiRefreshBump.intValue++
                                },
                                onCycleEntertainmentCap = {
                                    val cur = store.legacyLedger.getEntertainmentLimitMinutes()
                                    val next = when (cur) {
                                        0 -> 15
                                        15 -> 30
                                        30 -> 45
                                        else -> 0
                                    }
                                    store.legacyLedger.setEntertainmentDailyLimitMinutes(next)
                                    uiRefreshBump.intValue++
                                },
                                onSelectAudioMode = { mode ->
                                    store.setAmbientAudioMode(mode)
                                    SwatantraWatchdogService.syncNow(this@MainActivity)
                                    uiRefreshBump.intValue++
                                },
                                onSaveHabitContract = { ifTrig, thenAct ->
                                    store.saveHabitContract(ifTrig, thenAct)
                                    uiRefreshBump.intValue++
                                },
                                onOpenGuardianUnlock = { showGuardianUnlockDialog = true },
                            )
                        }
                        SanctuaryTab.SHIELDS -> {
                            ShieldsScreen(
                                strictLocked = session.strictLockbox,
                                adultShieldOn = store.isAdultShieldEnabled(),
                                vpnActive = SafeStudyDnsVpnService.isVpnActive,
                                dnsBlocksCount = store.getDnsAdultBlocksCount(),
                                accessibilityActive = accessibilityOn,
                                usageStatsActive = usageStatsOn,
                                ytShortsBlocked = store.isYouTubeShortsBlocked(),
                                igReelsBlocked = store.isInstagramReelsBlocked(),
                                fbReelsBlocked = store.isFacebookReelsBlocked(),
                                snapSpotlightBlocked = store.isSnapchatSpotlightBlocked(),
                                lectureImmunityOn = store.isLectureImmunityEnabled(),
                                strictUninstallGuardOn = store.isStrictUninstallGuardEnabled(),
                                customDomains = store.getCustomBlockedDomains(),
                                apps = installedApps,
                                blockedPackages = store.getBlockedPackages(),
                                perAppLimits = store.getAllPerAppLimits(),
                                focusSchedules = store.getFocusSchedules(),
                                ytStudyModeOn = store.isYouTubeStudyModeEnabled(),
                                ytAllowedChannels = store.getYouTubeAllowedChannels(),
                                onToggleAdultShield = { enabled ->
                                    store.setAdultShieldEnabled(enabled)
                                    if (enabled) requestVpnFlow() else startService(
                                        Intent(this@MainActivity, SafeStudyDnsVpnService::class.java).apply {
                                            action = SafeStudyDnsVpnService.ACTION_STOP_SHIELD
                                        },
                                    )
                                    uiRefreshBump.intValue++
                                },
                                onRequestVpn = requestVpnFlow,
                                onRequestAccessibility = requestAccessibilityFlow,
                                onRequestUsageStats = requestUsageFlow,
                                onToggleYtShorts = { store.setYouTubeShortsBlocked(it); uiRefreshBump.intValue++ },
                                onToggleIgReels = { store.setInstagramReelsBlocked(it); uiRefreshBump.intValue++ },
                                onToggleFbReels = { store.setFacebookReelsBlocked(it); uiRefreshBump.intValue++ },
                                onToggleSnapSpotlight = { store.setSnapchatSpotlightBlocked(it); uiRefreshBump.intValue++ },
                                onToggleLectureImmunity = { store.setLectureImmunityEnabled(it); uiRefreshBump.intValue++ },
                                onToggleUninstallGuard = { store.setStrictUninstallGuardEnabled(it); uiRefreshBump.intValue++ },
                                onAddCustomDomain = { store.addCustomBlockedDomain(it); uiRefreshBump.intValue++ },
                                onRemoveCustomDomain = { store.removeCustomBlockedDomain(it); uiRefreshBump.intValue++ },
                                onTogglePackageBlocked = { pkg, blk -> store.setPackageBlocked(pkg, blk); uiRefreshBump.intValue++ },
                                onCyclePerAppLimit = { pkg, cur ->
                                    val next = when (cur) {
                                        0 -> 15
                                        15 -> 30
                                        30 -> 45
                                        else -> 0
                                    }
                                    store.setPerAppLimitMinutes(pkg, next)
                                    uiRefreshBump.intValue++
                                },
                                onToggleFocusSchedule = { id, en -> store.toggleFocusSchedule(id, en); uiRefreshBump.intValue++ },
                                onAddFocusSchedule = { lbl, sH, sM, eH, eM -> store.addFocusSchedule(lbl, sH, sM, eH, eM); uiRefreshBump.intValue++ },
                                onRemoveFocusSchedule = { id -> store.removeFocusSchedule(id); uiRefreshBump.intValue++ },
                                onToggleYtStudyMode = { en -> store.setYouTubeStudyModeEnabled(en); uiRefreshBump.intValue++ },
                                onAddYtChannel = { ch -> store.addYouTubeAllowedChannel(ch); uiRefreshBump.intValue++ },
                                onRemoveYtChannel = { ch -> store.removeYouTubeAllowedChannel(ch); uiRefreshBump.intValue++ },
                            )
                        }
                        SanctuaryTab.INSIGHTS -> {
                            InsightsScreen(
                                minutesReclaimedTotal = store.getMinutesReclaimedTotal(),
                                urgesSurfed = store.getUrgesSurfedCount(),
                                urgesBypassed = store.getUrgesBypassedCount(),
                                dnsAdultBlocks = store.getDnsAdultBlocksCount(),
                                reelsIntercepted = store.getReelsBlockedCount(),
                                sessionsCompleted = store.getSessionsCompletedCount(),
                                weeklyFocusMinutes = store.getLast7DaysFocusMinutes(),
                                usageStatsEnabled = usageStatsOn,
                                topUsedAppsToday = installedApps,
                                parkedThoughts = store.getParkedThoughts(),
                                todayFocusMinutes = store.getTodayFocusMinutes(),
                                dailyGoalMinutes = store.getDailyFocusGoalMinutes(),
                                subjectFocusMinutes = store.getSubjectFocusMinutesMap(),
                                onCycleDailyGoal = {
                                    val next = when (store.getDailyFocusGoalMinutes()) {
                                        60 -> 120
                                        120 -> 180
                                        180 -> 240
                                        else -> 60
                                    }
                                    store.setDailyFocusGoalMinutes(next)
                                    SwatantraFocusWidget.updateAll(this@MainActivity)
                                    uiRefreshBump.intValue++
                                },
                                onRequestUsageStats = requestUsageFlow,
                                onAddThought = { note ->
                                    store.addParkedThought("Manual", note)
                                    uiRefreshBump.intValue++
                                },
                                onResolveThought = { id ->
                                    store.removeParkedThought(id)
                                    uiRefreshBump.intValue++
                                },
                            )
                        }
                        SanctuaryTab.GUARD -> {
                            GuardianScreen(
                                persona = store.getPersona(),
                                hasGuardianPin = store.hasGuardianPinConfigured(),
                                isStrictLockActive = session.strictLockbox,
                                isDeviceAdminActive = deviceAdminActive,
                                isDeviceOwnerActive = deviceOwnerActive,
                                onSwitchPersona = {
                                    store.setPersona(it)
                                    uiRefreshBump.intValue++
                                },
                                onOpenGuardianSetup = {
                                    genericSettingsLauncher.launch(Intent(this@MainActivity, FamilySetupActivity::class.java))
                                },
                                onOpenGuardianUnlock = { showGuardianUnlockDialog = true },
                                onToggleOptionalDeviceAdmin = requestDeviceAdminFlow,
                                onOpenPlayStoreUpdates = { FastOtaUpdater(this@MainActivity).openPlayStoreUpdates() },
                                onReviewOnboarding = { onboardingDone = false },
                            )
                        }
                    }
                }
            }
        }

        // Play Store Prominent Disclosure Modal
        pendingDisclosure?.let { type ->
            ProminentDisclosureDialog(
                type = type,
                onDecline = { pendingDisclosure = null },
                onAccept = {
                    pendingDisclosure = null
                    when (type) {
                        DisclosureType.ACCESSIBILITY -> {
                            store.setAcceptedAccessibilityDisclosure(true)
                            genericSettingsLauncher.launch(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                        }
                        DisclosureType.USAGE_STATS -> {
                            store.setAcceptedUsageStatsDisclosure(true)
                            genericSettingsLauncher.launch(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                        }
                        DisclosureType.VPN_SHIELD -> {
                            store.setAcceptedVpnDisclosure(true)
                            launchVpnConsent()
                        }
                        DisclosureType.DEVICE_ADMIN -> {
                            store.setAcceptedDeviceAdminDisclosure(true)
                            launchDeviceAdminPrompt(adminComponent)
                        }
                    }
                },
            )
        }

        if (showGuardianUnlockDialog) {
            GuardianUnlockModal(
                store = store,
                deviceOwnerActive = deviceOwnerActive,
                onDismiss = { showGuardianUnlockDialog = false },
                onVerifiedRelease = { deprovisionCompletely ->
                    showGuardianUnlockDialog = false
                    store.forceUnlockForGuardianVerified()
                    if (deprovisionCompletely && deviceOwnerActive) {
                        AtomicDeprovisionManager(this@MainActivity).executeAtomicDeprovision()
                    } else if (deviceOwnerActive) {
                        AtomicDeprovisionManager(this@MainActivity).emergencyLiftLockdownKeepDeviceOwner()
                    }
                    SwatantraWatchdogService.syncNow(this@MainActivity)
                    Toast.makeText(this@MainActivity, "Guardian Lock Released Safely", Toast.LENGTH_SHORT).show()
                    uiRefreshBump.intValue++
                },
            )
        }
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (hasPromptedNotifications) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
            if (!granted) {
                hasPromptedNotifications = true
                runCatching { notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
            }
        }
    }

    private fun launchVpnConsent() {
        if (!store.isAdultShieldEnabled()) {
            store.setAdultShieldEnabled(true)
        }
        requestNotificationPermissionIfNeeded()
        val prep = VpnService.prepare(this)
        if (prep != null) {
            vpnConsentLauncher.launch(prep)
        } else {
            startDnsShieldService()
        }
    }

    private fun startDnsShieldService() {
        runCatching {
            startForegroundService(Intent(this, SafeStudyDnsVpnService::class.java).apply {
                action = SafeStudyDnsVpnService.ACTION_START_SHIELD
            })
        }
    }

    private fun launchDeviceAdminPrompt(adminComponent: ComponentName) {
        val intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
            putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, adminComponent)
            putExtra(
                DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                "Optional tamper-resistance guard while Strict Focus Lockbox is active. Never uses wipe-data privileges.",
            )
        }
        runCatching { genericSettingsLauncher.launch(intent) }
    }

    private fun isAccessibilityServiceEnabled(): Boolean {
        val enabled = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        ).orEmpty()
        return enabled.contains("$packageName/") || enabled.contains(UniversalLectureInspector::class.java.name)
    }
}

@Composable
private fun TopSanctuaryBar(
    isStrictLock: Boolean,
    isAdultShield: Boolean,
) {
    Surface(
        color = SwatantraColors.CarbonSurface,
        border = BorderStroke(1.dp, SwatantraColors.HairlineBorder),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column {
                Text(
                    text = "SWATANTRA",
                    color = SwatantraColors.SafetyYellow,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 1.5.sp,
                )
                Text(
                    text = if (isStrictLock) "STRICT LOCKBOX ENFORCED" else "INDISTRACTABLE SANCTUARY",
                    color = SwatantraColors.AshGray,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                )
            }
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = if (isAdultShield) SwatantraColors.SafeMint.copy(alpha = 0.14f) else SwatantraColors.ElevatedTile,
                border = BorderStroke(1.dp, if (isAdultShield) SwatantraColors.SafeMint else SwatantraColors.HairlineBorder),
            ) {
                Text(
                    text = if (isAdultShield) "● SAFE DNS" else "DNS OFF",
                    color = if (isAdultShield) SwatantraColors.SafeMint else SwatantraColors.AshGray,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                )
            }
        }
    }
}

@Composable
private fun BlackYellowBottomBar(
    currentTab: SanctuaryTab,
    onSelectTab: (SanctuaryTab) -> Unit,
) {
    Surface(
        color = SwatantraColors.CarbonSurface,
        border = BorderStroke(1.dp, SwatantraColors.HairlineBorder),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp, horizontal = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            SanctuaryTab.entries.forEach { tab ->
                val selected = currentTab == tab
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 4.dp)
                        .testTag("tab_${tab.label.lowercase()}")
                        .clickable { onSelectTab(tab) },
                    shape = RoundedCornerShape(10.dp),
                    color = if (selected) SwatantraColors.SafetyYellow else SwatantraColors.CarbonSurface,
                ) {
                    Box(
                        modifier = Modifier.padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = tab.label,
                            color = if (selected) SwatantraColors.TrueBlack else SwatantraColors.AshGray,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Black,
                            fontFamily = FontFamily.Monospace,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun GuardianUnlockModal(
    store: FocusSanctuaryStore,
    deviceOwnerActive: Boolean,
    onDismiss: () -> Unit,
    onVerifiedRelease: (deprovisionCompletely: Boolean) -> Unit,
) {
    var pin by remember { mutableStateOf("") }
    var totp by remember { mutableStateOf("") }
    var recovery by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier.semantics { testTagsAsResourceId = true },
            shape = RoundedCornerShape(18.dp),
            color = SwatantraColors.GraphiteCard,
            border = BorderStroke(1.5.dp, SwatantraColors.SafetyYellow),
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("GUARDIAN EMERGENCY VERIFICATION", color = SwatantraColors.SafetyYellow, fontSize = 12.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                if (!store.hasGuardianPinConfigured()) {
                    Text(
                        text = "No Guardian PIN has been configured. Strict Self-Focus Lockboxes finish automatically when their countdown expires.",
                        color = SwatantraColors.AshGray,
                        fontSize = 13.sp,
                    )
                    OutlinedButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                        Text("Close", color = SwatantraColors.CrispWhite)
                    }
                } else {
                    OutlinedTextField(
                        value = pin,
                        onValueChange = { pin = it },
                        label = { Text("6-Digit Guardian PIN") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("input_unlock_pin"),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = SwatantraColors.SafetyYellow,
                            unfocusedBorderColor = SwatantraColors.HairlineBorder,
                            focusedTextColor = SwatantraColors.CrispWhite,
                            unfocusedTextColor = SwatantraColors.CrispWhite,
                        ),
                    )
                    OutlinedTextField(
                        value = totp,
                        onValueChange = { totp = it },
                        label = { Text("Live Authenticator Code (6 digits)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("input_unlock_totp"),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = SwatantraColors.SafetyYellow,
                            unfocusedBorderColor = SwatantraColors.HairlineBorder,
                            focusedTextColor = SwatantraColors.CrispWhite,
                            unfocusedTextColor = SwatantraColors.CrispWhite,
                        ),
                    )
                    OutlinedTextField(
                        value = recovery,
                        onValueChange = { recovery = it },
                        label = { Text("OR Offline Recovery Key") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("input_unlock_recovery"),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = SwatantraColors.SafetyYellow,
                            unfocusedBorderColor = SwatantraColors.HairlineBorder,
                            focusedTextColor = SwatantraColors.CrispWhite,
                            unfocusedTextColor = SwatantraColors.CrispWhite,
                        ),
                    )
                    if (error.isNotEmpty()) {
                        Text(error, color = SwatantraColors.AlertRed, fontSize = 12.sp)
                    }
                    Button(
                        onClick = {
                            if (store.verifyGuardianPinAndTotp(pin, totp) || store.verifyRecoveryKey(recovery)) {
                                onVerifiedRelease(false)
                            } else {
                                error = "Verification failed. Check PIN/TOTP or Recovery Key."
                            }
                        },
                        modifier = Modifier.fillMaxWidth().testTag("btn_unlock_active_lock"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SwatantraColors.SafetyYellow,
                            contentColor = SwatantraColors.TrueBlack,
                        ),
                    ) {
                        Text("UNLOCK ACTIVE LOCK", fontWeight = FontWeight.Black)
                    }
                    if (deviceOwnerActive) {
                        OutlinedButton(
                            onClick = {
                                if (store.verifyGuardianPinAndTotp(pin, totp) || store.verifyRecoveryKey(recovery)) {
                                    onVerifiedRelease(true)
                                } else {
                                    error = "Verification failed. Check PIN/TOTP or Recovery Key."
                                }
                            },
                            modifier = Modifier.fillMaxWidth().testTag("btn_unlock_deprovision_do"),
                            border = BorderStroke(1.dp, SwatantraColors.AlertRed.copy(alpha = 0.7f)),
                        ) {
                            Text("UNLOCK & DEPROVISION DEVICE OWNER", color = SwatantraColors.AlertRed, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                        }
                    }
                    OutlinedButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                        Text("Cancel", color = SwatantraColors.AshGray)
                    }
                }
            }
        }
    }
}
