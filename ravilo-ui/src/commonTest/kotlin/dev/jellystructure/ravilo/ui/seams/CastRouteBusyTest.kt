package dev.jellystructure.ravilo.ui.seams

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** R353 (FR-R353-1) — an idle Cast device's status line is its model name, never an app it is "busy" with. */
class CastRouteBusyTest {
    @Test
    fun `an idle device's model name is not an app`() {
        assertNull(castRouteBusyWith("Nest Wifi point", modelName = "Nest Wifi point"))
        assertNull(castRouteBusyWith("Google Nest Hub", modelName = "Google Nest Hub"))
        assertNull(castRouteBusyWith(" nest wifi point ", modelName = "Nest Wifi point"))
    }

    @Test
    fun `the device's own name is not an app either`() {
        assertNull(castRouteBusyWith("Kitchen", modelName = "Nest Wifi point", friendlyName = "Kitchen"))
    }

    @Test
    fun `nothing said is nothing known`() {
        assertNull(castRouteBusyWith(null, modelName = "Nest Wifi point"))
        assertNull(castRouteBusyWith("  ", modelName = "Nest Wifi point"))
    }

    @Test
    fun `a running app is named`() {
        assertEquals("Spotify", castRouteBusyWith("Spotify", modelName = "Nest Wifi point"))
        assertEquals("Ravilo", castRouteBusyWith("Ravilo", modelName = "Nest Wifi point"))
    }

    @Test
    fun `with no model name known the line is kept`() {
        assertEquals("Spotify", castRouteBusyWith("Spotify", modelName = null))
    }

    // DEB-6525 — the Default Media Receiver sets no status text, so the route says the model name while it plays; the
    // device's own record (`rs`) is what names the app (Pixel 7 → the Stue speaker, 2026-11-30).
    @Test
    fun `a model-name status line with a running app in the record is busy with that app`() {
        assertEquals("Default Media Receiver", castRouteBusyWith("Nest Wifi point", modelName = "Nest Wifi point", runningApp = "Default Media Receiver"))
        assertEquals("Default Media Receiver", castRouteBusyWith(null, modelName = "Nest Wifi point", runningApp = " Default Media Receiver "))
    }

    @Test
    fun `an idle device stays idle when its record names nothing`() {
        assertNull(castRouteBusyWith("Nest Wifi point", modelName = "Nest Wifi point", runningApp = null))
        assertNull(castRouteBusyWith("Nest Wifi point", modelName = "Nest Wifi point", runningApp = "  "))
    }

    @Test
    fun `the status line names the app when it does, before the record`() {
        assertEquals("Casting: a song", castRouteBusyWith("Casting: a song", modelName = "Nest Wifi point", runningApp = "Spotify"))
    }

    // DEB-6851 — two routes for one speaker (the TXT-id one and a UUID-keyed one): both read the app.
    @Test
    fun `a route whose id the record does not know is found by its name`() {
        val running = CastRunning(byId = mapOf("5c29d6c2cf1f5b05" to "Default Media Receiver"), byName = mapOf("gæsteværelse" to "Default Media Receiver"))
        assertEquals("Default Media Receiver", running.appFor(listOf("5c29d6c2cf1f5b05", "route-1"), "Gæsteværelse"))
        assertEquals("Default Media Receiver", running.appFor(listOf(null, "593654f4-0000-0000-0000-000000000000"), " Gæsteværelse "))
        assertEquals("Default Media Receiver", running.appFor(listOf("a-device-id-the-sdk-reports", "faead8bc"), "GÆSTEVÆRELSE"))
    }

    @Test
    fun `a device the records say nothing about stays idle`() {
        val running = CastRunning(byId = mapOf("x" to "Spotify"), byName = mapOf("kitchen" to "Spotify"))
        assertNull(running.appFor(listOf("y", "z"), "Stue"))
        assertNull(running.appFor(listOf(null), null))
        assertNull(CastRunning().appFor(listOf("x"), "Kitchen"))
    }

    @Test
    fun `the id wins over the name`() {
        val running = CastRunning(byId = mapOf("a" to "Spotify"), byName = mapOf("kitchen" to "YouTube"))
        assertEquals("Spotify", running.appFor(listOf("a"), "Kitchen"))
    }
}
