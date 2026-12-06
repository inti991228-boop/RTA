// JNI for com.iris.localai.video.VideoNative (RTA video engine).
#include <jni.h>
#include <string>
#include "iris_video.h"

static std::string str(JNIEnv * env, jstring s) {
    if (!s) return {};
    const char * c = env->GetStringUTFChars(s, nullptr);
    std::string out = c ? c : "";
    if (c) env->ReleaseStringUTFChars(s, c);
    return out;
}

extern "C" {

JNIEXPORT jlong JNICALL Java_com_iris_localai_video_VideoNative_nativeOpen(JNIEnv * env, jclass, jstring diffusion, jstring vae,
                                                                         jstring t5, jint threads, jobjectArray errOut) {
    IrisVideoModel m;
    m.diffusion = str(env, diffusion); m.vae = str(env, vae); m.t5 = str(env, t5); m.threads = threads;
    std::string err;
    IrisVideo * v = iris_video_open(m, err);
    if (!v && errOut && env->GetArrayLength(errOut) > 0) env->SetObjectArrayElement(errOut, 0, env->NewStringUTF(err.c_str()));
    return reinterpret_cast<jlong>(v);
}

// progress: an object with `void onStep(int done, int total)`; may be null.
JNIEXPORT jstring JNICALL Java_com_iris_localai_video_VideoNative_nativeGenerate(JNIEnv * env, jclass, jlong h, jstring prompt,
        jstring negative, jint width, jint height, jint frames, jint steps, jfloat cfg, jfloat flowShift, jlong seed, jint fps,
        jstring outRaw, jobject progress) {
    IrisVideoRequest r;
    r.prompt = str(env, prompt); r.negative = str(env, negative);
    r.width = width; r.height = height; r.frames = frames; r.steps = steps; r.cfg = cfg; r.flow_shift = flowShift;
    r.seed = seed; r.fps = fps;
    jmethodID onStep = nullptr;
    if (progress) {
        jclass cls = env->GetObjectClass(progress);
        onStep = env->GetMethodID(cls, "onStep", "(II)V");
        env->DeleteLocalRef(cls);
    }
    // the callback runs on this (calling) thread, so env stays valid
    auto cb = [&](int done, int total) {
        if (progress && onStep) {
            env->CallVoidMethod(progress, onStep, done, total);
            if (env->ExceptionCheck()) env->ExceptionClear();
        }
    };
    std::string err;
    bool ok = iris_video_generate(reinterpret_cast<IrisVideo *>(h), r, str(env, outRaw), cb, err);
    return env->NewStringUTF(ok ? "" : ("!" + err).c_str());
}

JNIEXPORT void JNICALL Java_com_iris_localai_video_VideoNative_nativeCancel(JNIEnv *, jclass, jlong h) {
    iris_video_cancel(reinterpret_cast<IrisVideo *>(h));
}

JNIEXPORT void JNICALL Java_com_iris_localai_video_VideoNative_nativeClose(JNIEnv *, jclass, jlong h) {
    iris_video_close(reinterpret_cast<IrisVideo *>(h));
}

}
