# Engineering report (Vision), 26 Dec 2026

Coach module: see COACH.md.

## A. Summary
Vision module written. Its pure-Kotlin core is compiled and tested. The Android and MediaPipe code has **not been compiled or run**.

## B. Repository audit
No repository was provided, only the two PDFs and the mission text. So nothing existing was inspected or modified; this is a standalone module. Host AGP/Kotlin versions, existing integration points and conflicts with existing code are unknown.

## C. Files
- `vision/src/main/kotlin/.../PoseModels.kt`, `PoseVisionEngine.kt`: contract, unchanged
- `.../core/`: lifecycle and queue, validation, errors, latency statistics, JSON
- `.../android/`: MediaPipe backend, engine, config
- `vision/src/test`: core tests; `vision/src/androidTest`: integration, image harness, benchmark
- `tools/`: evaluator and its tests; `samples/`: synthetic fixtures; `fetch_model.sh`

## D, H. Architecture and integration
See README.md.

## E. Testing
| Suite | Status |
|---|---|
| `PoseEngineCoreTest`, 20 tests (Kotlin 2.5.0 compiler, JDK 21, JVM) | passed, 10 repeated runs; MediaPipe replaced by a fake |
| `tools/test_evaluate.py`, 5 tests | passed |
| `EngineIntegrationTest`, `ImageHarnessTest`, `BenchmarkTest` | written, **not compiled, not run** |
| Gradle build of the module | **not run** |

## F. Performance
No measurements. No FPS, latency, memory, thermal or battery figure exists yet. The >15 FPS gate is **unverified**.

Sprint 0: no comparison was made. `mediapipe_vision` exists (0.7.0, publisher google.dev, Apache-2.0, per pub.dev on 26 Dec 2026). No Flutter prototype was written. The project document gives that prototype to the Flutter developer, the mission text gives both to Role 01: lead to decide.

## G. Accuracy
None. No 50-image set exists. The pipeline is ready.

## I. Blockers
1. Google Maven, Maven Central, Gradle and MediaPipe model hosts are blocked in this environment; no Android SDK or phone.
2. `tasks-vision` is pinned to 0.10.29, a listed version; newer releases were not checked.
3. Model file not downloaded; its SHA-256 and licence (check the model card) are unverified.
4. No repository, no test images.

## Questions for the project lead (contract gaps, nothing changed)
1. `PoseFrameResult` has no image width/height. The guide's scoring step needs pixel coordinates, because angles from normalized x/y are distorted by aspect ratio. Coach must get the size from somewhere.
2. `CameraController` hands over `(Bitmap, rotationDegrees)`, but Vision expects an upright bitmap. Name who rotates, or it happens twice or not at all.
3. The camera listener carries no timestamp. Proposed: the caller of `process()` uses `SystemClock.uptimeMillis()`.
4. No way to tell Camera a bitmap is free for reuse.

## Traceability
| Requirement | Where | Evidence |
|---|---|---|
| 33 points or empty, nothing invented | LandmarkMapper | JVM tests |
| Timestamp preserved, stale rejected | PoseEngineCore | JVM tests |
| No unbounded queue | PoseEngineCore | JVM test |
| Lifecycle, no callback after close | PoseEngineCore | JVM tests |
| Error categories | VisionError | JVM tests (RESOURCE_UNAVAILABLE untested, NO_POSE_DETECTED not emitted) |
| MediaPipe, lite model, delegates | android/ | none yet |
| No mirroring | MediaPipePoseBackend | code review only |

## J. Status
**PARTIALLY COMPLETE.** Not ready to merge until the Gradle build and device tests pass.
