package com.iris.localai.decision

import com.iris.localai.engine.PromptMessage

/**
 * RTA 決策: turns a question into one forward pass whose next-token distribution over a few labels
 * is the answer (choice letters, Yes / No, or a 1–9 score). Pure.
 */
enum class DecisionKind(val id: String) {
    CHOICE("choice"),
    YES_NO("yesno"),
    SCORE("score");

    companion object {
        fun of(id: String?): DecisionKind = entries.firstOrNull { it.id == id } ?: CHOICE
    }
}

data class DecisionRequest(
    val kind: DecisionKind,
    val question: String,
    /** CHOICE only: the options, in order (blank lines dropped). */
    val options: List<String> = emptyList(),
    /** Optional background the model should take into account. */
    val context: String = "",
)

data class DecisionOutcome(
    /** One row per label, in the order asked: (label shown to the user, probability). */
    val rows: List<Pair<String, Float>>,
) {
    val best: Int get() = rows.indices.maxByOrNull { rows[it].second } ?: -1
    /** Probability of the most likely answer, 0–1. */
    val confidence: Float get() = rows.maxOfOrNull { it.second } ?: 0f
    /** SCORE only: probability-weighted mean of the numeric labels. */
    val expected: Float? get() {
        val nums = rows.mapNotNull { (l, p) -> l.toIntOrNull()?.let { it to p } }
        if (nums.size != rows.size || nums.isEmpty()) return null
        val total = nums.sumOf { it.second.toDouble() }
        if (total <= 0.0) return null
        return (nums.sumOf { (n, p) -> n * p.toDouble() } / total).toFloat()
    }
}

object DecisionPrompts {
    const val MAX_OPTIONS = 8
    val LETTERS = listOf("A", "B", "C", "D", "E", "F", "G", "H")
    val SCORES = (1..9).map { it.toString() }

    fun options(text: String): List<String> = text.lines().map { it.trim() }.filter { it.isNotEmpty() }.take(MAX_OPTIONS)

    /** Why [r] cannot be asked yet, as a key the UI maps to text; null = ready. */
    fun problem(r: DecisionRequest): String? = when {
        r.question.isBlank() -> "question"
        r.kind == DecisionKind.CHOICE && r.options.size < 2 -> "options"
        else -> null
    }

    /** Tokens the model's first answer token is scored against. */
    fun labels(r: DecisionRequest): List<String> = when (r.kind) {
        DecisionKind.CHOICE -> LETTERS.take(r.options.size.coerceIn(0, MAX_OPTIONS))
        DecisionKind.YES_NO -> listOf("Yes", "No")
        DecisionKind.SCORE -> SCORES
    }

    fun messages(r: DecisionRequest): List<PromptMessage> {
        val system = "You are a careful, calibrated judge. Think about the question, then answer with exactly one " +
            "token from the allowed answers and nothing else."
        val body = buildString {
            if (r.context.isNotBlank()) append("Background:\n").append(r.context.trim()).append("\n\n")
            append("Question:\n").append(r.question.trim()).append("\n\n")
            when (r.kind) {
                DecisionKind.CHOICE -> {
                    append("Options:\n")
                    r.options.take(MAX_OPTIONS).forEachIndexed { i, o -> append(LETTERS[i]).append(". ").append(o).append('\n') }
                    append("\nAnswer with the letter of the best option only (")
                    append(labels(r).joinToString(", ")).append(").")
                }
                DecisionKind.YES_NO -> append("Answer with Yes or No only.")
                DecisionKind.SCORE -> append("Rate it on a scale from 1 (lowest) to 9 (highest). Answer with a single digit only.")
            }
        }
        return listOf(PromptMessage(PromptMessage.SYSTEM, system), PromptMessage(PromptMessage.USER, body))
    }

    /** Pairs [probs] (same order as [labels]) with what the user sees: the option text for CHOICE. */
    fun outcome(r: DecisionRequest, probs: FloatArray): DecisionOutcome {
        val labels = labels(r)
        val rows = labels.indices.map { i ->
            val shown = if (r.kind == DecisionKind.CHOICE) "${labels[i]}. ${r.options[i]}" else labels[i]
            shown to probs.getOrElse(i) { 0f }.coerceIn(0f, 1f)
        }
        return DecisionOutcome(rows)
    }
}
