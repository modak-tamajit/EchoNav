package com.echonav.presentation.ui

import android.util.Log
import androidx.camera.view.PreviewView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView

/**
 * CameraPreviewView hosts a CameraX PreviewView inside Jetpack Compose.
 *
 * Camera ownership now lives entirely in EchoNavService, which binds both
 * Preview and ImageAnalysis in a single call to avoid race conditions.
 *
 * This composable simply creates a PreviewView and registers its
 * SurfaceProvider with the Service via the ViewModel. When the composable
 * is disposed, the surface provider is cleared so the Service can release it.
 */
@Composable
fun CameraPreviewView(
    modifier: Modifier = Modifier,
    viewModel: com.echonav.presentation.viewmodel.EchoNavViewModel,
    isDetecting: Boolean
) {
    val context = LocalContext.current

    val previewView = remember {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }

    // Register / unregister this view's surface provider with the Service
    DisposableEffect(previewView) {
        Log.i("CameraPreviewView", "Attaching surface provider to service")
        viewModel.attachSurfaceProvider(previewView.surfaceProvider)

        onDispose {
            Log.i("CameraPreviewView", "Detaching surface provider")
            viewModel.attachSurfaceProvider(null)
        }
    }

    AndroidView(
        factory = { previewView },
        modifier = modifier
    )
}
