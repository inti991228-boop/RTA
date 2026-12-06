package com.iris.localai.video

import android.content.ContentValues
import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import com.iris.localai.data.DownloadSource
import com.iris.localai.music.MusicListing
import com.iris.localai.util.io.HttpDownload
import com.iris.localai.util.io.ParallelDownload
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection

sealed interface VideoDl {
    data class Downloading(val done: Long, val total: Long) : VideoDl
    data class Failed(val message: String) : VideoDl
}

/** What the clip being made is doing. */
data class VideoBusy(val since: Long, val step: Int = 0, val steps: Int = 0, val encoding: Boolean = false, val cancelling: Boolean = false)

/**
 * Where video models and clips live, downloads, and the loaded model. One clip at a time on one native thread;
 * a clip can be stopped between steps ([cancel]).
 */
class VideoRepository private constructor(private val ctx: Context) {

    companion object {
        @Volatile private var instance: VideoRepository? = null
        fun get(ctx: Context): VideoRepository =
            instance ?: synchronized(this) { instance ?: VideoRepository(ctx.applicationContext).also { instance = it } }
    }

    val downloads = MutableStateFlow<Map<String, VideoDl>>(emptyMap())
    val busy = MutableStateFlow<VideoBusy?>(null)
    val lastError = MutableStateFlow<String?>(null)
    val version = MutableStateFlow(0)

    val modelsDir: File get() = File(ctx.getExternalFilesDir(null) ?: ctx.filesDir, "video-models").apply { mkdirs() }
    val outDir: File get() = File(ctx.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: File(ctx.filesDir, "video"), "RTA").apply { mkdirs() }

    fun file(f: VideoFile) = File(modelsDir, f.saveAs)
    private fun have(f: VideoFile) = file(f).let { it.isFile && it.length() > 0 }
    fun installed(m: VideoModel): Boolean = m.files.all { have(it) }
    fun clips(): List<File> = outDir.listFiles { f -> f.isFile && f.name.endsWith(".mp4") }?.sortedByDescending { it.lastModified() } ?: emptyList()

    fun hosts(source: DownloadSource): List<String> {
        val hf = listOf(DownloadSource.HF_MIRROR, DownloadSource.HUGGING_FACE)
        val order = if (source in hf) listOf(source) + (hf - source) else hf
        return order.map { it.baseUrl }
    }

    /** Downloads every missing file of [m] (resumable); progress is over all of them. Throws with a readable reason. */
    suspend fun download(m: VideoModel, source: DownloadSource, onProgress: (Long, Long) -> Unit) = withContext(Dispatchers.IO) {
        val missing = m.files.filterNot { have(it) }
        val estimate = missing.associateWith { (it.approxGb * 1e9).toLong() }.toMutableMap()
        val got = HashMap<VideoFile, Long>()
        fun report() = onProgress(got.values.sum(), estimate.values.sum())
        for (f in missing) {
            val errors = ArrayList<String>()
            var ok = false
            for (host in hosts(source)) {
                try {
                    val listing = list(host, f.repo, f.dir)
                    val name = VideoPrompts.pickFile(listing.map { it.first }, f.match, f.ext) ?: throw IOException("no file in ${f.repo}/${f.dir}")
                    val size = listing.first { it.first == name }.second
                    estimate[f] = size
                    val target = file(f)
                    val free = modelsDir.usableSpace
                    if (free in 1 until (size - HttpDownload.partFile(target).length() + 256L * 1024 * 1024)) throw IOException("not enough space")
                    ParallelDownload.fetch("$host/${f.repo}/resolve/${VideoCatalog.REVISION}/$name", target, size, { n -> got[f] = n; report() })
                    if (target.length() != size) throw IOException("size mismatch")
                    ok = true
                    break
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    errors += "${host.removePrefix("https://")}: ${e.message ?: e.javaClass.simpleName}"
                }
            }
            if (!ok) throw IOException(errors.joinToString("\n"))
        }
    }

    private fun list(host: String, repo: String, dir: String): List<Pair<String, Long>> {
        val c = HttpDownload.open(VideoPrompts.treeUrl(host, repo, dir), -1, timeoutMs = 20_000)
        try {
            if (c.responseCode != HttpURLConnection.HTTP_OK) throw IOException("HTTP ${c.responseCode}")
            return MusicListing.parse(c.inputStream.bufferedReader().use { it.readText() })
        } finally { c.disconnect() }
    }

    /** Deletes [m]'s files, keeping any another downloaded model still uses (the shared text encoder). */
    fun delete(m: VideoModel) {
        unloadIf(m)
        val keep = VideoCatalog.all.filter { it.id != m.id && installed(it) }.flatMap { it.files }.map { it.saveAs }.toSet()
        m.files.filter { it.saveAs !in keep }.forEach { HttpDownload.partFile(file(it)).delete(); file(it).delete() }
    }

    fun saveToMovies(clip: File): Boolean = runCatching {
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, clip.name)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/RTA")
        }
        val uri = ctx.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return false
        ctx.contentResolver.openOutputStream(uri)?.use { out -> clip.inputStream().use { it.copyTo(out) } } ?: return false
        true
    }.getOrDefault(false)

    // ---- engine

    @OptIn(ExperimentalCoroutinesApi::class)
    private val native = Dispatchers.IO.limitedParallelism(1)
    @Volatile private var handle = 0L
    private var loaded: String? = null

    val engineAvailable: Boolean get() = VideoNative.available

    /** Makes one clip with [m]; returns the MP4. Loads the model first when needed. */
    suspend fun generate(m: VideoModel, req: VideoRequest): File = withContext(native) {
        if (!VideoNative.available) throw IOException("video engine missing")
        if (loaded != m.id) {
            close()
            val err = arrayOfNulls<String>(1)
            val threads = Runtime.getRuntime().availableProcessors().coerceIn(2, 6)
            val h = VideoNative.nativeOpen(file(m.file(VideoPart.DIFFUSION)).path, file(m.file(VideoPart.VAE)).path,
                file(m.file(VideoPart.TEXT)).path, threads, err)
            if (h == 0L) throw IOException(err[0] ?: "load failed")
            handle = h; loaded = m.id
        }
        val raw = File(outDir, ".rendering.rtav")
        val out = File(outDir, VideoPrompts.fileName())
        try {
            val r = VideoNative.nativeGenerate(
                handle, req.prompt, req.negative, req.width, req.height, req.frames, req.steps, 6f, 3f, req.seed, req.fps, raw.path,
            ) { done, total -> busy.value = busy.value?.copy(step = done, steps = total) }
            if (r.startsWith("!")) throw IOException(r.drop(1))
            busy.value = busy.value?.copy(encoding = true)
            Mp4Writer.convert(raw, out)
            out
        } catch (e: Throwable) {
            out.delete()
            throw e
        } finally {
            raw.delete()
        }
    }

    /** Stops the clip being made after its current step. */
    fun cancel() {
        val h = handle
        busy.value = busy.value?.copy(cancelling = true)
        if (h != 0L) VideoNative.nativeCancel(h)
    }

    private fun close() {
        if (handle != 0L) VideoNative.nativeClose(handle)
        handle = 0L; loaded = null
    }

    suspend fun release() = withContext(native) { close() }
    private fun unloadIf(m: VideoModel) { if (loaded == m.id) close() }
}
