package com.iris.localai.music

/**
 * RTA 音樂：libiris_audio.so = audio.cpp (Apache-2.0) + JNI (native/audio). Built by CI
 * (scripts/build-audio-native.sh); a build without it simply has no music engine ([available] = false).
 */
object MusicNative {
    val available: Boolean by lazy { runCatching { System.loadLibrary("iris_audio") }.isSuccess }

    /** "<audio.cpp version>|<families>" — only call when [available]. */
    @JvmStatic external fun nativeVersion(): String
    /** Handle, or 0 with the reason in errOut[0]. */
    @JvmStatic external fun nativeOpen(path: String, family: String, threads: Int, errOut: Array<String?>): Long
    @JvmStatic external fun nativeFamily(handle: Long): String
    /** "" on success, "!reason" on failure. Blocks until the clip is written (no cancel in audio.cpp's C ABI). */
    @JvmStatic external fun nativeGenerate(
        handle: Long, prompt: String, lyrics: String, durationSec: Float, steps: Int, seed: Long,
        keys: Array<String>, values: Array<String>, outWav: String,
    ): String
    @JvmStatic external fun nativeClose(handle: Long)
}
