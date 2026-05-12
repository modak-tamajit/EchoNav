package com.echonav.services

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.os.Binder
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.echonav.data.local.CalibrationStore
import com.echonav.data.model.AppMode
import com.echonav.data.model.NavigationCalibration
import com.echonav.data.repository.ObjectDetectorRepository
import com.echonav.domain.usecase.DirectionEngine
import com.echonav.domain.usecase.DistanceUseCase
import com.echonav.domain.usecase.FeedbackFilterUseCase
import com.echonav.domain.usecase.GuidanceEngine
import com.echonav.domain.usecase.NavigationGuidance
import com.echonav.domain.usecase.ObjectTracker
import com.echonav.domain.usecase.PriorityFilter
import com.echonav.domain.usecase.RiskAssessment
import com.echonav.domain.usecase.TemporalFilter
import com.echonav.presentation.ui.MainActivity
import com.echonav.presentation.viewmodel.EchoNavUiState
import com.echonav.utils.rotated
import com.echonav.utils.toArgbBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Foreground service that owns the camera, model inference, guidance, speech,
 * and haptic navigation pipeline.
 */
class EchoNavService : LifecycleService() {

    companion object {
        private const val TAG = "EchoNavService"
        private const val NOTIFICATION_ID = 101
        private const val CHANNEL_ID = "EchoNav_Service_Channel"

        private const val THROTTLE_NORMAL_MS = 300L
        private const val THROTTLE_LITE_MS = 500L
        private const val CRITICAL_REPEAT_MS = 1_200L
    }

    inner class LocalBinder : Binder() {
        fun getService(): EchoNavService = this@EchoNavService
    }

    private val binder = LocalBinder()

    private lateinit var speechService: SpeechService
    private lateinit var hapticService: HapticService
    private lateinit var repository: ObjectDetectorRepository
    private lateinit var calibrationStore: CalibrationStore

    private val distanceUseCase = DistanceUseCase()
    private val directionEngine = DirectionEngine()
    private val riskAssessment = RiskAssessment(distanceUseCase, directionEngine)
    private val guidanceEngine = GuidanceEngine(directionEngine, distanceUseCase, riskAssessment)
    private val temporalFilter = TemporalFilter()
    private val priorityFilter = PriorityFilter()
    private val feedbackFilter = FeedbackFilterUseCase()
    private val objectTracker = ObjectTracker(distanceUseCase)

    private val analysisExecutor = Executors.newSingleThreadExecutor()
    private var cameraProvider: ProcessCameraProvider? = null
    private var previewUseCase: Preview? = null

    @Volatile private var surfaceProvider: Preview.SurfaceProvider? = null
    @Volatile private var lastFrameTimestamp = 0L
    @Volatile private var lastGuidanceMessage = ""
    @Volatile private var lastCriticalTimestamp = 0L
    @Volatile private var calibration = NavigationCalibration.DEFAULT

    private val isProcessingFrame = AtomicBoolean(false)

    private val _uiState = MutableStateFlow(EchoNavUiState())
    val uiState: StateFlow<EchoNavUiState> = _uiState.asStateFlow()

    override fun onCreate() {
        super.onCreate()

        speechService = SpeechService(this)
        hapticService = HapticService(this)
        repository = ObjectDetectorRepository(this)
        calibrationStore = CalibrationStore(this)
        calibration = calibrationStore.load()
        _uiState.update { it.copy(calibrationProfile = calibration.profile.name) }

        createNotificationChannel()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                createNotification(),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
            )
        } else {
            startForeground(NOTIFICATION_ID, createNotification())
        }

        initializeServices()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        return START_STICKY
    }

    override fun onBind(intent: Intent): IBinder {
        super.onBind(intent)
        return binder
    }

    override fun onDestroy() {
        super.onDestroy()
        speechService.shutdown()
        repository.close()
        hapticService.cancel()
        cameraProvider?.unbindAll()
        analysisExecutor.shutdown()
    }

    private fun initializeServices() {
        lifecycleScope.launch(Dispatchers.IO) {
            val ttsReady = speechService.initialize()
            if (ttsReady) {
                speechService.speak("EchoNav loading. Please wait.")
            }

            val modelReady = repository.initialize()
            _uiState.update { it.copy(isModelReady = modelReady) }

            withContext(Dispatchers.Main) {
                if (_uiState.value.hasCameraPermission) startPreviewOnly()
            }

            when {
                ttsReady && modelReady -> speechService.speak(
                    "EchoNav ready. Tap anywhere to start navigation.",
                    interrupt = true
                )
                ttsReady -> speechService.speak(
                    "Model failed to load. Please check the app installation and restart.",
                    interrupt = true
                )
            }
        }
    }

    fun setCameraPermissionGranted(granted: Boolean) {
        _uiState.update { it.copy(hasCameraPermission = granted) }
        if (!granted) {
            if (_uiState.value.isDetecting) stopDetection()
            speechService.speak("Camera permission is required for navigation.", interrupt = true)
            return
        }

        if (_uiState.value.isModelReady && !_uiState.value.isDetecting) {
            startPreviewOnly()
        }
    }

    fun setNotificationPermissionGranted(granted: Boolean) {
        _uiState.update { it.copy(hasNotificationPermission = granted) }
        if (!granted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            speechService.speak(
                "Notification permission denied. The app may stop working in the background. " +
                    "Please grant notification permission in Settings."
            )
        }
    }

    fun setSurfaceProvider(provider: Preview.SurfaceProvider?) {
        surfaceProvider = provider
        if (provider != null) {
            previewUseCase?.setSurfaceProvider(provider)
            if (_uiState.value.isDetecting) {
                bindCamera()
            } else if (_uiState.value.hasCameraPermission && _uiState.value.isModelReady) {
                startPreviewOnly()
            }
        }
    }

    fun toggleDetection() {
        val state = _uiState.value
        if (!state.isModelReady || !state.hasCameraPermission) {
            speechService.speak("Not ready yet. Please wait.", interrupt = true)
            return
        }

        if (state.isDetecting) stopDetection() else startDetection()
    }

    fun switchMode() {
        val nextMode = _uiState.value.currentMode.next()
        _uiState.update { it.copy(currentMode = nextMode) }
        resetFilters()
        speechService.speak(nextMode.announcement(), interrupt = true)
        hapticService.awareness()

        if (_uiState.value.isDetecting) bindCamera()
    }

    fun cycleCalibration() {
        calibration = calibrationStore.cycleProfile()
        resetFilters()
        _uiState.update { it.copy(calibrationProfile = calibration.profile.name) }
        speechService.speak(calibration.announcement, interrupt = true)
        hapticService.awareness()
    }

    private fun startDetection() {
        resetFilters()
        lastFrameTimestamp = 0L
        lastGuidanceMessage = ""
        lastCriticalTimestamp = 0L
        _uiState.update { it.copy(isDetecting = true, detectedObjects = emptyList()) }
        speechService.speak("Navigation started. Walk safely.")
        bindCamera()
    }

    private fun stopDetection() {
        _uiState.update { it.copy(isDetecting = false, detectedObjects = emptyList()) }
        resetFilters()
        speechService.stop()
        hapticService.cancel()
        cameraProvider?.unbindAll()
        startPreviewOnly()
        speechService.speak("Navigation paused.")
    }

    private fun resetFilters() {
        feedbackFilter.reset()
        temporalFilter.reset()
        objectTracker.reset()
        lastCriticalTimestamp = 0L
    }

    private fun startPreviewOnly() {
        if (!_uiState.value.hasCameraPermission) return

        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            try {
                cameraProvider = future.get()
                val preview = Preview.Builder().build()
                surfaceProvider?.let { preview.setSurfaceProvider(it) }
                previewUseCase = preview
                cameraProvider?.unbindAll()
                cameraProvider?.bindToLifecycle(
                    this,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview
                )
            } catch (e: Exception) {
                Log.e(TAG, "Preview-only bind failed: ${e.message}")
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun bindCamera() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            try {
                cameraProvider = future.get()

                val resolution = if (_uiState.value.currentMode == AppMode.ULTRA_LITE) {
                    android.util.Size(320, 240)
                } else {
                    android.util.Size(640, 480)
                }

                val preview = Preview.Builder().build()
                surfaceProvider?.let { preview.setSurfaceProvider(it) }
                previewUseCase = preview

                val imageAnalysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                    .setResolutionSelector(
                        ResolutionSelector.Builder()
                            .setResolutionStrategy(
                                ResolutionStrategy(
                                    resolution,
                                    ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                                )
                            )
                            .build()
                    )
                    .build()
                    .also { analysis ->
                        analysis.setAnalyzer(analysisExecutor) { image ->
                            processFrame(image)
                        }
                    }

                cameraProvider?.unbindAll()
                cameraProvider?.bindToLifecycle(
                    this,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    imageAnalysis
                )

                Log.i(TAG, "Camera bound for detection")
            } catch (e: Exception) {
                Log.e(TAG, "Camera bind failed: ${e.message}")
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun processFrame(image: androidx.camera.core.ImageProxy) {
        var acquiredFrameSlot = false
        var bitmap: Bitmap? = null

        try {
            val now = System.currentTimeMillis()
            val throttle = if (_uiState.value.currentMode == AppMode.ULTRA_LITE) {
                THROTTLE_LITE_MS
            } else {
                THROTTLE_NORMAL_MS
            }

            if (now - lastFrameTimestamp < throttle) return
            lastFrameTimestamp = now

            if (!isProcessingFrame.compareAndSet(false, true)) return
            acquiredFrameSlot = true

            bitmap = image
                .toArgbBitmap()
                .rotated(image.imageInfo.rotationDegrees.toFloat())

            val frameBitmap = checkNotNull(bitmap)
            bitmap = null

            lifecycleScope.launch(Dispatchers.Default) {
                try {
                    runNavigationPipeline(frameBitmap)
                } finally {
                    frameBitmap.recycle()
                    isProcessingFrame.set(false)
                }
            }
        } catch (e: Exception) {
            bitmap?.recycle()
            if (acquiredFrameSlot) isProcessingFrame.set(false)
            Log.w(TAG, "Frame error: ${e.message}")
        } finally {
            image.close()
        }
    }

    private suspend fun runNavigationPipeline(bitmap: Bitmap) {
        val state = _uiState.value
        if (!state.isDetecting || !state.isModelReady) return

        val calibrationSnapshot = calibration
        val result = repository.detect(bitmap)
        val confirmed = temporalFilter.filter(result.objects)
        val tracked = objectTracker.track(
            detections = confirmed,
            timestampMs = System.currentTimeMillis(),
            calibration = calibrationSnapshot
        )
        val prioritized = priorityFilter.filter(tracked)
        val guidance = guidanceEngine.generateSceneGuidance(
            obstacles = prioritized,
            mode = state.currentMode,
            calibration = calibrationSnapshot,
            sceneObjects = tracked
        )

        withContext(Dispatchers.Main) {
            _uiState.update {
                it.copy(
                    detectedObjects = prioritized,
                    inferenceTimeMs = result.inferenceTimeMs,
                    lastAnnouncement = guidance.message
                )
            }
        }

        when (state.currentMode) {
            AppMode.NAVIGATE -> handleNavigateMode(guidance, prioritized, calibrationSnapshot)
            AppMode.EXPLORE -> handleNavigateMode(guidance, prioritized, calibrationSnapshot)
            AppMode.SILENT -> handleSilentMode(guidance, prioritized, calibrationSnapshot)
            AppMode.ULTRA_LITE -> handleUltraLiteMode(guidance, prioritized, calibrationSnapshot)
        }
    }

    private fun handleNavigateMode(
        guidance: NavigationGuidance,
        obstacles: List<com.echonav.data.model.DetectedObject>,
        calibration: NavigationCalibration
    ) {
        if (guidance.isCritical) {
            val now = System.currentTimeMillis()
            val shouldRepeat = guidance.message != lastGuidanceMessage ||
                now - lastCriticalTimestamp >= CRITICAL_REPEAT_MS

            if (shouldRepeat) {
                speechService.speak(guidance.message, interrupt = true)
                lastGuidanceMessage = guidance.message
                lastCriticalTimestamp = now
                hapticService.stop()
            }
            return
        }

        if (guidance.riskLevel == RiskAssessment.RiskLevel.SAFE) {
            hapticService.cancel()
        }

        val topObstacle = obstacles.firstOrNull()
        if (topObstacle == null) {
            val clearObj = com.echonav.data.model.DetectedObject(
                "path_clear",
                1f,
                android.graphics.RectF(0.33f, 0.33f, 0.67f, 0.67f)
            )
            if (feedbackFilter.shouldAnnounce(clearObj, "far ahead")) {
                speechService.speak(guidance.message)
                lastGuidanceMessage = guidance.message
                hapticService.pathClear()
            }
            return
        }

        val distance = distanceUseCase.execute(topObstacle, calibration)
        if (!feedbackFilter.shouldAnnounce(topObstacle, distance)) return
        if (guidance.message == lastGuidanceMessage) return

        speechService.speak(guidance.message)
        lastGuidanceMessage = guidance.message

        when (guidance.riskLevel) {
            RiskAssessment.RiskLevel.WARNING -> {
                val zone = directionEngine.getZone(topObstacle, calibration)
                if (topObstacle.isApproaching) hapticService.approaching(zone)
                else hapticService.directional(zone)
            }
            RiskAssessment.RiskLevel.SAFE ->
                hapticService.cancel()
            RiskAssessment.RiskLevel.CRITICAL -> Unit
        }
    }

    private fun handleSilentMode(
        guidance: NavigationGuidance,
        obstacles: List<com.echonav.data.model.DetectedObject>,
        calibration: NavigationCalibration
    ) {
        val topObstacle = obstacles.firstOrNull()
        if (topObstacle == null) {
            hapticService.cancel()
            return
        }

        val zone = directionEngine.getZone(topObstacle, calibration)
        when (guidance.riskLevel) {
            RiskAssessment.RiskLevel.CRITICAL -> hapticService.stop()
            RiskAssessment.RiskLevel.WARNING ->
                if (topObstacle.isApproaching) hapticService.approaching(zone) else hapticService.directional(zone)
            RiskAssessment.RiskLevel.SAFE -> hapticService.cancel()
        }
    }

    private fun handleUltraLiteMode(
        guidance: NavigationGuidance,
        obstacles: List<com.echonav.data.model.DetectedObject>,
        calibration: NavigationCalibration
    ) {
        when (guidance.riskLevel) {
            RiskAssessment.RiskLevel.CRITICAL -> {
                val now = System.currentTimeMillis()
                if (guidance.message != lastGuidanceMessage ||
                    now - lastCriticalTimestamp >= CRITICAL_REPEAT_MS
                ) {
                    speechService.speak(guidance.message, interrupt = true)
                    lastGuidanceMessage = guidance.message
                    lastCriticalTimestamp = now
                    hapticService.stop()
                }
            }
            RiskAssessment.RiskLevel.WARNING -> {
                obstacles.firstOrNull()?.let {
                    val zone = directionEngine.getZone(it, calibration)
                    if (it.isApproaching) hapticService.approaching(zone) else hapticService.directional(zone)
                }
            }
            RiskAssessment.RiskLevel.SAFE -> hapticService.cancel()
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "EchoNav Navigation",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Keeps EchoNav active during navigation."
            }
            getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
        }
    }

    private fun createNotification(): Notification {
        val intent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("EchoNav Navigation Active")
            .setContentText("Guiding you safely.")
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .build()
    }
}
