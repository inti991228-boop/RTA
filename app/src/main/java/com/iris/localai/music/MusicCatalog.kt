package com.iris.localai.music

/** How a music model is used. */
enum class MusicFamily(val id: String) { STABLE_AUDIO("stable_audio"), ACE_STEP("ace_step") }

/**
 * One downloadable music model from the audio.cpp GGUF repo (audio-cpp/audio.cpp-gguf on Hugging Face).
 * The exact file is found at download time by listing [dir] and taking the first `.gguf` whose name contains
 * every [match] word (case-insensitive), so a renamed upload in that folder still works.
 */
data class MusicModel(
    val id: String,
    val name: String,
    val family: MusicFamily,
    val dir: String,
    val match: List<String>,
    /** Approximate size for the list (the real size comes from the server). */
    val approxGb: Double,
    /** RAM the phone should have, GB. */
    val minRamGb: Int,
    val lyrics: Boolean,
    val sfx: Boolean = false,
    val durations: IntRange,
    val defaultDuration: Int,
    val defaultSteps: Int,
    val license: String,
) {
    /** File name it is saved as under the music models folder. */
    val fileName: String get() = "$id.gguf"
}

object MusicCatalog {
    const val REPO = "audio-cpp/audio.cpp-gguf"
    const val REVISION = "main"

    val SA3_SMALL_MUSIC = MusicModel(
        id = "sa3-small-music", name = "Stable Audio 3 Small · Music", family = MusicFamily.STABLE_AUDIO,
        dir = "Stable-Audio-3-Small-Music-GGUF", match = listOf("small", "music", "q8_0"),
        approxGb = 1.7, minRamGb = 6, lyrics = false, durations = 5..60, defaultDuration = 20, defaultSteps = 8,
        license = "Stability AI Community License",
    )
    val SA3_SMALL_SFX = MusicModel(
        id = "sa3-small-sfx", name = "Stable Audio 3 Small · SFX", family = MusicFamily.STABLE_AUDIO,
        dir = "Stable-Audio-3-Small-SFX-GGUF", match = listOf("small", "sfx", "q8_0"),
        approxGb = 1.7, minRamGb = 6, lyrics = false, sfx = true, durations = 1..20, defaultDuration = 6, defaultSteps = 8,
        license = "Stability AI Community License",
    )
    val ACE_STEP_TURBO = MusicModel(
        id = "ace-step-1.5-turbo", name = "ACE-Step 1.5 Turbo", family = MusicFamily.ACE_STEP,
        dir = "ACE-Step1.5-GGUF/turbo", match = listOf("turbo", "q8_0"),
        approxGb = 6.2, minRamGb = 12, lyrics = true, durations = 10..120, defaultDuration = 30, defaultSteps = 8,
        license = "ACE-Step (Apache-2.0)",
    )

    val all = listOf(SA3_SMALL_MUSIC, SA3_SMALL_SFX, ACE_STEP_TURBO)

    fun byId(id: String?): MusicModel? = all.firstOrNull { it.id == id }
}
