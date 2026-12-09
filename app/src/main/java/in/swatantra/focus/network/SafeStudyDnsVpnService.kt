package `in`.swatantra.focus.network

import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.ParcelFileDescriptor
import java.io.FileInputStream

class SafeStudyDnsVpnService : VpnService() {
    companion object {
        const val ACTION_STOP = "in.swatantra.focus.ACTION_STOP_VPN"
    }

    @Volatile
    private var vpnInterface: ParcelFileDescriptor? = null
    private var drainThread: Thread? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            teardownVpn()
            stopSelf()
            return START_NOT_STICKY
        }

        val deContext = createDeviceProtectedStorageContext()
        val isLocked = deContext.getSharedPreferences("dynamic_study_whitelist_de", Context.MODE_PRIVATE)
            .getBoolean("mission_lock_active", false)
        if (!isLocked) {
            teardownVpn()
            stopSelf()
            return START_NOT_STICKY
        }

        if (vpnInterface == null) {
            runCatching {
                val builder = Builder()
                    .setSession("SwatantraFocusDNS")
                    .setMtu(1500)
                    .addAddress("10.254.254.1", 32)
                    .addRoute("0.0.0.0", 0)
                    .addRoute("::", 0)

                val candidateImePackages = listOf(
                    "com.google.android.inputmethod.latin",
                    "com.touchtype.swiftkey"
                )
                var addedAny = false
                for (imePkg in candidateImePackages) {
                    val installed = runCatching {
                        packageManager.getPackageInfo(imePkg, 0)
                        true
                    }.getOrDefault(false)
                    if (installed) {
                        runCatching {
                            builder.addAllowedApplication(imePkg)
                            addedAny = true
                        }
                    }
                }
                if (!addedAny) {
                    // Scope to self so Android VpnService establishes cleanly without routing study apps into sinkhole.
                    runCatching { builder.addAllowedApplication(packageName) }
                }

                val established = builder.establish()
                vpnInterface = established
                if (established != null) {
                    startPacketSinkholeDrain(established)
                }
            }
        }
        return START_STICKY
    }

    private fun startPacketSinkholeDrain(pfd: ParcelFileDescriptor) {
        drainThread?.interrupt()
        drainThread = Thread({
            val buf = ByteArray(4096)
            runCatching {
                FileInputStream(pfd.fileDescriptor).use { input ->
                    while (!Thread.currentThread().isInterrupted && vpnInterface === pfd) {
                        val readBytes = input.read(buf)
                        if (readBytes < 0) break
                    }
                }
            }
        }, "SwatantraVpnSinkholeDrain").apply {
            isDaemon = true
            start()
        }
    }

    private fun teardownVpn() {
        val prev = vpnInterface
        vpnInterface = null
        drainThread?.interrupt()
        drainThread = null
        runCatching { prev?.close() }
    }

    override fun onRevoke() {
        teardownVpn()
        stopSelf()
        super.onRevoke()
    }

    override fun onDestroy() {
        teardownVpn()
        super.onDestroy()
    }
}
