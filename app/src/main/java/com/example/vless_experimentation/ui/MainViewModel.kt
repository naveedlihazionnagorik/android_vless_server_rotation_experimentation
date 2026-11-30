package com.example.vless_experimentation.ui

import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.vless_experimentation.VpnContract
import com.example.vless_experimentation.VpnState
import com.example.vless_experimentation.VpnStatus
import com.example.vless_experimentation.controller.VpnController
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest

class MainViewModel(private val vpnController: VpnController) : ViewModel() {

    private val permissionDenied = MutableStateFlow(false)

    // If the reports stop without a final message, assume the VPN is gone
    @OptIn(ExperimentalCoroutinesApi::class)
    private val vpnStatus = vpnController.statusUpdates()
        .transformLatest { status ->
            emit(status)
            if (status.state != VpnState.DISCONNECTED) {
                delay(SILENCE_TIMEOUT_MS) // cancelled when the next report arrives
                emit(status.copy(state = VpnState.DISCONNECTED))
            }
        }
        .onStart { emit(VpnStatus()) } // shown until the first report

    // Only the ViewModel can change the state; the screen can only read it
    val uiState: StateFlow<MainUiState> =
        combine(vpnStatus, permissionDenied) { status, denied ->
            MainUiState(
                vpnState = status.state,
                downloadedBytes = status.downloadedBytes,
                uploadedBytes = status.uploadedBytes,
                permissionDenied = denied,
            )
        }.stateIn(
            viewModelScope,
            // Listen only while the screen is visible
            SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000),
            MainUiState(),
        )

    fun permissionIntent(): Intent? = vpnController.permissionIntent()

    fun onPermissionGranted() {
        permissionDenied.value = false
        vpnController.connect(
            VpnContract.VLESS_LINK,
            VpnContract.SECOND_VLESS_LINK,
            VpnContract.SWITCH_AFTER_MS,
        )
    }

    fun onPermissionDenied() {
        permissionDenied.value = true
    }

    fun onDisconnectClick() {
        vpnController.disconnect()
    }

    companion object {
        private const val SILENCE_TIMEOUT_MS = 5_000L

        /** Tells Android how to build this ViewModel. */
        val Factory = viewModelFactory {
            initializer {
                val application = checkNotNull(this[APPLICATION_KEY])
                MainViewModel(VpnController(application))
            }
        }
    }
}
