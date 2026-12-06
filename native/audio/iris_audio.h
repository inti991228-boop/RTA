// RTA music engine: a small wrapper over audio.cpp's C ABI (include/audiocpp.h, Apache-2.0).
// Loads one music model (Stable Audio 3 / ACE-Step GGUF), generates a clip and writes a 16-bit WAV.
#pragma once
#include <string>
#include <vector>

struct IrisMusic;

// Opens the model at [path] (a GGUF file or a package folder). [family] may be empty (auto-detect).
// Returns null and sets [error] on failure.
IrisMusic * iris_music_open(const std::string & path, const std::string & family, int threads, std::string & error);

// Family audio.cpp chose for the model ("stable_audio", "ace_step", ...).
std::string iris_music_family(const IrisMusic * m);

struct IrisMusicRequest {
    std::string prompt;
    std::string lyrics;          // ACE-Step only; ignored by other families
    float duration_sec = 30.0f;
    int steps = 0;               // 0 = model default
    long long seed = -1;         // < 0 = random
    std::vector<std::pair<std::string, std::string>> options; // extra request options
};

// Generates one clip and writes it to [out_wav]. Returns false and sets [error] on failure.
bool iris_music_generate(IrisMusic * m, const IrisMusicRequest & req, const std::string & out_wav, std::string & error,
                         double * out_seconds = nullptr);

void iris_music_close(IrisMusic * m);

// audio.cpp build version and the families this build can load (comma separated).
std::string iris_music_version();
std::string iris_music_families();

// Writes interleaved float PCM as a 16-bit PCM WAV. Exposed for tests.
bool iris_write_wav16(const std::string & path, const float * samples, size_t frames, int sample_rate, int channels);
