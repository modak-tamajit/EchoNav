# EchoNav — Offline AI Navigation Companion for Blind Users

> *"Your ears are ahead of your eyes. EchoNav makes sure they stay that way."*

EchoNav is a fully offline Android app that uses real-time computer vision to detect nearby objects and communicate them via voice and haptic feedback — designed for blind and visually impaired users who need ambient situational awareness.

---

## 🚀 Quick Start

### 1. Prerequisites

| Tool | Version |
|------|---------|
| Android Studio | Hedgehog / Iguana / Meerkat (2023.1+) |
| JDK | 17+ |
| Android device | API 26+ (Android 8.0+) |
| `curl` or `wget` | Optional, only to refresh the bundled model |

### 2. Model asset

EchoNav now includes `app/src/main/assets/efficientdet_lite2.tflite`, so the app can build and run its detector fully offline after checkout. To refresh the bundled model manually:

```bash
cd EchoNav
chmod +x download_model.sh
./download_model.sh
```

The detector prefers `efficientdet_lite2.tflite` and falls back to a local Lite0 asset if one is present.

### 3. Open in Android Studio

```
File → Open → Select the EchoNav/ root folder
```

### 4. Sync & Build

```
File → Sync Project with Gradle Files
Run → Run 'app'  (or Shift+F10)
```

### 5. Grant Permissions

When prompted, allow **Camera** access. On Android 13+, also allow notifications so the foreground navigation service can stay active.

---

## 🎯 How to Use

| Gesture | Action |
|---------|--------|
| **Tap anywhere** | Start / Stop detection |
| **Double tap** | Cycle calibration: Standard → Compact → Conservative |
| **Long press** | Cycle modes: Navigate → Explore → Silent → Ultra Lite |

### Modes

| Mode | Behaviour |
|------|-----------|
| **Navigate** | Voice + haptic guidance for safe walking. |
| **Explore** | Adds object names for learning a space. |
| **Silent** | Haptic-only feedback for quiet places. |
| **Ultra Lite** | Lower resolution and slower cadence for battery saving. |

### Voice Examples

```
"Obstacle a few steps ahead, Path clear on your left."
"Obstacle approaching, 3 seconds, move right."
"Stop, obstacle closing fast."
"Path is clear."
```

### Haptic Patterns

| Pattern | Meaning |
|---------|---------|
| Three strong pulses | Danger — object very close |
| Escalating side pulse | Approaching obstacle on left or right |
| Two soft taps | Path clear |
| Single short buzz | General awareness |

---

## 🏗️ Architecture

```
com.echonav/
│
├── data/
│   ├── model/
│   │   ├── DetectedObject.kt       ← Domain data class (label, bbox, confidence, tracking)
│   │   ├── NavigationCalibration.kt← Offline calibration profile
│   │   ├── DetectionResult.kt      ← Inference output wrapper
│   │   └── AppMode.kt              ← Navigate / Explore / Silent / Ultra Lite enum
│   │
│   ├── local/
│   │   └── CalibrationStore.kt     ← Local-only SharedPreferences calibration
│   │
│   └── repository/
│       └── ObjectDetectorRepository.kt  ← TFLite inference engine
│
├── domain/
│   └── usecase/
│       ├── DirectionEngine.kt           ← safe-path zones and actions
│       ├── DistanceUseCase.kt           ← class-aware distance bands
│       ├── FeedbackFilterUseCase.kt     ← cooldown + change detection
│       ├── ObjectTracker.kt             ← offline motion + time-to-collision
│       ├── GuidanceEngine.kt            ← scene guidance and safe path language
│       ├── RiskAssessment.kt            ← distance + motion risk scoring
│       └── BuildAnnouncementUseCase.kt  ← legacy single-object sentence helper
│
├── services/
│   ├── SpeechService.kt            ← TextToSpeech wrapper
│   └── HapticService.kt            ← Vibrator wrapper
│
├── presentation/
│   ├── ui/
│   │   ├── MainActivity.kt         ← Entry point, permission handling
│   │   ├── EchoNavScreen.kt        ← Main Composable screen
│   │   ├── CameraPreviewView.kt    ← CameraX + Composable bridge
│   │   ├── EchoNavImageAnalyzer.kt ← retained reference analyzer
│   │   ├── PermissionScreen.kt     ← Camera permission prompt
│   │   └── theme/
│   │       └── EchoNavTheme.kt     ← Dark Material3 theme
│   │
│   └── viewmodel/
│       ├── EchoNavUiState.kt       ← Immutable UI state snapshot
│       └── EchoNavViewModel.kt     ← Central orchestrator
│
└── EchoNavApplication.kt           ← Application class
```

### Data flow

```
Camera frame
    ↓  (CameraX ImageAnalysis)
EchoNavService.processFrame()
    ↓  (Bitmap + rotation + throttle)
EchoNavService.runNavigationPipeline()
    ↓  (background coroutine)
ObjectDetectorRepository.detect()    ← TFLite inference (CPU)
    ↓  List<DetectedObject>
TemporalFilter + ObjectTracker
    ↓  stable objects + motion estimates
DistanceUseCase / DirectionEngine / RiskAssessment
    ↓  risk, safe path, time-to-collision
FeedbackFilterUseCase.shouldAnnounce()
    ↓  (cooldown gate)
GuidanceEngine.generateSceneGuidance()
    ↓  "Obstacle approaching, 3 seconds, move right."
SpeechService.speak()  +  HapticService
    ↓
User hears and feels the feedback
```

---

## 🧠 ML Model Details

**EfficientDet-Lite2** preferred, with local Lite0 fallback

| Property | Value |
|----------|-------|
| Size | ~7.2 MB |
| Input | 320 × 320 RGB |
| Inference (CPU 4-thread) | ~80–150ms |
| Classes | 80 (COCO) |
| Confidence threshold | 0.55 |

The model uses the **TFLite Task Vision** library's `ObjectDetector` — a high-level API that handles preprocessing, inference, and postprocessing internally. No manual tensor manipulation needed.

The app declares no internet permission. Inference, calibration, tracking, speech, and haptics run on the device.

---

## ⚡ Performance & Battery

| Optimization | Implementation |
|-------------|---------------|
| Drop slow frames | `STRATEGY_KEEP_ONLY_LATEST` in ImageAnalysis |
| Avoid feedback spam | cooldown per tracked object |
| React to motion | time-to-collision can break through cooldown |
| Minimal UI redraws | StateFlow only emits on meaningful change |
| OLED-friendly | Near-black background (#0A0A0A) |
| Single analysis thread | `Executors.newSingleThreadExecutor()` |

Expected battery impact: ~8–12% per hour on mid-range hardware with fresh-frame throttling enabled.

---

## 🛠️ Customisation

### Change detection confidence
In `ObjectDetectorRepository.kt`:
```kotlin
private const val MIN_CONFIDENCE = 0.55f  // Lower = more detections, more noise
```

### Change announcement cooldown
In `FeedbackFilterUseCase.kt`:
```kotlin
private const val COOLDOWN_MS = 4_000L    // Milliseconds between routine repeats
```

### Add more object labels to announce
In `ObjectDetectorRepository.kt`:
```kotlin
private val NAVIGATION_LABELS = setOf(
    "person", "chair", "door",   // existing
    "bicycle", "stairs"           // add any COCO label here
)
```

### Change distance thresholds
In `DistanceUseCase.kt`:
```kotlin
const val THRESHOLD_VERY_CLOSE = 0.25f   // bbox fills >25% of frame
const val THRESHOLD_ONE_STEP   = 0.12f   // bbox fills >12% of frame
const val THRESHOLD_FEW_STEPS  = 0.04f   // bbox fills >4% of frame
```

### Swap to a different TFLite model
1. Place the new `.tflite` file in `app/src/main/assets/`
2. Add it to `MODEL_CANDIDATES` in `ObjectDetectorRepository.kt`
3. Adjust `INPUT_SIZE` if the model uses a different resolution

---

## 🔒 Permissions

| Permission | Why |
|-----------|-----|
| `CAMERA` | Required for object detection |
| `VIBRATE` | Haptic feedback |
| `WAKE_LOCK` | Prevents screen sleep during navigation |

No internet permission is declared. The app is **100% offline**.

---

## 📱 Accessibility

- All interactive elements have `contentDescription` for TalkBack
- Full-screen tap target (no small buttons to find)
- Voice-led UX — user never needs to look at the screen
- TTS rate and pitch tuned for clarity without harshness
- Danger interrupts current speech immediately (`QUEUE_FLUSH`)

---

## 🔮 Future Phases

| Phase | Feature |
|-------|---------|
| v1.1 | Depth estimation using dual-camera or lidar |
| v1.2 | Scene description mode ("Describe my surroundings") |
| v1.3 | Landmark recognition (doors, elevator buttons) |
| v1.4 | Custom wake word ("Hey EchoNav, what's ahead?") |
| v1.5 | Bluetooth earpiece integration |

---

## 📄 License

MIT License. Free to use, modify, and distribute.

---

*Built with care for the community that navigates the world by sound.*
