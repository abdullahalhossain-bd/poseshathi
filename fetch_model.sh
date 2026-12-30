#!/usr/bin/env bash
# Downloads the lite model from Google's MediaPipe model store into the vision assets.
set -euo pipefail
cd "$(dirname "$0")"
mkdir -p native/vision/src/main/assets
URL=https://storage.googleapis.com/mediapipe-models/pose_landmarker/pose_landmarker_lite/float16/1/pose_landmarker_lite.task
curl -fL "$URL" -o native/vision/src/main/assets/pose_landmarker_lite.task
sha256sum native/vision/src/main/assets/pose_landmarker_lite.task | tee model.sha256

# Person/background split for the background check.
SEG_URL=https://storage.googleapis.com/mediapipe-models/image_segmenter/selfie_segmenter/float16/latest/selfie_segmenter.tflite
curl -fL "$SEG_URL" -o native/vision/src/main/assets/selfie_segmenter.tflite
sha256sum native/vision/src/main/assets/selfie_segmenter.tflite | tee -a model.sha256

# Face model for the eyes-closed check (FaceBlinkChecker). Same model store, same convention
# as the pose model above, but this exact URL has NOT been verified from this environment —
# this sandbox's network allowlist does not include storage.googleapis.com, so the download
# could not be tested here. Confirm it resolves and the file is a valid .task the first time
# CI runs this script; if the path has moved, update it from
# https://ai.google.dev/edge/mediapipe/solutions/vision/face_landmarker.
FACE_URL=https://storage.googleapis.com/mediapipe-models/face_landmarker/face_landmarker/float16/1/face_landmarker.task
curl -fL "$FACE_URL" -o native/vision/src/main/assets/face_landmarker.task
sha256sum native/vision/src/main/assets/face_landmarker.task | tee -a model.sha256
