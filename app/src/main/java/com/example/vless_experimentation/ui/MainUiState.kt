package com.example.vless_experimentation.ui

import com.example.vless_experimentation.VpnState

/** Everything the screen needs in order to draw itself. */
data class MainUiState(
    val vpnState: VpnState = VpnState.DISCONNECTED,
    val downloadedBytes: Long = 0,
    val uploadedBytes: Long = 0,
    val permissionDenied: Boolean = false,
)
