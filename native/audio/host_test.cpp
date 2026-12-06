// Host test for the RTA music wrapper (no model needed; set IRIS_MUSIC_MODEL to also generate a clip).
#include "iris_audio.h"
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <vector>

// always on (CHECK() is compiled out in Release)
#define CHECK(x) do { if (!(x)) { std::fprintf(stderr, "FAIL %s:%d %s\n", __FILE__, __LINE__, #x); return 1; } } while (0)

static long file_size(const char * p) { FILE * f = std::fopen(p, "rb"); if (!f) return -1; std::fseek(f, 0, SEEK_END); long n = std::ftell(f); std::fclose(f); return n; }

int main() {
    std::string fams = iris_music_families();
    std::printf("audio.cpp %s families=%s\n", iris_music_version().c_str(), fams.c_str());
    CHECK(fams.find("stable_audio") != std::string::npos);
    CHECK(fams.find("ace_step") != std::string::npos);

    std::vector<float> pcm(48000 * 2);
    for (size_t i = 0; i < pcm.size(); i++) pcm[i] = (i % 100) / 50.0f - 1.0f;
    pcm[0] = 2.0f; pcm[1] = -2.0f;  // clipped
    const char * wav = "/tmp/iris_audio_test.wav";
    CHECK(iris_write_wav16(wav, pcm.data(), 48000, 48000, 2));
    CHECK(file_size(wav) == 44 + 48000 * 2 * 2);
    FILE * f = std::fopen(wav, "rb"); unsigned char h[44]; CHECK(std::fread(h, 1, 44, f) == 44); std::fclose(f);
    CHECK(std::memcmp(h, "RIFF", 4) == 0 && std::memcmp(h + 8, "WAVE", 4) == 0 && std::memcmp(h + 36, "data", 4) == 0);
    CHECK(h[22] == 2 && h[24] == 0x80 && h[25] == 0xBB);  // 2 channels, 48000 Hz

    std::string err;
    IrisMusic * none = iris_music_open("/nonexistent/model.gguf", "", 2, err);
    CHECK(none == nullptr && !err.empty());
    std::printf("missing model -> %s\n", err.c_str());

    if (const char * model = std::getenv("IRIS_MUSIC_MODEL")) {
        IrisMusic * m = iris_music_open(model, "", 4, err);
        if (!m) { std::printf("open failed: %s\n", err.c_str()); return 1; }
        IrisMusicRequest r; r.prompt = "calm lo-fi piano"; r.duration_sec = 5; r.seed = 7;
        double secs = 0;
        bool ok = iris_music_generate(m, r, "/tmp/iris_music.wav", err, &secs);
        std::printf("generate %s (%s) %.1fs\n", ok ? "ok" : "failed", err.c_str(), secs);
        iris_music_close(m);
        if (!ok) return 1;
    }
    std::printf("OK\n");
    return 0;
}
