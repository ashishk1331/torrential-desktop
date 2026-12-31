# ffmpeg for Android

`android/ffmpeg/build.sh` builds x264 and then static ffmpeg/ffprobe 7.1 for
`android-arm64` with the demuxers, decoders, AAC, WebVTT, MJPEG, MP4, x264 and
MediaCodec support the engine needs. It uses 16 KB page alignment and the
required GPL-3.0 / LGPL-2.1 licence texts.

Sources and checksums:

- ffmpeg 7.1: `https://ffmpeg.org/releases/ffmpeg-7.1.tar.xz`
  `sha256 40973d44970dbc83ef302b0609f2e74982be2d85916dd2ee7472d30678a7abe6`
- x264 stable: `https://code.videolan.org/videolan/x264/-/archive/stable/x264-stable.tar.bz2`
  `sha256 740126cb48549ca4e2f09b4ae13beed592d5b54744044e38f28662fd96d0ba56`

The output is the real `ffmpeg` and `ffprobe` executables copied into
`android/app/src/main/jniLibs/arm64-v8a/libffmpeg.so` and
`libffprobe.so`. `android/scripts/ffmpeg-link.sh` repeats the copy.
