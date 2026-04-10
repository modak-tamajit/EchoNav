package com.echonav.services

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Binder
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.echonav.data.model.AppMode
import com.echonav.data.repository.ObjectDetectorRepository
import com.echonav.domain.usecase.DirectionEngine
import com.echonav.domain.usecase.DistanceUseCase
import com.echonav.domain.usecase.FeedbackFilterUseCase
import com.echonav.domain.usecase.GuidanceEngine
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

/**
 * EchoNavService — the core foreground service running the NAVIGATION pipeline.
 *
 * DESIGN PHILOSOPHY:
 *   ❌ Do NOT speak raw object labels
 *   ✅ Speak ACTIONS: "Stop", "Move right", "Path clear"
 *   ✅ Prioritize SAFETY over accuracy
 *   ✅ Work completely OFFLINE
 *
 * SYSTEM FLOW:
 *   Camera (640×480)
 *     ↓ [throttle: 300ms NAVIGATE, 500ms ULTRA_LITE]
 *   ImageProxy → Bitmap
 *     ↓ [Dispatchers.Default]
 *   EfficientDet Lite0 (TFLite, 320×320, INT8)
 *     ↓
 *   Temporal Filter (4 frames, 3 required hits)
 *     ↓
 *   Priority Filter (top 2 obstacles)
 *     ↓
 *   Risk Assessment (CRITICAL / WARNING / SAFE)
 *     ↓
 *   Direction Engine (zone + action + safePath)
 *     ↓
 *   Guidance Engine (scene → single spoken instruction)
 *     ↓
 *   Feedback Filter (4s cooldown, change detection)
 *     ↓
 *   TTS + Directional Haptics
 *     ↓
 *   UI Update (Main Thread)
 */
class EchoNavService : LifecycleService() {

    companion object {
        private const val TAG = "EchoNavService"
        private const val NOTIFICATION_ID = 101
        private const val CHANNEL_ID = "EchoNav_Service_Channel"

        /** Frame throttle for NAVIGATE/EXPLORE modes (~3 FPS) */
        private const val THROTTLE_NORMAL_MS = 300L
        /** Frame throttle for ULTRA_LITE mode (~2 FPS) */
        private const val THROTTLE_LITE_MS = 500L
    }

    // Binder for ViewModel
    inner class LocalBinder : Binder() {
        fun getService(): EchoNavService = this@EchoNavService
    }
    private val binder = LocalBinder()

    // ── Services ───────────────────────────────────────────────────────────
    private lateinit var speechService: SpeechService
    private lateinit var hapticService: HapticService
    private lateinit var repository: ObjectDetectorRepository

    // ── Navigation Pipeline Modules ────────────────────────────────────────
    private val distanceUseCase  = DistanceUseCase()
    private val directionEngine  = DirectionEngine()
    private val riskAssessment   = RiskAssessment(distanceUseCase, directionEngine)
    private val guidanceEngine   = GuidanceEngine(directionEngine, distanceUseCase, riskAssessment)
    private val temporalFilter   = TemporalFilter()
    private val priorityFilter   = PriorityFilter()
    private val feedbackFilter   = FeedbackFilterUseCase()

    // ── CameraX ────────────────────────────────────────────────────────────
    private val analysisExecutor = Executors.newSingleThreadExecutor()
    private var cameraProvider: ProcessCameraProvider? = null
    private var previewUseCase: Preview? = null

    /** Exposed so CameraPreviewView can attach its SurfaceProvider without a separate bind */
    @Volatile var surfaceProvider: Preview.SurfaceProvider? = null
        set(value) {
            field = value
            previewUseCase?.setSurfaceProvider(value)
        }

    // ── Frame Throttling ───────────────────────────────────────────────────
    @Volatile private var lastFrameTimestamp = 0L

    // ── Track last guidance to prevent duplicate speech ────────────────────
    @Volatile private var lastGuidanceMessage = ""

    // ── UI State ─────────────────────────────────────────────────────────
    private val _uiState = MutableStateFlow(EchoNavUiState())
    val uiState: StateFlow<EchoNavUiState> = _uiState.asStateFlow()

    override fun onCreate() {
        super.onCreate()
        speechService = SpeechService(this)
        hapticService = HapticService(this)
        repository = ObjectDetectorRepository(this)

        createNotificationChannel()
        startForeground(NOTIFICATION_ID, createNotification())

        initializeServices()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent): IBinder {
        super.onBind(intent)
        return binder
    }

    private fun initializeServices() {
        lifecycleScope.launch(Dispatchers.IO) {
            // Initialize TTS first so we can speak immediately
            val ttsReady = speechService.initialize()

            // Tell the user something is happening right away —
            // don't make them sit in silence while the model loads
            if (ttsReady) {
                speechService.speak("EchoNav loading. Please wait.", interrupt = false)
            }

            val modelReady = repository.initialize()
            _uiState.update { it.copy(isModelReady = modelReady) }

            // Start preview-only camera binding so the viewfinder is live from the start
            withContext(Dispatchers.Main) {
                startPreviewOnly()
            }

            when {
                ttsReady && modelReady -> speechService.speak(
                    "EchoNav ready. Tap anywhere to start navigation.",
                    interrupt = true
                )
                ttsReady && !modelReady -> speechService.speak(
                    "Model failed to load. Please check the app installation and restart.",
                    interrupt = true
                )
                // TTS itself failed — nothing we can do audibly; the UI will show the error state
            }
        }
    }

    /** Binds only the Preview use case so the viewfinder shows before detection starts. */
    private fun startPreviewOnly() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            try {
                cameraProvider = future.get()
                val preview = Preview.Builder().build().also {
                    it.setSurfaceProvider(surfaceProvider)
                }
                previewUseCase = preview
                cameraProvider?.unbindAll()
                cameraProvider?.bindToLifecycle(
                    this, CameraSelector.DEFAULT_BACK_CAMERA, preview
                )
            } catch (e: Exception) {
                Log.e(TAG, "Preview-only bind failed: ${e.message}")
            }
        }, ContextCompat.getMainExecutor(this))
    }

    fun setCameraPermissionGranted(granted: Boolean) {
        _uiState.update { it.copy(hasCameraPermission = granted) }
        if (!granted) {
            speechService.speak("Camera permission is required for navigation.", interrupt = true)
        }
    }

    /**
     * Called when the notification permission result is known.
     * On API 33+, if denied the OS may kill this foreground service since it cannot
     * post the required notification. We warn the user audibly so they know to fix it.
     */
    fun setNotificationPermissionGranted(granted: Boolean) {
        _uiState.update { it.copy(hasNotificationPermission = granted) }
        if (!granted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            speechService.speak(
                "Notification permission denied. The app may stop working in the background. " +
                "Please grant notification permission in Settings.",
                interrupt = false
            )
        }
    }

    fun toggleDetection() {
        val current = _uiState.value
        if (!current.isModelReady || !current.hasCameraPermission) {
            speechService.speak("Not ready yet. Please wait.", interrupt = true)
            return
        }

        if (current.isDetecting) {
            stopDetection()
        } else {
            startDetection()
        }
    }

    fun switchMode() {
        val nextMode = _uiState.value.currentMode.next()
        _uiState.update { it.copy(currentMode = nextMode) }
        resetFilters()
        speechService.speak(nextMode.announcement(), interrupt = true)
        hapticService.awareness()
    }

    private fun startDetection() {
        resetFilters()
        lastFrameTimestamp = 0L
        lastGuidanceMessage = ""
        _uiState.update { it.copy(isDetecting = true, detectedObjects = emptyList()) }
        speechService.speak("Navigation started. Walk safely.", interrupt = false)
        startCameraAnalysis()
    }

    private fun stopDetection() {
        _uiState.update { it.copy(isDetecting = false, detectedObjects = emptyList()) }
        resetFilters()
        speechService.stop()
        hapticService.cancel()
        // Unbind everything and re-bind only the preview so the viewfinder stays live
        val provider = cameraProvider
        val preview = previewUseCase
        if (provider != null && preview != null) {
            try {
                provider.unbindAll()
                provider.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, preview)
            } catch (e: Exception) {
                Log.w(TAG, "Re-bind preview after stop failed: ${e.message}")
            }
        }
        speechService.speak("Navigation paused.", interrupt = false)
    }

    private fun resetFilters() {
        feedbackFilter.reset()
        temporalFilter.reset()
    }

    // ── Camera Pipeline ────────────────────────────────────────────────────

    private fun startCameraAnalysis() {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(this)
        cameraProviderFuture.addListener({
            cameraProvider = cameraProviderFuture.get()

            val resolution = if (_uiState.value.currentMode == AppMode.ULTRA_LITE) {
                android.util.Size(320, 240)
            } else {
                android.util.Size(640, 480)
            }

            // ── Preview use case ───────────────────────────────────
            // Built here so Service owns it; CameraPreviewView attaches via surfaceProvider
            val preview = Preview.Builder().build().also { p ->
                p.setSurfaceProvider(surfaceProvider)
            }
            previewUseCase = preview

            // ── ImageAnalysis use case ────────────────────────────
            val imageAnalysis = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                .setTargetResolution(resolution)
                .build()
                .also {
                    it.setAnalyzer(analysisExecutor) { image ->
                        try {
                            val now = System.currentTimeMillis()
                            val throttle = if (_uiState.value.currentMode == AppMode.ULTRA_LITE) {
                                THROTTLE_LITE_MS
                            } else {
                                THROTTLE_NORMAL_MS
                            }

                            if (now - lastFrameTimestamp < throttle) {
                                return@setAnalyzer // finally{} will close the image
                            }
                            lastFrameTimestamp = now

                            val bitmap = with(image) {
                                toArgbBitmap().rotated(imageInfo.rotationDegrees.toFloat())
                            }

                            lifecycleScope.launch(Dispatchers.Default) {
                                runNavigationPipeline(bitmap)
                            }
                        } catch (e: Exception) {
                            Log.w(TAG, "Analysis error: ${e.message}")
                        } finally {
                            image.close()
                        }
                    }
                }

            try {
                // Bind both use cases in one call — prevents double-bind race with CameraPreviewView
                cameraProvider?.unbindAll()
                cameraProvider?.bindToLifecycle(
                    this,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    imageAnalysis
                )
            } catch (e: Exception) {
                Log.e(TAG, "Camera bind failed: ${e.message}")
            }
        }, ContextCompat.getMainExecutor(this))
    }

    // ── FULL NAVIGATION PIPELINE ───────────────────────────────────────────

    /**
     * The complete navigation pipeline. Runs entirely on background threads.
     * Only UI updates and TTS calls touch the main thread.
     *
     * Flow:
     *   detect → temporal filter → priority filter → risk assess →
     *   direction + path → guidance → feedback filter → TTS + haptics → UI
     */
    private suspend fun runNavigationPipeline(bitmap: Bitmap) {
        val state = _uiState.value
        if (!state.isDetecting || !state.isModelReady) return

        // ── 1. INFERENCE (Background) ──────────────────────────────────────
        val result = withContext(Dispatchers.Default) {
            repository.detect(bitmap)
        }

        // ── 2. TEMPORAL FILTER ─────────────────────────────────────────────
        val confirmed = temporalFilter.filter(result.objects)

        // ── 3. PRIORITY FILTER ─────────────────────────────────────────────
        val prioritized = priorityFilter.filter(confirmed)

        // ── 4. SCENE GUIDANCE (Risk + Direction + Path + Action) ───────────
        val guidance = guidanceEngine.generateSceneGuidance(prioritized, state.currentMode)

        // ── 5. UI UPDATE ───────────────────────────────────────────────────
        _uiState.update {
            it.copy(
                detectedObjects = prioritized,
                inferenceTimeMs = result.inferenceTimeMs,
                lastAnnouncement = guidance.message
            )
        }

        // ── 6. FEEDBACK + TTS + HAPTICS (Mode-dependent) ──────────────────
        when (state.currentMode) {
            AppMode.NAVIGATE -> handleNavigateMode(guidance, prioritized)
            AppMode.EXPLORE  -> handleExploreMode(guidance, prioritized)
            AppMode.SILENT   -> handleSilentMode(guidance, prioritized)
            AppMode.ULTRA_LITE -> handleUltraLiteMode(guidance, prioritized)
        }
    }

    /**
     * NAVIGATE mode: Full voice + haptic guidance.
     * Speaks action-first instructions. No raw labels.
     */
    private fun handleNavigateMode(
        guidance: com.echonav.domain.usecase.NavigationGuidance,
        obstacles: List<com.echonav.data.model.DetectedObject>
    ) {
        // Deduplicate: don't repeat the exact same message
        if (guidance.message == lastGuidanceMessage && !guidance.isCritical) return

        // For non-critical messages, apply cooldown using message-level deduplication
        // We use a synthetic object keyed by the guidance message, not by obstacle label,
        // so "Path is clear" doesn't get suppressed by the obstacle cooldown.
        if (!guidance.isCritical) {
            val distanceForFilter = when (guidance.riskLevel) {
                RiskAssessment.RiskLevel.SAFE    -> "safe"
                RiskAssessment.RiskLevel.WARNING -> "warning"
                RiskAssessment.RiskLevel.CRITICAL -> "critical"
            }
            // Use the top obstacle if present, otherwise a dummy — but key by guidance message
            val refObj = obstacles.firstOrNull()
            if (refObj != null) {
                if (!feedbackFilter.shouldAnnounce(refObj, distanceForFilter)) return
            } else {
                // No obstacles = path clear; only say it once per cooldown cycle
                if (guidance.message == lastGuidanceMessage) return
            }
        }

        // Speak the guidance
        speechService.speak(guidance.message, interrupt = guidance.isCritical)
        lastGuidanceMessage = guidance.message

        // Directional haptics
        if (obstacles.isNotEmpty()) {
            val topObstacle = obstacles.first()
            val zone = directionEngine.getZone(topObstacle)

            when (guidance.riskLevel) {
                RiskAssessment.RiskLevel.CRITICAL -> hapticService.stop()
                RiskAssessment.RiskLevel.WARNING  -> hapticService.directional(zone)
                RiskAssessment.RiskLevel.SAFE     -> { /* No haptic for safe */ }
            }
        }
    }

    /**
     * EXPLORE mode: Voice guidance WITH optional object names.
     * Same as NAVIGATE but with more detail.
     */
    private fun handleExploreMode(
        guidance: com.echonav.domain.usecase.NavigationGuidance,
        obstacles: List<com.echonav.data.model.DetectedObject>
    ) {
        // Explore mode uses the same logic as Navigate
        // but GuidanceEngine already appends labels in EXPLORE mode
        handleNavigateMode(guidance, obstacles)
    }

    /**
     * SILENT mode: Haptic-only feedback. No TTS.
     * Critical obstacles still get directional vibration.
     */
    private fun handleSilentMode(
        guidance: com.echonav.domain.usecase.NavigationGuidance,
        obstacles: List<com.echonav.data.model.DetectedObject>
    ) {
        if (obstacles.isEmpty()) return

        val topObstacle = obstacles.first()
        val zone = directionEngine.getZone(topObstacle)

        when (guidance.riskLevel) {
            RiskAssessment.RiskLevel.CRITICAL -> hapticService.stop()
            RiskAssessment.RiskLevel.WARNING  -> hapticService.directional(zone)
            RiskAssessment.RiskLevel.SAFE     -> { /* Silence */ }
        }
    }

    /**
     * ULTRA_LITE mode: Minimal speech, only critical warnings.
     * Battery-optimized with lower FPS and reduced TTS output.
     */
    private fun handleUltraLiteMode(
        guidance: com.echonav.domain.usecase.NavigationGuidance,
        obstacles: List<com.echonav.data.model.DetectedObject>
    ) {
        // Only speak for CRITICAL situations
        if (guidance.riskLevel == RiskAssessment.RiskLevel.CRITICAL) {
            if (guidance.message != lastGuidanceMessage) {
                speechService.speak(guidance.message, interrupt = true)
                lastGuidanceMessage = guidance.message
                hapticService.stop()
            }
        } else if (guidance.riskLevel == RiskAssessment.RiskLevel.WARNING && obstacles.isNotEmpty()) {
            // Warning: haptic only, no speech
            val zone = directionEngine.getZone(obstacles.first())
            hapticService.directional(zone)
        }
    }

    // ── Notification ───────────────────────────────────────────────────────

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
            this, 0, intent, PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("EchoNav Navigation Active")
            .setContentText("Guiding you safely.")
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .build()
    }

    override fun onDestroy() {
        super.onDestroy()
        speechService.shutdown()
        repository.close()
        hapticService.cancel()
        analysisExecutor.shutdown()
    }
}
