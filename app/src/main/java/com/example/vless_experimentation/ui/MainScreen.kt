package com.example.vless_experimentation.ui

import android.app.Activity
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.vless_experimentation.R
import com.example.vless_experimentation.VpnState

/** Connects the ViewModel to the screen. */
@Composable
fun MainRoute(viewModel: MainViewModel = viewModel(factory = MainViewModel.Factory)) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    // Receives the answer from Android's VPN permission dialog
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            viewModel.onPermissionGranted()
        } else {
            viewModel.onPermissionDenied()
        }
    }

    MainScreen(
        uiState = uiState,
        onConnectClick = {
            val permissionIntent = viewModel.permissionIntent()
            if (permissionIntent == null) {
                viewModel.onPermissionGranted()
            } else {
                permissionLauncher.launch(permissionIntent)
            }
        },
        onDisconnectClick = viewModel::onDisconnectClick,
    )
}

/** Draws the state and reports clicks. It knows nothing about the ViewModel or service. */
@Composable
fun MainScreen(
    uiState: MainUiState,
    onConnectClick: () -> Unit,
    onDisconnectClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val statusRes = when (uiState.vpnState) {
            VpnState.DISCONNECTED -> R.string.status_disconnected
            VpnState.CONNECTING -> R.string.status_connecting
            VpnState.CONNECTED -> R.string.status_connected
        }
        Text(text = stringResource(statusRes), style = MaterialTheme.typography.titleMedium)

        if (uiState.permissionDenied) {
            Text(text = stringResource(R.string.status_permission_denied))
        }
        Spacer(modifier = Modifier.height(16.dp))

        // Turns a number of bytes into text such as "1.5 MB"
        val context = LocalContext.current
        val downloaded = Formatter.formatFileSize(context, uiState.downloadedBytes)
        val uploaded = Formatter.formatFileSize(context, uiState.uploadedBytes)
        Text(text = stringResource(R.string.downloaded, downloaded))
        Text(text = stringResource(R.string.uploaded, uploaded))
        Spacer(modifier = Modifier.height(16.dp))

        val isDisconnected = uiState.vpnState == VpnState.DISCONNECTED
        Button(onClick = onConnectClick, enabled = isDisconnected) {
            Text(text = stringResource(R.string.connect))
        }
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedButton(onClick = onDisconnectClick, enabled = !isDisconnected) {
            Text(text = stringResource(R.string.disconnect))
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun MainScreenPreview() {
    MainScreen(uiState = MainUiState(), onConnectClick = {}, onDisconnectClick = {})
}
