package dev.jellystructure.ravilo.ui.seams

import dev.jellystructure.shared.tv.CastLoadData
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RelayLandedTest {
    private val load = CastLoadData(serverUrl = "https://s", code = "c", itemId = "new-item", title = "T")

    @Test fun `a status left from the cast before does not release the relay`() {
        assertFalse(relayLanded(CastRemoteStatus(itemId = "old-item", loaded = true, reported = true), load))
        assertFalse(relayLanded(CastRemoteStatus(itemId = "old-item", failed = true), load))
    }

    @Test fun `no status and a status not yet loaded do not release it`() {
        assertFalse(relayLanded(null, load))
        assertFalse(relayLanded(CastRemoteStatus(itemId = "new-item"), load))
    }

    @Test fun `the relayed item loaded or failed releases it`() {
        assertTrue(relayLanded(CastRemoteStatus(itemId = "new-item", loaded = true, reported = true), load))
        assertTrue(relayLanded(CastRemoteStatus(itemId = "new-item", failed = true), load))
    }

    @Test fun `a radio relay waits for a radio status`() {
        val radio = load.copy(radio = dev.jellystructure.shared.tv.CastRadioItem(channelId = "r", name = "R"))
        assertFalse(relayLanded(CastRemoteStatus(itemId = "x", loaded = true, reported = true), radio))
        assertTrue(relayLanded(CastRemoteStatus(radio = true, loaded = true, reported = true), radio))
    }

    @Test fun `DEB-9167 the sender's own echo of the LOAD does not release the relay`() {
        // What both senders write into the status the moment they send a LOAD: loaded, the item, the kind — and nothing from the receiver.
        assertFalse(relayLanded(CastRemoteStatus(itemId = "new-item", loaded = true, buffering = true), load))
        val songs = load.copy(tracks = listOf(dev.jellystructure.shared.tv.CastTrackItem(id = "t1", title = "S", durationMs = 1_000)))
        assertFalse(relayLanded(CastRemoteStatus(itemId = "new-item", loaded = true, buffering = true, music = true), songs))
        assertTrue(relayLanded(CastRemoteStatus(itemId = "new-item", loaded = true, music = true, reported = true), songs))
        val radio = load.copy(radio = dev.jellystructure.shared.tv.CastRadioItem(channelId = "r", name = "R"))
        assertFalse(relayLanded(CastRemoteStatus(loaded = true, radio = true), radio))
    }
}
