package com.iris.localai.decision

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DecisionPromptsTest {
    private val choice = DecisionRequest(DecisionKind.CHOICE, "Which is a fruit?", listOf("Carrot", "Apple", "Potato"))

    @Test fun optionsFromLines() {
        assertEquals(listOf("a", "b"), DecisionPrompts.options(" a \n\n b\n"))
        assertEquals(DecisionPrompts.MAX_OPTIONS, DecisionPrompts.options((1..12).joinToString("\n")).size)
    }

    @Test fun problems() {
        assertEquals("question", DecisionPrompts.problem(DecisionRequest(DecisionKind.YES_NO, " ")))
        assertEquals("options", DecisionPrompts.problem(DecisionRequest(DecisionKind.CHOICE, "q", listOf("only one"))))
        assertNull(DecisionPrompts.problem(choice))
    }

    @Test fun labelsPerKind() {
        assertEquals(listOf("A", "B", "C"), DecisionPrompts.labels(choice))
        assertEquals(listOf("Yes", "No"), DecisionPrompts.labels(DecisionRequest(DecisionKind.YES_NO, "q")))
        assertEquals(9, DecisionPrompts.labels(DecisionRequest(DecisionKind.SCORE, "q")).size)
    }

    @Test fun promptListsOptionsAndContext() {
        val m = DecisionPrompts.messages(choice.copy(context = "We are cooking dessert."))
        assertEquals(2, m.size)
        val user = m[1].content
        assertTrue(user.contains("B. Apple"))
        assertTrue(user.contains("Background:\nWe are cooking dessert."))
        assertTrue(user.contains("(A, B, C)"))
    }

    @Test fun outcomeBestConfidenceAndExpected() {
        val o = DecisionPrompts.outcome(choice, floatArrayOf(0.1f, 0.7f, 0.2f))
        assertEquals(1, o.best)
        assertEquals("B. Apple", o.rows[1].first)
        assertEquals(0.7f, o.confidence, 1e-6f)
        assertNull(o.expected)
        val s = DecisionPrompts.outcome(DecisionRequest(DecisionKind.SCORE, "q"), FloatArray(9).also { it[2] = 0.5f; it[4] = 0.5f })
        assertEquals(4f, s.expected!!, 1e-5f)
    }
}
