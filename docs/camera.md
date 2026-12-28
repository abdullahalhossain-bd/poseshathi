# PoseSathi camera module: engineering report

## Status: BLOCKED
The project repository was not provided (only the documentation PDF), and no Android SDK or Google Maven access was available.
- **Verified:** 10 JVM tests for the pure Kotlin logic (orientation mapping, exposure clamp, burst sequencing and failures, frame statistics) pass.
- **Not verified:** every Android and Flutter file has **never been compiled or run**. A syntax-only scan found no syntax errors.

## Repository audit
Not possible. Existing Gradle versions, Activity, channels, camera code and Vision code are unknown. Check for duplicates before merging.

## Install
1. Copy `camera/` to `android/camera/`; add `include(":camera")` to `android/settings.gradle(.kts)`.
2. In `android/app`: `implementation(project(":camera"))`, `minSdk` at least 24.
3. Copy `flutter-bridge/CameraChannel.kt` into the app's Kotlin sources.
4. `MainActivity` must extend **`FlutterFragmentActivity`**. Plain `FlutterActivity` is not a `LifecycleOwner`, which CameraX requires.

```kotlin
class MainActivity : FlutterFragmentActivity() {
    private var cameraChannel: CameraChannel? = null
    override fun configureFlutterEngine(engine: FlutterEngine) {
        super.configureFlutterEngine(engine)
        val channel = CameraChannel(CameraXController(this), this)
        cameraChannel = channel
        engine.platformViewsController.registry
            .registerViewFactory("posesathi/camera_preview", channel.previewFactory)
        // In PoseEngineChannel's onMethodCall:
        //   if (!channel.handle(call, result)) { ...engine methods... }
    }
    override fun cleanUpFlutterEngine(engine: FlutterEngine) {
        cameraChannel?.dispose(); cameraChannel = null
        super.cleanUpFlutterEngine(engine)
    }
}
```
The app must request the `CAMERA` runtime permission before calling `start`; this module only checks it.

## Architecture
`CameraController` (contract, unchanged) ← `ExtendedCameraController` (additions) ← `CameraXController`.
Preview, ImageAnalysis (640x480 preferred, RGBA_8888, KEEP_ONLY_LATEST) and ImageCapture (max quality, JPEG 95, flash off) all prefer 4:3.
One analysis thread; camera control on the main thread; bursts are serialized and sequential.
It binds to the lifecycle, so CameraX pauses and resumes the camera with the app. No filters or enhancement are applied. Exposure defaults to 0.

## Flutter API (channel `posesathi/engine`)
Preview view type: `posesathi/camera_preview` (uses FIT_CENTER; overlays must allow for letterboxing).

| Method | Arguments | Returns |
|---|---|---|
| `start` | none | null once the camera is bound |
| `stop` | none | null |
| `capture` | `count` (1 to 10, default 3) | list of file paths |
| `camera.switch` | `lens`: `front` or `back` | null (request accepted) |
| `camera.setExposure` | `value`: int, device exposure index, clamped | null (request accepted) |
| `camera.focus` | `x`, `y`: 0 to 1 within the view | null (request accepted) |
| `camera.clearCaptures` | none | null |

Errors: `PERMISSION_DENIED`, `CAMERA_UNAVAILABLE`, `INIT_FAILED`, `NOT_READY`, `CAPTURE_FAILED` (details: `captured` paths and `requested`), `BAD_ARGUMENT`, `CAMERA_ERROR`.
Later failures (focus, exposure, lens switch) arrive on `statusListener`. The engine owner decides how to forward them; no EventChannel was added.

In the combined engine, `start` and `stop` must also start and stop Vision. Handle that in `PoseEngineChannel` around the call to `handle`.

## Vision handoff
- Upright, **unmirrored**, ARGB_8888 bitmap for both lenses. `rotationDegrees` is always **0** (rotation left to apply).
- The receiver owns each bitmap. The camera never reuses or recycles a delivered one.
- Called on the camera's analysis thread. If Vision queues work asynchronously, it must limit its own queue.
- The contract has no timestamp. Vision can use `SystemClock.uptimeMillis()` on receipt. The sensor timestamp is available through `metricsListener`.
- Each frame may allocate two bitmaps (convert, rotate). Measure memory churn on a low-end phone.

## Orientation and mirroring (expected CameraX behaviour, check on devices)
| Output | Rear | Front |
|---|---|---|
| Preview | normal | mirrored |
| Analysis bitmap | upright | upright, not mirrored |
| Saved JPEG | orientation in EXIF | not mirrored |

Viewers must respect EXIF orientation. `OrientationEventListener` keeps capture and analysis upright, even if the UI is locked to portrait.

## Decisions for the project lead
1. **`rotationDegrees` = 0:** the docs require a corrected bitmap and also pass degrees. Vision must not rotate again.
2. **Photo storage:** shots go to app-private cache, so rejected shots never reach the gallery. Section 15 says MediaStore; the workflow in 17.1 saves after review. Whoever builds "Save" must copy the chosen photo to MediaStore.
3. **Front photo mirroring:** decide whether saved selfies should look like the mirrored preview.
4. **`capture` return type:** Dart receives paths, not `content://` URIs.

## Tests
Run: `./gradlew :camera:testDebugUnitTest :camera:connectedDebugAndroidTest`

| Brief's test items | Coverage |
|---|---|
| 12, 14, 15 (exposure range, burst, capture failure) | logic passes on JVM |
| 1, 3, 6, 9, 14, 17, 19 | device tests written, **not run** |
| 4, 5 (lens) | switching is in a device test, not run; image correctness is manual |
| 2, 7, 8, 10, 11, 13, 16, 18, 20 | **no dedicated automated test yet** (7 has only the orientation mapping test) |

## Performance and devices
No measurements exist: no FPS, latency, memory, CPU or leak results.

| Tier | Device | Result |
|---|---|---|
| Low, lower-mid, mid, upper-mid, high | not available | not tested |

On each phone:
1. Run the device tests and read `adb logcat -s CameraBench` (start time, delivery FPS, estimated drops, conversion p50/p95, 3-shot time).
2. Run the app for 10 minutes; sample `adb shell dumpsys meminfo <package>` and `adb shell top` each minute. Use Android Studio's profiler or LeakCanary for leaks.
3. Measure preview FPS with Perfetto; FakeFrameConsumer measures only frame delivery.
4. Photograph printed text with both lenses in all four orientations; check preview, bitmap and JPEG against the table above.
5. Deny, then revoke permission; open another camera app; background and resume during a burst; recreate the Activity.
6. Check skin tone and exposure in bright, dim and backlit scenes.

## Next step
Share the repository (or at least `android/`, `pubspec.yaml` and any channel code) and build it where the Android SDK is available. Fix compile errors first, then run the device plan.

## Files (all new)
- `camera/build.gradle.kts`, `AndroidManifest.xml`: module setup (dependency versions beyond CameraX 1.7.0 are unchecked).
- `CameraController.kt`, `CameraXController.kt`, `FrameAnalyzer.kt`: contract and pipeline.
- `core/`: Android-free logic.
- `FakeFrameConsumer.kt`: independent harness.
- `flutter-bridge/CameraChannel.kt`: preview factory and method handling.
- `src/test`, `src/androidTest`: tests.
