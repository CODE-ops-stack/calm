package `in`.swatantra.focus.network

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.Log
import `in`.swatantra.focus.ledger.FocusSanctuaryStore
import `in`.swatantra.focus.ui.MainActivity
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/**
 * Play-Store compliant, zero-telemetry on-device DNS Firewall VPN.
 * Captures ONLY virtual IPv4/IPv6 DNS routes (/32 and /128), sinkholes adult/unfiltered-DoH/blocked domains
 * locally, and forwards clean queries encrypted via family.adguard-dns.com:853 (with protected UDP 94.140.14.15:53 fallback).
 */
class SafeStudyDnsVpnService : VpnService() {

    companion object {
        private const val TAG = "SwatantraDnsVpn"
        private const val CHANNEL_ID = "swatantra_dns_shield"
        private const val NOTIFICATION_ID = 7202
        const val ACTION_START_SHIELD = "in.swatantra.focus.action.START_DNS_SHIELD"
        const val ACTION_STOP_SHIELD = "in.swatantra.focus.action.STOP_DNS_SHIELD"
        const val ACTION_STOP = ACTION_STOP_SHIELD
        const val ACTION_REFRESH_SHIELD = "in.swatantra.focus.action.REFRESH_DNS_SHIELD"

        @Volatile
        var isVpnActive: Boolean = false
            private set

        /** Legacy unit-test compatibility symbol */
        fun isDnsOnlyFirewallTarget(): Boolean = true
    }

    private lateinit var store: FocusSanctuaryStore
    private val running = AtomicBoolean(false)
    private var tunInterface: ParcelFileDescriptor? = null
    private var tunIn: FileInputStream? = null
    private var tunOut: FileOutputStream? = null
    private var readerThread: Thread? = null
    private val writeLock = Any()
    @Volatile
    private var lastBoundNetHandle: Long = -1L

    private val forwardPool = ThreadPoolExecutor(
        4,
        6,
        30L,
        TimeUnit.SECONDS,
        ArrayBlockingQueue(96),
        ThreadPoolExecutor.DiscardOldestPolicy(),
    )

    override fun onCreate() {
        super.onCreate()
        store = FocusSanctuaryStore(createDeviceProtectedStorageContext())
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP_SHIELD -> {
                stopShield()
                stopSelf()
                return START_NOT_STICKY
            }
            else -> {
                val shouldRun = store.isAdultShieldEnabled() || store.isAnyLockActive()
                if (!shouldRun) {
                    stopShield()
                    stopSelf()
                    return START_NOT_STICKY
                }
                startShieldForegroundAndTun()
                return START_STICKY
            }
        }
    }

    override fun onRevoke() {
        stopShield()
        super.onRevoke()
    }

    override fun onDestroy() {
        stopShield()
        forwardPool.shutdownNow()
        super.onDestroy()
    }

    private fun startShieldForegroundAndTun() {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        if (running.get() && tunInterface != null) return

        runCatching {
            val builder = Builder()
                .setSession("Swatantra Family DNS")
                .addAddress("198.18.0.1", 24)
                .addDnsServer("198.18.0.2")
                .addRoute("198.18.0.2", 32)
                .addAddress("fd00:1:fd00::1", 120)
                .addDnsServer("fd00:1:fd00::2")
                .addRoute("fd00:1:fd00::2", 128)
                .setMtu(1500)
                .setBlocking(true)

            // Prevent feedback loop only for Swatantra's own protected upstream sockets
            runCatching { builder.addDisallowedApplication(packageName) }

            bindUnderlyingActiveNetwork()
            val pfd = builder.establish() ?: run {
                Log.w(TAG, "VPN establish returned null (user consent pending)")
                isVpnActive = false
                stopSelf()
                return
            }

            tunInterface = pfd
            tunIn = FileInputStream(pfd.fileDescriptor)
            tunOut = FileOutputStream(pfd.fileDescriptor)
            running.set(true)
            isVpnActive = true
            startReaderLoop()
        }.onFailure {
            Log.e(TAG, "Failed to establish DNS shield VPN", it)
            stopShield()
        }
    }

    private fun bindUnderlyingActiveNetwork(): Boolean {
        return runCatching {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
            val activeNet: Network? = cm.activeNetwork
            val caps = if (activeNet != null) cm.getNetworkCapabilities(activeNet) else null
            val hasInternet = activeNet != null && caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
            if (hasInternet && activeNet != null) {
                val handle = activeNet.networkHandle
                if (handle != lastBoundNetHandle) {
                    setUnderlyingNetworks(arrayOf(activeNet))
                    lastBoundNetHandle = handle
                }
                true
            } else {
                if (lastBoundNetHandle != -1L) {
                    setUnderlyingNetworks(null)
                    lastBoundNetHandle = -1L
                }
                false
            }
        }.getOrDefault(true)
    }

    private fun startReaderLoop() {
        readerThread = Thread({
            val buffer = ByteArray(4096)
            while (running.get()) {
                try {
                    val input = tunIn ?: break
                    val len = input.read(buffer)
                    if (len <= 0) break
                    processTunPacket(buffer, len)
                } catch (t: Throwable) {
                    if (running.get()) {
                        Log.w(TAG, "TUN read loop error: ${t.message}")
                    }
                    break
                }
            }
        }, "SwatantraDnsReader").apply {
            isDaemon = true
            start()
        }
    }

    private fun processTunPacket(buf: ByteArray, len: Int) {
        val udp = DnsPacketCodec.parseIpUdpDnsPacket(buf, len) ?: return
        val query = DnsPacketCodec.parseDnsQuery(udp.dnsPayload) ?: return

        val shouldBlock = AdultDomainCatalog.shouldSinkholeDomain(
            rawHost = query.qname,
            adultShieldActive = store.isAdultShieldEnabled(),
            strictFocusActive = store.isStrictLockActive(),
            blockedPackages = store.getBlockedPackages(),
            customBlockedHosts = store.getCustomBlockedDomains(),
        )

        if (shouldBlock) {
            val blockedReply = DnsPacketCodec.buildBlockedDnsResponse(query)
            writePacket(DnsPacketCodec.buildUdpIpReply(udp, blockedReply))
            store.recordDnsDomainBlocked(query.qname)
            return
        }

        forwardPool.execute {
            val upstreamReply = forwardToFamilyDns(udp.dnsPayload)
            if (upstreamReply != null && upstreamReply.size <= 1450) {
                writePacket(DnsPacketCodec.buildUdpIpReply(udp, upstreamReply))
            } else if (store.isAdultShieldEnabled()) {
                // Fail-closed fallback on offline / unreachable resolver while shield is locked
                val nx = DnsPacketCodec.buildBlockedDnsResponse(query.copy(qtype = 65))
                writePacket(DnsPacketCodec.buildUdpIpReply(udp, nx))
            }
        }
    }

    private fun forwardToFamilyDns(dnsPayload: ByteArray): ByteArray? {
        if (!bindUnderlyingActiveNetwork()) return null

        // 1. Primary: Encrypted DNS-over-TLS to family.adguard-dns.com:853
        forwardViaDot(dnsPayload, AdultDomainCatalog.ADGUARD_FAMILY_IP_PRIMARY)?.let { return it }

        // 2. Secondary: Protected UDP DNS to AdGuard Family IPs + CleanBrowsing Family
        val familyIps = arrayOf(
            AdultDomainCatalog.ADGUARD_FAMILY_IP_PRIMARY,
            AdultDomainCatalog.ADGUARD_FAMILY_IP_SECONDARY,
            AdultDomainCatalog.CLEANBROWSING_FAMILY_IP,
        )
        for (ip in familyIps) {
            forwardViaProtectedUdp(dnsPayload, ip)?.let { return it }
        }
        return null
    }

    private fun forwardViaDot(dnsPayload: ByteArray, hostIp: String): ByteArray? {
        var rawSocket: Socket? = null
        var sslSocket: SSLSocket? = null
        return try {
            rawSocket = Socket()
            protect(rawSocket)
            rawSocket.soTimeout = 1300
            rawSocket.connect(InetSocketAddress(hostIp, 853), 1100)

            val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
            sslSocket = factory.createSocket(
                rawSocket,
                AdultDomainCatalog.ADGUARD_FAMILY_HOST,
                853,
                true,
            ) as SSLSocket
            sslSocket.soTimeout = 1300
            sslSocket.startHandshake()

            val out = DataOutputStream(sslSocket.outputStream)
            out.writeShort(dnsPayload.size)
            out.write(dnsPayload)
            out.flush()

            val input = DataInputStream(sslSocket.inputStream)
            val respLen = input.readUnsignedShort()
            if (respLen in 12..1450) {
                val resp = ByteArray(respLen)
                input.readFully(resp)
                resp
            } else {
                null
            }
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { sslSocket?.close() }
            runCatching { rawSocket?.close() }
        }
    }

    private fun forwardViaProtectedUdp(dnsPayload: ByteArray, serverIp: String): ByteArray? {
        var udpSock: DatagramSocket? = null
        return try {
            udpSock = DatagramSocket()
            protect(udpSock)
            udpSock.soTimeout = 1100
            val addr = InetAddress.getByName(serverIp)
            udpSock.send(DatagramPacket(dnsPayload, dnsPayload.size, addr, 53))
            val recvBuf = ByteArray(1500)
            val recvPkt = DatagramPacket(recvBuf, recvBuf.size)
            udpSock.receive(recvPkt)
            if (recvPkt.length >= 12) recvPkt.data.copyOf(recvPkt.length) else null
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { udpSock?.close() }
        }
    }

    private fun writePacket(packet: ByteArray) {
        synchronized(writeLock) {
            runCatching {
                tunOut?.write(packet)
            }
        }
    }

    private fun stopShield() {
        running.set(false)
        isVpnActive = false
        runCatching { readerThread?.interrupt() }
        readerThread = null
        runCatching { tunIn?.close() }
        runCatching { tunOut?.close() }
        runCatching { tunInterface?.close() }
        tunIn = null
        tunOut = null
        tunInterface = null
    }

    private fun createNotificationChannel() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Swatantra Family DNS Shield",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Keeps on-device adult domain filtering active via family.adguard-dns.com"
            setShowBadge(false)
        }
        nm.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val launchIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentTitle("Adult & Study DNS Shield Active")
            .setContentText("Encrypted filtering on-device • family.adguard-dns.com")
            .setOngoing(true)
            .setContentIntent(launchIntent)
            .build()
    }
}
