package com.iris.localai.ui.toolbox

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.iris.localai.I18n
import com.iris.localai.R
import com.iris.localai.decision.DecisionKind
import com.iris.localai.decision.DecisionOutcome
import com.iris.localai.decision.DecisionPrompts
import com.iris.localai.decision.DecisionRequest
import com.iris.localai.engine.EngineState
import com.iris.localai.ui.chat.ChatViewModel
import com.iris.localai.ui.components.IrisButton
import com.iris.localai.ui.components.SectionTitle
import com.iris.localai.ui.components.SettingsGroup
import com.iris.localai.ui.components.irisTextFieldColors
import com.iris.localai.ui.icons.IrisIcons
import com.iris.localai.ui.theme.Iris
import com.iris.localai.ui.theme.IrisDimens
import com.iris.localai.ui.theme.IrisRadius
import com.iris.localai.ui.theme.IrisType
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * RTA 工具箱 · 決策：a choice, yes / no or 1–9 score question answered in one pass by the loaded GGUF
 * model, shown as calibrated probabilities instead of a generated sentence.
 */
@Composable
internal fun DecisionSection(chat: ChatViewModel) {
    val c = Iris.colors
    val scope = rememberCoroutineScope()
    val engine = chat.c.engine

    var kind by rememberSaveable { mutableStateOf(DecisionKind.CHOICE.id) }
    var question by rememberSaveable { mutableStateOf("") }
    var optionsText by rememberSaveable { mutableStateOf("") }
    var context by rememberSaveable { mutableStateOf("") }
    var outcome by remember { mutableStateOf<DecisionOutcome?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var running by remember { mutableStateOf(false) }

    fun request() = DecisionRequest(DecisionKind.of(kind), question, DecisionPrompts.options(optionsText), context)

    fun ask() {
        val r = request()
        when (DecisionPrompts.problem(r)) {
            "question" -> { error = I18n.s(R.string.rta_dec_need_question); return }
            "options" -> { error = I18n.s(R.string.rta_dec_need_options); return }
        }
        if (engine.state.value !is EngineState.Ready) { error = I18n.s(R.string.rta_dec_need_model); return }
        error = null
        outcome = null
        running = true
        scope.launch {
            try {
                val p = engine.scoreChoices(DecisionPrompts.messages(r), DecisionPrompts.labels(r))
                if (p == null) error = I18n.s(R.string.rta_dec_unsupported)
                else outcome = DecisionPrompts.outcome(r, p)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: I18n.s(R.string.rta_dec_unsupported)
            } finally {
                running = false
            }
        }
    }

    SectionTitle(I18n.s(R.string.rta_dec))
    SettingsGroup {
        Column(Modifier.padding(IrisDimens.space16)) {
            Text(I18n.s(R.string.rta_dec_hint), style = IrisType.caption, color = c.textSecondary)
            Spacer(Modifier.height(IrisDimens.space12))
            Row(horizontalArrangement = Arrangement.spacedBy(IrisDimens.space8)) {
                val names = mapOf(
                    DecisionKind.CHOICE to I18n.s(R.string.rta_dec_kind_choice),
                    DecisionKind.YES_NO to I18n.s(R.string.rta_dec_kind_yesno),
                    DecisionKind.SCORE to I18n.s(R.string.rta_dec_kind_score),
                )
                DecisionKind.entries.forEach { k ->
                    val sel = k.id == kind
                    Box(
                        Modifier.clip(IrisRadius.pillShape)
                            .background(if (sel) c.accentContainer else c.surfaceVariant)
                            .clickable(enabled = !running) { kind = k.id; outcome = null }
                            .padding(horizontal = IrisDimens.space12, vertical = IrisDimens.space6),
                    ) { Text(names.getValue(k), style = IrisType.labelSmall, color = if (sel) c.onAccentContainer else c.textSecondary) }
                }
            }
            Spacer(Modifier.height(IrisDimens.space12))
            OutlinedTextField(
                question, { question = it }, colors = irisTextFieldColors(), textStyle = IrisType.body.copy(color = c.text),
                placeholder = { Text(I18n.s(R.string.rta_dec_question_hint), color = c.textTertiary) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp, max = 180.dp),
            )
            if (kind == DecisionKind.CHOICE.id) {
                Spacer(Modifier.height(IrisDimens.space8))
                OutlinedTextField(
                    optionsText, { optionsText = it }, colors = irisTextFieldColors(), textStyle = IrisType.body.copy(color = c.text),
                    placeholder = { Text(I18n.s(R.string.rta_dec_options_hint), color = c.textTertiary) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 96.dp, max = 220.dp),
                )
            }
            Spacer(Modifier.height(IrisDimens.space8))
            OutlinedTextField(
                context, { context = it }, colors = irisTextFieldColors(), textStyle = IrisType.body.copy(color = c.text),
                placeholder = { Text(I18n.s(R.string.rta_dec_context_hint), color = c.textTertiary) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp, max = 160.dp),
            )
            Spacer(Modifier.height(IrisDimens.space12))
            IrisButton(
                if (running) I18n.s(R.string.rta_dec_running) else I18n.s(R.string.rta_dec_ask),
                { ask() }, compact = true, enabled = !running, icon = IrisIcons.Search,
            )
            error?.let {
                Spacer(Modifier.height(IrisDimens.space8))
                Text(it, style = IrisType.caption, color = c.danger)
            }
        }
    }
    outcome?.let { o ->
        SectionTitle(I18n.s(R.string.rta_dec_result))
        SettingsGroup {
            Column(Modifier.padding(IrisDimens.space16), verticalArrangement = Arrangement.spacedBy(IrisDimens.space8)) {
                val best = o.best
                if (best >= 0) {
                    Text(o.rows[best].first, style = IrisType.body.copy(fontWeight = FontWeight.SemiBold), color = c.text)
                    Text(I18n.s(R.string.rta_dec_confidence, pct(o.confidence)), style = IrisType.caption, color = c.textSecondary)
                }
                o.expected?.let { Text(I18n.s(R.string.rta_dec_expected, String.format(Locale.ROOT, "%.1f", it)), style = IrisType.caption, color = c.textSecondary) }
                Spacer(Modifier.height(IrisDimens.space4))
                o.rows.forEachIndexed { i, (label, p) ->
                    Column {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(label, style = IrisType.labelSmall, color = c.text, modifier = Modifier.weight(1f), maxLines = 2)
                            Text(pct(p), style = IrisType.labelSmall, color = if (i == best) c.accent else c.textSecondary)
                        }
                        Spacer(Modifier.height(IrisDimens.space2))
                        Box(Modifier.fillMaxWidth().height(6.dp).clip(IrisRadius.pillShape).background(c.surfaceVariant)) {
                            Box(Modifier.fillMaxWidth(p.coerceIn(0f, 1f)).fillMaxHeight().clip(IrisRadius.pillShape).background(if (i == best) c.accent else c.textTertiary))
                        }
                    }
                }
            }
        }
    }
}

private fun pct(p: Float): String = String.format(Locale.ROOT, "%.1f%%", p * 100f)
