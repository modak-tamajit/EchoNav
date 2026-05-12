package com.echonav.presentation.viewmodel

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.graphics.Bitmap
import android.os.IBinder
import androidx.camera.core.Preview
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.echonav.services.EchoNavService
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * UI bridge to EchoNavService. The foreground service remains the source of truth.
 */
class EchoNavViewModel(application: Application) : AndroidViewModel(application) {

    private var echoNavService: EchoNavService? = null
    private var isServiceBindingRequested = false
    private var isServiceBound = false
    private var uiStateCollectorJob: Job? = null

    private var pendingCameraPermission: Boolean? = null
    private var pendingNotificationPermission: Boolean? = null
    private var pendingSurfaceProvider: Preview.SurfaceProvider? = null

    private val _uiState = MutableStateFlow(EchoNavUiState())
    val uiState: StateFlow<EchoNavUiState> = _uiState.asStateFlow()

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            val localBinder = binder as EchoNavService.LocalBinder
            val service = localBinder.getService()
            echoNavService = service
            isServiceBound = true
            isServiceBindingRequested = false

            service.setCameraPermissionGranted(
                pendingCameraPermission ?: _uiState.value.hasCameraPermission
            )
            pendingCameraPermission = null

            pendingNotificationPermission?.let { granted ->
                service.setNotificationPermissionGranted(granted)
                pendingNotificationPermission = null
            }

            service.setSurfaceProvider(pendingSurfaceProvider)

            uiStateCollectorJob?.cancel()
            uiStateCollectorJob = viewModelScope.launch {
                service.uiState.collect { state ->
                    _uiState.value = state
                }
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            echoNavService = null
            isServiceBound = false
            isServiceBindingRequested = false
            uiStateCollectorJob?.cancel()
            uiStateCollectorJob = null
        }
    }

    override fun onCleared() {
        super.onCleared()
        uiStateCollectorJob?.cancel()
        try {
            if (isServiceBound || isServiceBindingRequested) {
                getApplication<Application>().unbindService(serviceConnection)
            }
        } catch (_: Exception) {
        }
    }

    fun attachSurfaceProvider(provider: Preview.SurfaceProvider?) {
        pendingSurfaceProvider = provider
        echoNavService?.setSurfaceProvider(provider)
    }

    fun setSurfaceProvider(provider: Preview.SurfaceProvider) {
        attachSurfaceProvider(provider)
    }

    fun onCameraPermissionResult(granted: Boolean) {
        pendingCameraPermission = granted
        _uiState.value = _uiState.value.copy(hasCameraPermission = granted)

        if (granted) {
            ensureServiceBound()
        } else {
            echoNavService?.setCameraPermissionGranted(false)
        }
    }

    fun onNotificationPermissionResult(granted: Boolean) {
        pendingNotificationPermission = granted
        _uiState.value = _uiState.value.copy(hasNotificationPermission = granted)
        echoNavService?.setNotificationPermissionGranted(granted)
    }

    fun onTap() {
        val service = echoNavService
        if (service != null) {
            service.toggleDetection()
        } else if (_uiState.value.hasCameraPermission) {
            ensureServiceBound()
        }
    }

    fun onLongPress() {
        echoNavService?.switchMode()
    }

    fun onDoubleTap() {
        val service = echoNavService
        if (service != null) {
            service.cycleCalibration()
        } else if (_uiState.value.hasCameraPermission) {
            ensureServiceBound()
        }
    }

    fun analyzeFrame(bitmap: Bitmap) {
        bitmap.recycle()
    }

    private fun ensureServiceBound() {
        if (isServiceBound || isServiceBindingRequested) return

        val application = getApplication<Application>()
        val serviceIntent = Intent(application, EchoNavService::class.java)
        try {
            ContextCompat.startForegroundService(application, serviceIntent)
            isServiceBindingRequested = application.bindService(
                serviceIntent,
                serviceConnection,
                Context.BIND_AUTO_CREATE
            )
        } catch (_: Exception) {
            isServiceBindingRequested = false
        }
    }
}
