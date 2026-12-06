// Host test for the RTA video wrapper (no model needed). With IRIS_VIDEO_DIFFUSION, IRIS_VIDEO_VAE and IRIS_VIDEO_T5
// set, it also generates a tiny clip.
#include "iris_video.h"
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <vector>

// always on (CHECK() is compiled out in Release)
#define CHECK(x) do { if (!(x)) { std::fprintf(stderr, "FAIL %s:%d %s\n", __FILE__, __LINE__, #x); return 1; } } while (0)

int main() {
    // RTAV writer: header + frames, RGB order kept
    const int w = 4, h = 2, t = 3;
    std::vector<unsigned char> px(w * h * t * 3);
    for (size_t i = 0; i < px.size(); i++) px[i] = (unsigned char) i;
    const char * raw = "/tmp/iris_video_test.rtav";
    CHECK(iris_video_write_raw(raw, px.data(), w, h, t, 16));
    FILE * f = std::fopen(raw, "rb");
    std::vector<unsigned char> b(20 + px.size() + 1);
    size_t n = std::fread(b.data(), 1, b.size(), f);
    std::fclose(f);
    CHECK(n == 20 + px.size());
    CHECK(std::memcmp(b.data(), "RTAV", 4) == 0);
    CHECK(b[4] == 4 && b[8] == 2 && b[12] == 3 && b[16] == 16);
    CHECK(std::memcmp(b.data() + 20, px.data(), px.size()) == 0);
    CHECK(!iris_video_write_raw(raw, nullptr, w, h, t, 16));

    std::string err;
    IrisVideoModel m; m.diffusion = "/nonexistent/wan.gguf"; m.vae = "/nonexistent/vae.safetensors"; m.t5 = "/nonexistent/t5.gguf";
    IrisVideo * none = iris_video_open(m, err);
    CHECK(none == nullptr && !err.empty());
    std::printf("missing model -> %s\n", err.c_str());
    iris_video_cancel(nullptr);
    iris_video_close(nullptr);

    const char * d = std::getenv("IRIS_VIDEO_DIFFUSION");
    if (d) {
        m.diffusion = d; m.vae = std::getenv("IRIS_VIDEO_VAE"); m.t5 = std::getenv("IRIS_VIDEO_T5"); m.threads = 4;
        IrisVideo * v = iris_video_open(m, err);
        if (!v) { std::printf("open failed: %s\n", err.c_str()); return 1; }
        IrisVideoRequest r; r.prompt = "a cat walking on the grass"; r.width = 256; r.height = 160; r.frames = 5; r.steps = 4; r.seed = 7;
        bool ok = iris_video_generate(v, r, "/tmp/iris_video.rtav", [](int a, int b) { std::printf("step %d/%d\n", a, b); }, err);
        std::printf("generate %s %s\n", ok ? "ok" : "failed", err.c_str());
        iris_video_close(v);
        if (!ok) return 1;
    }
    std::printf("OK\n");
    return 0;
}
