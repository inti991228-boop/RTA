#!/usr/bin/env sh
# RTA: builds libiris_audio.so (audio.cpp music families + native/audio JNI) into app/native-audio/arm64-v8a/,
# which Gradle packages into the APK. CPU only (ggml NEON + dotprod + fp16).
# Usage: NDK=/path/to/android-ndk sh scripts/build-audio-native.sh   (NDK defaults to ndk.path in local.properties)
set -eu
cd "$(dirname "$0")/.."
NDK="${NDK:-$(sed -n 's/^ndk.path=//p' local.properties 2>/dev/null)}"
test -n "$NDK" || { echo "set NDK=/path/to/android-ndk" >&2; exit 1; }
AUDIOCPP_COMMIT="317f95080847ad8825013c9d2d67c5ae72290b90"   # 0xShug0/audio.cpp main 2026-12-06 (Apache-2.0)
A=third_party/audio.cpp
if [ "$(git -C "$A" rev-parse HEAD 2>/dev/null || true)" != "$AUDIOCPP_COMMIT" ]; then
  rm -rf "$A"; mkdir -p "$A"
  git -C "$A" init -q
  git -C "$A" remote add origin https://github.com/0xShug0/audio.cpp
  git -C "$A" fetch -q --depth 1 origin "$AUDIOCPP_COMMIT"
  git -C "$A" checkout -q FETCH_HEAD
fi
B=build-audio
cmake -G Ninja -S native/audio -B "$B" \
  -DCMAKE_TOOLCHAIN_FILE="$NDK/build/cmake/android.toolchain.cmake" -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-31 \
  -DANDROID_STL=c++_static -DCMAKE_BUILD_TYPE=Release -DGGML_NATIVE=OFF -DGGML_CPU_ARM_ARCH=armv8.2-a+dotprod+fp16 \
  -DAUDIOCPP_DIR="$PWD/$A"
ninja -C "$B" iris_audio
mkdir -p app/native-audio/arm64-v8a
"$(ls -d "$NDK"/toolchains/llvm/prebuilt/*/bin | head -1)/llvm-strip" --strip-unneeded -o app/native-audio/arm64-v8a/libiris_audio.so "$B/libiris_audio.so"
ls -la app/native-audio/arm64-v8a/libiris_audio.so
# only Android system libraries may be needed at load time (anything else is not in the APK)
BAD=$("$(ls -d "$NDK"/toolchains/llvm/prebuilt/*/bin | head -1)/llvm-readelf" -d app/native-audio/arm64-v8a/libiris_audio.so \
  | sed -n 's/.*Shared library: \[\(.*\)\]/\1/p' | grep -vxE 'lib(c|m|dl|log|android)\.so' || true)
test -z "$BAD" || { echo "libiris_audio.so needs libraries the APK does not ship: $BAD" >&2; rm -f app/native-audio/arm64-v8a/libiris_audio.so; exit 1; }
echo "OK: libiris_audio.so (audio.cpp $(git -C "$A" rev-parse --short HEAD))"
