#!/bin/bash
# Verifies and stages the android-arm64 engine archive into jniLibs.
set -euo pipefail
ROOT=$(cd "$(dirname "$0")/.." && pwd)
ARCHIVE=${1:-$ROOT/engine/torrential-android-arm64.tar.gz}
SUMS=${2:-$ROOT/engine/torrential-android-arm64.tar.gz.sha256}
if [ ! -f "$ARCHIVE" ] || [ ! -f "$SUMS" ]; then
  echo "missing engine archive or checksum: $ARCHIVE" >&2; exit 1
fi
(cd "$(dirname "$ARCHIVE")" && sha256sum -c "$(basename "$SUMS")")
TMP=$(mktemp -d)
tar -xzf "$ARCHIVE" -C "$TMP"
BIN=$(find "$TMP" -type f -name torrential -o -name libtorrential.so | head -1)
if [ -z "$BIN" ]; then echo "archive contains no engine binary" >&2; exit 1; fi
JNI=$ROOT/app/src/main/jniLibs/arm64-v8a
mkdir -p "$JNI"
cp "$BIN" "$JNI/libtorrential.so"
chmod 755 "$JNI/libtorrential.so"
echo "staged $JNI/libtorrential.so"
