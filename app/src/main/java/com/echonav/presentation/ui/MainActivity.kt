package com.echonav.presentation.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import com.echonav.presentation.ui.theme.EchoNavTheme
import com.echonav.presentation.viewmodel.EchoNavViewModel

/**
 * MainActivity — the single Activity in EchoNav.
 *
 * Responsibilities:
 *   1. Keep screen on (critical for navigation use case)
 *   2. Handle CAMERA and NOTIFICATION permission request lifecycle
 *   3. Route between PermissionScreen and EchoNavScreen
 *   4. Host the single ViewModel instance
 */
class MainActivity : ComponentActivity() {

    private val viewModel: EchoNavViewModel by viewModels()

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val cameraGranted = permissions[Manifest.permission.CAMERA] ?: false
        viewModel.onCameraPermissionResult(cameraGranted)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Keep screen on — users can't tap to wake if they can't see the screen
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        checkCameraPermission()

        setContent {
            EchoNavTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color    = MaterialTheme.colorScheme.background
                ) {
                    val state by viewModel.uiState.collectAsState()

                    if (state.hasCameraPermission) {
                        EchoNavScreen(viewModel = viewModel)
                    } else {
                        PermissionScreen(
                            onRequestPermission = { requestCameraAndNotificationPermissions() }
                        )
                    }
                }
            }
        }
    }

    private fun checkCameraPermission() {
        val alreadyGranted = ContextCompat.checkSelfPermission(
            this, Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED

        if (alreadyGranted) {
            viewModel.onCameraPermissionResult(true)
        } else {
            viewModel.onCameraPermissionResult(false)
        }
    }

    private fun requestCameraAndNotificationPermissions() {
        val permissions = mutableListOf(Manifest.permission.CAMERA)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissions.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        permissionLauncher.launch(permissions.toTypedArray())
    }
}
