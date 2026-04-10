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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * EchoNavViewModel — thin bridge between the UI and EchoNavService.
 *
 * Design:
 *   - All real state lives in EchoNavService._uiState (single source of truth).
 *   - This ViewModel mirrors that state via a collected coroutine the moment
 *     the service is bound, replacing the local default.
 *   - _pendingPermission caches any permission result that arrives before the
 *     service is bound, so it is never lost.
 */
class EchoNavViewModel(application: Application) : AndroidViewModel(application) {

    private var echoNavService: EchoNavService? = null

    // Mirrors Service state. Starts with the default until the service connects.
    private val _uiState = MutableStateFlow(EchoNavUiState())
    val uiState: StateFlow<EchoNavUiState> = _uiState.asStateFlow()

    // Cache for permission result that may arrive before service is bound
    private var pendingPermissionResult: Boolean? = null

    // Cache for surface provider that may be attached before service is bound
    private var pendingSurfaceProvider: Preview.SurfaceProvider? = null

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            val localBinder = binder as EchoNavService.LocalBinder
            val service = localBinder.getService()
            echoNavService = service

            // Replay any permission result that arrived before we were bound
            pendingPermissionResult?.let { granted ->
                service.setCameraPermissionGranted(granted)
                pendingPermissionResult = null
            }

            // Replay any surface provider that was attached before we were bound
            pendingSurfaceProvider?.let { provider ->
                service.surfaceProvider = provider
                pendingSurfaceProvider = null
            }

            // Mirror service state into our own StateFlow (single source of truth)
            viewModelScope.launch {
                service.uiState.collect { state ->
                    _uiState.value = state
                }
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            echoNavService = null
        }
    }

    init {
        val serviceIntent = Intent(application, EchoNavService::class.java)
        ContextCompat.startForegroundService(application, serviceIntent)
        application.bindService(serviceIntent, serviceConnection, Context.BIND_AUTO_CREATE)
    }

    override fun onCleared() {
        super.onCleared()
        try {
            getApplication<Application>().unbindService(serviceConnection)
        } catch (e: Exception) {
            // Already unbound — safe to ignore
        }
    }

    /**
     * Attaches the camera preview surface to the service.
     * Safe to call before the service is bound — cached and replayed on connect.
     */
    fun attachSurfaceProvider(provider: Preview.SurfaceProvider?) {
        val service = echoNavService
        if (service != null) {
            service.surfaceProvider = provider
        } else {
            // Service not bound yet — cache it for replay in onServiceConnected
            pendingSurfaceProvider = provider
        }
    }

    /**
     * Reports the camera permission result to the service.
     * Safe to call before the service is bound — cached and replayed on connect.
     */
    fun onCameraPermissionResult(granted: Boolean) {
        val service = echoNavService
        if (service != null) {
            service.setCameraPermissionGranted(granted)
        } else {
            // Service not bound yet — update local state so UI doesn't stall,
            // and cache the result for replay when the service connects.
            _uiState.value = _uiState.value.copy(hasCameraPermission = granted)
            pendingPermissionResult = granted
        }
    }

    fun onTap() {
        echoNavService?.toggleDetection()
    }

    fun onLongPress() {
        echoNavService?.switchMode()
    }

    /**
     * Reports the notification permission result.
     * On API 33+, if denied the foreground service notification cannot be shown
     * and Android may kill the service. The service speaks a warning to the user.
     */
    fun onNotificationPermissionResult(granted: Boolean) {
        echoNavService?.setNotificationPermissionGranted(granted)
            ?: run {
                // Service not bound yet — update local state so UI reflects it
                _uiState.value = _uiState.value.copy(hasNotificationPermission = granted)
            }
    }

    /** Retained for EchoNavImageAnalyzer compatibility. Not used in the live pipeline. */
    fun analyzeFrame(bitmap: Bitmap) {}
}
