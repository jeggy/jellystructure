package dev.jellystructure.ravilo.ui.seams

import dev.jellystructure.shared.tv.CastLoadData
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RelayLandedTest {
    private val load = CastLoadData(serverUrl = "https://s", code = "c", itemId = "new-item", title = "T")

    @Test fun `a status left from the cast before does not release the relay`() {
        assertFalse(relayLanded(CastRemoteStatus(itemId = "old-item", loaded = true), load))
        assertFalse(relayLanded(CastRemoteStatus(itemId = "old-item", failed = true), load))
    }

    @Test fun `no status and a status not yet loaded do not release it`() {
        assertFalse(relayLanded(null, load))
        assertFalse(relayLanded(CastRemoteStatus(itemId = "new-item"), load))
    }

    @Test fun `the relayed item loaded or failed releases it`() {
        assertTrue(relayLanded(CastRemoteStatus(itemId = "new-item", loaded = true), load))
        assertTrue(relayLanded(CastRemoteStatus(itemId = "new-item", failed = true), load))
    }

    @Test fun `a radio relay waits for a radio status`() {
        val radio = load.copy(radio = dev.jellystructure.shared.tv.CastRadioItem(channelId = "r", name = "R"))
        assertFalse(relayLanded(CastRemoteStatus(itemId = "x", loaded = true), radio))
        assertTrue(relayLanded(CastRemoteStatus(radio = true, loaded = true), radio))
    }
}
