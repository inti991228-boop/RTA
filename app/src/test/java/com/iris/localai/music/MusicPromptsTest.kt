package com.iris.localai.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.GregorianCalendar

class MusicPromptsTest {
    private val sa = MusicCatalog.SA3_SMALL_MUSIC
    private val sfx = MusicCatalog.SA3_SMALL_SFX
    private val ace = MusicCatalog.ACE_STEP_TURBO

    @Test fun durationIsClamped() {
        assertEquals(sa.durations.first, MusicPrompts.duration(sa, 0))
        assertEquals(sa.durations.last, MusicPrompts.duration(sa, 999))
        assertEquals(20, MusicPrompts.duration(sa, 20))
        for (m in MusicCatalog.all) assertTrue(m.id, m.defaultDuration in m.durations)
    }

    @Test fun promptCombinesTextAndStyleAndNeverBlank() {
        assertEquals("rainy night", MusicPrompts.prompt("  rainy night ", null, sa))
        assertTrue(MusicPrompts.prompt("rainy night", "jazz", sa).startsWith("rainy night, smooth jazz"))
        assertTrue(MusicPrompts.prompt("", "lofi", sa).startsWith("lo-fi"))
        assertTrue(MusicPrompts.prompt(" ", null, sa).isNotBlank())
        assertTrue(MusicPrompts.prompt("", null, sfx).isNotBlank())
    }

    @Test fun lyricsOnlyForSingingModels() {
        assertEquals("", MusicPrompts.lyrics(sa, "la la"))
        assertEquals("la la", MusicPrompts.lyrics(ace, " la la "))
        assertEquals(MusicPrompts.MAX_LYRICS, MusicPrompts.lyrics(ace, "x".repeat(5000)).length)
    }

    @Test fun options() {
        assertTrue(MusicPrompts.options(sa, MusicRequest("p", durationSec = 10)).contains("truncate_output_to_duration" to "true"))
        assertTrue(MusicPrompts.options(ace, MusicRequest("p", durationSec = 10)).any { it.first == "negative_prompt" })
        assertTrue(MusicPrompts.options(ace, MusicRequest("p", "words", 10)).isEmpty())
    }

    @Test fun fileNames() {
        val d = GregorianCalendar(2026, 11, 6, 15, 30, 12).time
        assertEquals("RTA-music-20261206-153012.wav", MusicPrompts.fileName(d))
        assertEquals("RTA-sfx-20261206-153012.wav", MusicPrompts.fileName(d, sfx = true))
        assertEquals("1:05", MusicPrompts.clock(65))
    }

    @Test fun pickFileMatchesEveryWord() {
        val names = listOf(
            "Stable-Audio-3-Small-Music-GGUF/README.md",
            "Stable-Audio-3-Small-Music-GGUF/stable-audio-3-small-music-f16.gguf",
            "Stable-Audio-3-Small-Music-GGUF/stable-audio-3-small-music-q8_0.gguf",
        )
        assertEquals(names[2], MusicPrompts.pickFile(names, sa.match))
        assertEquals("Stable-Audio-3-Small-Music-Q8_0.gguf", MusicPrompts.pickFile(listOf("Stable-Audio-3-Small-Music-Q8_0.gguf"), sa.match))
        assertNull(MusicPrompts.pickFile(names, sfx.match))
    }

    @Test fun listingParsesFilesOnly() {
        val json = """[{"type":"directory","oid":"a","size":0,"path":"x/sub"},
            {"type":"file","oid":"b","size":1680000000,"lfs":{"oid":"c","size":1680000000,"pointerSize":134},"path":"x/model-q8_0.gguf"},
            {"type":"file","oid":"d","size":12,"path":"x/README.md"}]"""
        assertEquals(listOf("x/model-q8_0.gguf" to 1_680_000_000L, "x/README.md" to 12L), MusicListing.parse(json))
    }

    @Test fun catalog() {
        assertEquals(MusicCatalog.all.size, MusicCatalog.all.map { it.id }.toSet().size)
        assertEquals(ace, MusicCatalog.byId("ace-step-1.5-turbo"))
        assertNull(MusicCatalog.byId("nope"))
        assertTrue(ace.lyrics && !sa.lyrics && sfx.sfx)
    }
}
