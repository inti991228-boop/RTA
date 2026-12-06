package com.iris.localai.video

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.IOException

class VideoPromptsTest {
    private val wan21 = VideoCatalog.WAN21_1_3B
    private val wan22 = VideoCatalog.WAN22_5B

    @Test fun framesAre4nPlus1() {
        for (s in listOf(0f, 0.3f, 1f, 2f, 2.7f, 5f)) {
            val f = VideoPrompts.frames(s)
            assertEquals("$s s", 1, f % 4)
            assertTrue(f >= 5)
        }
        assertEquals(33, VideoPrompts.frames(2f))
        assertEquals(81, VideoPrompts.frames(5f))
    }

    @Test fun sizesFitEachModel() {
        for (m in VideoCatalog.all) for (s in VideoSize.entries) for (p in listOf(false, true)) {
            val (w, h) = VideoPrompts.dims(m, s, p)
            assertEquals(0, w % m.sizeStep); assertEquals(0, h % m.sizeStep)
            assertEquals(p, h > w)
        }
        assertEquals(384 to 224, VideoPrompts.dims(wan21, VideoSize.SMALL, false))
        assertEquals(384 to 224, VideoPrompts.dims(wan22, VideoSize.SMALL, false))
        assertEquals(320 to 480, VideoPrompts.dims(wan22, VideoSize.MEDIUM, true))
    }

    @Test fun requestUsesWanDefaults() {
        val r = VideoPrompts.request(wan21, "  a cat  ", VideoSize.MEDIUM, false, 2f)
        assertEquals("a cat", r.prompt)
        assertEquals(VideoPrompts.NEGATIVE, r.negative)
        assertEquals(480, r.width); assertEquals(320, r.height)
        assertEquals(33, r.frames); assertEquals(wan21.defaultSteps, r.steps); assertEquals(16, r.fps)
        assertEquals(VideoPrompts.MAX_PROMPT, VideoPrompts.request(wan21, "x".repeat(5000), VideoSize.SMALL, false, 1f).prompt.length)
    }

    @Test fun pickFileMatchesWordsAndExtension() {
        val names = listOf(
            "split_files/diffusion_models/wan2.1_t2v_14B_fp16.safetensors",
            "split_files/diffusion_models/wan2.1_t2v_1.3B_bf16.safetensors",
            "split_files/diffusion_models/wan2.1_t2v_1.3B_fp16.safetensors",
        )
        val d = wan21.file(VideoPart.DIFFUSION)
        assertEquals(names[2], VideoPrompts.pickFile(names, d.match, d.ext))
        assertNull(VideoPrompts.pickFile(names, d.match, ".gguf"))
        val t5 = listOf("umt5-xxl-encoder-Q3_K_S.gguf", "umt5-xxl-encoder-Q4_K_M.gguf", "umt5-xxl-encoder-Q4_K_M.gguf.md")
        assertEquals(t5[1], VideoPrompts.pickFile(t5, VideoCatalog.UMT5.match, VideoCatalog.UMT5.ext))
        val q = listOf("Wan2.2-TI2V-5B-Q3_K_S.gguf", "Wan2.2-TI2V-5B-Q4_K_M.gguf")
        val d2 = wan22.file(VideoPart.DIFFUSION)
        assertEquals(q[1], VideoPrompts.pickFile(q, d2.match, d2.ext))
    }

    @Test fun catalogIsConsistent() {
        for (m in VideoCatalog.all) {
            assertEquals(VideoPart.entries.toSet(), m.files.map { it.part }.toSet())
            assertTrue(m.approxGb > 1)
        }
        // the text encoder is shared, so it downloads once
        assertEquals(wan21.file(VideoPart.TEXT).saveAs, wan22.file(VideoPart.TEXT).saveAs)
        assertTrue(wan21.file(VideoPart.VAE).saveAs != wan22.file(VideoPart.VAE).saveAs)
    }

    @Test fun treeUrl() {
        assertEquals("https://h/api/models/a/b/tree/main", VideoPrompts.treeUrl("https://h", "a/b", ""))
        assertEquals("https://h/api/models/a/b/tree/main/x/y", VideoPrompts.treeUrl("https://h", "a/b", "x/y"))
    }

    @Test fun etaAndClock() {
        assertNull(VideoPrompts.eta(10_000, 0, 20))
        assertEquals(90L, VideoPrompts.eta(10_000, 1, 10))
        assertNull(VideoPrompts.eta(10_000, 10, 10))
        assertEquals("3:07", VideoPrompts.clock(187))
    }

    @Test fun rtavHeader() {
        val b = byteArrayOf('R'.code.toByte(), 'T'.code.toByte(), 'A'.code.toByte(), 'V'.code.toByte(),
            0x80.toByte(), 1, 0, 0, 0xE0.toByte(), 0, 0, 0, 33, 0, 0, 0, 16, 0, 0, 0)
        val h = RtavHeader.read(ByteArrayInputStream(b))
        assertEquals(RtavHeader(384, 224, 33, 16), h)
        assertEquals(384 * 224 * 3, h.frameBytes)
        val bad = b.copyOf().also { it[0] = 'X'.code.toByte() }
        assertTrue(runCatching { RtavHeader.read(ByteArrayInputStream(bad)) }.exceptionOrNull() is IOException)
    }

    @Test fun yuvMatchesBt601() {
        assertEquals(16, Yuv.y(0, 0, 0)); assertEquals(235, Yuv.y(255, 255, 255))
        assertEquals(128, Yuv.u(128, 128, 128)); assertEquals(128, Yuv.v(128, 128, 128))
        assertTrue(Yuv.v(255, 0, 0) > 200); assertTrue(Yuv.u(0, 0, 255) > 200)
    }
}
