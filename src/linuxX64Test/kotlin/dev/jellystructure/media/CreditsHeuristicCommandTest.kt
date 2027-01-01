package dev.jellystructure.media

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CreditsHeuristicCommandTest {
    private val cmd = creditsHeuristicCommand("/m/a.mkv", 100.5, 30.0)

    @Test fun threadOptionsComeBeforeInput() {
        val i = cmd.indexOf(" -i ")
        assertTrue(cmd.indexOf("-threads 2") in 0 until i)
        assertTrue(cmd.indexOf("-filter_threads 1") in 0 until i)
    }

    @Test fun noThreadsAfterInput() {
        assertFalse(cmd.substring(cmd.indexOf(" -i ")).contains("-threads"))
    }

    @Test fun quoteInPathIsEscaped() {
        assertTrue(creditsHeuristicCommand("/m/it's.mkv", 1.0, 2.0).contains("-i '/m/it'\\''s.mkv'"))
    }

    @Test fun seekAndLengthUnchanged() {
        assertTrue(cmd.contains("-ss 100.5 -i"))
        assertTrue(cmd.contains("-t 30.0 -vf"))
        assertTrue(cmd.startsWith("nice -n 19 ionice -c3 ffmpeg "))
        assertEquals(1, Regex("blackdetect").findAll(cmd).count())
    }
}
