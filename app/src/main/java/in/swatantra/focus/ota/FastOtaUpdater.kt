package `in`.swatantra.focus.ota

import android.content.Context
import android.content.Intent
import android.net.Uri

/**
 * Play-Store compliant app update helper.
 * Delegates updates strictly to Google Play (zero APK sideloading or REQUEST_INSTALL_PACKAGES).
 */
class FastOtaUpdater(private val context: Context) {

    fun openPlayStoreUpdates() {
        val pkg = context.packageName
        val marketIntent = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pkg")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val fallbackWeb = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("https://play.google.com/store/apps/details?id=$pkg"),
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(marketIntent) }
            .onFailure { runCatching { context.startActivity(fallbackWeb) } }
    }
}
