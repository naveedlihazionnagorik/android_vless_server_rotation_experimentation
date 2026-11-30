package com.example.vless_experimentation

import android.app.Notification
import android.content.Intent
import android.net.VpnService
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.Process
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import com.example.vless_experimentation.tunnel.Tun2Socks
import com.example.vless_experimentation.xray.VlessLink
import com.example.vless_experimentation.xray.XrayConfigBuilder
import com.example.vless_experimentation.xray.XrayEngine
import kotlin.concurrent.thread

class MyVpnService : VpnService() {


    private var tunInterface: ParcelFileDescriptor? = null

    // Created on first use, inside the VPN process
    private val xrayDelegate = lazy {
        XrayEngine(this) { socket -> protect(socket) } // VpnService.protect()
    }
    private val xray by xrayDelegate

    private val tun2socks by lazy { Tun2Socks(this, XrayConfigBuilder.SOCKS_PORT) }

    // The status lives here, because the UI process can die at any time
    private var state = VpnState.DISCONNECTED
    private var downloadedBytes = 0L
    private var uploadedBytes = 0L

    private val handler = Handler(Looper.getMainLooper())

    // The server in use now
    private var currentServer: VlessLink? = null

    // The change that is still waiting. null means there is nothing left to do.
    private var pendingSwitch: PendingSwitch? = null

    private class PendingSwitch(
        val server: VlessLink,
        var dueAt: Long,             // on the SystemClock.elapsedRealtime() clock
        var testing: Boolean = false,
    )

    /** Reads the counters and reports them, once every second. */
    private val statusTicker = object : Runnable {
        override fun run() {
            addTraffic()
            sendStatus()
            switchIfDue()
            handler.postDelayed(this, STATUS_INTERVAL_MS)
        }
    }

    override fun onCreate() {
        super.onCreate()

        Log.d(
            VpnContract.TAG,
            "VPN Process with process id ${Process.myPid()} created"
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == VpnContract.ACTION_CONNECT) {
            connect(intent)
        } else {
            disconnect()
        }
        return START_NOT_STICKY
    }

    private fun connect(intent: Intent) {
        startForeground(1, buildNotification())

        val link = intent.getStringExtra(VpnContract.EXTRA_VLESS_LINK)
        if (link == null) {
            Log.e(VpnContract.TAG, "No VLESS link received")
            disconnect()
            return
        }

        if (tunInterface != null) {
            Log.d(VpnContract.TAG, "Already connected")
            sendStatus()
            return
        }

        state = VpnState.CONNECTING
        downloadedBytes = 0
        uploadedBytes = 0
        sendStatus()

        // Start Xray first, then create the tunnel
        try {
            val vless = VlessLink.parse(link)
            Log.d(VpnContract.TAG, "VPN process ${Process.myPid()}: starting Xray for $vless")
            xray.start(vless)
            currentServer = vless
        } catch (e: Exception) {
            Log.e(VpnContract.TAG, "Could not start Xray: ${e.message}")
            disconnect()
            return
        }

        val tun = createTunInterface()
        if (tun == null) {
            Log.e(VpnContract.TAG, "Could not create TUN. Is VPN permission granted?")
            disconnect()
            return
        }
        tunInterface = tun
        Log.d(VpnContract.TAG, "TUN created, file descriptor ${tun.fd}")

        // Connect TUN to Xray's SOCKS inbound
        try {
            tun2socks.start(tun.fileDescriptor)
        } catch (e: Exception) {
            Log.e(VpnContract.TAG, "Could not start tun2socks: ${e.message}")
            disconnect()
            return
        }

        state = VpnState.CONNECTED
        planSwitch(intent)
        statusTicker.run() // reports now, then every second

        testServer()
    }

    /** Moves the bytes counted by Xray into the totals. */
    private fun addTraffic() {
        downloadedBytes += xray.takeDownloadedBytes()
        uploadedBytes += xray.takeUploadedBytes()
    }

    private fun sendStatus() {
        sendBroadcast(VpnStatus(state, downloadedBytes, uploadedBytes).toIntent(packageName))
    }

    /** Checks that the server is reachable through VLESS. */
    private fun testServer(switchTimer: Stopwatch? = null) {
        thread(name = "delay-test") {
            try {
                Log.d(VpnContract.TAG, "Server test OK: ${xray.measureDelay()} ms")
                switchTimer?.let {
                    Log.d(VpnContract.TAG, "Switch timing: traffic works again after ${it.total()} ms")
                }
            } catch (e: Exception) {
                Log.e(VpnContract.TAG, "Server test failed: ${e.message}")
            }
        }
    }

    /** Remembers the second server and when to change to it. */
    private fun planSwitch(intent: Intent) {
        val link = intent.getStringExtra(VpnContract.EXTRA_SECOND_VLESS_LINK)
        val delayMs = intent.getLongExtra(VpnContract.EXTRA_SWITCH_AFTER_MS, 0)
        if (link.isNullOrBlank() || delayMs <= 0) return

        try {
            val server = VlessLink.parse(link)
            pendingSwitch = PendingSwitch(server, SystemClock.elapsedRealtime() + delayMs)
            Log.d(VpnContract.TAG, "Will switch to $server in ${delayMs / 1000} s")
        } catch (e: IllegalArgumentException) {
            // A bad second link only cancels the change; the VPN keeps working
            Log.e(VpnContract.TAG, "Second link is not usable: ${e.message}")
        }
    }

    /** Called every second. When the time has come, tests the new server first. */
    private fun switchIfDue() {
        val pending = pendingSwitch ?: return
        if (pending.testing || SystemClock.elapsedRealtime() < pending.dueAt) return

        pending.testing = true
        thread(name = "switch-test") {
            val timer = Stopwatch()
            val result = runCatching { xray.testOtherServer(pending.server) }
            Log.d(VpnContract.TAG, "Switch timing: testing the new server took ${timer.total()} ms")
            // Back to the main thread, where all the VPN state is changed
            handler.post { onNewServerTested(pending, result) }
        }
    }

    private fun onNewServerTested(pending: PendingSwitch, result: Result<Long>) {
        // The user may have disconnected (or reconnected) during the test
        if (pendingSwitch !== pending) return

        result
            .onSuccess { delayMs ->
                Log.d(VpnContract.TAG, "New server answered in $delayMs ms")
                pendingSwitch = null // only one change
                switchTo(pending.server)
            }
            .onFailure { e ->
                Log.w(VpnContract.TAG, "New server test failed, staying: ${e.message}")
                pending.testing = false
                pending.dueAt = SystemClock.elapsedRealtime() + SWITCH_RETRY_MS
            }
    }

    /** Changes the server. If that fails, goes back to the old one. */
    private fun switchTo(newServer: VlessLink) {
        val oldServer = currentServer ?: return
        val tun = tunInterface ?: return

        addTraffic() // the old engine's counters are lost when it stops

        val timer = Stopwatch() // traffic stops from here

        if (restartEngines(newServer, tun)) {
            currentServer = newServer
            Log.d(VpnContract.TAG, "Switched to $newServer")
            testServer(timer)
        } else if (!restartEngines(oldServer, tun)) {
            disconnect()
        }
    }

    /** Replaces Xray and tun2socks. The TUN interface stays open the whole time. */
    private fun restartEngines(server: VlessLink, tun: ParcelFileDescriptor): Boolean =
        try {
            val timer = Stopwatch()
            tun2socks.stop() // this also drops the connections made through the old server
            val stopTunnelMs = timer.lap()
            xray.stop()
            val stopXrayMs = timer.lap()
            xray.start(server)
            val startXrayMs = timer.lap()
            tun2socks.start(tun.fileDescriptor)
            val startTunnelMs = timer.lap()
            Log.d(
                VpnContract.TAG,
                "Switch timing: restart took ${timer.total()} ms " +
                    "(stop tun2socks $stopTunnelMs, stop Xray $stopXrayMs, " +
                    "start Xray $startXrayMs, start tun2socks $startTunnelMs)"
            )
            true
        } catch (e: Exception) {
            Log.e(VpnContract.TAG, "Could not start $server: ${e.message}")
            false
        }

    /** Returns null if the app is not allowed to act as a VPN. */
    private fun createTunInterface(): ParcelFileDescriptor? =
        Builder()
            .setSession("VLESS experiment")
            .setMtu(Tun2Socks.MTU)
            .addAddress(Tun2Socks.TUN_ADDRESS, Tun2Socks.TUN_PREFIX)
            .addRoute("0.0.0.0", 0)
            .addDnsServer("1.1.1.1")
            .establish()


    /** Stops Xray, but only if it was ever created. */
    private fun stopXray() {
        if (!xrayDelegate.isInitialized()) return
        try {
            xray.stop()
        } catch (e: Exception) {
            Log.w(VpnContract.TAG, "Could not stop Xray: ${e.message}")
        }
    }

    private fun disconnect() {
        handler.removeCallbacks(statusTicker)
        pendingSwitch = null
        currentServer = null
        tun2socks.stop() // it holds its own copy of the TUN descriptor
        stopXray()
        tunInterface?.close()
        tunInterface = null
        state = VpnState.DISCONNECTED
        sendStatus()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    /** Called when the user or another VPN app takes the permission away. */
    override fun onRevoke() {
        Log.d(VpnContract.TAG, "VPN permission revoked")
        disconnect()
    }

    override fun onDestroy() {
        disconnect()
        Log.d(VpnContract.TAG, "VPN process ${Process.myPid()}: service destroyed")
        super.onDestroy()
    }

    private fun buildNotification(): Notification {

        // create a channel for the notification
        val channel = NotificationChannelCompat.Builder(
            "vpn_notification_channel",
            NotificationManagerCompat.IMPORTANCE_LOW
        )
            .setName("VPN Status")
            .build()

        NotificationManagerCompat.from(this).createNotificationChannel(channel)

        return NotificationCompat.Builder(this, "vpn_notification_channel")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("VLESS experiment")
            .setContentText("VPN service is running")
            .setOngoing(true)
            .build()
    }

    /** Measures time with a clock that never jumps. */
    private class Stopwatch {
        private val startedAt = SystemClock.elapsedRealtime()
        private var lapStartedAt = startedAt

        /** Milliseconds since the previous lap, or since the start. */
        fun lap(): Long {
            val now = SystemClock.elapsedRealtime()
            val duration = now - lapStartedAt
            lapStartedAt = now
            return duration
        }

        /** Milliseconds since the start. */
        fun total(): Long = SystemClock.elapsedRealtime() - startedAt
    }

    private companion object {
        const val STATUS_INTERVAL_MS = 1000L
        const val SWITCH_RETRY_MS = 30_000L
    }
}
