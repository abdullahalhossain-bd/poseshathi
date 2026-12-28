# PoseSathi `:vision` module (Role 01)

Rotation-corrected bitmap in, 33 MediaPipe pose landmarks out. On-device only.

## Add to the app
1. Copy `vision/` and `contract/` into the Android project, add `include(":contract", ":vision")` to `settings.gradle.kts`.
2. Run `./fetch_model.sh` (puts `pose_landmarker_lite.task` in assets, records its SHA-256 in `model.sha256`; commit both).
3. The host must provide the Android library and Kotlin plugins plus `org.jetbrains.kotlin.jvm` for `:contract` (Kotlin 2.x assumed).

```kotlin
val engine = MediaPipePoseVisionEngine(context) { error -> Log.w("Vision", "${error.code}: ${error.message}") }
engine.start { result -> /* worker thread; return quickly */ }
engine.process(uprightArgb8888Bitmap, SystemClock.uptimeMillis())
engine.close()
```

## Behaviour (for Camera and Coach developers)
| Case | What you get |
|---|---|
| Person found | 33 landmarks, input `timestampMs` |
| No person | empty list, input `timestampMs` |
| Inference failed, or output not 33 finite points | **no result**, `INFERENCE_FAILED` on the error listener |
| Frame replaced by a newer one while busy | nothing (counted in `stats.replaced`) |
| Timestamp not greater than the last accepted | `INVALID_INPUT` |
| Not ARGB_8888, recycled or empty bitmap | `INVALID_INPUT` |
| Not started or closed | `ENGINE_CLOSED` |

Because failures produce no result, Coach should treat a gap in results as "searching".

- Indices follow the MediaPipe 33-point convention. Raw output: no mirroring, no smoothing.
- `x`, `y`: normalized to image width and height, origin top-left, may leave 0..1. `z`: relative depth, hip midpoint as origin, smaller is closer.
- `visibility`: the model's estimate that the point is visible, 0..1 (0 if not reported). It is **not** accuracy. Coordinates of low-visibility points are model guesses; ignore them below your threshold.
- One person only.
- **Bitmap ownership:** do not modify or recycle a bitmap after passing it in. The engine neither copies nor recycles it, and there is no release callback, so do not pool buffers yet.
- Listeners must not block on a thread that may be calling `close()`.
- `NO_POSE_DETECTED` is defined but not emitted; the empty list is the signal.

## Design
`MediaPipePoseVisionEngine` (Android) → `PoseEngineCore` (pure Kotlin: one worker, one pending slot, lifecycle, errors) → `MediaPipePoseBackend`.
VIDEO running mode is used instead of the guide's LIVE_STREAM: the call is synchronous on our worker, so frame dropping, errors and timestamps stay under the engine's control. IMAGE mode is used for evaluation sets. CPU is the default delegate; GPU is opt-in with CPU fallback and should only become default if benchmarks on target phones favour it.

## Run on a phone
```sh
./gradlew :vision:testDebugUnitTest
./gradlew :vision:installDebugAndroidTest     # not connectedAndroidTest: it uninstalls and deletes the results
D=/sdcard/Android/data/com.posesathi.vision.test/files
adb shell mkdir -p $D/eval_images
adb push person.jpg $D/            # any full-body photo
adb push my_50_images/. $D/eval_images/
R=com.posesathi.vision.test/androidx.test.runner.AndroidJUnitRunner
adb shell am instrument -w -e class com.posesathi.vision.EngineIntegrationTest $R
adb shell am instrument -w -e class com.posesathi.vision.ImageHarnessTest $R
adb shell am instrument -w -e class com.posesathi.vision.BenchmarkTest -e minutes 10 -e delegate CPU $R
adb pull $D/results.json ; adb pull $D/benchmark_CPU.txt
python3 tools/evaluate.py results.json manifest.csv --truth truth.json -o report.md
```
A skipped test (missing photo) is not a pass. For battery and thermal figures run unplugged (adb over Wi-Fi).

## 50-image set
Suggested mix (tags may overlap): normal light 15, low light 8, backlight 8, near 8, far 8, partial body 10, challenging pose 10, plus at least 3 images with no person. Use your own photos or licensed ones, with consent. Format: `tools/manifest.example.csv`. For accuracy, hand-annotate at least shoulders, elbows, wrists, hips, knees and ankles in `truth.json`; rotated-only EXIF is handled, mirrored EXIF is not.

`samples/*.json` are **synthetic** fixtures for Coach tests, not model output.
