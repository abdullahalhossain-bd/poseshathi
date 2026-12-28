# `:coach` module (Role 03), pure Kotlin

Add `include(":contract", ":coach", ":vision")`. `:contract` holds `Landmark` and `PoseFrameResult` (moved out of `:vision` unchanged, so Coach has no Android dependency).

```kotlin
val matcher = AnglePoseMatcher { bitmapWidth.toFloat() / bitmapHeight }
val session = CoachSession(matcher, pose)
val out = session.onFrame(frame, FrameConditions(faceLuma, backgroundLuma, tiltDeg))
if (out.startCapture) { /* camera burst, then onBurstFinished() or onCaptureFailed() */ }
// after the sharpness / eyes check: onQualityChecked(passed); Retake or Save: restart()
eventSink.success(UiStateJson.encode(out, frame.landmarks))
```
Call everything from one thread (Vision delivers on its worker; post camera callbacks to it).

## How conflicts in the documents were resolved (section 15 wins, as the plan says)
- Holding starts as soon as score >= 85, lasts while >= 75, captures after 1 s.
- `Searching` means no usable score. The diagram's "score < 75 goes to SEARCHING" was not followed, as it would flip with every low frame.
- A miss of up to 300 ms keeps the state but never captures; a longer miss, or > 500 ms without frames, resets.

## Questions for the lead (contract unchanged)
1. `score()` gets no image size; it is injected into the matcher. Without it portrait angles are wrong.
2. `CoachState` lacks QUALITY_CHECK and REVIEW; they are in `CoachSession.phase`, and the UI sees "capturing".
3. `MatchResult` carries no direction, so hints name the body part but cannot say "raise" or "lower".
4. `PoseDefinition` was not specified; the Library owner needs to agree on it.
5. `overlayPoints` is sent as `[[x,y],...]`; confirm with the Flutter developer.
6. Front camera: if the UI shows a mirrored preview with the outline unmirrored, match against `pose.mirrored()`.

## Not done
- Blur and eyes-closed checks need pixels; Coach only receives pass/fail. Best-shot selection is not here.
- Platform channel code itself, score-ring smoothing, voice repeat limits.
- Light, tilt and distance thresholds are untested starting values. Bengali hints need designer review.

## Verification
33 JVM tests, written first and seen to fail against empty stubs, then passed. Kotlin 2.5.0 compiler, JDK 21; no Gradle build and no real landmarks or device.
Method: `test-driven-development` and `verification-before-completion` from github.com/obra/superpowers (MIT, commit 522986d). No code from it is included.
