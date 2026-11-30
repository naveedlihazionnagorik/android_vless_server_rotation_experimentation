package com.example.vless_experimentation.controller

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.VpnService
import android.os.Process
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.vless_experimentation.MyVpnService
import com.example.vless_experimentation.VpnContract
import com.example.vless_experimentation.VpnStatus
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow


class VpnController(private val context: Context) {

    /** Returns null if the user already approved this app as a VPN. */
    fun permissionIntent(): Intent? = VpnService.prepare(context)

    /** Status reports from the VPN process, for as long as someone collects them. */
    fun statusUpdates(): Flow<VpnStatus> = callbackFlow {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(receiverContext: Context, intent: Intent) {
                trySend(VpnStatus.fromIntent(intent))
            }
        }
        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(VpnContract.ACTION_STATUS),
            ContextCompat.RECEIVER_NOT_EXPORTED // ignore other apps
        )
        awaitClose { context.unregisterReceiver(receiver) }
    }

    fun connect(vlessLink: String, secondVlessLink: String, switchAfterMs: Long) {

        Log.d(
            VpnContract.TAG,
            "UI Process ${Process.myPid()}: sending vless link"
        )

        val intent = Intent(context, MyVpnService::class.java)
            .setAction(VpnContract.ACTION_CONNECT)
            .putExtra(VpnContract.EXTRA_VLESS_LINK, vlessLink)
            .putExtra(VpnContract.EXTRA_SECOND_VLESS_LINK, secondVlessLink)
            .putExtra(VpnContract.EXTRA_SWITCH_AFTER_MS, switchAfterMs)

        ContextCompat.startForegroundService(context, intent)
    }

    fun disconnect() {
        Log.d(VpnContract.TAG, "UI Process ${Process.myPid()}: asking to disconnect")

        val intent = Intent(context, MyVpnService::class.java)
            .setAction(VpnContract.ACTION_DISCONNECT)

        context.startService(intent)
    }
}
