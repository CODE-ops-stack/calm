package `in`.swatantra.focus.watchdog

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import `in`.swatantra.focus.calls.AntiGossipCallEngine
import `in`.swatantra.focus.classifier.FourBucketClassifier
import `in`.swatantra.focus.classifier.applyMissionLockAdultAndAntiBypassShield
import `in`.swatantra.focus.dpc.SwatantraAdminReceiver
import `in`.swatantra.focus.lecture.UniversalLectureInspector
import `in`.swatantra.focus.ledger.MonotonicDualClockLedger

class SwatantraWatchdogService : Service(), AlarmManager.OnAlarmListener {
    private lateinit var ledger: MonotonicDualClockLedger
    private lateinit var callEngine: AntiGossipCallEngine
    private lateinit var alarmManager: AlarmManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private var lastAppliedVoipQuotaExhausted: Boolean? = null

    override fun onCreate() {
        super.onCreate()
        startSystemExemptForeground()
        val deContext = createDeviceProtectedStorageContext()
        ledger = MonotonicDualClockLedger(deContext)
        callEngine = AntiGossipCallEngine(deContext)
        alarmManager = deContext.getSystemService(AlarmManager::class.java)
        enforceActiveShieldIfLocked(deContext)
        scheduleNextHeartbeat()
    }

    private fun startSystemExemptForeground() {
        val channelId = "swatantra_focus_channel"
        val nm = getSystemService(NotificationManager::class.java)
        if (nm?.getNotificationChannel(channelId) == null) {
            nm?.createNotificationChannel(
                NotificationChannel(channelId, "Swatantra Deep Work Shield", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val notif = Notification.Builder(this, channelId)
            .setContentTitle("Swatantra Deep Work Active")
            .setContentText("Zero-lag focus protection & emergency call shield enabled")
            .setSmallIcon(android.R.drawable.ic_lock_idle_lock)
            .setOngoing(true)
            .build()

        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(1001, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED)
            } else {
                startForeground(1001, notif)
            }
        }.onFailure {
            runCatching { startForeground(1001, notif) }
        }
    }

    private fun enforceActiveShieldIfLocked(deContext: Context) {
        val studyPrefs = deContext.getSharedPreferences("dynamic_study_whitelist_de", Context.MODE_PRIVATE)
        val isLocked = studyPrefs.getBoolean("mission_lock_active", false)
        if (!isLocked) return

        val dpm = deContext.getSystemService(DevicePolicyManager::class.java)
        if (dpm?.isDeviceOwnerApp(deContext.packageName) == true) {
            applyMissionLockAdultAndAntiBypassShield(deContext)
            val chosenStudySet = studyPrefs.getStringSet("study_pkgs", emptySet()) ?: emptySet()
            val entPrefs = deContext.getSharedPreferences("entertainment_prefs_de", Context.MODE_PRIVATE)
            val entertainmentPkgs = entPrefs.getStringSet("entertainment_pkgs_to_suspend", emptySet()) ?: emptySet()
            if (ledger.isEntertainmentExhausted()) {
                val admin = ComponentName(deContext, SwatantraAdminReceiver::class.java)
                if (entertainmentPkgs.isNotEmpty()) {
                    runCatching { dpm.setPackagesSuspended(admin, entertainmentPkgs.toTypedArray(), true) }
                }
                runCatching {
                    val lockAllow = FourBucketClassifier(deContext).buildLockTaskAllowlist(chosenStudySet)
                    dpm.setLockTaskPackages(admin, lockAllow)
                }
            }
        }
    }

    override fun onAlarm() {
        runCatching {
            val deContext = createDeviceProtectedStorageContext()
            val dpm = deContext.getSystemService(DevicePolicyManager::class.java)
            val isDeviceOwner = dpm?.isDeviceOwnerApp(deContext.packageName) == true

            val studyPrefs = deContext.getSharedPreferences("dynamic_study_whitelist_de", Context.MODE_PRIVATE)
            val isLocked = studyPrefs.getBoolean("mission_lock_active", false)
            val familyLocked = deContext.getSharedPreferences("call_engine_de", Context.MODE_PRIVATE)
                .getBoolean("family_numbers_locked", false)

            // If cleanly deprovisioned and no lock is active, stop watchdog cleanly instead of polling forever.
            if (!isDeviceOwner && !isLocked && !familyLocked) {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return
            }

            runCatching { UniversalLectureInspector.ensureAccessibilityServiceBound(this) }

            val dePrefs = deContext.getSharedPreferences("call_engine_de", Context.MODE_PRIVATE)
            val entPrefs = deContext.getSharedPreferences("entertainment_prefs_de", Context.MODE_PRIVATE)
            val chosenStudySet = studyPrefs.getStringSet("study_pkgs", emptySet()) ?: emptySet()
            val lastFgPkg = entPrefs.getString("last_fg_pkg", null)
            val lastFgElapsed = entPrefs.getLong("last_fg_elapsed_ms", 0L)
            val lastLectureElapsed = entPrefs.getLong("last_verified_lecture_elapsed_ms", 0L)
            val nowElapsed = SystemClock.elapsedRealtime()
            val isInteractive = deContext.getSystemService(PowerManager::class.java)?.isInteractive ?: true

            val isStudyingNow = isLocked && isInteractive && (
                (lastFgPkg != null && lastFgPkg in chosenStudySet && (nowElapsed - lastFgElapsed) in 0..120_000L) ||
                ((nowElapsed - lastLectureElapsed) in 0..120_000L)
            )

            val pstnActive = dePrefs.getBoolean("active_metered_pstn_call", false)
            val voipActive = callEngine.isVoipCallActive()
            val (_, callMs) = ledger.recordHeartbeatTick(
                isStudying = isStudyingNow,
                isOnNonWhitelistedCall = pstnActive || voipActive,
                verifiedTlsOrGnssTimeMs = null
            )

            val quotaExhaustedNow = callMs >= 3_600_000L
            if (lastAppliedVoipQuotaExhausted != quotaExhaustedNow) {
                callEngine.enforceVoipMicrophonePolicy(
                    setOf("com.whatsapp", "org.telegram.messenger", "com.instagram.android", "com.discord"),
                    quotaExhausted = quotaExhaustedNow
                )
                lastAppliedVoipQuotaExhausted = quotaExhaustedNow
            }

            // ── Mission-Lock-only: re-apply adult-content ban + meter & enforce entertainment cap ──
            if (isLocked && isDeviceOwner) {
                applyMissionLockAdultAndAntiBypassShield(deContext)

                val entertainmentPkgs = entPrefs.getStringSet("entertainment_pkgs_to_suspend", emptySet()) ?: emptySet()
                val isEntertainmentFg = isInteractive &&
                    lastFgPkg != null &&
                    lastFgPkg in entertainmentPkgs &&
                    (nowElapsed - lastFgElapsed) in 0..120_000L

                val exhausted = ledger.meterEntertainmentForegroundTick(isEntertainmentFg, nowElapsed)
                if (exhausted && entertainmentPkgs.isNotEmpty()) {
                    val admin = ComponentName(deContext, SwatantraAdminReceiver::class.java)
                    runCatching {
                        dpm!!.setPackagesSuspended(admin, entertainmentPkgs.toTypedArray(), true)
                    }
                    runCatching {
                        val lockAllow = FourBucketClassifier(deContext).buildLockTaskAllowlist(chosenStudySet)
                        dpm!!.setLockTaskPackages(admin, lockAllow)
                    }
                }
            }
        }
        scheduleNextHeartbeat()
    }

    private fun scheduleNextHeartbeat() {
        val nextTrigger = SystemClock.elapsedRealtime() + 60_000L
        runCatching {
            alarmManager.setExact(
                AlarmManager.ELAPSED_REALTIME_WAKEUP,
                nextTrigger,
                "SwatantraHeartbeat60s",
                this,
                mainHandler
            )
        }.onFailure {
            runCatching {
                mainHandler.postDelayed({ onAlarm() }, 60_000L)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "in.swatantra.focus.ACTION_STOP_WATCHDOG") {
            runCatching { alarmManager.cancel(this) }
            mainHandler.removeCallbacksAndMessages(null)
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onDestroy() {
        runCatching { alarmManager.cancel(this) }
        mainHandler.removeCallbacksAndMessages(null)
        if (::ledger.isInitialized) {
            ledger.close()
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
