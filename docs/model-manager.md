# Offline model manager

## Design

- Optional models are never downloaded at startup. The user explicitly opens the model manager, requests a size quote, and confirms each download.
- Model files are stored under the Android app-private files/posesathi/models directory. No broad storage permission is requested.
- The pose-landmarker lite model remains bundled as the baseline so pose matching works offline immediately after installation.
- Background segmentation and face blink detection are optional. Without them the existing rule-based background scan and unknown blink result remain available.
- Downloads use background_downloader 9.8.1 (BSD-3-Clause; upstream: https://github.com/781flyingdutchman/background_downloader). The app uses its Transfer API, persistent task tracking, pause/resume/cancel and Wi-Fi restrictions.
- The app pins SHA-256 values in lib/models/model_manager.dart. Both optional model hashes were recorded from successful CI downloads of the official Google MediaPipe model URLs on 2026-12-30.
- Exact byte size is probed with HTTPS HEAD before consent; download is refused if the server does not provide a valid Content-Length.
- Files are staged, size-checked and SHA-256-checked before being atomically moved into the active model directory. Failed updates do not replace the previous model.
- Updates are catalog-versioned. A new model version requires updating the bundled catalog and pinned digest in an app release.
- A model downloaded while the app is open is activated by native model consumers after app restart.
- Deleting an optional model returns the affected feature to its existing rule-based / unavailable-safe fallback.

## Optional catalog

| Model | Runtime consumer | SHA-256 |
|---|---|---|
| MediaPipe selfie segmenter | PersonSegmenter | 191ac9529ae506ee0beefa6b2c945a172dab9d07d1e802a290a4e4038226658b |
| MediaPipe face landmarker | FaceBlinkChecker | 64184e229b263107bc2b804c6625db1341ff2bb731874b0bcc2fe6544e0bc9ff |

## Licensing and provenance

- The selfie segmentation model card states Apache License 2.0: https://storage.googleapis.com/mediapipe-assets/Model%20Card%20MediaPipe%20Selfie%20Segmentation.pdf
- Face Landmarker component model cards reference Apache 2.0, but the exact combined face_landmarker.task bundle licensing has been publicly questioned and was not authoritatively clarified in the sources reviewed. The app therefore labels this model for licence review; do not redistribute the bundle until the exact terms are confirmed.
- Models are downloaded directly from Google's model storage. The runtime package and the model assets have separate notices.
