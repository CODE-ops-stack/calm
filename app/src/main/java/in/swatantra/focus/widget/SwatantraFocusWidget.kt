package `in`.swatantra.focus.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import `in`.swatantra.focus.R
import `in`.swatantra.focus.ledger.FocusSanctuaryStore
import `in`.swatantra.focus.ledger.TimerMode
import `in`.swatantra.focus.ui.MainActivity

/**
 * OLED Black & Safety Yellow home-screen Focus Widget (zero extra permissions).
 * Shows daily focus progress, streak, and active session / lockbox state.
 */
class SwatantraFocusWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val store = FocusSanctuaryStore(context.createDeviceProtectedStorageContext())
        appWidgetIds.forEach { id ->
            updateSingleWidget(context, appWidgetManager, id, store)
        }
    }

    companion object {
        fun updateAll(context: Context) {
            runCatching {
                val appCtx = context.applicationContext
                val mgr = AppWidgetManager.getInstance(appCtx)
                val ids = mgr.getAppWidgetIds(ComponentName(appCtx, SwatantraFocusWidget::class.java))
                if (ids.isEmpty()) return
                val store = FocusSanctuaryStore(appCtx.createDeviceProtectedStorageContext())
                ids.forEach { id -> updateSingleWidget(appCtx, mgr, id, store) }
            }
        }

        private fun updateSingleWidget(
            context: Context,
            manager: AppWidgetManager,
            widgetId: Int,
            store: FocusSanctuaryStore,
        ) {
            val session = store.syncAndGetFocusSession()
            val todayMins = store.getTodayFocusMinutes()
            val goalMins = store.getDailyFocusGoalMinutes()
            val streak = store.getStreakDays()
            val pct = (FocusSanctuaryStore.computeDailyGoalProgress(todayMins, goalMins) * 100f).toInt()

            val statusText = when {
                session.active && session.isBreakPhase -> "RECOVERY BREAK"
                session.active && session.timerMode == TimerMode.STOPWATCH -> {
                    val m = (session.stopwatchElapsedMs / 60_000L).toInt()
                    "STOPWATCH • ${m}M"
                }
                session.active && session.strictLockbox -> {
                    val m = (session.remainingMs / 60_000L).toInt()
                    "LOCKBOX • ${m}M LEFT"
                }
                session.active -> {
                    val m = (session.remainingMs / 60_000L).toInt()
                    "FOCUSING • ${m}M LEFT"
                }
                else -> "READY • TAP TO FOCUS"
            }

            val views = RemoteViews(context.packageName, R.layout.widget_swatantra_focus).apply {
                setTextViewText(R.id.widget_status, statusText)
                setTextViewText(R.id.widget_progress_text, "${todayMins}m / ${goalMins}m ($pct%)")
                setTextViewText(R.id.widget_streak, "STREAK ${streak}D")
                setProgressBar(R.id.widget_goal_bar, 100, pct, false)

                val openIntent = Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                }
                val pi = PendingIntent.getActivity(
                    context,
                    widgetId,
                    openIntent,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
                setOnClickPendingIntent(R.id.widget_root, pi)
            }
            manager.updateAppWidget(widgetId, views)
        }
    }
}
