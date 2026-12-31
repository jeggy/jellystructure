package dev.jellystructure.media

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** DEB-11734 (FR-1, FR-2, FR-3) — the stream-copy remux commands of an MP4-family file leave out data streams. */
class TrackCommandBuilderTest {

    private fun commandsFor(file: String) = listOf(
        TrackCommandBuilder.ffmpegLanguage(file, "0:a:0", "fo")!!,
        TrackCommandBuilder.ffmpegDefault(file, 1, listOf(1, 2), "a"),
        TrackCommandBuilder.ffmpegReorder(file, listOf(2, 1), isAudio = true),
        TrackCommandBuilder.ffmpegReorder(file, listOf(2, 1), isAudio = false),
    )

    @Test fun `an m4v mov and mp4 path map no data stream - any case`() {
        for (ext in listOf("m4v", "mov", "mp4", "M4V", "Mov")) {
            val file = "/media/movies/A Film (2020)/A Film (2020).$ext"
            assertTrue(TrackCommandBuilder.isMp4Family(file), ext)
            val (language, default, reorderAudio, reorderSubs) = commandsFor(file)
            assertTrue("-map 0 -map -0:d -c copy" in language, language)
            assertTrue("-map 0 -map -0:d -c copy" in default, default)
            for (reorder in listOf(reorderAudio, reorderSubs)) {
                assertFalse("-map 0:d?" in reorder, reorder)
                assertTrue("-map 0:v" in reorder, reorder)
            }
        }
    }

    @Test fun `an mkv path keeps today's maps`() {
        val file = "/media/movies/A Film (2020)/A Film (2020).mkv"
        assertFalse(TrackCommandBuilder.isMp4Family(file))
        val (language, default, reorderAudio, reorderSubs) = commandsFor(file)
        assertTrue("  -map 0 -c copy \\\n" in language, language)
        assertFalse("-0:d" in language, language)
        assertTrue("  -map 0 -c copy \\\n" in default, default)
        assertTrue("-map 0:v -map 0:a -map 0:2 -map 0:1 -map 0:d? \\\n" in reorderSubs, reorderSubs)
        assertTrue("-map 0:v -map 0:2 -map 0:1 -map 0:s? -map 0:d? \\\n" in reorderAudio, reorderAudio)
        assertTrue("-cues_to_front 1" in reorderAudio, reorderAudio)
    }

    @Test fun `the language tag names its stream by type and not by absolute index`() {
        val file = "/media/movies/A Film (2020)/A Film (2020).m4v"
        assertTrue("-metadata:s:a:0 language=" in TrackCommandBuilder.ffmpegLanguage(file, "0:a:0", "fo")!!)
        assertFalse("-metadata:s:1 " in TrackCommandBuilder.ffmpegLanguage(file, "0:a:0", "fo")!!)
        assertTrue("-metadata:s:s:2 language=" in TrackCommandBuilder.ffmpegLanguage(file, "0:s:2", "da")!!)
        assertNull(TrackCommandBuilder.ffmpegLanguage(file, "ext:s:0", "da"))
        assertNull(TrackCommandBuilder.ffmpegLanguage(file, "3", "da"))
        assertNull(TrackCommandBuilder.ffmpegLanguage(file, "0:a:0", "not a language"))
    }

    @Test fun `a name with non-ASCII letters and an apostrophe and a dot-space and spaces is one quoted argument`() {
        for (ext in listOf("m4v", "mov", "mp4")) {
            val file = "/media/movies/Bob's Films/Bóbur ð. Úlfur's Film (2020).$ext"
            val lib = file.replace("'", "'\\''")
            val work = WorkFiles.pathFor(file, WorkFiles.Kind.REMUX).replace("'", "'\\''")
            for (cmd in commandsFor(file)) {
                assertEquals(1, Regex.escape("-i '$lib'").toRegex().findAll(cmd).count(), cmd)
                // the work file is written once and moved once, the library file is the move's target
                assertEquals(1, Regex.escape("'$work' 2>&1 && mv '$work' '$lib'").toRegex().findAll(cmd).count(), cmd)
                // no unquoted occurrence of a space-bearing name: removing every quoted form leaves none
                val bare = cmd.replace("'$lib'", "").replace("'$work'", "")
                assertFalse("Bóbur" in bare, bare)
            }
        }
    }
}
