# PoseSathi implementation roadmap

This document is the acceptance plan for the full offline-first product work. It is not a claim that every item below is already implemented.

## Product rules

1. Camera frames, reference photos, pose landmarks, scores and saved photos stay on the device. No photo/video upload is required for the core experience.
2. The app works without an internet connection after installation. Network access is used only when the user explicitly chooses to download or update an optional model, or to use a separately consented online feature.
3. Before any model download, show its purpose, exact size, version, required free storage and whether it is recommended for the current device. Ask permission first; let the user choose Wi-Fi only or allow mobile data.
4. Verify downloads using a trusted manifest and SHA-256 (and a signed manifest where the distribution service supports signing). Download to a temporary file, verify, then atomically activate. Keep the previous working model if an update fails.
5. Never label heuristic/rule-based output as AI. The UI must identify whether a result came from an on-device ML model, deterministic rules, or a combination.
6. Keep the existing module direction: Flutter presentation -> app/native glue -> camera/vision/coach/pipeline. Do not move camera or scoring business logic into widgets.

## Existing baseline

- MediaPipe pose landmarks drive reference-pose matching and live alignment.
- The current coach includes deterministic light, tilt, centring and background heuristics.
- The current photo score is a heuristic using sharpness, eyes, smile, luminance/backlight and background observations.
- The current camera channel already supports zoom, flash, exposure compensation and tap-to-focus at native level; some controls were not exposed in Flutter.
- Existing burst capture ranks shots and the app has a basic review/save flow.
- Existing user-created pose storage is local/private.
- Scene-aware composition, complete editing, model lifecycle management and a full production build/device validation remain unfinished.

## Delivery stages and acceptance criteria

### Stage A — Build and reliability gate
- Make model fetching work in CI on clean runners; verify every model URL and file format before shipping it.
- Run Dart format/analyze/tests, JVM tests, Android unit tests and APK build.
- Replace tests that silently regenerate golden files with real comparisons once approved baselines exist.
- Fix bitmap ownership/recycling, camera stop/rebind races, malformed pose payload handling and save-to-gallery/private-library failure isolation.
- Add structured error states so unavailable models or unsupported camera controls degrade gracefully.

### Stage B — Camera and ghost controls
- Expose exposure compensation and tap-to-focus in the camera UI.
- Expose continuous torch illumination separately from still-photo flash.
- Add persistent ghost opacity and scale controls; add reset-to-default.
- Add torch/continuous light only where the camera hardware supports it; distinguish torch from still-photo flash.
- Add supported zoom range and lens capability reporting instead of assuming fixed 1x/2x/4x steps.
- Verify preview aspect/crop coordinate mapping for focus and overlay on front/back lenses.
- Add tests for settings persistence, focus coordinates, unsupported controls and camera lifecycle.

### Stage C — Model manager and offline runtime
- Add a local model registry with model ID, version, file size, SHA-256, supported device profile, minimum app version and license/source metadata.
- Add an explicit model manager screen: available / downloading / verifying / ready / failed / update available / removed.
- Support pause/resume, retry, cancellation, Wi-Fi-only preference, storage checks, atomic activation and safe deletion.
- Use Android app-private storage. Never request broad storage permission for model files.
- Keep a compatible bundled/fallback pose path so declining optional downloads never blocks basic pose coaching.
- Select a runtime/model profile based on RAM, CPU/GPU delegate support and measured latency; provide a low-power mode.
- Ensure all core flows remain usable in airplane mode after the required model is present.

### Stage D — Scene understanding and composition
- Add an optional on-device scene model for scene category, people/subject regions and salient background objects.
- Add subject placement suggestions using rule-of-thirds, headroom, look-room, horizon/tilt, foreground/background separation and negative space.
- Make recommendations context-aware (portrait, full body, group, travel, indoor, outdoor) and explain why.
- Never force rule-of-thirds when it conflicts with the selected reference pose or user-chosen framing.
- Add a confidence value and an honest fallback to existing rules when scene inference is uncertain or unavailable.
- Validate with a labelled photo set covering different skin tones, body shapes, lighting, backgrounds and phone aspect ratios.

### Stage E — Photography coach and score
- Separate measurable technical quality (sharpness, exposure, clipping, focus, framing) from subjective style preferences.
- Add per-category subscores and concise actionable suggestions; do not imply that a numeric score is an objective beauty judgement.
- Calibrate thresholds on a labelled validation set and version them.
- Add optional scene-aware advice from the on-device scene model while retaining deterministic fallbacks.
- Keep coaching text and speech available in Bangla and English; respect silent mode.

### Stage F — Reference pose and live guidance
- Improve reference import, crop/rotation, subject extraction and confidence-aware landmark matching.
- Add ghost position/scale/rotation/opacity adjustments with a clear reset action.
- Add directional arrows and concise body-part instructions, with left/right mirrored correctly for selfie preview.
- Support full-body and upper-body matching, different body proportions and low-confidence occlusion cases.
- Add a pose library with curated, licensed pose assets, categories, search, favourites and private user-created poses. Do not generate fake “thousands of poses” from a small procedural set.

### Stage G — Capture, review and editing
- Improve burst capture with configurable count/timing and best-shot ranking that explains its signals.
- Keep original images; edits must be non-destructive and reversible.
- Add crop/rotate/straighten, exposure, contrast, highlights/shadows, warmth, saturation, presets and before/after comparison.
- Keep editor operations local and test export quality, EXIF orientation and storage errors.

### Stage H — Privacy, performance and release readiness
- Add a clear local-data inventory, model licenses, privacy policy and user controls to delete photos, poses, cached models and settings.
- Do not collect camera frames or biometric landmarks for analytics.
- Profile thermal throttling, memory, battery and frame latency on low/mid/high Android devices.
- Add accessibility labels, large touch targets, responsive layouts and reduced-motion support.
- Complete release signing, shrinker rules, crash reporting only with transparent consent, and a repeatable release checklist.

## Current branch changes

- Flutter camera UI now exposes tap-to-focus and exposure controls through the existing native channel.
- Ghost overlay opacity and scale are adjustable and persisted locally.
- Continuous torch is exposed separately from still-photo flash through CameraX and the Flutter UI.
- Added a widget test for the new camera control sheet.
- CI now invokes the model fetch script with bash, avoiding reliance on its executable bit.

These changes still require a real Flutter/Android CI run and physical-device verification. No claim of a successful APK build is made until those checks complete.
