#!/usr/bin/env sh
# RTA: host build + test of the music wrapper (native/audio). Optional: IRIS_MUSIC_MODEL=<gguf> also generates a clip.
set -eu
cd "$(dirname "$0")/.."
A="${AUDIOCPP_DIR:-third_party/audio.cpp}"
test -f "$A/include/audiocpp.h" || { echo "run scripts/build-audio-native.sh first (or set AUDIOCPP_DIR)" >&2; exit 1; }
cmake -G Ninja -S native/audio -B build-audio-host -DCMAKE_BUILD_TYPE=Release -DAUDIOCPP_DIR="$(cd "$A" && pwd)" -DIRIS_AUDIO_HOST_TEST=ON
ninja -C build-audio-host iris_audio_test iris_audio
./build-audio-host/iris_audio_test
