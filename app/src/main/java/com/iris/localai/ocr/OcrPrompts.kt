package com.iris.localai.ocr

import java.util.Locale

/**
 * RTA 文字掃描：what to ask the loaded vision model for, and how to clean its answer. Pure.
 *
 * Dedicated OCR models are steered by the short task words from their model cards; any other
 * vision model gets a plain instruction.
 */
enum class OcrMode(val id: String) {
    MARKDOWN("markdown"),
    TEXT("text"),
    TABLE("table"),
    FORMULA("formula");

    companion object {
        fun of(id: String?): OcrMode = entries.firstOrNull { it.id == id } ?: MARKDOWN
    }
}

enum class OcrModelKind { PADDLE_OCR_VL, DEEPSEEK_OCR, GENERAL }

object OcrPrompts {
    fun kindOf(modelFileName: String?): OcrModelKind {
        val n = modelFileName.orEmpty().lowercase(Locale.ROOT)
        return when {
            "paddleocr" in n -> OcrModelKind.PADDLE_OCR_VL
            "deepseek-ocr" in n || "deepseek_ocr" in n -> OcrModelKind.DEEPSEEK_OCR
            else -> OcrModelKind.GENERAL
        }
    }

    fun prompt(mode: OcrMode, kind: OcrModelKind): String = when (kind) {
        OcrModelKind.PADDLE_OCR_VL -> when (mode) {
            OcrMode.TABLE -> "Table Recognition:"
            OcrMode.FORMULA -> "Formula Recognition:"
            OcrMode.MARKDOWN, OcrMode.TEXT -> "OCR:"
        }
        OcrModelKind.DEEPSEEK_OCR -> when (mode) {
            OcrMode.MARKDOWN -> "<|grounding|>Convert the document to markdown."
            OcrMode.TEXT -> "Free OCR."
            OcrMode.TABLE -> "Convert every table in the image to a Markdown table."
            OcrMode.FORMULA -> "Write every formula in the image as LaTeX."
        }
        OcrModelKind.GENERAL -> when (mode) {
            OcrMode.MARKDOWN -> "Transcribe this document image into Markdown. Keep headings, lists, tables (as Markdown tables) " +
                "and formulas (as LaTeX between \$ signs) in reading order. Copy the text exactly in its original language. " +
                "Output only the Markdown, with no comments."
            OcrMode.TEXT -> "Transcribe all text in this image exactly, line by line, in reading order and in its original language. " +
                "Output only the text."
            OcrMode.TABLE -> "Find every table in this image and output each one as a Markdown table with its header row. " +
                "Copy every cell exactly. Output only the tables."
            OcrMode.FORMULA -> "Write every mathematical formula in this image as LaTeX, one per line, using \$\$ … \$\$ for display formulas. " +
                "Output only the formulas."
        }
    }

    /** Output budget: whole pages need room, single formulas or tables less. */
    fun maxTokens(mode: OcrMode): Int = when (mode) {
        OcrMode.MARKDOWN, OcrMode.TEXT -> 3072
        OcrMode.TABLE -> 2048
        OcrMode.FORMULA -> 1024
    }

    private val FENCE = Regex("^```[a-zA-Z]*\\s*\\n([\\s\\S]*?)\\n?```\\s*$")
    private val GROUNDING = Regex("<\\|(ref|det)\\|>[\\s\\S]*?<\\|/\\1\\|>")

    /**
     * The answer without reasoning, a wrapping ```markdown fence or DeepSeek-OCR grounding boxes.
     */
    fun clean(raw: String): String {
        var t = raw
        val close = t.lastIndexOf("</think>")
        if (close >= 0) t = t.substring(close + "</think>".length)
        else if (t.trimStart().startsWith("<think>")) return ""
        t = GROUNDING.replace(t, "").trim()
        FENCE.matchEntire(t)?.let { t = it.groupValues[1].trim() }
        return t
    }
}
