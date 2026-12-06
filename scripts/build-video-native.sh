#!/usr/bin/env sh
# RTA: builds libiris_video.so (stable-diffusion.cpp + native/video JNI) into app/native-video/arm64-v8a/,
# which Gradle packages into the APK. CPU only (ggml NEON + dotprod + fp16).
# Usage: NDK=/path/to/android-ndk sh scripts/build-video-native.sh   (NDK defaults to ndk.path in local.properties)
set -eu
cd "$(dirname "$0")/.."
NDK="${NDK:-$(sed -n 's/^ndk.path=//p' local.properties 2>/dev/null)}"
test -n "$NDK" || { echo "set NDK=/path/to/android-ndk" >&2; exit 1; }
S="${SDCPP_DIR:-third_party/stable-diffusion.cpp}"
SDCPP_DIR="$S" sh scripts/fetch-sdcpp.sh
B=build-video
cmake -G Ninja -S native/video -B "$B" \
  -DCMAKE_TOOLCHAIN_FILE="$NDK/build/cmake/android.toolchain.cmake" -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-31 \
  -DANDROID_STL=c++_static -DCMAKE_BUILD_TYPE=Release -DGGML_NATIVE=OFF -DGGML_CPU_ARM_ARCH=armv8.2-a+dotprod+fp16 \
  -DSDCPP_DIR="$(cd "$S" && pwd)"
ninja -C "$B" iris_video
mkdir -p app/native-video/arm64-v8a
"$(ls -d "$NDK"/toolchains/llvm/prebuilt/*/bin | head -1)/llvm-strip" --strip-unneeded -o app/native-video/arm64-v8a/libiris_video.so "$B/libiris_video.so"
ls -la app/native-video/arm64-v8a/libiris_video.so
# only Android system libraries may be needed at load time (anything else is not in the APK)
BAD=$("$(ls -d "$NDK"/toolchains/llvm/prebuilt/*/bin | head -1)/llvm-readelf" -d app/native-video/arm64-v8a/libiris_video.so \
  | sed -n 's/.*Shared library: \[\(.*\)\]/\1/p' | grep -vxE 'lib(c|m|dl|log|android)\.so' || true)
test -z "$BAD" || { echo "libiris_video.so needs libraries the APK does not ship: $BAD" >&2; rm -f app/native-video/arm64-v8a/libiris_video.so; exit 1; }
echo "OK: libiris_video.so (stable-diffusion.cpp $(git -C "$S" rev-parse --short HEAD))"
