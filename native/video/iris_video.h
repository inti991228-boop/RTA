// RTA video engine: a small wrapper over stable-diffusion.cpp's C API (MIT) for Wan 2.1 / 2.2 text-to-video.
#pragma once
#include <atomic>
#include <functional>
#include <string>

struct IrisVideo;

struct IrisVideoModel {
    std::string diffusion;   // Wan diffusion model (.safetensors / .gguf)
    std::string vae;         // matching Wan VAE
    std::string t5;          // umt5-xxl text encoder
    int threads = 4;
};

struct IrisVideoRequest {
    std::string prompt, negative;
    int width = 480, height = 320, frames = 17, steps = 20, fps = 16;
    float cfg = 6.0f, flow_shift = 3.0f;
    long long seed = -1;
};

IrisVideo * iris_video_open(const IrisVideoModel & m, std::string & error);
// Writes the clip as RTAV raw frames ([iris_video_write_raw]); [progress] gets (done, total) sampling steps.
bool iris_video_generate(IrisVideo * v, const IrisVideoRequest & r, const std::string & out_raw,
                         const std::function<void(int, int)> & progress, std::string & error);
void iris_video_cancel(IrisVideo * v);
void iris_video_close(IrisVideo * v);

// RTAV file: "RTAV" magic, then int32 little-endian width, height, frames, fps, then frames x height x width x RGB bytes.
bool iris_video_write_raw(const std::string & path, const unsigned char * rgb_cwht, int w, int h, int t, int fps);
