package com.iris.localai.music

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** What the user asked for. */
data class MusicRequest(
    val prompt: String,
    val lyrics: String = "",
    val durationSec: Int,
    val seed: Long = -1,
)

/** Pure rules for the music page (unit-tested). */
object MusicPrompts {
    /** Style presets: label resource key → English prompt words (the models are prompted in English). */
    val STYLES = listOf(
        "lofi" to "lo-fi hip hop, mellow piano, soft drums, warm vinyl texture",
        "pop" to "upbeat pop, bright synths, catchy melody, punchy drums",
        "cinematic" to "cinematic orchestral, strings, epic brass, emotional",
        "ambient" to "ambient, evolving pads, calm, spacious reverb",
        "rock" to "energetic rock, electric guitars, live drums, bass",
        "edm" to "EDM, festival house, big synth leads, four on the floor",
        "jazz" to "smooth jazz, saxophone, upright bass, brushed drums",
        "folk" to "acoustic folk, fingerpicked guitar, warm and intimate",
    )

    /** Duration clamped to what [model] allows. */
    fun duration(model: MusicModel, sec: Int): Int = sec.coerceIn(model.durations.first, model.durations.last)

    /** Prompt sent to the model: the user's text, plus the chosen style words when given. Never blank. */
    fun prompt(text: String, style: String?, model: MusicModel): String {
        val words = STYLES.firstOrNull { it.first == style }?.second
        val t = text.trim()
        val parts = listOfNotNull(t.takeIf { it.isNotEmpty() }, words)
        if (parts.isNotEmpty()) return parts.joinToString(", ")
        return if (model.sfx) "soft rain on a window" else "calm instrumental music"
    }

    /** Lyrics only for families that sing; trimmed, at most [MAX_LYRICS] chars. */
    fun lyrics(model: MusicModel, text: String): String = if (model.lyrics) text.trim().take(MAX_LYRICS) else ""

    /** Extra audio.cpp request options per family. */
    fun options(model: MusicModel, req: MusicRequest): List<Pair<String, String>> = when (model.family) {
        MusicFamily.STABLE_AUDIO -> listOf("truncate_output_to_duration" to "true")
        MusicFamily.ACE_STEP -> buildList {
            if (req.lyrics.isBlank()) add("negative_prompt" to "vocals, singing")
        }
    }

    /** `RTA-music-20261206-153012.wav`. */
    fun fileName(now: Date = Date(), sfx: Boolean = false): String =
        "RTA-${if (sfx) "sfx" else "music"}-" + SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(now) + ".wav"

    /** Picks the GGUF in a folder listing whose name holds every word of [match] (case-insensitive). */
    fun pickFile(names: List<String>, match: List<String>): String? =
        names.filter { it.endsWith(".gguf", true) }
            .firstOrNull { n -> val l = n.substringAfterLast('/').lowercase(); match.all { l.contains(it.lowercase()) } }

    /** mm:ss */
    fun clock(seconds: Long): String = "%d:%02d".format(seconds / 60, seconds % 60)

    const val MAX_LYRICS = 3000
}
