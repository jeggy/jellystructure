package dev.jellystructure.ravilo.ui.screens

import dev.jellystructure.shared.tv.ClientCapabilities
import dev.jellystructure.shared.tv.RememberedChoice
import dev.jellystructure.shared.tv.StreamTicket
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** DEB-10059 (FR-1, FR-2, FR-4, FR-10, FR-11) — Night sound's row in the TV's Audio & Subs, what OK on it does, and what a request carries. */
class TvNightSoundTest {
    private fun ticket(nightSound: Boolean) = StreamTicket(
        jellyfinBaseUrl = "", accessToken = "", itemId = "item-1", container = "mkv", directPlay = false,
        hlsUrl = "/api/tv/stream/item-1/master.m3u8", expiresAt = 0L, nightSound = nightSound,
    )

    // ── FR-1: when the row is there ──

    @Test fun `the row shows on the TV's film player only where the server announced night_sound`() {
        assertTrue(nightSoundRowShown(tv = true, served = true, filmPlayer = true))
        assertFalse(nightSoundRowShown(tv = true, served = false, filmPlayer = true), "a new app against an old server shows no switch")
        assertFalse(nightSoundRowShown(tv = false, served = true, filmPlayer = true), "the phone, the web, the Mac and Linux have no row")
        assertFalse(nightSoundRowShown(tv = true, served = true, filmPlayer = false), "live TV, radio and music never show it")
    }

    // ── FR-1: where the row is ──

    @Test fun `Night sound follows the audio tracks and Sound plays on stays the last row`() {
        assertEquals(listOf(AudioTailRow.NIGHT_SOUND, AudioTailRow.SOUND_PLAYS_ON), audioTailRows(nightSound = true, soundPlaysOn = true))
        assertEquals(listOf(AudioTailRow.NIGHT_SOUND), audioTailRows(nightSound = true, soundPlaysOn = false))
        assertEquals(listOf(AudioTailRow.SOUND_PLAYS_ON), audioTailRows(nightSound = false, soundPlaysOn = true), "today's list, untouched")
        assertEquals(emptyList(), audioTailRows(nightSound = false, soundPlaysOn = false))
    }

    @Test fun `the index after the last language is Night sound, then Sound plays on`() {
        val both = audioTailRows(nightSound = true, soundPlaysOn = true)
        assertNull(audioTailRowAt(both, groups = 3, idx = 2), "a language row")
        assertEquals(AudioTailRow.NIGHT_SOUND, audioTailRowAt(both, groups = 3, idx = 3))
        assertEquals(AudioTailRow.SOUND_PLAYS_ON, audioTailRowAt(both, groups = 3, idx = 4))
        assertNull(audioTailRowAt(both, groups = 3, idx = 5), "past the end")
        // Without Night sound, Sound plays on is one past the languages, as DEB-8494 shipped it.
        assertEquals(AudioTailRow.SOUND_PLAYS_ON, audioTailRowAt(audioTailRows(false, true), groups = 3, idx = 3))
        assertNull(audioTailRowAt(audioTailRows(false, false), groups = 3, idx = 3))
    }

    @Test fun `on and off are the shared top-level words`() {
        assertEquals("on", nightSoundValueKey(true))
        assertEquals("off", nightSoundValueKey(false))
    }

    // ── FR-10: honest when it cannot ──

    @Test fun `the hint line says the filter is not there when the TV asked and the ticket says no`() {
        assertEquals("sound.night_unavailable", nightSoundHintKey(on = true, ticket = ticket(nightSound = false)))
        assertEquals("sound.night_hint", nightSoundHintKey(on = true, ticket = ticket(nightSound = true)))
        assertEquals("sound.night_hint", nightSoundHintKey(on = false, ticket = ticket(nightSound = false)), "off is never unavailable")
        assertEquals("sound.night_hint", nightSoundHintKey(on = true, ticket = null), "no ticket yet: nothing to say")
    }

    // ── FR-11: OK on the row ──

    @Test fun `OK flips the value and asks for a restream when the ticket says the other value`() {
        assertEquals(NightSoundFlip(on = true, restream = true), nightSoundFlip(on = false, ticket = ticket(nightSound = false)))
        assertEquals(NightSoundFlip(on = false, restream = true), nightSoundFlip(on = true, ticket = ticket(nightSound = true)), "Off restreams too")
    }

    @Test fun `OK does not restream when the ticket already says the new value`() {
        // FR-10's case: On was asked for and not given; Off is what the stream already is.
        assertEquals(NightSoundFlip(on = false, restream = false), nightSoundFlip(on = true, ticket = ticket(nightSound = false)))
        assertEquals(NightSoundFlip(on = true, restream = false), nightSoundFlip(on = false, ticket = ticket(nightSound = true)))
        assertEquals(NightSoundFlip(on = true, restream = false), nightSoundFlip(on = false, ticket = null), "no stream: only stored")
    }

    // ── FR-2: remembered on the TV ──

    @Test fun `the switch stores each flip and reads its stored value back`() {
        var stored: Boolean? = true
        val sw = NightSoundSwitch(load = { stored ?: false }, save = { stored = it }, tv = { true })
        assertTrue(sw.on.value, "the stored value, after a restart")
        sw.set(false)
        assertEquals(false, stored)
        assertFalse(sw.on.value)
        assertFalse(NightSoundSwitch(load = { error("no preferences") }, save = {}, tv = { true }).on.value, "default Off")
    }

    // ── FR-4: what a request carries ──

    @Test fun `only the TV sends it, only to a server that announced it, and only while it is on`() {
        assertTrue(nightSoundForRequest(tv = true, served = true, on = true))
        assertFalse(nightSoundForRequest(tv = true, served = true, on = false))
        assertFalse(nightSoundForRequest(tv = true, served = false, on = true))
        assertFalse(nightSoundForRequest(tv = false, served = true, on = true), "every other client keeps today's request")
        val sw = NightSoundSwitch(load = { true }, save = {}, tv = { true })
        assertFalse(sw.forRequest(), "before /api/health has answered")
        sw.setServed(true)
        assertTrue(sw.forRequest())
        assertTrue(sw.rowShown)
    }

    @Test fun `a prewarm carries the switch for this TV's own play and never for a Cast device's`() {
        val caps = ClientCapabilities()
        val remembered = RememberedChoice(audioLanguage = "da", audioVariant = "plain||0")
        val here = prewarmRequest("item-1", caps, remembered, castDeviceId = null, nightSound = true)
        assertTrue(here.nightSound)
        assertEquals("da", here.audioLanguage)
        assertEquals("plain||0", here.audioVariant)
        val cast = prewarmRequest("item-1", caps, remembered, castDeviceId = "c-stue", nightSound = true)
        assertFalse(cast.nightSound, "the receiver's start never sends it, so its prewarm must not either")
        assertEquals("c-stue", cast.castDeviceId)
        assertFalse(prewarmRequest("item-1", caps, null, castDeviceId = null, nightSound = false).nightSound)
    }
}
