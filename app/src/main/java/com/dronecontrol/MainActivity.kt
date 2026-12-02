package com.dronecontrol

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.dronecontrol.data.ConnectionType
import com.dronecontrol.navigation.AppNavigation
import com.dronecontrol.ui.theme.DroneControlTheme
import com.dronecontrol.viewmodel.DroneViewModel
import com.dronecontrol.viewmodel.DroneViewModelFactory

/**
 * Entry-point Activity for the DroneControl GCS application.
 * Remains lean and delegates all UI routing and state management to Compose and ViewModel.
 */
class MainActivity : ComponentActivity() {

    private val viewModel: DroneViewModel by viewModels {
        val app = application as DroneControlApplication
        DroneViewModelFactory(app.repository)
    }

    private val bluetoothPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (!granted) viewModel.onBluetoothPermissionDenied()
        }

    private fun ensureBluetoothPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        ) {
            bluetoothPermissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Keep the screen on while the ground station is open (a sleeping phone = no control).
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        setContent {
            val uiState by viewModel.uiState.collectAsState()
            val snackbarHostState = remember { SnackbarHostState() }

            // Android 12+: ask for "Nearby devices" as soon as the Bluetooth link is selected
            LaunchedEffect(uiState.activeConnectionType) {
                if (uiState.activeConnectionType == ConnectionType.BLUETOOTH) ensureBluetoothPermission()
            }

            LaunchedEffect(uiState.snackbarMessage) {
                val message = uiState.snackbarMessage ?: return@LaunchedEffect
                viewModel.clearSnackbar()
                snackbarHostState.currentSnackbarData?.dismiss()
                snackbarHostState.showSnackbar(message, withDismissAction = true, duration = SnackbarDuration.Long)
            }

            DroneControlTheme(darkTheme = uiState.isDarkMode) {
                Box(modifier = Modifier.fillMaxSize()) {
                    AppNavigation(viewModel = viewModel)
                    SnackbarHost(
                        hostState = snackbarHostState,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 24.dp, start = 16.dp, end = 16.dp)
                    )
                }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        // A finger can't be holding a button while the app is in the background.
        viewModel.neutralizeSticks()
    }
}
