package `in`.swatantra.focus.stats

import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Process
import `in`.swatantra.focus.classifier.AppBucket
import `in`.swatantra.focus.classifier.FocusBucketClassifier
import java.util.Calendar

data class ManagedAppInfo(
    val packageName: String,
    val label: String,
    val bucket: AppBucket,
    val todayForegroundMs: Long,
)

/**
 * Queries launchable apps cleanly using Manifest <queries> (no QUERY_ALL_PACKAGES needed)
 * and computes daily UsageStats analytics once user grants OPSTR_GET_USAGE_STATS.
 */
object UsageInsightsRepository {

    fun hasUsageStatsPermission(context: Context): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return false
        val mode = appOps.unsafeCheckOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            Process.myUid(),
            context.packageName,
        )
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun getTodayUsageByPackage(context: Context): Map<String, Long> {
        if (!hasUsageStatsPermission(context)) return emptyMap()
        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager ?: return emptyMap()

        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val start = cal.timeInMillis
        val end = System.currentTimeMillis()
        if (end <= start) return emptyMap()

        val aggregated = runCatching { usm.queryAndAggregateUsageStats(start, end) }.getOrNull() ?: return emptyMap()
        val out = HashMap<String, Long>(aggregated.size)
        for ((pkg, stat) in aggregated) {
            if (stat.totalTimeInForeground > 0L) {
                out[pkg] = stat.totalTimeInForeground
            }
        }
        return out
    }

    fun getTotalEntertainmentUsageMsToday(context: Context): Long {
        val usageMap = getTodayUsageByPackage(context)
        var total = 0L
        for ((pkg, ms) in usageMap) {
            if (pkg == context.packageName) continue
            val bucket = FocusBucketClassifier.classifyPackage(context, pkg)
            if (bucket == AppBucket.ENTERTAINMENT) {
                total += ms
            }
        }
        return total
    }

    fun getLaunchableManagedApps(context: Context): List<ManagedAppInfo> {
        val pm = context.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val resolved = runCatching {
            pm.queryIntentActivities(mainIntent, PackageManager.MATCH_ALL)
        }.getOrDefault(emptyList())

        val usageToday = getTodayUsageByPackage(context)
        val seen = HashSet<String>()
        val list = ArrayList<ManagedAppInfo>(resolved.size)

        for (ri in resolved) {
            val pkg = ri.activityInfo?.packageName ?: continue
            if (pkg == context.packageName || !seen.add(pkg)) continue
            val label = runCatching { ri.loadLabel(pm).toString() }.getOrDefault(pkg)
            val bucket = FocusBucketClassifier.classifyPackage(context, pkg)
            list.add(
                ManagedAppInfo(
                    packageName = pkg,
                    label = label,
                    bucket = bucket,
                    todayForegroundMs = usageToday[pkg] ?: 0L,
                )
            )
        }

        return list.sortedWith(
            compareByDescending<ManagedAppInfo> { it.todayForegroundMs }
                .thenBy { it.bucket.ordinal }
                .thenBy { it.label.lowercase() }
        )
    }
}
