#!/usr/bin/env bash
# Compile and run Pixel Motion host regressions (no Android device).
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SRC="$ROOT/src"
TESTS="$ROOT/tests"
STUBS="$TESTS/stubs"
OUT="$(mktemp -d)"
trap 'rm -rf "$OUT"' EXIT

javac --release 17 -encoding UTF-8 -d "$OUT" \
  "$STUBS/android/view/animation/Interpolator.java" \
  "$SRC/com/android/launcher3/pixelmotion/MotionCurve.java" \
  "$SRC/com/android/launcher3/pixelmotion/OpeningTiming.java" \
  "$TESTS/OpeningTimingHostTest.java"
java -cp "$OUT" com.android.launcher3.pixelmotion.OpeningTimingHostTest

javac --release 17 -encoding UTF-8 -d "$OUT" \
  "$STUBS/com/android/quickstep/GestureState.java" \
  "$SRC/com/android/launcher3/pixelmotion/HomeFling.java" \
  "$TESTS/HomeFlingHostTest.java"
java -cp "$OUT" com.android.launcher3.pixelmotion.HomeFlingHostTest

echo "All Pixel Motion host tests passed."
