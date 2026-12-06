#!/usr/bin/env sh
# RTA: checks out the pinned stable-diffusion.cpp (MIT) and its ggml submodule into $SDCPP_DIR.
set -eu
SDCPP_COMMIT="825c96f06ddbe1611a128b9365cac15383deb20c"   # leejet/stable-diffusion.cpp master 2026-12-06
S="${SDCPP_DIR:-third_party/stable-diffusion.cpp}"
if [ "$(git -C "$S" rev-parse HEAD 2>/dev/null || true)" != "$SDCPP_COMMIT" ] || [ ! -f "$S/ggml/CMakeLists.txt" ]; then
  rm -rf "$S"; mkdir -p "$S"
  git -C "$S" init -q
  git -C "$S" remote add origin https://github.com/leejet/stable-diffusion.cpp
  git -C "$S" fetch -q --depth 1 origin "$SDCPP_COMMIT"
  git -C "$S" checkout -q FETCH_HEAD
  git -C "$S" submodule update -q --init --depth 1 ggml
fi
