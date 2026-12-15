package com.vexa.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.Build
import io.nekohasekai.libbox.BoxService
import io.nekohasekai.libbox.InterfaceUpdateListener
import io.nekohasekai.libbox.Libbox
import io.nekohasekai.libbox.LocalDNSTransport
import io.nekohasekai.libbox.PlatformInterface
import io.nekohasekai.libbox.RoutePrefix
import io.nekohasekai.libbox.SetupOptions
import io.nekohasekai.libbox.StringIterator
import io.nekohasekai.libbox.TunOptions
import io.nekohasekai.libbox.WIFIState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class SingBoxVpnService : VpnService(), PlatformInterface {

    companion object {
        const val ACTION_START = "com.vexa.vpn.START"
        const val ACTION_STOP = "com.vexa.vpn.STOP"
        const val EXTRA_CONFIG = "config"
        const val EXTRA_SERVER_NAME = "server_name"

        private const val CHANNEL_ID = "vexa_vpn_channel"
        private const val NOTIFICATION_ID = 1

        private val _serviceState = MutableStateFlow(ConnState.Disconnected)
        val serviceState: StateFlow<ConnState> = _serviceState.asStateFlow()

        fun start(context: Context, configJson: String, serverName: String) {
            val intent = Intent(context, SingBoxVpnService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_CONFIG, configJson)
                putExtra(EXTRA_SERVER_NAME, serverName)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, SingBoxVpnService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }

    private var boxService: BoxService? = null
    private var isLibboxSetup = false

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopTunnel()
            return START_NOT_STICKY
        }

        val config = intent?.getStringExtra(EXTRA_CONFIG)
        val serverName = intent?.getStringExtra(EXTRA_SERVER_NAME) ?: "VEXA VPN"
        if (config.isNullOrBlank()) {
            stopSelf()
            return START_NOT_STICKY
        }

        _serviceState.value = ConnState.Connecting
        startForeground(NOTIFICATION_ID, buildNotification(serverName))

        try {
            if (!isLibboxSetup) {
                Libbox.setup(
                    SetupOptions().apply {
                        basePath = filesDir.path
                        workingPath = filesDir.path
                        tempPath = cacheDir.path
                    }
                )
                isLibboxSetup = true
            }

            boxService?.close()
            val service = Libbox.newService(config, this)
            service.start()
            boxService = service
            _serviceState.value = ConnState.Connected
        } catch (e: Exception) {
            e.printStackTrace()
            stopTunnel()
            return START_NOT_STICKY
        }

        return START_STICKY
    }

    private fun stopTunnel() {
        runCatching { boxService?.close() }
        boxService = null
        _serviceState.value = ConnState.Disconnected
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onRevoke() {
        stopTunnel()
        super.onRevoke()
    }

    override fun onDestroy() {
        runCatching { boxService?.close() }
        boxService = null
        _serviceState.value = ConnState.Disconnected
        super.onDestroy()
    }

    override fun openTun(options: TunOptions): Int {
        val builder = Builder()
            .setSession("VEXA")
            .setMtu(options.mtu)

        val inet4Address = options.inet4Address
        while (inet4Address.hasNext()) {
            val prefix: RoutePrefix = inet4Address.next()
            builder.addAddress(prefix.address(), prefix.prefix())
        }

        val inet6Address = options.inet6Address
        while (inet6Address.hasNext()) {
            val prefix: RoutePrefix = inet6Address.next()
            builder.addAddress(prefix.address(), prefix.prefix())
        }

        if (options.autoRoute) {
            val inet4RouteAddress = options.inet4RouteAddress
            while (inet4RouteAddress.hasNext()) {
                val prefix: RoutePrefix = inet4RouteAddress.next()
                builder.addRoute(prefix.address(), prefix.prefix())
            }

            val inet6RouteAddress = options.inet6RouteAddress
            while (inet6RouteAddress.hasNext()) {
                val prefix: RoutePrefix = inet6RouteAddress.next()
                builder.addRoute(prefix.address(), prefix.prefix())
            }
        }

        val dnsServer = options.dnsServerAddress
        if (dnsServer != null) {
            builder.addDnsServer(dnsServer.value)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            builder.setMetered(false)
        }

        val pfd = builder.establish() ?: throw IllegalStateException("VpnService.Builder.establish() вернул null")
        return pfd.detachFd()
    }

    override fun autoDetectInterfaceControl(fd: Int) {
        protect(fd)
    }

    override fun useProcFS(): Boolean = false

    override fun findConnectionOwner(
        ipProtocol: Int,
        sourceAddress: String,
        sourcePort: Int,
        destinationAddress: String,
        destinationPort: Int
    ): Int = 0

    override fun packageNameByUid(uid: Int): String =
        packageManager.getPackagesForUid(uid)?.firstOrNull() ?: ""

    override fun uidByPackageName(packageName: String): Int =
        packageManager.getPackageUid(packageName, 0)

    override fun useLocalDNS(
        outgoingInterface: String,
        isDefaultInterface: Boolean
    ): Boolean = false

    override fun localDNSTransport(): LocalDNSTransport? = null

    override fun systemInterfaces(): StringIterator? = null

    override fun underNetworkExtension(): Boolean = false

    override fun includeAllNetworks(): Boolean = false

    override fun cleardnscache() {}

    override fun readWIFIState(): WIFIState? = null

    override fun registerInterfaceMonitor(listener: InterfaceUpdateListener?) {}

    override fun unregisterInterfaceMonitor(listener: InterfaceUpdateListener?) {}

    override fun sendNotification(notification: io.nekohasekai.libbox.Notification?) {}

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "VEXA VPN",
                NotificationManager.IMPORTANCE_LOW
            )
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(serverName: String): Notification {
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        return builder
            .setContentTitle("VEXA VPN")
            .setContentText("Подключено: $serverName")
            .setSmallIcon(android.R.drawable.ic_lock_idle_lock)
            .setOngoing(true)
            .build()
    }
}
