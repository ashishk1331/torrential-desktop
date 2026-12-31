#!/bin/bash
# Builds static ffmpeg/ffprobe and links them against pinned x264 for Android arm64.
set -euo pipefail
FFMPEG_VERSION=7.1
FFMPEG_SHA256=40973d44970dbc83ef302b0609f2e74982be2d85916dd2ee7472d30678a7abe6
X264_URL=https://code.videolan.org/videolan/x264/-/archive/stable/x264-stable.tar.bz2
X264_SHA256=740126cb48549ca4e2f09b4ae13beed592d5b54744044e38f28662fd96d0ba56
SDK=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Android/Sdk}}
NDK=${ANDROID_NDK_HOME:-$(ls -d "$SDK"/ndk/* 2>/dev/null | sort -V | tail -1)}
OUT=${OUT:-$(cd "$(dirname "$0")" && pwd)/out}
WORK=${WORK:-$OUT/work}
TOOLCHAIN=$NDK/toolchains/llvm/prebuilt/linux-x86_64
API=28
JOBS=${JOBS:-$(nproc)}
ROOT=$(cd "$(dirname "$0")/.." && pwd)
JNI=$ROOT/app/src/main/jniLibs/arm64-v8a
CC=$TOOLCHAIN/bin/aarch64-linux-android${API}-clang
CXX=$TOOLCHAIN/bin/aarch64-linux-android${API}-clang++
mkdir -p "$OUT" "$WORK" "$JNI"

if [ ! -d "$WORK/x264-stable" ]; then
  tarball="$WORK/x264-stable.tar.bz2"
  [ -f "$tarball" ] || curl -fsSL "$X264_URL" -o "$tarball"
  echo "$X264_SHA256  $tarball" | sha256sum -c -
  tar -xf "$tarball" -C "$WORK"
fi
cd "$WORK/x264-stable"
CC="$CC" ./configure --prefix="$OUT/x264" --host=aarch64-linux-android --cross-prefix="$TOOLCHAIN/bin/llvm-" \
  --sysroot="$TOOLCHAIN/sysroot" --enable-static --enable-pic --disable-cli \
  --extra-cflags="-Os -fPIC -DANDROID" \
  --extra-ldflags="-Wl,-z,max-page-size=16384"
make -j"$JOBS"
make install

if [ ! -d "$WORK/ffmpeg-$FFMPEG_VERSION" ]; then
  tarball="$WORK/ffmpeg-$FFMPEG_VERSION.tar.xz"
  [ -f "$tarball" ] || curl -fsSL "https://ffmpeg.org/releases/ffmpeg-$FFMPEG_VERSION.tar.xz" -o "$tarball"
  echo "$FFMPEG_SHA256  $tarball" | sha256sum -c -
  tar -xf "$tarball" -C "$WORK"
fi
cd "$WORK/ffmpeg-$FFMPEG_VERSION"
export PKG_CONFIG_PATH="$OUT/x264/lib/pkgconfig${PKG_CONFIG_PATH:+:$PKG_CONFIG_PATH}"
./configure \
  --target-os=android --arch=aarch64 --cc="$CC" --cxx="$CXX" \
  --nm="$TOOLCHAIN/bin/llvm-nm" --ar="$TOOLCHAIN/bin/llvm-ar" \
  --ranlib="$TOOLCHAIN/bin/llvm-ranlib" --strip="$TOOLCHAIN/bin/llvm-strip" \
  --enable-cross-compile --disable-shared --enable-static --disable-doc \
  --enable-ffmpeg --enable-ffprobe \
  --enable-decoder=h264,hevc,av1,vp9,aac,opus,vorbis,mp3,webvtt,ass,subrip,mjpeg \
  --enable-demuxer=matroska,mov,mp4,mpegts,avi,flv,ogg,webm,wav,mp3,aac,ass,webvtt,srt,image2 \
  --enable-muxer=mp4,matroska,webm,mpegts,h264,adts \
  --enable-parser=h264,hevc,av1,vp9,aac,opus,vorbis,mp3 \
  --enable-protocol=file,pipe,http,tcp \
  --enable-jni --enable-mediacodec \
  --enable-decoder=h264_mediacodec,hevc_mediacodec \
  --enable-encoder=h264_mediacodec,libx264,aac,mjpeg \
  --enable-bsf=h264_mp4toannexb,hevc_mp4toannexb,aac_adtstoasc \
  --enable-gpl --enable-libx264 \
  --extra-cflags="-I$OUT/x264/include -Os -fPIC -DANDROID" \
  --extra-ldflags="-L$OUT/x264/lib -Wl,-z,max-page-size=16384" \
  --prefix="$OUT/prefix"
make -j"$JOBS"
make install
cp "$WORK/ffmpeg-$FFMPEG_VERSION/COPYING.GPLv3" "$OUT/GPLv3.txt" 2>/dev/null || true
cp "$WORK/ffmpeg-$FFMPEG_VERSION/COPYING.LGPLv2.1" "$OUT/LGPLv2.1.txt" 2>/dev/null || true
cp "$OUT/prefix/bin/ffmpeg" "$JNI/libffmpeg.so"
cp "$OUT/prefix/bin/ffprobe" "$JNI/libffprobe.so"
cp "$OUT/GPLv3.txt" "$ROOT/ffmpeg/GPLv3.txt" 2>/dev/null || true
cp "$OUT/LGPLv2.1.txt" "$ROOT/ffmpeg/LGPLv2.1.txt" 2>/dev/null || true
echo "built ffmpeg $FFMPEG_VERSION and ffprobe for android-arm64 in $OUT/prefix"
echo "staged $JNI/libffmpeg.so and $JNI/libffprobe.so"
