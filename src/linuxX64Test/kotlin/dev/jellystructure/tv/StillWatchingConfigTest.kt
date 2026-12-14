package dev.jellystructure.tv

import dev.jellystructure.db.createDatabase
import dev.jellystructure.shared.tv.BehaviourOverlay
import dev.jellystructure.shared.tv.RaviloConfig
import platform.posix.getpid
import platform.posix.unlink
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * DEB-8666 (FR-1, FR-2) — the still-watching count on the server: household default, viewer → admin → default
 * resolution, snapping on every write path and on resolve, follow-the-default, and reset.
 */
class StillWatchingConfigTest {
    private val dbPath = "/tmp/jellystructure-test-still-watching-${getpid()}.db"

    @AfterTest
    fun tearDown() { unlink(dbPath) }

    private fun service() = RaviloConfigService(createDatabase(dbPath))

    private fun RaviloConfigService.viewerPicks(userId: String, n: Int) =
        applyViewerSettings(userId, skin = null, showContinueProgress = null, autoplayNext = null, tileShape = null, stillWatchingEpisodes = n)

    @Test
    fun `a fresh install asks after ten from the global default`() {
        val svc = service()
        assertEquals(10, svc.getConfig("viewer").stillWatchingEpisodes)
        val r = svc.resolveBehaviour("viewer").stillWatchingEpisodes
        assertEquals(10, r.value)
        assertEquals("global", r.source)
    }

    @Test
    fun `the household default reaches a viewer who chose nothing`() {
        val svc = service()
        svc.save(GLOBAL_USER_ID, RaviloConfig(stillWatchingEpisodes = 5))
        assertEquals(5, svc.getConfig("viewer").stillWatchingEpisodes)
        assertEquals(5, svc.getGlobalConfig().stillWatchingEpisodes)
    }

    @Test
    fun `a viewer's pick beats the admin's which beats the default`() {
        val svc = service()
        svc.setAdminStillWatchingEpisodes("viewer", 3)
        assertEquals(3, svc.getConfig("viewer").stillWatchingEpisodes)
        assertEquals("admin", svc.resolveBehaviour("viewer").stillWatchingEpisodes.source)
        svc.viewerPicks("viewer", 0)
        assertEquals(0, svc.getConfig("viewer").stillWatchingEpisodes)
        assertEquals("viewer", svc.resolveBehaviour("viewer").stillWatchingEpisodes.source)
        assertEquals(10, svc.getConfig("someone-else").stillWatchingEpisodes, "another viewer is untouched")
    }

    @Test
    fun `a viewer's pick equal to the default is stored as follow the default`() {
        val svc = service()
        svc.viewerPicks("viewer", 3)
        svc.viewerPicks("viewer", 10)
        val overlay = svc.getBehaviourOverlay("viewer")
        assertNull(overlay.stillWatchingEpisodes)
        assertNull(overlay.stillWatchingEpisodesWriter)
        // ... so a later change of the household default still reaches them.
        svc.save(GLOBAL_USER_ID, RaviloConfig(stillWatchingEpisodes = 5))
        assertEquals(5, svc.getConfig("viewer").stillWatchingEpisodes)
    }

    @Test
    fun `a pick that snaps onto the default follows it`() {
        val svc = service()
        svc.save(GLOBAL_USER_ID, RaviloConfig(stillWatchingEpisodes = 5))
        svc.viewerPicks("viewer", 6)
        assertNull(svc.getBehaviourOverlay("viewer").stillWatchingEpisodes)
    }

    @Test
    fun `every write path snaps to 0 3 5 or 10`() {
        val svc = service()
        // the viewer's PUT /api/tv/settings, against a household default of 3 (a sent 2 snaps onto it and follows it)
        svc.save(GLOBAL_USER_ID, RaviloConfig(stillWatchingEpisodes = 3))
        for ((sent, stored) in listOf(-4 to 0, 4 to 5, 7 to 5, 8 to 10, 500 to 10)) {
            svc.viewerPicks("v-$sent", sent)
            assertEquals(stored, svc.getBehaviourOverlay("v-$sent").stillWatchingEpisodes, "viewer sent $sent")
            assertEquals(stored, svc.getConfig("v-$sent").stillWatchingEpisodes, "viewer sent $sent")
        }
        svc.viewerPicks("v-two", 2)
        assertNull(svc.getBehaviourOverlay("v-two").stillWatchingEpisodes)
        assertEquals(3, svc.getConfig("v-two").stillWatchingEpisodes)
        // the admin's per-viewer PUT
        svc.save(GLOBAL_USER_ID, RaviloConfig())
        svc.setAdminStillWatchingEpisodes("admin-set", 99)
        assertNull(svc.getBehaviourOverlay("admin-set").stillWatchingEpisodes, "99 snaps to 10, the default")
        svc.setAdminStillWatchingEpisodes("admin-set", 1)
        assertEquals(3, svc.getBehaviourOverlay("admin-set").stillWatchingEpisodes)
        assertEquals("admin", svc.getBehaviourOverlay("admin-set").stillWatchingEpisodesWriter)
        // the global save
        svc.save(GLOBAL_USER_ID, RaviloConfig(stillWatchingEpisodes = 6))
        assertEquals(5, svc.getGlobalConfig().stillWatchingEpisodes)
        svc.save(GLOBAL_USER_ID, RaviloConfig(stillWatchingEpisodes = -1))
        assertEquals(0, svc.getGlobalConfig().stillWatchingEpisodes)
    }

    @Test
    fun `an unsnapped value already in the store is snapped on resolve`() {
        val svc = service()
        svc.getGlobalConfig()   // seed
        svc.saveBehaviourOverlay("viewer", BehaviourOverlay(stillWatchingEpisodes = 6, stillWatchingEpisodesWriter = "viewer"))
        assertEquals(5, svc.getConfig("viewer").stillWatchingEpisodes)
        assertEquals(5, svc.resolveBehaviour("viewer").stillWatchingEpisodes.value)
    }

    @Test
    fun `the admin cannot overwrite a viewer's own pick and a reset clears it`() {
        val svc = service()
        svc.viewerPicks("viewer", 0)
        svc.setAdminStillWatchingEpisodes("viewer", 5)
        assertEquals(0, svc.getConfig("viewer").stillWatchingEpisodes)
        svc.resetBehaviourField("viewer", "still_watching_episodes")
        assertNull(svc.getBehaviourOverlay("viewer").stillWatchingEpisodes)
        assertNull(svc.getBehaviourOverlay("viewer").stillWatchingEpisodesWriter)
        assertEquals(10, svc.getConfig("viewer").stillWatchingEpisodes)
    }

    @Test
    fun `a write that names no count leaves it alone`() {
        val svc = service()
        svc.viewerPicks("viewer", 3)
        svc.applyViewerSettings("viewer", skin = null, showContinueProgress = null, autoplayNext = false, tileShape = null)
        assertEquals(3, svc.getConfig("viewer").stillWatchingEpisodes)
    }
}
