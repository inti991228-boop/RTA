#include "iris_video.h"
#include "stable-diffusion.h"

#include <cstdint>
#include <cstdio>
#include <vector>

struct IrisVideo {
    sd_ctx_t * ctx = nullptr;
    std::function<void(int, int)> progress;
};

static std::string err_of(const char * what) {
    std::string e = what;
    const char * d = sd_get_last_error();
    if (d && *d) { e += ": "; e += d; }
    return e;
}

static bool readable(const std::string & path) {
    FILE * f = path.empty() ? nullptr : std::fopen(path.c_str(), "rb");
    if (f) std::fclose(f);
    return f != nullptr;
}

IrisVideo * iris_video_open(const IrisVideoModel & m, std::string & error) {
    // sd.cpp loads weights lazily, so check the files here to fail early with a clear reason
    for (const std::string * p : {&m.diffusion, &m.vae, &m.t5}) {
        if (!readable(*p)) { error = "missing file: " + *p; return nullptr; }
    }
    sd_ctx_opt_t * o = sd_ctx_opt_create();
    if (!o) { error = "out of memory"; return nullptr; }
    bool ok = sd_opt_set_string(o, "diffusion_model_path", m.diffusion.c_str()) == SD_STATUS_OK
        && sd_opt_set_string(o, "vae_path", m.vae.c_str()) == SD_STATUS_OK
        && sd_opt_set_string(o, "t5xxl_path", m.t5.c_str()) == SD_STATUS_OK
        && sd_opt_set_int(o, "n_threads", m.threads > 0 ? m.threads : 4) == SD_STATUS_OK;
    // phones: map the weights instead of copying them, and keep attention memory small
    sd_opt_set_bool(o, "enable_mmap", true);
    sd_opt_set_bool(o, "diffusion_flash_attn", true);
    if (!ok) { error = err_of("options"); sd_opt_free(o); return nullptr; }
    auto * v = new IrisVideo();
    sd_status_t st = sd_ctx_create(o, &v->ctx);
    sd_opt_free(o);
    if (st != SD_STATUS_OK || !v->ctx) { error = err_of("load"); delete v; return nullptr; }
    sd_ctx_set_progress_callback(v->ctx, [](const sd_generation_progress_t * p, void * data) {
        auto * self = static_cast<IrisVideo *>(data);
        if (p && p->stage && std::string(p->stage) == "sampling" && self->progress)
            self->progress(int(p->completed), int(p->total));
    }, v, nullptr);
    return v;
}

bool iris_video_generate(IrisVideo * v, const IrisVideoRequest & r, const std::string & out_raw,
                         const std::function<void(int, int)> & progress, std::string & error) {
    if (!v || !v->ctx) { error = "no model"; return false; }
    if (!sd_ctx_supports_video_generation(v->ctx)) { error = err_of("not a video model"); return false; }
    sd_vid_gen_opt_t * o = sd_vid_gen_opt_create();
    if (!o) { error = "out of memory"; return false; }
    sd_opt_set_string(o, "prompt", r.prompt.c_str());
    if (!r.negative.empty()) sd_opt_set_string(o, "negative_prompt", r.negative.c_str());
    sd_opt_set_int(o, "width", r.width);
    sd_opt_set_int(o, "height", r.height);
    sd_opt_set_int(o, "video_frames", r.frames);
    sd_opt_set_int(o, "fps", r.fps);
    sd_opt_set_int(o, "sample.steps", r.steps);
    sd_opt_set_string(o, "sample.method", "euler");
    sd_opt_set_float(o, "sample.guidance.txt_cfg", r.cfg);
    sd_opt_set_float(o, "sample.flow_shift", r.flow_shift);
    sd_opt_set_int(o, "seed", r.seed);
    // decode in tiles so the VAE fits in phone memory
    sd_opt_set_bool(o, "vae_tiling.enabled", true);
    v->progress = progress;
    sd_cancel_generation(v->ctx, SD_CANCEL_RESET);
    sd_result_t * res = nullptr;
    sd_status_t st = sd_generate_video(v->ctx, o, &res);
    sd_opt_free(o);
    v->progress = nullptr;
    if (st == SD_STATUS_CANCELLED) { error = "cancelled"; sd_result_free(res); return false; }
    if (st != SD_STATUS_OK || !res) { error = err_of("generate"); sd_result_free(res); return false; }
    const sd_video_t * vid = sd_result_get_video(res);
    const sd_tensor_t * t = vid ? vid->data : nullptr;
    if (!t || sd_tensor_type(t) != SD_TENSOR_U8 || sd_tensor_rank(t) != 4 || sd_tensor_dim(t, 0) != 3) {
        error = "no video in result";
        sd_result_free(res);
        return false;
    }
    int w = int(sd_tensor_dim(t, 1)), h = int(sd_tensor_dim(t, 2)), n = int(sd_tensor_dim(t, 3));
    int fps = sd_result_get_fps(res);
    bool ok = iris_video_write_raw(out_raw, static_cast<const unsigned char *>(sd_tensor_data(t)), w, h, n, fps > 0 ? fps : r.fps);
    sd_result_free(res);
    if (!ok) error = "cannot write " + out_raw;
    return ok;
}

void iris_video_cancel(IrisVideo * v) { if (v && v->ctx) sd_cancel_generation(v->ctx, SD_CANCEL_ALL); }

void iris_video_close(IrisVideo * v) {
    if (!v) return;
    if (v->ctx) sd_ctx_free(v->ctx);
    delete v;
}

static void put32(FILE * f, int32_t x) { uint8_t b[4] = {uint8_t(x), uint8_t(x >> 8), uint8_t(x >> 16), uint8_t(x >> 24)}; fwrite(b, 1, 4, f); }

bool iris_video_write_raw(const std::string & path, const unsigned char * rgb_cwht, int w, int h, int t, int fps) {
    if (!rgb_cwht || w <= 0 || h <= 0 || t <= 0) return false;
    FILE * f = std::fopen(path.c_str(), "wb");
    if (!f) return false;
    fwrite("RTAV", 1, 4, f); put32(f, w); put32(f, h); put32(f, t); put32(f, fps);
    // tensor is contiguous C first: index = c + 3*(x + w*(y + h*frame)), i.e. already interleaved RGB rows
    size_t bytes = size_t(w) * h * t * 3;
    bool ok = fwrite(rgb_cwht, 1, bytes, f) == bytes;
    ok = (std::fclose(f) == 0) && ok;
    return ok;
}
