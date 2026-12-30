#!/usr/bin/env bash
# The required pose model is bundled so basic pose coaching works offline immediately.
# Optional segmentation and face models are downloaded only after explicit user consent
# through the in-app Offline Model Manager.
set -euo pipefail
cd "$(dirname "$0")"
mkdir -p native/vision/src/main/assets
URL=https://storage.googleapis.com/mediapipe-models/pose_landmarker/pose_landmarker_lite/float16/1/pose_landmarker_lite.task
EXPECTED_SHA256=59929e1d1ee95287735ddd833b19cf4ac46d29bc7afddbbf6753c459690d574a
OUTPUT=native/vision/src/main/assets/pose_landmarker_lite.task
curl -fL "$URL" -o "$OUTPUT"
ACTUAL_SHA256=$(sha256sum "$OUTPUT" | awk '{print $1}')
if [[ "$ACTUAL_SHA256" != "$EXPECTED_SHA256" ]]; then
  rm -f "$OUTPUT"
  echo "Pose model SHA-256 mismatch: $ACTUAL_SHA256" >&2
  exit 1
fi
printf '%s  %s\n' "$ACTUAL_SHA256" "$OUTPUT" | tee model.sha256
