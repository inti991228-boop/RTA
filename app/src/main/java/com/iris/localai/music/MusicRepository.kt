package com.iris.localai.music

import android.content.ContentValues
import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import com.iris.localai.data.DownloadSource
import com.iris.localai.util.io.HttpDownload
import com.iris.localai.util.io.ParallelDownload
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection

/** Download states for one music model. */
sealed interface MusicDl {
    data class Downloading(val done: Long, val total: Long) : MusicDl
    data class Failed(val message: String) : MusicDl
}

/**
 * Where music models and clips live, downloads, and the loaded model. Generation runs on one native thread;
 * audio.cpp's C ABI cannot stop a clip half way, so the page keeps clips short by default.
 */
class MusicRepository private constructor(private val ctx: Context) {

    companion object {
        @Volatile private var instance: MusicRepository? = null
        fun get(ctx: Context): MusicRepository =
            instance ?: synchronized(this) { instance ?: MusicRepository(ctx.applicationContext).also { instance = it } }
    }

    // ---- page state that outlives the page (downloads and a clip keep going when it is left)
    val downloads = kotlinx.coroutines.flow.MutableStateFlow<Map<String, MusicDl>>(emptyMap())
    /** Start time (ms) of the clip being generated, null when idle. */
    val busySince = kotlinx.coroutines.flow.MutableStateFlow<Long?>(null)
    val lastError = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
    /** Bumped when clips or installed models change. */
    val version = kotlinx.coroutines.flow.MutableStateFlow(0)

    val modelsDir: File get() = File(ctx.getExternalFilesDir(null) ?: ctx.filesDir, "music-models").apply { mkdirs() }
    val outDir: File get() = File(ctx.getExternalFilesDir(Environment.DIRECTORY_MUSIC) ?: File(ctx.filesDir, "music"), "RTA").apply { mkdirs() }

    fun file(m: MusicModel) = File(modelsDir, m.fileName)
    fun installed(m: MusicModel): Boolean = file(m).let { it.isFile && it.length() > 0 }
    fun clips(): List<File> = outDir.listFiles { f -> f.isFile && f.name.endsWith(".wav") }?.sortedByDescending { it.lastModified() } ?: emptyList()

    /** Hosts to try for Hugging Face files, the chosen one first (ModelScope has no copy of this repo). */
    fun hosts(source: DownloadSource): List<String> {
        val hf = listOf(DownloadSource.HF_MIRROR, DownloadSource.HUGGING_FACE)
        val order = if (source in hf) listOf(source) + (hf - source) else hf
        return order.map { it.baseUrl }
    }

    /** Downloads [m] (resumable). Throws with a readable reason. */
    suspend fun download(m: MusicModel, source: DownloadSource, onProgress: (Long, Long) -> Unit) = withContext(Dispatchers.IO) {
        val target = file(m)
        val errors = ArrayList<String>()
        for (host in hosts(source)) {
            try {
                val listing = list(host, m.dir)
                val name = MusicPrompts.pickFile(listing.map { it.first }, m.match) ?: throw IOException("no file in ${m.dir}")
                val size = listing.first { it.first == name }.second
                val free = modelsDir.usableSpace
                if (free in 1 until (size - HttpDownload.partFile(target).length() + 256L * 1024 * 1024)) throw IOException("not enough space")
                val url = "$host/${MusicCatalog.REPO}/resolve/${MusicCatalog.REVISION}/$name"
                ParallelDownload.fetch(url, target, size, { got -> onProgress(got, size) })
                if (target.length() != size) throw IOException("size mismatch")
                return@withContext
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                errors += "${host.removePrefix("https://")}: ${e.message ?: e.javaClass.simpleName}"
            }
        }
        throw IOException(errors.joinToString("\n"))
    }

    /** (path, size) of the files in [dir] of the repo, via the Hugging Face tree API. */
    private fun list(host: String, dir: String): List<Pair<String, Long>> {
        val c = HttpDownload.open("$host/api/models/${MusicCatalog.REPO}/tree/${MusicCatalog.REVISION}/$dir", -1, timeoutMs = 20_000)
        try {
            if (c.responseCode != HttpURLConnection.HTTP_OK) throw IOException("HTTP ${c.responseCode}")
            return MusicListing.parse(c.inputStream.bufferedReader().use { it.readText() })
        } finally { c.disconnect() }
    }

    fun delete(m: MusicModel): Boolean {
        unloadIf(m)
        HttpDownload.partFile(file(m)).delete()
        return file(m).delete()
    }

    /** Copies a clip into the shared Music/RTA folder (MediaStore, no permission). Returns false on failure. */
    fun saveToMusic(clip: File): Boolean = runCatching {
        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, clip.name)
            put(MediaStore.Audio.Media.MIME_TYPE, "audio/wav")
            put(MediaStore.Audio.Media.RELATIVE_PATH, Environment.DIRECTORY_MUSIC + "/RTA")
        }
        val uri = ctx.contentResolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values) ?: return false
        ctx.contentResolver.openOutputStream(uri)?.use { out -> clip.inputStream().use { it.copyTo(out) } } ?: return false
        true
    }.getOrDefault(false)

    // ---- engine

    @OptIn(ExperimentalCoroutinesApi::class)
    private val native = Dispatchers.IO.limitedParallelism(1)
    private var handle = 0L
    private var loaded: String? = null

    val engineAvailable: Boolean get() = MusicNative.available

    /** Generates one clip with [m]; returns the WAV file. Loads the model first when needed. */
    suspend fun generate(m: MusicModel, req: MusicRequest): File = withContext(native) {
        if (!MusicNative.available) throw IOException("music engine missing")
        if (loaded != m.id) {
            close()
            val err = arrayOfNulls<String>(1)
            val threads = Runtime.getRuntime().availableProcessors().coerceIn(2, 4)
            val h = MusicNative.nativeOpen(file(m).path, m.family.id, threads, err)
            if (h == 0L) throw IOException(err[0] ?: "load failed")
            handle = h; loaded = m.id
        }
        val out = File(outDir, MusicPrompts.fileName(sfx = m.sfx))
        val opts = MusicPrompts.options(m, req)
        val r = MusicNative.nativeGenerate(
            handle, req.prompt, req.lyrics, req.durationSec.toFloat(), m.defaultSteps, req.seed,
            opts.map { it.first }.toTypedArray(), opts.map { it.second }.toTypedArray(), out.path,
        )
        if (r.startsWith("!")) { out.delete(); throw IOException(r.drop(1)) }
        out
    }

    private fun close() {
        if (handle != 0L) MusicNative.nativeClose(handle)
        handle = 0L; loaded = null
    }

    /** Frees the model (leaving the page, deleting it). */
    suspend fun release() = withContext(native) { close() }
    private fun unloadIf(m: MusicModel) { if (loaded == m.id) close() }
}

/** Parses the Hugging Face tree API answer (a JSON array) into (path, size) for files. Pure (no org.json). */
object MusicListing {
    fun parse(json: String): List<Pair<String, Long>> {
        val out = ArrayList<Pair<String, Long>>()
        for (obj in Regex("\\{[^{}]*(?:\\{[^{}]*\\}[^{}]*)*\\}").findAll(json)) {
            val s = obj.value
            if (!Regex("\"type\"\\s*:\\s*\"file\"").containsMatchIn(s)) continue
            val path = Regex("\"path\"\\s*:\\s*\"([^\"]+)\"").find(s)?.groupValues?.get(1) ?: continue
            // top-level "size" (the lfs object repeats it; both are the file size)
            val size = Regex("\"size\"\\s*:\\s*(\\d+)").find(s)?.groupValues?.get(1)?.toLongOrNull() ?: continue
            out += path to size
        }
        return out
    }
}
