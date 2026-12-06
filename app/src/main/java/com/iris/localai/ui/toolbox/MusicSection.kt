package com.iris.localai.ui.toolbox

import android.content.Intent
import android.media.MediaPlayer
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import com.iris.localai.music.MusicCatalog
import com.iris.localai.music.MusicDl
import com.iris.localai.music.MusicModel
import com.iris.localai.music.MusicPrompts
import com.iris.localai.music.MusicRepository
import com.iris.localai.music.MusicRequest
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

/**
 * RTA 工具箱 · 音樂：text → music / sound effects on the phone (audio.cpp: Stable Audio 3, ACE-Step 1.5).
 * Models download from the audio.cpp GGUF repo; clips are WAV files that can be played, shared or saved to Music.
 */
@Composable
internal fun MusicSection(chat: ChatViewModel) {
    val c = Iris.colors
    val ctx = LocalContext.current
    val repo = remember { MusicRepository.get(ctx) }
    val appScope = chat.c.scope
    val downloads by repo.downloads.collectAsState()
    val busySince by repo.busySince.collectAsState()
    val lastError by repo.lastError.collectAsState()
    val version by repo.version.collectAsState()

    var modelId by rememberSaveable { mutableStateOf(MusicCatalog.all.firstOrNull { repo.installed(it) }?.id ?: MusicCatalog.SA3_SMALL_MUSIC.id) }
    val model = MusicCatalog.byId(modelId) ?: MusicCatalog.SA3_SMALL_MUSIC
    var text by rememberSaveable { mutableStateOf("") }
    var lyrics by rememberSaveable { mutableStateOf("") }
    var style by rememberSaveable { mutableStateOf<String?>(null) }
    var duration by remember(modelId) { mutableFloatStateOf(model.defaultDuration.toFloat()) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(busySince) { while (busySince != null) { now = System.currentTimeMillis(); delay(500) } }

    var playing by remember { mutableStateOf<String?>(null) }
    val player = remember { mutableStateOf<MediaPlayer?>(null) }
    fun stop() { player.value?.runCatching { stop(); release() }; player.value = null; playing = null }
    fun play(f: File) {
        stop()
        runCatching {
            player.value = MediaPlayer().apply {
                setDataSource(f.path); setOnCompletionListener { stop() }; prepare(); start()
            }
            playing = f.path
        }
    }
    DisposableEffect(Unit) { onDispose { stop() } }

    fun download(m: MusicModel) {
        appScope.launch {
            repo.downloads.value = repo.downloads.value + (m.id to MusicDl.Downloading(0, 0))
            try {
                repo.download(m, chat.c.settings.current.downloadSource) { d, t ->
                    repo.downloads.value = repo.downloads.value + (m.id to MusicDl.Downloading(d, t))
                }
                repo.downloads.value = repo.downloads.value - m.id
                repo.version.value++
            } catch (e: kotlinx.coroutines.CancellationException) {
                repo.downloads.value = repo.downloads.value - m.id
                throw e
            } catch (e: Exception) {
                repo.downloads.value = repo.downloads.value + (m.id to MusicDl.Failed(e.message ?: ""))
            }
        }
    }

    fun generate() {
        val m = model
        val req = MusicRequest(
            prompt = MusicPrompts.prompt(text, style, m),
            lyrics = MusicPrompts.lyrics(m, lyrics),
            durationSec = MusicPrompts.duration(m, duration.toInt()),
        )
        repo.lastError.value = null
        repo.busySince.value = System.currentTimeMillis()
        appScope.launch {
            try {
                repo.generate(m, req)
                repo.version.value++
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                repo.lastError.value = I18n.s(R.string.rta_music_err, e.message ?: e.javaClass.simpleName)
            } finally {
                repo.busySince.value = null
            }
        }
    }

    // ---- models
    SectionTitle(I18n.s(R.string.rta_music_models))
    SettingsGroup {
        Column(Modifier.padding(IrisDimens.space16), verticalArrangement = Arrangement.spacedBy(IrisDimens.space12)) {
            if (!repo.engineAvailable) Text(I18n.s(R.string.rta_music_no_engine), style = IrisType.caption, color = c.danger)
            Text(I18n.s(R.string.rta_music_models_hint), style = IrisType.caption, color = c.textSecondary)
            MusicCatalog.all.forEach { m ->
                val have = remember(version, downloads) { repo.installed(m) }
                val dl = downloads[m.id]
                val sel = m.id == modelId
                Column(
                    Modifier.fillMaxWidth().clip(IrisRadius.smallShape)
                        .background(if (sel && have) c.accentContainer else c.surfaceVariant)
                        .clickable(enabled = have && busySince == null) { modelId = m.id }
                        .padding(IrisDimens.space12),
                ) {
                    Text(m.name, style = IrisType.body, color = if (sel && have) c.onAccentContainer else c.text)
                    Text(
                        I18n.s(R.string.rta_music_model_meta, String.format(Locale.US, "%.1f", m.approxGb), m.minRamGb, m.license) +
                            if (m.lyrics) " · " + I18n.s(R.string.rta_music_sings) else "",
                        style = IrisType.caption, color = c.textSecondary,
                    )
                    Spacer(Modifier.height(IrisDimens.space8))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(IrisDimens.space8)) {
                        when {
                            dl is MusicDl.Downloading -> Text(
                                if (dl.total > 0) I18n.s(R.string.rta_music_downloading, (dl.done * 100 / dl.total).toInt()) else I18n.s(R.string.rta_music_connecting),
                                style = IrisType.caption, color = c.accent,
                            )
                            have -> {
                                Text(if (sel) I18n.s(R.string.rta_music_in_use) else I18n.s(R.string.rta_music_ready), style = IrisType.caption, color = c.textSecondary)
                                Spacer(Modifier.weight(1f))
                                IrisButton(I18n.s(R.string.rta_music_delete), {
                                    appScope.launch { repo.release(); repo.delete(m); repo.version.value++ }
                                }, compact = true, style = IrisButtonStyle.Outline, enabled = busySince == null, destructive = true)
                            }
                            else -> IrisButton(I18n.s(R.string.rta_music_download), { download(m) }, compact = true, style = IrisButtonStyle.Tonal, icon = IrisIcons.Download)
                        }
                    }
                    if (dl is MusicDl.Failed) {
                        Spacer(Modifier.height(IrisDimens.space6))
                        Text(I18n.s(R.string.rta_music_dl_failed, dl.message), style = IrisType.caption, color = c.danger)
                    }
                }
            }
        }
    }

    // ---- create
    val ready = repo.engineAvailable && repo.installed(model)
    SectionTitle(I18n.s(R.string.rta_music_create))
    SettingsGroup {
        Column(Modifier.padding(IrisDimens.space16)) {
            Text(
                if (ready) I18n.s(R.string.rta_music_using, model.name) else I18n.s(R.string.rta_music_need_model),
                style = IrisType.caption, color = if (ready) c.textSecondary else c.warning,
            )
            Spacer(Modifier.height(IrisDimens.space12))
            if (!model.sfx) {
                Text(I18n.s(R.string.rta_music_style), style = IrisType.caption, color = c.textSecondary)
                Spacer(Modifier.height(IrisDimens.space8))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(IrisDimens.space8)) {
                    MusicPrompts.STYLES.forEach { (id, _) ->
                        val on = id == style
                        Box(
                            Modifier.clip(IrisRadius.pillShape)
                                .background(if (on) c.accentContainer else c.surfaceVariant)
                                .clickable { style = if (on) null else id }
                                .padding(horizontal = IrisDimens.space12, vertical = IrisDimens.space6),
                        ) { Text(styleName(id), style = IrisType.labelSmall, color = if (on) c.onAccentContainer else c.textSecondary) }
                    }
                }
                Spacer(Modifier.height(IrisDimens.space12))
            }
            OutlinedTextField(
                text, { text = it }, colors = irisTextFieldColors(), textStyle = IrisType.body.copy(color = c.text),
                placeholder = { Text(if (model.sfx) I18n.s(R.string.rta_music_sfx_hint) else I18n.s(R.string.rta_music_prompt_hint), color = c.textTertiary) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp, max = 180.dp),
            )
            if (model.lyrics) {
                Spacer(Modifier.height(IrisDimens.space8))
                OutlinedTextField(
                    lyrics, { lyrics = it.take(MusicPrompts.MAX_LYRICS) }, colors = irisTextFieldColors(), textStyle = IrisType.body.copy(color = c.text),
                    placeholder = { Text(I18n.s(R.string.rta_music_lyrics_hint), color = c.textTertiary) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 96.dp, max = 260.dp),
                )
            }
            Text(I18n.s(R.string.rta_music_english), style = IrisType.caption, color = c.textTertiary, modifier = Modifier.padding(top = IrisDimens.space6))
        }
        SliderRow(
            I18n.s(R.string.rta_music_length), duration,
            model.durations.first.toFloat()..model.durations.last.toFloat(),
            I18n.s(R.string.rta_music_seconds, duration.toInt()),
        ) { duration = it }
        Column(Modifier.padding(start = IrisDimens.space16, end = IrisDimens.space16, bottom = IrisDimens.space16)) {
            val since = busySince
            if (since != null) {
                Text(I18n.s(R.string.rta_music_working, MusicPrompts.clock((now - since) / 1000)), style = IrisType.body, color = c.accent)
                Spacer(Modifier.height(IrisDimens.space6))
                Text(I18n.s(R.string.rta_music_working_hint), style = IrisType.caption, color = c.textTertiary)
            } else {
                IrisButton(I18n.s(R.string.rta_music_generate), { generate() }, compact = true, enabled = ready, icon = IrisIcons.Sound)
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
        SectionTitle(I18n.s(R.string.rta_music_clips))
        SettingsGroup {
            Column(Modifier.padding(IrisDimens.space16), verticalArrangement = Arrangement.spacedBy(IrisDimens.space12)) {
                clips.forEach { f ->
                    Column {
                        Text(f.name.removeSuffix(".wav"), style = IrisType.body, color = c.text)
                        Spacer(Modifier.height(IrisDimens.space6))
                        Row(horizontalArrangement = Arrangement.spacedBy(IrisDimens.space8)) {
                            if (playing == f.path) IrisButton(I18n.s(R.string.rta_music_stop), { stop() }, compact = true, style = IrisButtonStyle.Tonal, icon = IrisIcons.Stop)
                            else IrisButton(I18n.s(R.string.rta_music_play), { play(f) }, compact = true, style = IrisButtonStyle.Tonal, icon = IrisIcons.Sound)
                            IrisButton(I18n.s(R.string.rta_music_share), {
                                runCatching {
                                    val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
                                    ctx.startActivity(
                                        Intent.createChooser(
                                            Intent(Intent.ACTION_SEND).setType("audio/wav").putExtra(Intent.EXTRA_STREAM, uri)
                                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null,
                                        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                }
                            }, compact = true, style = IrisButtonStyle.Outline, icon = IrisIcons.Share)
                            IrisButton(I18n.s(R.string.rta_music_save), {
                                val ok = repo.saveToMusic(f)
                                android.widget.Toast.makeText(ctx, if (ok) I18n.s(R.string.rta_music_saved) else I18n.s(R.string.rta_music_save_failed), android.widget.Toast.LENGTH_SHORT).show()
                            }, compact = true, style = IrisButtonStyle.Outline, icon = IrisIcons.Download)
                        }
                        Spacer(Modifier.width(0.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun styleName(id: String): String = when (id) {
    "lofi" -> I18n.s(R.string.rta_music_style_lofi)
    "pop" -> I18n.s(R.string.rta_music_style_pop)
    "cinematic" -> I18n.s(R.string.rta_music_style_cinematic)
    "ambient" -> I18n.s(R.string.rta_music_style_ambient)
    "rock" -> I18n.s(R.string.rta_music_style_rock)
    "edm" -> I18n.s(R.string.rta_music_style_edm)
    "jazz" -> I18n.s(R.string.rta_music_style_jazz)
    else -> I18n.s(R.string.rta_music_style_folk)
}
