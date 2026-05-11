package com.echonav.presentation.ui

import android.util.Log
import androidx.camera.view.PreviewView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import com.echonav.presentation.viewmodel.EchoNavViewModel

/**
 * Hosts CameraX PreviewView. Camera binding itself is owned by EchoNavService.
 */
@Composable
fun CameraPreviewView(
    modifier: Modifier = Modifier,
    viewModel: EchoNavViewModel
) {
    val context = LocalContext.current

    val previewView = remember {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }

    DisposableEffect(previewView) {
        Log.i("CameraPreviewView", "Attaching surface provider")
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
