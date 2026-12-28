# PoseSathi (integrated project)

| Folder | Contents |
|---|---|
| `lib/` | Designed UI: home, pose picker, camera, review, before/after, library, settings |
| `native/contract, vision, camera, coach` | The role modules |
| `native/pipeline` | New: Android-free glue (result to UI state, light measure, sharpness ranking) |
| `native/app-glue` | New: `posesathi/engine` channel and `MainActivity` |
| `backend/` | Firestore rules, admin tool, Dart client (not yet wired into the app) |

Flow: CameraX frame → Vision → Coach (main thread) → EventChannel → Flutter; auto or manual burst of 3 → sharpest first → review → save to gallery.

## Build on GitHub (no local Android SDK needed)
Push this folder to a repository root. The `app` workflow builds a debug APK and uploads it as an artifact.

## Build locally
```sh
flutter create --platforms=android --org com.posesathi --project-name posesathi .
python3 tools/setup_android.py
./fetch_model.sh
flutter run
```
`android/` is generated and git-ignored; change `tools/setup_android.py` or `native/app-glue`, not `android/`.

## Status: never built as an app
Verified here: the Android-free Kotlin tests (`tools/test_jvm.sh`) and Python tests. **Not** compiled or run: Flutter code, all Android code, the Gradle wiring, the backend rules test. Expect to fix errors on the first build.

`vision` and `camera` apply no Kotlin Gradle plugin at all (not `org.jetbrains.kotlin.android`) because the Flutter templates this project has been checked against use AGP 9's built-in Kotlin support in `android/app`, and mixing that with an explicitly-versioned Kotlin plugin in a sibling module risks a compiler/stdlib version mismatch. `contract`, `coach`, `pipeline` are plain JVM modules (`org.jetbrains.kotlin.jvm`) with their own explicit plugin version (`2.0.21`) instead, since that plugin isn't registered anywhere else for them to inherit a version from. If a future Flutter template goes back to an explicit `org.jetbrains.kotlin.android` in `android/app/build.gradle.kts`, these choices should be revisited — this was decided from reading one generated project, not from a compiler run.

## Not done
- Rewarded ads
- Recorded voice (device TTS is used)
- Real pose art and tags (the 20 poses are still drafts: 7 arm shapes × 3 leg shapes,
  procedurally combined, not photographed/illustrated by a designer or photographer — see
  "On pose variety" below)
- Firebase wiring and Crashlytics, release signing and shrinker rules
- Composition beyond left/right centring (true rule-of-thirds or scene-aware standing
  position needs scene understanding this app doesn't have yet — V2, project doc section 16/20.1)

## Added since the line above was first written
- **Phone tilt** now has a real input: `app-glue/TiltSensor.kt` reads the accelerometer and
  feeds `FrameConditions.tiltDeg` every frame. Approximate; the axis mapping and
  `PhotoThresholds.maxTiltDeg` should be rechecked on a real device.
- **Eyes-closed check**: `vision/android/FaceBlinkChecker.kt` runs MediaPipe Face Landmarker
  (blendshapes `eyeBlinkLeft`/`eyeBlinkRight`) on each burst photo, not the live preview.
  `PoseEngineChannel.rank()` drops confidently-closed shots before ranking by sharpness, and
  retakes if all three shots are closed. Needs `face_landmarker.task`
  (`fetch_model.sh` now downloads it) — **this URL was not verified from this environment**
  (no network access here to `storage.googleapis.com`); confirm it resolves on first CI run.
- **Left/right centring**: `PhotoCoach` now also hints "একটু বামে/ডানে সরে দাঁড়ান" if the
  subject's nose sits far from the frame's horizontal middle (`PhotoThresholds.maxCenterOffset`).
  This is centring, not composition — it does not know what a good background looks like.

None of the additions above have been compiled or run on a device; they follow the existing
modules' patterns and the existing Kotlin unit tests still pass against the fixtures (nose
stays centred in test bodies, so the new hints never fire in those tests), but they need a
real build to confirm.

## Background awareness (edge-contrast, not scene understanding)
`pipeline/Pipeline.kt` now has `scanBackground()`, covering the two specific mistakes asked
for beyond centring:
- **Busy background** (`Hints.BUSY_BACKGROUND`): mean local contrast around the subject is
  high → suggests finding a plainer background. `PhotoThresholds.maxBackgroundClutter` is an
  untested guess, same as the other thresholds.
- **Head-merge** (`Hints.HEAD_MERGE`): a vertical edge (pole, door frame) runs through the
  column directly above the head → the classic "growing out of the head" mistake.

**True rule-of-thirds was deliberately not added.** The app's ghost overlay is drawn centred
on screen and the coach scores how well the user matches it — asking the subject to also
stand off-centre for rule-of-thirds would fight that same mechanic. Both checks above stay
within "background awareness", not "where exactly to stand"; real composition guidance would
need the app to understand the scene (what's good to have in frame, not just contrast), which
is scene understanding it doesn't have — still a V2 item (project doc section 16).

Six new JVM tests cover `scanBackground` (`pipeline/src/test/.../PipelineTest.kt`), including
one case (`verticalEdgeAboveHeadIsHeadMerge`) that caught a real gradient-direction bug in an
earlier draft of this function before it shipped — worth rereading if this logic is ever
changed again, since the wrong direction compiles fine but silently detects the wrong thing
(horizon lines instead of poles).

## On pose variety ("thousands of poses")
This project has 20 procedurally-combined pose drafts, not thousands, and that's a
deliberate limit, not an oversight: a large library of genuinely good poses is photography/
illustration content, not something that can be generated as code. Three real options:
1. Have the photographer/designer role (project doc, Role 6) shoot or illustrate real poses
   and add them as `PoseDefinition`s the same way `PoseDefinition.fromLandmarks` already
   builds one from a user's own uploaded photo.
2. Let users keep contributing their own uploaded poses to their private library (already
   built) — over time this grows the effective library per user.
3. Defer any public shared pose library to V2 (project doc section 16), with moderation,
   once there's real demand to justify it.

## Changes made while merging
- `capture` returns the running automatic burst, or acts as the manual shutter (`CoachSession.manualCapture` added).
- UI JSON has one extra field, `frameAspect`.
- New methods on the engine channel: `restart`, `save`; new channel `posesathi/permissions`.
- Camera module build file got Java 17 settings; vision `compileSdk` raised to 36.

Role notes are in `docs/`; their install steps are replaced by this file.
- `start` takes `poseId`; the coach scores the selected pose (mirrored on the front lens).
- Own-photo pose: method `extractPose(path)`; only limb angles and points are stored (app preferences).
- `start` also takes `limbs`, `strictness` (0..1) and `confidence`.
