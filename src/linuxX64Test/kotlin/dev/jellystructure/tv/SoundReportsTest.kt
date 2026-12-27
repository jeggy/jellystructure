package dev.jellystructure.tv

import dev.jellystructure.shared.tv.RaviloWireJson
import dev.jellystructure.shared.tv.SoundReport
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** DEB-10906 (DEB-8494 FR-21) — the server's one `SOUND:` line per TV report of a start of a film's sound on a speaker. */
class SoundReportsTest {
    private val failure = SoundReport(
        kind = "unavailable", cause = "no_pong", speaker = "Stue", speakerModel = "Nest Wifi point", step = "load", launchToStepMs = 3_410,
        loadMs = 410, build = "1.85-40-gabc", tvModel = "BRAVIA_4K_VH21", detail = "the receiver did not answer ping within 3 s",
    )

    @Test fun `a failure is one line with the cause and the last step and the ms and the build`() {
        assertEquals(
            "SOUND: failed unavailable on Stue [Nest Wifi point]: no_pong at load after 3410 ms (launch 0, load 410 ms), app 1.85-40-gabc, TV BRAVIA_4K_VH21, device tv-1; " +
                "the receiver did not answer ping within 3 s",
            SoundReports.line("tv-1", failure),
        )
    }

    @Test fun `a lock is its own line with every step it reached`() {
        val r = SoundReport(kind = "locked", cause = "locked", speaker = "Stue", speakerModel = "Nest Wifi point", step = "lock", launchToStepMs = 2_900,
            loadMs = 600, pongMs = 800, playingMs = 1_700, lockMs = 2_900, build = "1.85-40-gabc", tvModel = "BRAVIA_4K_VH21")
        assertEquals(
            "SOUND: locked on Stue [Nest Wifi point] — launch 0, load 600, pong 800, playing 1700, lock 2900 ms; app 1.85-40-gabc, TV BRAVIA_4K_VH21, device tv-1",
            SoundReports.line("tv-1", r),
        )
    }

    @Test fun `each kind of a failure is a line and an unknown kind is not`() {
        for (k in listOf("unavailable", "dropped", "to_tv")) assertTrue(SoundReports.line("tv-1", failure.copy(kind = k))!!.startsWith("SOUND: failed $k on Stue"))
        assertNull(SoundReports.line("tv-1", failure.copy(kind = "something_new")))
    }

    @Test fun `a text from the TV never writes a second line`() {
        val line = SoundReports.line("tv-1", failure.copy(detail = "one\nSOUND: failed forged\r\ntwo", speaker = "St\nue"))!!
        assertFalse('\n' in line || '\r' in line)
        assertTrue(line.endsWith("; one SOUND: failed forged two"))
        assertTrue(SoundReports.line("tv-1", failure.copy(detail = "x".repeat(900)))!!.length < 500)
    }

    @Test fun `a report names nothing but the speaker and the cause and the numbers`() {
        val line = SoundReports.line("tv-1", SoundReport(kind = "to_tv", cause = "launch_failed"))!!
        assertEquals("SOUND: failed to_tv on ?: launch_failed at ? (launch 0 ms), app ?, TV ?, device tv-1", line)
    }

    @Test fun `the wire is additive - a later build's extra field is read and an older TV's missing ones are absent`() {
        val body = """{"kind":"unavailable","cause":"no_pong","speaker":"Stue","launch_to_step_ms":3000,"a_later_field":{"x":1}}"""
        val r = RaviloWireJson.decodeFromString(SoundReport.serializer(), body)
        assertEquals("no_pong", r.cause)
        assertEquals(3_000L, r.launchToStepMs)
        assertNull(r.build)
        assertEquals(r, RaviloWireJson.decodeFromString(SoundReport.serializer(), RaviloWireJson.encodeToString(SoundReport.serializer(), r)))
    }
}
