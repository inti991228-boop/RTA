#include "iris_audio.h"
#include "audiocpp.h"

#include <algorithm>
#include <cmath>
#include <cstdint>
#include <cstdio>

struct IrisMusic {
    audiocpp_registry * registry = nullptr;
    audiocpp_model * model = nullptr;
    audiocpp_session * session = nullptr;
    std::string family;
};

static std::string last_error(const char * what) {
    std::string e = what;
    const char * d = audiocpp_last_error();
    if (d && *d) { e += ": "; e += d; }
    return e;
}

IrisMusic * iris_music_open(const std::string & path, const std::string & family, int threads, std::string & error) {
    auto * m = new IrisMusic();
    if (audiocpp_registry_create(nullptr, &m->registry) != AUDIOCPP_OK) {
        error = last_error("registry");
        iris_music_close(m);
        return nullptr;
    }
    audiocpp_model_config cfg{};
    cfg.family_hint = family.empty() ? nullptr : family.c_str();
    if (audiocpp_model_load(m->registry, path.c_str(), &cfg, nullptr, &m->model) != AUDIOCPP_OK) {
        error = last_error("load");
        iris_music_close(m);
        return nullptr;
    }
    if (!audiocpp_model_supports(m->model, "gen", "offline")) {
        error = "this model cannot generate music";
        iris_music_close(m);
        return nullptr;
    }
    const char * fam = audiocpp_model_family(m->model);
    m->family = fam ? fam : "";
    audiocpp_backend_config be{};
    be.backend = "cpu";
    be.device = 0;
    be.threads = std::max(1, threads);
    audiocpp_options * opts = audiocpp_options_create();
    // phones: release staged graphs after each request (both families declare mem_saver)
    if (opts) audiocpp_options_set(opts, "mem_saver", "true");
    audiocpp_status st = audiocpp_session_create(m->model, "gen", "offline", &be, opts, &m->session);
    audiocpp_options_free(opts);
    if (st != AUDIOCPP_OK) {
        error = last_error("session");
        iris_music_close(m);
        return nullptr;
    }
    return m;
}

std::string iris_music_family(const IrisMusic * m) { return m ? m->family : std::string(); }

bool iris_music_generate(IrisMusic * m, const IrisMusicRequest & req, const std::string & out_wav, std::string & error,
                         double * out_seconds) {
    if (!m || !m->session) { error = "no model"; return false; }
    audiocpp_request * r = audiocpp_request_create();
    if (!r) { error = "out of memory"; return false; }
    auto set = [&](const char * k, const std::string & v) { audiocpp_request_set_option(r, k, v.c_str()); };
    audiocpp_request_set_text(r, req.prompt.c_str(), nullptr);
    char buf[64];
    std::snprintf(buf, sizeof buf, "%.2f", req.duration_sec);
    set("duration_sec", buf);
    if (req.steps > 0) set("num_inference_steps", std::to_string(req.steps));
    if (req.seed >= 0) set("seed", std::to_string(req.seed & 0xFFFFFFFFLL));
    if (m->family == "ace_step") {
        set("route", "text2music");
        if (!req.lyrics.empty()) set("lyrics", req.lyrics);
    }
    for (const auto & kv : req.options) set(kv.first.c_str(), kv.second);

    audiocpp_result * res = nullptr;
    audiocpp_status st = audiocpp_session_run(m->session, r, &res);
    audiocpp_request_free(r);
    if (st != AUDIOCPP_OK) { error = last_error("generate"); audiocpp_result_free(res); return false; }
    const float * samples = nullptr;
    size_t frames = 0;
    int sr = 0, ch = 0;
    if (audiocpp_result_audio(res, &samples, &frames, &sr, &ch) != AUDIOCPP_OK || !samples || frames == 0 || sr <= 0 || ch <= 0) {
        error = last_error("no audio");
        audiocpp_result_free(res);
        return false;
    }
    bool ok = iris_write_wav16(out_wav, samples, frames, sr, ch);
    if (out_seconds) *out_seconds = double(frames) / sr;
    audiocpp_result_free(res);
    if (!ok) error = "cannot write " + out_wav;
    return ok;
}

void iris_music_close(IrisMusic * m) {
    if (!m) return;
    audiocpp_session_free(m->session);
    audiocpp_model_free(m->model);
    audiocpp_registry_free(m->registry);
    delete m;
}

std::string iris_music_version() {
    const char * v = audiocpp_build_version();
    return v ? v : "";
}

std::string iris_music_families() {
    std::string out;
    audiocpp_registry * reg = nullptr;
    if (audiocpp_registry_create(nullptr, &reg) != AUDIOCPP_OK) return out;
    size_t n = audiocpp_registry_family_count(reg);
    for (size_t i = 0; i < n; i++) {
        const char * f = nullptr;
        if (audiocpp_registry_family(reg, i, &f) == AUDIOCPP_OK && f) {
            if (!out.empty()) out += ",";
            out += f;
        }
    }
    audiocpp_registry_free(reg);
    return out;
}

static void put16(FILE * f, uint16_t v) { uint8_t b[2] = {uint8_t(v), uint8_t(v >> 8)}; fwrite(b, 1, 2, f); }
static void put32(FILE * f, uint32_t v) { uint8_t b[4] = {uint8_t(v), uint8_t(v >> 8), uint8_t(v >> 16), uint8_t(v >> 24)}; fwrite(b, 1, 4, f); }

bool iris_write_wav16(const std::string & path, const float * samples, size_t frames, int sample_rate, int channels) {
    if (!samples || sample_rate <= 0 || channels <= 0) return false;
    const uint64_t data = uint64_t(frames) * channels * 2;
    if (data > 0xFFFFFFF0ull) return false;
    FILE * f = std::fopen(path.c_str(), "wb");
    if (!f) return false;
    fwrite("RIFF", 1, 4, f); put32(f, uint32_t(36 + data)); fwrite("WAVE", 1, 4, f);
    fwrite("fmt ", 1, 4, f); put32(f, 16); put16(f, 1); put16(f, uint16_t(channels));
    put32(f, uint32_t(sample_rate)); put32(f, uint32_t(sample_rate * channels * 2)); put16(f, uint16_t(channels * 2)); put16(f, 16);
    fwrite("data", 1, 4, f); put32(f, uint32_t(data));
    std::vector<int16_t> chunk;
    chunk.reserve(4096);
    const size_t total = frames * size_t(channels);
    for (size_t i = 0; i < total; i++) {
        float s = samples[i];
        if (!std::isfinite(s)) s = 0.0f;
        s = std::max(-1.0f, std::min(1.0f, s));
        chunk.push_back(int16_t(std::lrint(s * 32767.0f)));
        if (chunk.size() == 4096) { fwrite(chunk.data(), 2, chunk.size(), f); chunk.clear(); }
    }
    if (!chunk.empty()) fwrite(chunk.data(), 2, chunk.size(), f);
    bool ok = std::ferror(f) == 0;
    ok = (std::fclose(f) == 0) && ok;
    return ok;
}
