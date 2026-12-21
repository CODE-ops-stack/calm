package `in`.swatantra.focus.watchdog

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.SystemClock
import `in`.swatantra.focus.audio.FocusAudioEngine
import `in`.swatantra.focus.classifier.FourBucketClassifier
import `in`.swatantra.focus.classifier.applyMissionLockAdultAndAntiBypassShield
import `in`.swatantra.focus.dpc.AtomicDeprovisionManager
import `in`.swatantra.focus.ledger.FocusSanctuaryStore
import `in`.swatantra.focus.network.SafeStudyDnsVpnService
import `in`.swatantra.focus.stats.UsageInsightsRepository
import `in`.swatantra.focus.ui.MainActivity
import `in`.swatantra.focus.widget.SwatantraFocusWidget

/**
 * Play-Store compliant Focus Sanctuary Foreground Service.
 * - Advances monotonic Focus & Strict Lockbox timers (resilient to clock tampering & reboot).
 * - Manages offline procedural Brown/Pink/Rain soundscapes cleanly via FocusAudioEngine.
 * - Updates live notification timer and enforces DO-level protections when optionally provisioned.
 */
class SwatantraWatchdogService : Service() {

    companion object {
        private const val CHANNEL_ID = "swatantra_sanctuary_watchdog"
        private const val NOTIFICATION_ID = 7201
        private const val TICK_INTERVAL_MS = 5_000L

        const val ACTION_SYNC_STATE = "in.swatantra.focus.action.SYNC_SANCTUARY"
        const val ACTION_STOP_SERVICE = "in.swatantra.focus.action.STOP_SANCTUARY"

        fun syncNow(context: Context) {
            val appCtx = context.applicationContext
            val intent = Intent(appCtx, SwatantraWatchdogService::class.java).apply {
                action = ACTION_SYNC_STATE
            }
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    appCtx.startForegroundService(intent)
                } else {
                    appCtx.startService(intent)
                }
            }
        }
    }

    private lateinit var store: FocusSanctuaryStore
    private lateinit var classifier: FourBucketClassifier
    private lateinit var workerThread: HandlerThread
    private lateinit var workerHandler: Handler
    private var lastEntUsageSampleMs = 0L
    private var hasInitializedEntSample = false
    private var wasStrictLocked = false

    private val tickRunnable = object : Runnable {
        override fun run() {
            performSanctuaryTick()
            workerHandler.postDelayed(this, TICK_INTERVAL_MS)
        }
    }

    override fun onCreate() {
        super.onCreate()
        val deCtx = createDeviceProtectedStorageContext()
        store = FocusSanctuaryStore(deCtx)
        classifier = FourBucketClassifier(deCtx)
        workerThread = HandlerThread("SwatantraWatchdogWorker").apply { start() }
        workerHandler = Handler(workerThread.looper)
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if ((intent?.action == ACTION_STOP_SERVICE || intent?.action == "in.swatantra.focus.ACTION_STOP_WATCHDOG") &&
            !store.isStrictLockActive()
        ) {
            FocusAudioEngine.stop()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        val session = store.syncAndGetFocusSession()
        wasStrictLocked = session.strictLockbox || store.isMissionLockActive()
        val audioActive = session.active && store.getAmbientAudioMode().name != "OFF"
        if (audioActive) {
            FocusAudioEngine.setMode(store.getAmbientAudioMode())
        } else {
            FocusAudioEngine.stop()
        }

        val notification = buildStatusNotification(session.active, session.strictLockbox, session.remainingMs, session.subject)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val type = if (audioActive) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE or ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            } else {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            }
            startForeground(NOTIFICATION_ID, notification, type)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        workerHandler.removeCallbacks(tickRunnable)
        workerHandler.post(tickRunnable)
        return START_STICKY
    }

    private fun performSanctuaryTick() {
        val deCtx = createDeviceProtectedStorageContext()
        val session = store.syncAndGetFocusSession()
        val nowElapsed = SystemClock.elapsedRealtime()
        store.legacyLedger.recordHeartbeatTick(session.active, false, null)

        // Meter daily Entertainment budget safely using UsageStats if permitted
        val todayEntMs = UsageInsightsRepository.getTotalEntertainmentUsageMsToday(this)
        if (!hasInitializedEntSample) {
            val storedEntMs = store.legacyLedger.getEntertainmentUsedElapsedMs()
            if (todayEntMs > storedEntMs) {
                store.legacyLedger.recordEntertainmentUsageDelta(todayEntMs - storedEntMs)
            }
            lastEntUsageSampleMs = todayEntMs
            hasInitializedEntSample = true
        } else if (todayEntMs > lastEntUsageSampleMs) {
            val delta = (todayEntMs - lastEntUsageSampleMs).coerceIn(0L, 60_000L)
            store.legacyLedger.recordEntertainmentUsageDelta(delta)
            lastEntUsageSampleMs = todayEntMs
        }

        // Audio sync: automatically stops soundscape during Pomodoro recovery breaks or when finished
        if (session.active && !session.isBreakPhase) {
            val mode = store.getAmbientAudioMode()
            if (FocusAudioEngine.getCurrentMode() != mode) {
                FocusAudioEngine.setMode(mode)
            }
        } else {
            FocusAudioEngine.stop()
        }

        val nowStrictLocked = session.strictLockbox || store.isMissionLockActive()
        // Optional DO super-shield enforcement (no-ops harmlessly on Play Store consumer installs)
        if (nowStrictLocked) {
            applyMissionLockAdultAndAntiBypassShield(this)
            val whitelist = deCtx.getSharedPreferences("dynamic_study_whitelist_de", MODE_PRIVATE)
                .getStringSet("study_pkgs", emptySet()) ?: emptySet()
            classifier.enforceFocusPolicy(
                whitelistedStudyApps = whitelist,
                utilityApps = emptySet(),
            )
            wasStrictLocked = true
        } else if (wasStrictLocked) {
            wasStrictLocked = false
            AtomicDeprovisionManager(deCtx).emergencyLiftLockdownKeepDeviceOwner()
        }

        // Keep VPN Shield alive if user consented & Adult Shield or Strict Lock is ON
        if ((store.isAdultShieldEnabled() || nowStrictLocked) &&
            !SafeStudyDnsVpnService.isVpnActive &&
            android.net.VpnService.prepare(this) == null
        ) {
            runCatching {
                startForegroundService(Intent(this, SafeStudyDnsVpnService::class.java).apply {
                    action = SafeStudyDnsVpnService.ACTION_START_SHIELD
                })
            }
        }

        // Update notification & home-screen widget
        val nm = getSystemService(NotificationManager::class.java)
        nm?.notify(
            NOTIFICATION_ID,
            buildStatusNotification(session.active, session.strictLockbox, session.remainingMs, session.subject),
        )
        SwatantraFocusWidget.updateAll(this)

        // Stop watchdog cleanly when idle & Adult Shield off (low battery impact)
        if (!session.active && !session.strictLockbox && !store.isAdultShieldEnabled()) {
            workerHandler.removeCallbacks(tickRunnable)
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        } else {
            if (nowElapsed < 0) return
        }
    }

    override fun onDestroy() {
        if (::workerHandler.isInitialized) workerHandler.removeCallbacks(tickRunnable)
        if (::workerThread.isInitialized) workerThread.quitSafely()
        FocusAudioEngine.stop()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createNotificationChannel() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Swatantra Focus Sanctuary",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Displays live Focus Lockbox countdown and Adult Shield status"
            setShowBadge(false)
        }
        nm.createNotificationChannel(channel)
    }

    private fun buildStatusNotification(
        focusActive: Boolean,
        strictLock: Boolean,
        remainingMs: Long,
        subject: String,
    ): Notification {
        val openApp = PendingIntent.getActivity(
            this,
            1,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val mins = (remainingMs / 60_000L).toInt()
        val secs = ((remainingMs % 60_000L) / 1000L).toInt()
        val title = when {
            focusActive && strictLock -> "LOCKBOX ACTIVE: ${mins}m ${secs}s • $subject"
            focusActive -> "FOCUS SESSION: ${mins}m ${secs}s • $subject"
            strictLock -> "STRICT GUARD & ADULT SHIELD ON"
            else -> "24x7 ADULT & REELS SHIELD ARMED"
        }
        val subtitle = buildString {
            if (SafeStudyDnsVpnService.isVpnActive) append("DNS Shield ON • ")
            append(if (strictLock) "Settings Uninstall Guard Locked" else "Tap to enter Focus Sanctuary")
        }

        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_lock)
            .setContentTitle(title)
            .setContentText(subtitle)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openApp)
            .build()
    }
}
