# EchoNav

An offline Android app that helps blind and visually impaired users stay aware of
nearby objects. EchoNav runs on-device object detection on the camera feed and
communicates what it sees through speech and haptic patterns — no account, no
network connection, and no internet permission.

## How it works

1. CameraX streams camera frames to an on-device TensorFlow Lite detector
   (EfficientDet-Lite2, bundled in `app/src/main/assets/`).
2. Detections are filtered and interpreted by direction (left / ahead / right),
   approximate distance (from bounding-box size), priority, and movement over time.
3. A foreground service speaks announcements with Android text-to-speech and
   vibrates directional / danger haptic patterns, so guidance continues with the
   screen off.

## Features

- Real-time object detection, fully on-device (TensorFlow Lite Task Vision)
- Voice announcements via Android `TextToSpeech`
- Directional and danger haptic feedback (`Vibrator` / `VibrationEffect`)
- Direction, distance, risk, and object-tracking logic in testable use-case classes
- Foreground service so navigation keeps running in the background
- Calibration profiles and multiple announcement modes
- Jetpack Compose UI with a permission flow for camera and notifications
- No `INTERNET` permission in the manifest — inference, speech, and haptics are local

## Tech stack

- Kotlin, Jetpack Compose (Material 3)
- CameraX (`ImageAnalysis`, keep-only-latest frame strategy)
- TensorFlow Lite + Task Vision, EfficientDet-Lite2 model
- Coroutines / StateFlow, Android foreground service
- minSdk 28, targetSdk 35, Java/Kotlin 17

## Build and run

Prerequisites: Android Studio (2023.1 or newer) and an Android device or emulator
running API 28+ with a camera. A physical device is recommended for camera and
haptics.

1. Clone the repository and open it in Android Studio.
2. Let Gradle sync, then run the `app` configuration on your device.
3. Grant camera permission (and notifications on Android 13+) when prompted.

The detection model is already bundled at
`app/src/main/assets/efficientdet_lite2.tflite`. To refresh it, run
`./download_model.sh` — note that this also rewrites `coco_labels.txt` with the
full COCO label list, which changes which objects get announced.


## Tests

- Unit tests (Robolectric/JUnit) cover direction, distance, filtering, risk, and
  announcement logic: `app/src/test/java/com/echonav/EchoNavUseCaseTest.kt`
- An instrumented test verifies the TFLite model loads and runs inference:
  `app/src/androidTest/java/com/echonav/ModelVerificationTest.kt`

```sh
./gradlew test
./gradlew connectedAndroidTest   # needs a device/emulator
```

## Permissions

| Permission | Why |
|---|---|
| `CAMERA` | Object detection |
| `VIBRATE` | Haptic guidance |
| `FOREGROUND_SERVICE` (+ camera type) | Keep navigation running |
| `POST_NOTIFICATIONS` | Foreground-service notification (Android 13+) |
| `WAKE_LOCK` | Keep the service active while navigating |

## Limitations

- Distance is estimated from bounding-box size, not depth sensing — treat
  announcements as awareness cues, not a replacement for a cane or guide dog.
- Detection quality depends on lighting, camera, and the bundled model.


## License

MIT — see [LICENSE](LICENSE).
