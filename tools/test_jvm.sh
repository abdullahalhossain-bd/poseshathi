#!/usr/bin/env bash
# Runs every Android-free Kotlin test without Gradle. Needs kotlinc on PATH; JUNIT_CP = junit + hamcrest jars.
set -euo pipefail
cd "$(dirname "$0")/../native"
out=$(mktemp -d)
kotlinc contract/src/main coach/src pipeline/src vision/src/main/kotlin/com/posesathi/vision/core vision/src/test \
  camera/src/main/kotlin/com/posesathi/camera/core camera/src/test -cp "$JUNIT_CP" -jvm-target 17 -include-runtime -d "$out/t.jar"
classes=$(unzip -Z1 "$out/t.jar" | grep -E '^com/posesathi/.*Test\.class$' | sed 's/\.class$//; s|/|.|g')
java -cp "$out/t.jar:$JUNIT_CP" org.junit.runner.JUnitCore $classes
