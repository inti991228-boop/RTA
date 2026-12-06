package com.iris.localai.ocr

import com.iris.localai.engine.EngineManager
import com.iris.localai.engine.EngineState
import com.iris.localai.engine.GenEvent
import com.iris.localai.engine.GenOwner
import com.iris.localai.engine.PromptMessage
import com.iris.localai.engine.Requester
import com.iris.localai.util.VisionPrompt
import com.iris.localai.util.io.Attachments
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext

/** RTA 文字掃描：runs one picture through the model that is loaded now (it must be able to see). */
class OcrRunner(private val engine: EngineManager) {
    private val owner = GenOwner("OCR")

    sealed interface Check {
        data object Ok : Check
        data object NoModel : Check
        data object NoVision : Check
    }

    fun check(): Check {
        val ready = engine.state.value as? EngineState.Ready ?: return Check.NoModel
        return if (ready.details.supportsVision) Check.Ok else Check.NoVision
    }

    /** Emits the cleaned text so far, every time it grows. Throws with the engine's message on failure. */
    fun run(image: String, mode: OcrMode): Flow<String> = flow {
        val ready = engine.state.value as? EngineState.Ready ?: throw IllegalStateException("no model")
        // documents need small print to stay legible: ask for the sharpest 「识图清晰度」 (1024), capped by the engine.
        val side = VisionPrompt.maxSide(ready.details.visionMaxSide, OCR_SIDE)
        val copy = withContext(Dispatchers.IO) { Attachments.visionCopy(image, side) }
        val kind = OcrPrompts.kindOf(engine.readyModel?.fileName)
        val params = engine.samplingFor(disableThinking = true).copy(
            temperature = 0f, topK = 1, topP = 1f, minP = 0f, repeatPenalty = 1.05f,
            maxNewTokens = OcrPrompts.maxTokens(mode), contextShift = false,
        )
        val messages = listOf(PromptMessage(PromptMessage.USER, OcrPrompts.prompt(mode, kind), listOf(copy)))
        val raw = StringBuilder()
        var last = ""
        engine.generate(messages, params, Requester.CHAT, owner).collect { ev ->
            when (ev) {
                is GenEvent.Piece -> {
                    raw.append(ev.text)
                    val t = OcrPrompts.clean(raw.toString())
                    if (t != last) { last = t; emit(t) }
                }
                is GenEvent.Done -> if (ev.error != null && raw.isEmpty()) throw IllegalStateException(ev.error)
            }
        }
    }

    fun cancel() { engine.cancel(owner) }

    companion object { const val OCR_SIDE = 1024 }
}
