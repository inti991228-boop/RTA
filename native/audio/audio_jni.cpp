// JNI for com.iris.localai.music.MusicNative (RTA music engine).
#include <jni.h>
#include <string>
#include <thread>
#include "iris_audio.h"

static std::string str(JNIEnv * env, jstring s) {
    if (!s) return {};
    const char * c = env->GetStringUTFChars(s, nullptr);
    std::string out = c ? c : "";
    if (c) env->ReleaseStringUTFChars(s, c);
    return out;
}

// Errors come back as "!message"; success as the family name (open) or "" (generate).
extern "C" {

JNIEXPORT jlong JNICALL Java_com_iris_localai_music_MusicNative_nativeOpen(JNIEnv * env, jclass, jstring path, jstring family,
                                                                         jint threads, jobjectArray errOut) {
    std::string err;
    IrisMusic * m = iris_music_open(str(env, path), str(env, family), threads > 0 ? threads : int(std::thread::hardware_concurrency()), err);
    if (!m && errOut && env->GetArrayLength(errOut) > 0) env->SetObjectArrayElement(errOut, 0, env->NewStringUTF(err.c_str()));
    return reinterpret_cast<jlong>(m);
}

JNIEXPORT jstring JNICALL Java_com_iris_localai_music_MusicNative_nativeFamily(JNIEnv * env, jclass, jlong h) {
    return env->NewStringUTF(iris_music_family(reinterpret_cast<IrisMusic *>(h)).c_str());
}

JNIEXPORT jstring JNICALL Java_com_iris_localai_music_MusicNative_nativeGenerate(JNIEnv * env, jclass, jlong h, jstring prompt,
        jstring lyrics, jfloat duration, jint steps, jlong seed, jobjectArray keys, jobjectArray values, jstring outWav) {
    IrisMusicRequest req;
    req.prompt = str(env, prompt);
    req.lyrics = str(env, lyrics);
    req.duration_sec = duration;
    req.steps = steps;
    req.seed = seed;
    jsize n = keys && values ? std::min(env->GetArrayLength(keys), env->GetArrayLength(values)) : 0;
    for (jsize i = 0; i < n; i++) {
        auto k = (jstring) env->GetObjectArrayElement(keys, i);
        auto v = (jstring) env->GetObjectArrayElement(values, i);
        req.options.emplace_back(str(env, k), str(env, v));
        env->DeleteLocalRef(k);
        env->DeleteLocalRef(v);
    }
    std::string err;
    double secs = 0;
    bool ok = iris_music_generate(reinterpret_cast<IrisMusic *>(h), req, str(env, outWav), err, &secs);
    return env->NewStringUTF(ok ? "" : ("!" + err).c_str());
}

JNIEXPORT void JNICALL Java_com_iris_localai_music_MusicNative_nativeClose(JNIEnv *, jclass, jlong h) {
    iris_music_close(reinterpret_cast<IrisMusic *>(h));
}

JNIEXPORT jstring JNICALL Java_com_iris_localai_music_MusicNative_nativeVersion(JNIEnv * env, jclass) {
    return env->NewStringUTF((iris_music_version() + "|" + iris_music_families()).c_str());
}

}
