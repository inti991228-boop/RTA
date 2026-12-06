package com.iris.localai.ui.toolbox

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.iris.localai.I18n
import com.iris.localai.R
import com.iris.localai.ui.chat.ChatViewModel
import com.iris.localai.ui.components.IrisButton
import com.iris.localai.ui.components.IrisButtonStyle
import com.iris.localai.ui.components.SectionTitle
import com.iris.localai.ui.components.SettingsGroup
import com.iris.localai.ui.components.SliderRow
import com.iris.localai.ui.components.irisTextFieldColors
import com.iris.localai.ui.icons.IrisIcons
import com.iris.localai.ui.theme.Iris
import com.iris.localai.ui.theme.IrisDimens
import com.iris.localai.ui.theme.IrisRadius
import com.iris.localai.ui.theme.IrisType
import com.iris.localai.video.VideoBusy
import com.iris.localai.video.VideoCatalog
import com.iris.localai.video.VideoDl
import com.iris.localai.video.VideoModel
import com.iris.localai.video.VideoPrompts
import com.iris.localai.video.VideoRepository
import com.iris.localai.video.VideoSize
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

/**
 * RTA 工具箱 · 影片：text → short video on the phone (stable-diffusion.cpp with Wan 2.1 1.3B / Wan 2.2 5B).
 * Clips are saved as MP4 and can be played, shared or saved to Movies.
 */
@Composable
internal fun VideoSection(chat: ChatViewModel) {
    val c = Iris.colors
    val ctx = LocalContext.current
    val repo = remember { VideoRepository.get(ctx) }
    val appScope = chat.c.scope
    val downloads by repo.downloads.collectAsState()
    val busy by repo.busy.collectAsState()
    val lastError by repo.lastError.collectAsState()
    val version by repo.version.collectAsState()

    var modelId by rememberSaveable { mutableStateOf(VideoCatalog.all.firstOrNull { repo.installed(it) }?.id ?: VideoCatalog.WAN21_1_3B.id) }
    val model = VideoCatalog.byId(modelId) ?: VideoCatalog.WAN21_1_3B
    var text by rememberSaveable { mutableStateOf("") }
    var sizeId by rememberSaveable { mutableStateOf(VideoSize.SMALL.id) }
    var portrait by rememberSaveable { mutableStateOf(false) }
    var seconds by rememberSaveable { mutableFloatStateOf(2f) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(busy != null) { while (repo.busy.value != null) { now = System.currentTimeMillis(); delay(500) } }

    fun download(m: VideoModel) {
        appScope.launch {
            repo.downloads.value = repo.downloads.value + (m.id to VideoDl.Downloading(0, 0))
            try {
                repo.download(m, chat.c.settings.current.downloadSource) { d, t ->
                    repo.downloads.value = repo.downloads.value + (m.id to VideoDl.Downloading(d, t))
                }
                repo.downloads.value = repo.downloads.value - m.id
                repo.version.value++
            } catch (e: kotlinx.coroutines.CancellationException) {
                repo.downloads.value = repo.downloads.value - m.id
                throw e
            } catch (e: Exception) {
                repo.downloads.value = repo.downloads.value + (m.id to VideoDl.Failed(e.message ?: ""))
            }
        }
    }

    fun generate() {
        val m = model
        val size = VideoSize.entries.firstOrNull { it.id == sizeId } ?: VideoSize.SMALL
        val req = VideoPrompts.request(m, text, size, portrait, seconds)
        repo.lastError.value = null
        repo.busy.value = VideoBusy(System.currentTimeMillis())
        appScope.launch {
            try {
                repo.generate(m, req)
                repo.version.value++
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                repo.lastError.value = if (repo.busy.value?.cancelling == true) I18n.s(R.string.rta_video_cancelled)
                else I18n.s(R.string.rta_video_err, e.message ?: e.javaClass.simpleName)
            } finally {
                repo.busy.value = null
            }
        }
    }

    // ---- models
    SectionTitle(I18n.s(R.string.rta_video_models))
    SettingsGroup {
        Column(Modifier.padding(IrisDimens.space16), verticalArrangement = Arrangement.spacedBy(IrisDimens.space12)) {
            if (!repo.engineAvailable) Text(I18n.s(R.string.rta_video_no_engine), style = IrisType.caption, color = c.danger)
            Text(I18n.s(R.string.rta_video_models_hint), style = IrisType.caption, color = c.textSecondary)
            VideoCatalog.all.forEach { m ->
                val have = remember(version, downloads) { repo.installed(m) }
                val dl = downloads[m.id]
                val sel = m.id == modelId
                Column(
                    Modifier.fillMaxWidth().clip(IrisRadius.smallShape)
                        .background(if (sel && have) c.accentContainer else c.surfaceVariant)
                        .clickable(enabled = have && busy == null) { modelId = m.id }
                        .padding(IrisDimens.space12),
                ) {
                    Text(m.name, style = IrisType.body, color = if (sel && have) c.onAccentContainer else c.text)
                    Text(
                        I18n.s(R.string.rta_video_model_meta, String.format(Locale.US, "%.1f", m.approxGb), m.minRamGb, m.license),
                        style = IrisType.caption, color = c.textSecondary,
                    )
                    Spacer(Modifier.height(IrisDimens.space8))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(IrisDimens.space8)) {
                        when {
                            dl is VideoDl.Downloading -> Text(
                                if (dl.total > 0) I18n.s(R.string.rta_video_downloading, (dl.done * 100 / dl.total).toInt().coerceIn(0, 100))
                                else I18n.s(R.string.rta_video_connecting),
                                style = IrisType.caption, color = c.accent,
                            )
                            have -> {
                                Text(if (sel) I18n.s(R.string.rta_video_in_use) else I18n.s(R.string.rta_video_ready), style = IrisType.caption, color = c.textSecondary)
                                Spacer(Modifier.weight(1f))
                                IrisButton(I18n.s(R.string.rta_video_delete), {
                                    appScope.launch { repo.release(); repo.delete(m); repo.version.value++ }
                                }, compact = true, style = IrisButtonStyle.Outline, enabled = busy == null, destructive = true)
                            }
                            else -> IrisButton(I18n.s(R.string.rta_video_download), { download(m) }, compact = true, style = IrisButtonStyle.Tonal, icon = IrisIcons.Download)
                        }
                    }
                    if (dl is VideoDl.Failed) {
                        Spacer(Modifier.height(IrisDimens.space6))
                        Text(I18n.s(R.string.rta_video_dl_failed, dl.message), style = IrisType.caption, color = c.danger)
                    }
                }
            }
        }
    }

    // ---- create
    val installed = remember(version, modelId) { repo.installed(model) }
    val ready = repo.engineAvailable && installed
    SectionTitle(I18n.s(R.string.rta_video_create))
    SettingsGroup {
        Column(Modifier.padding(IrisDimens.space16)) {
            Text(
                if (ready) I18n.s(R.string.rta_video_using, model.name) else I18n.s(R.string.rta_video_need_model),
                style = IrisType.caption, color = if (ready) c.textSecondary else c.warning,
            )
            Spacer(Modifier.height(IrisDimens.space12))
            OutlinedTextField(
                text, { text = it.take(VideoPrompts.MAX_PROMPT) }, colors = irisTextFieldColors(), textStyle = IrisType.body.copy(color = c.text),
                placeholder = { Text(I18n.s(R.string.rta_video_prompt_hint), color = c.textTertiary) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp, max = 180.dp),
            )
            Text(I18n.s(R.string.rta_video_english), style = IrisType.caption, color = c.textTertiary, modifier = Modifier.padding(top = IrisDimens.space6))
            Spacer(Modifier.height(IrisDimens.space12))
            Text(I18n.s(R.string.rta_video_size), style = IrisType.caption, color = c.textSecondary)
            Spacer(Modifier.height(IrisDimens.space8))
            Row(horizontalArrangement = Arrangement.spacedBy(IrisDimens.space8)) {
                VideoSize.entries.forEach { s ->
                    val (w, h) = VideoPrompts.dims(model, s, portrait)
                    Chip("${sizeName(s)} ${w}×$h", s.id == sizeId) { sizeId = s.id }
                }
            }
            Spacer(Modifier.height(IrisDimens.space8))
            Chip(I18n.s(R.string.rta_video_portrait), portrait) { portrait = !portrait }
        }
        SliderRow(
            I18n.s(R.string.rta_video_length), seconds, 1f..5f,
            I18n.s(R.string.rta_video_seconds, String.format(Locale.US, "%.1f", VideoPrompts.seconds(VideoPrompts.frames(seconds)))),
        ) { seconds = it }
        Column(Modifier.padding(start = IrisDimens.space16, end = IrisDimens.space16, bottom = IrisDimens.space16)) {
            val b = busy
            if (b != null) {
                val elapsed = now - b.since
                val line = when {
                    b.cancelling -> I18n.s(R.string.rta_video_cancelling)
                    b.encoding -> I18n.s(R.string.rta_video_encoding)
                    b.steps > 0 -> I18n.s(R.string.rta_video_step, b.step, b.steps, VideoPrompts.clock(elapsed / 1000)) +
                        (VideoPrompts.eta(elapsed, b.step, b.steps)?.let { "  ·  " + I18n.s(R.string.rta_video_eta, VideoPrompts.clock(it)) } ?: "")
                    else -> I18n.s(R.string.rta_video_loading, VideoPrompts.clock(elapsed / 1000))
                }
                Text(line, style = IrisType.body, color = c.accent)
                Spacer(Modifier.height(IrisDimens.space8))
                if (b.steps > 0 && !b.encoding) LinearProgressIndicator(progress = { b.step.toFloat() / b.steps }, modifier = Modifier.fillMaxWidth(), color = c.accent, trackColor = c.surfaceVariant)
                else LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = c.accent, trackColor = c.surfaceVariant)
                Spacer(Modifier.height(IrisDimens.space8))
                Text(I18n.s(R.string.rta_video_working_hint), style = IrisType.caption, color = c.textTertiary)
                Spacer(Modifier.height(IrisDimens.space8))
                IrisButton(I18n.s(R.string.rta_video_cancel), { repo.cancel() }, compact = true, style = IrisButtonStyle.Outline,
                    enabled = !b.cancelling && !b.encoding, icon = IrisIcons.Stop)
            } else {
                IrisButton(I18n.s(R.string.rta_video_generate), { generate() }, compact = true, enabled = ready && text.isNotBlank(), icon = IrisIcons.Video)
            }
            lastError?.let {
                Spacer(Modifier.height(IrisDimens.space8))
                Text(it, style = IrisType.caption, color = c.danger)
            }
        }
    }

    // ---- clips
    val clips = remember(version) { repo.clips().take(20) }
    if (clips.isNotEmpty()) {
        SectionTitle(I18n.s(R.string.rta_video_clips))
        SettingsGroup {
            Column(Modifier.padding(IrisDimens.space16), verticalArrangement = Arrangement.spacedBy(IrisDimens.space12)) {
                clips.forEach { f -> ClipRow(f, repo) }
            }
        }
    }
}

@Composable
private fun ClipRow(f: File, repo: VideoRepository) {
    val c = Iris.colors
    val ctx = LocalContext.current
    fun uri() = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
    Column {
        Text(f.name.removeSuffix(".mp4"), style = IrisType.body, color = c.text)
        Spacer(Modifier.height(IrisDimens.space6))
        Row(horizontalArrangement = Arrangement.spacedBy(IrisDimens.space8)) {
            IrisButton(I18n.s(R.string.rta_video_play), {
                runCatching {
                    ctx.startActivity(
                        Intent(Intent.ACTION_VIEW).setDataAndType(uri(), "video/mp4")
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
            }, compact = true, style = IrisButtonStyle.Tonal, icon = IrisIcons.Video)
            IrisButton(I18n.s(R.string.rta_video_share), {
                runCatching {
                    ctx.startActivity(
                        Intent.createChooser(
                            Intent(Intent.ACTION_SEND).setType("video/mp4").putExtra(Intent.EXTRA_STREAM, uri())
                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null,
                        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
            }, compact = true, style = IrisButtonStyle.Outline, icon = IrisIcons.Share)
            IrisButton(I18n.s(R.string.rta_video_save), {
                val ok = repo.saveToMovies(f)
                android.widget.Toast.makeText(ctx, if (ok) I18n.s(R.string.rta_video_saved) else I18n.s(R.string.rta_video_save_failed), android.widget.Toast.LENGTH_SHORT).show()
            }, compact = true, style = IrisButtonStyle.Outline, icon = IrisIcons.Download)
        }
    }
}

@Composable
private fun Chip(label: String, on: Boolean, onClick: () -> Unit) {
    val c = Iris.colors
    Box(
        Modifier.clip(IrisRadius.pillShape)
            .background(if (on) c.accentContainer else c.surfaceVariant)
            .clickable(onClick = onClick)
            .padding(horizontal = IrisDimens.space12, vertical = IrisDimens.space6),
    ) { Text(label, style = IrisType.labelSmall, color = if (on) c.onAccentContainer else c.textSecondary) }
}

@Composable
private fun sizeName(s: VideoSize): String = when (s) {
    VideoSize.SMALL -> I18n.s(R.string.rta_video_size_small)
    VideoSize.MEDIUM -> I18n.s(R.string.rta_video_size_medium)
    VideoSize.LARGE -> I18n.s(R.string.rta_video_size_large)
}
