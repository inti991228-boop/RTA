#!/usr/bin/env sh
# RTA: host build + test of the video wrapper (native/video).
set -eu
cd "$(dirname "$0")/.."
S="${SDCPP_DIR:-third_party/stable-diffusion.cpp}"
SDCPP_DIR="$S" sh scripts/fetch-sdcpp.sh
cmake -G Ninja -S native/video -B build-video-host -DCMAKE_BUILD_TYPE=Release -DSDCPP_DIR="$(cd "$S" && pwd)" -DIRIS_VIDEO_HOST_TEST=ON
ninja -C build-video-host iris_video_test iris_video
./build-video-host/iris_video_test
