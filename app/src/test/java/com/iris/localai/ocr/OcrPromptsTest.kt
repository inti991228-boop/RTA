package com.iris.localai.ocr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OcrPromptsTest {
    @Test fun kindFromFileName() {
        assertEquals(OcrModelKind.PADDLE_OCR_VL, OcrPrompts.kindOf("PaddleOCR-VL-1.5-Q8_0.gguf"))
        assertEquals(OcrModelKind.DEEPSEEK_OCR, OcrPrompts.kindOf("DeepSeek-OCR-2-Q4_K_M.gguf"))
        assertEquals(OcrModelKind.GENERAL, OcrPrompts.kindOf("Qwen3-VL-4B-Q4_K_M.gguf"))
        assertEquals(OcrModelKind.GENERAL, OcrPrompts.kindOf(null))
    }

    @Test fun paddleUsesTaskWords() {
        assertEquals("OCR:", OcrPrompts.prompt(OcrMode.MARKDOWN, OcrModelKind.PADDLE_OCR_VL))
        assertEquals("Table Recognition:", OcrPrompts.prompt(OcrMode.TABLE, OcrModelKind.PADDLE_OCR_VL))
        assertEquals("Formula Recognition:", OcrPrompts.prompt(OcrMode.FORMULA, OcrModelKind.PADDLE_OCR_VL))
    }

    @Test fun everyModeHasAPromptAndBudget() {
        for (k in OcrModelKind.entries) for (m in OcrMode.entries) {
            assertTrue(OcrPrompts.prompt(m, k).isNotBlank())
            assertTrue(OcrPrompts.maxTokens(m) >= 1024)
        }
        assertEquals(OcrMode.MARKDOWN, OcrMode.of("nope"))
        assertEquals(OcrMode.TABLE, OcrMode.of("table"))
    }

    @Test fun cleanStripsThinkingFenceAndBoxes() {
        assertEquals("# Title\n\ntext", OcrPrompts.clean("<think>reading…</think>\n```markdown\n# Title\n\ntext\n```"))
        assertEquals("", OcrPrompts.clean("<think>still reading"))
        assertEquals("Invoice 42", OcrPrompts.clean("<|ref|>title<|/ref|><|det|>[[1,2,3,4]]<|/det|>Invoice 42"))
        assertEquals("plain", OcrPrompts.clean("  plain  "))
    }
}
