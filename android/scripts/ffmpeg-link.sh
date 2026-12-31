#!/bin/bash
# Stages the ffmpeg and ffprobe executables built by android/ffmpeg/build.sh into jniLibs.
set -euo pipefail
ROOT=$(cd "$(dirname "$0")/.." && pwd)
OUT=${OUT:-$ROOT/ffmpeg/out}
JNI=$ROOT/app/src/main/jniLibs/arm64-v8a
mkdir -p "$JNI"
cp "$OUT/prefix/bin/ffmpeg" "$JNI/libffmpeg.so"
cp "$OUT/prefix/bin/ffprobe" "$JNI/libffprobe.so"
cp "$OUT/GPLv3.txt" "$ROOT/ffmpeg/GPLv3.txt" 2>/dev/null || true
cp "$OUT/LGPLv2.1.txt" "$ROOT/ffmpeg/LGPLv2.1.txt" 2>/dev/null || true
echo "staged $JNI/libffmpeg.so and $JNI/libffprobe.so"
