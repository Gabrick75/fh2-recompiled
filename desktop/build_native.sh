#!/usr/bin/env bash
# The launcher's own native parts on a computer: the GPU test (a program) and the home page's video (a library, with
# the libavcodec the game's build already made: build the game first, sdk/out/linux-amd64/liblibavcodec.a).
#
#   desktop/build_native.sh      -> desktop/out/{fh2_gpu_probe,libfh2_home_video.so}
set -euo pipefail
cd "$(dirname "$0")/.."
OUT=desktop/out
CXX=${CXX:-clang++-20}
JDK=${JAVA_HOME:-$(dirname "$(dirname "$(readlink -f "$(command -v javac)")")")}
THIRD=sdk/thirdparty
LIBS=sdk/out/linux-amd64
FLAGS=(-std=c++20 -O2 -fPIC -fvisibility=hidden -static-libstdc++ -static-libgcc -Wl,--gc-sections -s)
mkdir -p "$OUT"

"$CXX" "${FLAGS[@]}" -I$THIRD/vulkan-headers/include -Isdk/include desktop/native/gpu_probe.cpp -o "$OUT/fh2_gpu_probe" -ldl
"$CXX" "${FLAGS[@]}" -shared -I"$JDK/include" -I"$JDK/include/linux" -I$THIRD/FFmpeg \
    desktop/native/home_video_jni.cpp android/app/src/main/cpp/home_video.cpp -o "$OUT/libfh2_home_video.so" \
    -Wl,-Bsymbolic $LIBS/liblibavcodec.a $LIBS/liblibavutil.a -Wl,--exclude-libs,ALL -Wl,-z,defs -lm -lpthread
ls -l "$OUT/fh2_gpu_probe" "$OUT/libfh2_home_video.so"
