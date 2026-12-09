package `in`.swatantra.focus.ota

import android.app.PendingIntent
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import android.os.UserManager
import `in`.swatantra.focus.dpc.SwatantraAdminReceiver
import java.io.File
import java.security.MessageDigest

class FastOtaUpdater(context: Context) {
    private val deContext = context.createDeviceProtectedStorageContext()
    private val dpm = deContext.getSystemService(DevicePolicyManager::class.java)
    private val admin = ComponentName(deContext, SwatantraAdminReceiver::class.java)

    @Synchronized
    fun installVerifiedOtaApk(apkFile: File, expectedSha256Hex: String): Result<Unit> = runCatching {
        require(apkFile.exists() && apkFile.isFile && apkFile.length() > 0L) { "OTA APK missing or empty" }
        require(dpm != null && dpm.isDeviceOwnerApp(deContext.packageName)) {
            "Device Owner required for silent verified OTA"
        }

        val actualSha256 = sha256Hex(apkFile)
        val cleanExpected = expectedSha256Hex.trim().lowercase()
        require(MessageDigest.isEqual(actualSha256.toByteArray(Charsets.UTF_8), cleanExpected.toByteArray(Charsets.UTF_8))) {
            "OTA SHA-256 mismatch: expected=$expectedSha256Hex actual=$actualSha256"
        }

        val pm = deContext.packageManager
        val archiveFlags = PackageManager.GET_SIGNING_CERTIFICATES
        val canonicalApkPath = apkFile.canonicalPath
        val archiveInfo = pm.getPackageArchiveInfo(canonicalApkPath, archiveFlags)
            ?: error("Corrupt APK archive")
        require(archiveInfo.packageName == deContext.packageName) { "Package mismatch" }

        val currentInfo = pm.getPackageInfo(deContext.packageName, archiveFlags)
        require(archiveInfo.longVersionCode > currentInfo.longVersionCode) {
            "Downgrade attack blocked"
        }

        val currentSigningInfo = currentInfo.signingInfo
        val archiveSigningInfo = archiveInfo.signingInfo
        require(archiveSigningInfo != null && !archiveSigningInfo.hasMultipleSigners()) {
            "Untrusted multi-signer or unsigned OTA APK"
        }
        val currentSig = currentSigningInfo?.apkContentsSigners?.singleOrNull()?.toByteArray()
        val archiveSig = archiveSigningInfo.apkContentsSigners?.singleOrNull()?.toByteArray()
        require(currentSig != null && archiveSig != null && MessageDigest.isEqual(currentSig, archiveSig)) {
            "APK signing certificate mismatch"
        }

        val installer = pm.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(deContext.packageName)
            setSize(apkFile.length())
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
        }

        val sessionId = installer.createSession(params)
        var committed = false
        try {
            installer.openSession(sessionId).use { session ->
                session.openWrite("swatantra_ota.apk", 0, apkFile.length()).use { out ->
                    apkFile.inputStream().use { input -> input.copyTo(out, bufferSize = 65536) }
                    session.fsync(out)
                }

                runCatching { dpm.clearUserRestriction(admin, UserManager.DISALLOW_INSTALL_APPS) }
                val callbackIntent = Intent(deContext, SwatantraAdminReceiver::class.java).apply {
                    action = "in.swatantra.focus.ACTION_OTA_STATUS"
                    setPackage(deContext.packageName)
                }
                val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
                } else {
                    PendingIntent.FLAG_UPDATE_CURRENT
                }
                val pendingIntent = PendingIntent.getBroadcast(
                    deContext, sessionId, callbackIntent, flags
                )
                session.commit(pendingIntent.intentSender)
                committed = true
            }
        } finally {
            if (!committed) {
                runCatching { installer.abandonSession(sessionId) }
                runCatching { dpm.addUserRestriction(admin, UserManager.DISALLOW_INSTALL_APPS) }
            }
        }
    }

    private fun sha256Hex(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { fis ->
            val buf = ByteArray(65536)
            var r: Int
            while (fis.read(buf).also { r = it } != -1) {
                md.update(buf, 0, r)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}
