package com.iris.localai.video

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Size choices on the video page: short side x long side, landscape. */
enum class VideoSize(val id: String, val w: Int, val h: Int) {
    SMALL("small", 384, 224), MEDIUM("medium", 480, 320), LARGE("large", 832, 480)
}

data class VideoRequest(
    val prompt: String,
    val negative: String,
    val width: Int,
    val height: Int,
    val frames: Int,
    val steps: Int,
    val fps: Int = VideoPrompts.FPS,
    val seed: Long = -1,
)

/** Pure helpers for the video page (unit-tested). */
object VideoPrompts {
    const val FPS = 16
    const val MAX_PROMPT = 1000

    /** Wan's own default negative prompt (from the Wan 2.1 / 2.2 reference settings). */
    const val NEGATIVE = "色调艳丽，过曝，静态，细节模糊不清，字幕，风格，作品，画作，画面，静止，整体发灰，最差质量，低质量，JPEG压缩残留，丑陋的，残缺的，多余的手指，画得不好的手部，画得不好的脸部，畸形的，毁容的，形态畸形的肢体，手指融合，静止不动的画面，杂乱的背景，三条腿，背景人很多，倒着走"

    /** Wan needs 4n+1 frames: the count for about [seconds] at [fps], at least 5. */
    fun frames(seconds: Float, fps: Int = FPS): Int {
        val n = Math.round(seconds * fps / 4f).coerceAtLeast(1)
        return n * 4 + 1
    }

    /** Seconds a clip of [frames] lasts. */
    fun seconds(frames: Int, fps: Int = FPS): Float = frames.toFloat() / fps

    /** Rounds a side down to the model's step (never below one step). */
    fun snap(px: Int, step: Int): Int = (px / step).coerceAtLeast(1) * step

    /** Width x height for [size], [portrait] or landscape, fitted to [m]. */
    fun dims(m: VideoModel, size: VideoSize, portrait: Boolean): Pair<Int, Int> {
        val w = snap(size.w, m.sizeStep); val h = snap(size.h, m.sizeStep)
        return if (portrait) h to w else w to h
    }

    fun request(m: VideoModel, prompt: String, size: VideoSize, portrait: Boolean, seconds: Float, steps: Int = m.defaultSteps): VideoRequest {
        val (w, h) = dims(m, size, portrait)
        return VideoRequest(prompt.trim().take(MAX_PROMPT), NEGATIVE, w, h, frames(seconds), steps)
    }

    /** First name in [names] ending in [ext] whose file name contains every [match] word (case-insensitive). */
    fun pickFile(names: List<String>, match: List<String>, ext: String): String? =
        names.filter { it.endsWith(ext, true) }
            .firstOrNull { n -> val l = n.substringAfterLast('/').lowercase(); match.all { l.contains(it.lowercase()) } }

    /** Tree API path for [dir] of [repo] ("" = repo root). */
    fun treeUrl(host: String, repo: String, dir: String): String =
        "$host/api/models/$repo/tree/${VideoCatalog.REVISION}" + if (dir.isEmpty()) "" else "/$dir"

    fun fileName(now: Date = Date()): String = "RTA-video-" + SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(now) + ".mp4"

    /** "3:07" */
    fun clock(seconds: Long): String = "%d:%02d".format(seconds / 60, seconds % 60)

    /** Remaining time from steps done so far, or null before the first step. */
    fun eta(elapsedMs: Long, done: Int, total: Int): Long? =
        if (done <= 0 || total <= 0 || done >= total) null else elapsedMs * (total - done) / done / 1000
}
