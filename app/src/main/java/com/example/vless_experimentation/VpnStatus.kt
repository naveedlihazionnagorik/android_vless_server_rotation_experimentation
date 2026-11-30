package com.example.vless_experimentation

import android.content.Intent

enum class VpnState { DISCONNECTED, CONNECTING, CONNECTED }

/** One status report. The VPN process sends it and the UI process receives it. */
data class VpnStatus(
    val state: VpnState = VpnState.DISCONNECTED,
    val downloadedBytes: Long = 0,
    val uploadedBytes: Long = 0,
) {
    /** Packs the report into an Intent that only this app can receive. */
    fun toIntent(packageName: String): Intent =
        Intent(VpnContract.ACTION_STATUS)
            .setPackage(packageName)
            .putExtra(VpnContract.EXTRA_STATE, state.name)
            .putExtra(VpnContract.EXTRA_DOWNLOADED, downloadedBytes)
            .putExtra(VpnContract.EXTRA_UPLOADED, uploadedBytes)

    companion object {
        fun fromIntent(intent: Intent): VpnStatus {
            val stateName = intent.getStringExtra(VpnContract.EXTRA_STATE)
            return VpnStatus(
                state = VpnState.entries.firstOrNull { it.name == stateName }
                    ?: VpnState.DISCONNECTED,
                downloadedBytes = intent.getLongExtra(VpnContract.EXTRA_DOWNLOADED, 0),
                uploadedBytes = intent.getLongExtra(VpnContract.EXTRA_UPLOADED, 0),
            )
        }
    }
}
