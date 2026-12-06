package com.iris.localai.ui.toolbox

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import com.iris.localai.I18n
import com.iris.localai.R
import com.iris.localai.ocr.OcrMode
import com.iris.localai.ocr.OcrRunner
import com.iris.localai.ocr.ScanSource
import com.iris.localai.ui.chat.ChatViewModel
import com.iris.localai.ui.components.IrisButton
import com.iris.localai.ui.components.IrisButtonStyle
import com.iris.localai.ui.components.SectionTitle
import com.iris.localai.ui.components.SettingsGroup
import com.iris.localai.ui.icons.IrisIcons
import com.iris.localai.ui.markdown.Markdown
import com.iris.localai.ui.theme.Iris
import com.iris.localai.ui.theme.IrisDimens
import com.iris.localai.ui.theme.IrisRadius
import com.iris.localai.ui.theme.IrisType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * RTA 工具箱 · 文字掃描：a photo or a PDF page → Markdown / plain text / tables / formulas,
 * read by whichever vision model is loaded now (PaddleOCR-VL, DeepSeek-OCR or any model with mmproj).
 */
@Composable
internal fun ScanSection(chat: ChatViewModel) {
    val c = Iris.colors
    val ctx = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val runner = remember { OcrRunner(chat.c.engine) }

    var mode by rememberSaveable { mutableStateOf(OcrMode.MARKDOWN.id) }
    var image by rememberSaveable { mutableStateOf<String?>(null) }
    var pdf by rememberSaveable { mutableStateOf<String?>(null) }
    var pages by rememberSaveable { mutableIntStateOf(0) }
    var page by rememberSaveable { mutableIntStateOf(0) }
    var result by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var running by remember { mutableStateOf(false) }
    var job by remember { mutableStateOf<Job?>(null) }
    DisposableEffect(Unit) { onDispose { if (job?.isActive == true) runner.cancel() } }

    fun loadPage(file: File, index: Int) {
        scope.launch {
            error = null
            runCatching { withContext(Dispatchers.IO) { ScanSource.renderPage(ctx, file, index) } }
                .onSuccess { image = it.path; page = index }
                .onFailure { error = I18n.s(R.string.rta_scan_err_open) }
        }
    }

    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            error = null
            runCatching { withContext(Dispatchers.IO) { ScanSource.imageFromUri(ctx, uri) } }
                .onSuccess { image = it.path; pdf = null; pages = 0; result = "" }
                .onFailure { error = I18n.s(R.string.rta_scan_err_open) }
        }
    }
    val pickPdf = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            error = null
            runCatching { withContext(Dispatchers.IO) { ScanSource.pdfFromUri(ctx, uri) } }
                .onSuccess { (file, n) -> pdf = file.path; pages = n; result = ""; loadPage(file, 0) }
                .onFailure { error = I18n.s(R.string.rta_scan_err_open) }
        }
    }

    fun start() {
        val img = image ?: return
        when (runner.check()) {
            OcrRunner.Check.NoModel -> { error = I18n.s(R.string.rta_scan_need_model); return }
            OcrRunner.Check.NoVision -> { error = I18n.s(R.string.rta_scan_need_vision); return }
            OcrRunner.Check.Ok -> Unit
        }
        error = null
        result = ""
        running = true
        job = scope.launch {
            try {
                runner.run(img, OcrMode.of(mode)).collect { result = it }
                if (result.isBlank()) error = I18n.s(R.string.rta_scan_empty)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: I18n.s(R.string.rta_scan_empty)
            } finally {
                running = false
            }
        }
    }

    SectionTitle(I18n.s(R.string.rta_scan))
    SettingsGroup {
        Column(Modifier.padding(IrisDimens.space16)) {
            Text(I18n.s(R.string.rta_scan_hint), style = IrisType.caption, color = c.textSecondary)
            Spacer(Modifier.height(IrisDimens.space12))
            Row(horizontalArrangement = Arrangement.spacedBy(IrisDimens.space8)) {
                IrisButton(
                    I18n.s(R.string.rta_scan_photo),
                    { pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    compact = true, style = IrisButtonStyle.Tonal, icon = IrisIcons.Image, enabled = !running,
                )
                IrisButton(
                    I18n.s(R.string.rta_scan_pdf),
                    { pickPdf.launch(arrayOf("application/pdf")) },
                    compact = true, style = IrisButtonStyle.Tonal, icon = IrisIcons.File, enabled = !running,
                )
            }
            if (pdf != null && pages > 1) {
                Spacer(Modifier.height(IrisDimens.space12))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(IrisDimens.space8)) {
                    IrisButton("‹", { pdf?.let { loadPage(File(it), page - 1) } }, compact = true, style = IrisButtonStyle.Outline, enabled = !running && page > 0)
                    Text(I18n.s(R.string.rta_scan_page, page + 1, pages), style = IrisType.body, color = c.text)
                    IrisButton("›", { pdf?.let { loadPage(File(it), page + 1) } }, compact = true, style = IrisButtonStyle.Outline, enabled = !running && page < pages - 1)
                }
            }
            image?.let { path ->
                Spacer(Modifier.height(IrisDimens.space8))
                Text(I18n.s(R.string.rta_scan_ready, File(path).name), style = IrisType.caption, color = c.textTertiary)
            }
            Spacer(Modifier.height(IrisDimens.space12))
            Text(I18n.s(R.string.rta_scan_mode), style = IrisType.caption, color = c.textSecondary)
            Spacer(Modifier.height(IrisDimens.space8))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(IrisDimens.space8)) {
                val names = mapOf(
                    OcrMode.MARKDOWN to I18n.s(R.string.rta_scan_mode_md),
                    OcrMode.TEXT to I18n.s(R.string.rta_scan_mode_text),
                    OcrMode.TABLE to I18n.s(R.string.rta_scan_mode_table),
                    OcrMode.FORMULA to I18n.s(R.string.rta_scan_mode_formula),
                )
                OcrMode.entries.forEach { m ->
                    val sel = m.id == mode
                    Box(
                        Modifier.clip(IrisRadius.pillShape)
                            .background(if (sel) c.accentContainer else c.surfaceVariant)
                            .clickable(enabled = !running) { mode = m.id }
                            .padding(horizontal = IrisDimens.space12, vertical = IrisDimens.space6),
                    ) { Text(names.getValue(m), style = IrisType.labelSmall, color = if (sel) c.onAccentContainer else c.textSecondary) }
                }
            }
            Spacer(Modifier.height(IrisDimens.space12))
            if (running) IrisButton(I18n.s(R.string.rta_scan_stop), { runner.cancel(); job?.cancel() }, compact = true, style = IrisButtonStyle.Tonal)
            else IrisButton(I18n.s(R.string.rta_scan_start), { start() }, compact = true, enabled = image != null, icon = IrisIcons.Search)
            error?.let {
                Spacer(Modifier.height(IrisDimens.space8))
                Text(it, style = IrisType.caption, color = c.danger)
            }
        }
    }
    if (result.isNotBlank()) {
        SectionTitle(I18n.s(R.string.rta_scan_result))
        SettingsGroup {
            Column(Modifier.padding(IrisDimens.space16)) {
                SelectionContainer { Markdown(result, Modifier.fillMaxWidth(), streaming = running) }
                Spacer(Modifier.height(IrisDimens.space12))
                Row(horizontalArrangement = Arrangement.spacedBy(IrisDimens.space8)) {
                    IrisButton(I18n.s(R.string.rta_scan_copy), { clipboard.setText(AnnotatedString(result)) }, compact = true, style = IrisButtonStyle.Tonal, icon = IrisIcons.Copy, enabled = !running)
                    IrisButton(I18n.s(R.string.rta_scan_share), {
                        runCatching {
                            ctx.startActivity(
                                Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, result), null)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }
                    }, compact = true, style = IrisButtonStyle.Tonal, icon = IrisIcons.Share, enabled = !running)
                }
            }
        }
    }
}
