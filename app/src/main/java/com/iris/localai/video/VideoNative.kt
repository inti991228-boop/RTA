package com.iris.localai.video

/**
 * RTA 影片：libiris_video.so = stable-diffusion.cpp (MIT) + JNI (native/video). Built by CI
 * (scripts/build-video-native.sh); a build without it simply has no video engine ([available] = false).
 */
object VideoNative {
    val available: Boolean by lazy { runCatching { System.loadLibrary("iris_video") }.isSuccess }

    /** Called on the generating thread after each sampling step. */
    fun interface Progress { fun onStep(done: Int, total: Int) }

    /** Handle, or 0 with the reason in errOut[0]. */
    @JvmStatic external fun nativeOpen(diffusion: String, vae: String, t5: String, threads: Int, errOut: Array<String?>): Long
    /** "" on success, "!reason" on failure ("!cancelled" after [nativeCancel]). Writes an RTAV file to [outRaw]. */
    @JvmStatic external fun nativeGenerate(
        handle: Long, prompt: String, negative: String, width: Int, height: Int, frames: Int, steps: Int,
        cfg: Float, flowShift: Float, seed: Long, fps: Int, outRaw: String, progress: Progress?,
    ): String
    /** Safe from any thread while [nativeGenerate] runs. */
    @JvmStatic external fun nativeCancel(handle: Long)
    @JvmStatic external fun nativeClose(handle: Long)
}
