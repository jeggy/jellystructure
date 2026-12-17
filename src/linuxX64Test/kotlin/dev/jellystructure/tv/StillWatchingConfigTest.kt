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
 * resolution, clamping on every write path and on resolve, follow-the-default, and reset.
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
    fun `a pick that clamps onto the default follows it`() {
        val svc = service()
        svc.save(GLOBAL_USER_ID, RaviloConfig(stillWatchingEpisodes = 99))
        svc.viewerPicks("viewer", 150)
        assertNull(svc.getBehaviourOverlay("viewer").stillWatchingEpisodes)
        assertEquals(99, svc.getConfig("viewer").stillWatchingEpisodes)
    }

    @Test
    fun `a 7 is stored and resolved as 7 on all three write paths`() {
        val svc = service()
        svc.viewerPicks("viewer", 7)
        assertEquals(7, svc.getBehaviourOverlay("viewer").stillWatchingEpisodes)
        assertEquals(7, svc.getConfig("viewer").stillWatchingEpisodes)
        svc.setAdminStillWatchingEpisodes("admin-set", 7)
        assertEquals(7, svc.getBehaviourOverlay("admin-set").stillWatchingEpisodes)
        assertEquals("admin", svc.getBehaviourOverlay("admin-set").stillWatchingEpisodesWriter)
        assertEquals(7, svc.getConfig("admin-set").stillWatchingEpisodes)
        svc.save(GLOBAL_USER_ID, RaviloConfig(stillWatchingEpisodes = 7))
        assertEquals(7, svc.getGlobalConfig().stillWatchingEpisodes)
        assertEquals(7, svc.getConfig("someone-else").stillWatchingEpisodes)
    }

    @Test
    fun `every write path clamps to 0 or 1 to 99`() {
        val svc = service()
        // the viewer's PUT /api/tv/settings, against the default of 10
        for ((sent, stored) in listOf(-4 to 0, 1 to 1, 17 to 17, 99 to 99, 100 to 99, 500 to 99)) {
            svc.viewerPicks("v-$sent", sent)
            assertEquals(stored, svc.getBehaviourOverlay("v-$sent").stillWatchingEpisodes, "viewer sent $sent")
            assertEquals(stored, svc.getConfig("v-$sent").stillWatchingEpisodes, "viewer sent $sent")
        }
        // the admin's per-viewer PUT
        svc.setAdminStillWatchingEpisodes("admin-set", 150)
        assertEquals(99, svc.getBehaviourOverlay("admin-set").stillWatchingEpisodes)
        svc.setAdminStillWatchingEpisodes("admin-set", -1)
        assertEquals(0, svc.getBehaviourOverlay("admin-set").stillWatchingEpisodes)
        // the global save
        svc.save(GLOBAL_USER_ID, RaviloConfig(stillWatchingEpisodes = 150))
        assertEquals(99, svc.getGlobalConfig().stillWatchingEpisodes)
        svc.save(GLOBAL_USER_ID, RaviloConfig(stillWatchingEpisodes = -1))
        assertEquals(0, svc.getGlobalConfig().stillWatchingEpisodes)
    }

    @Test
    fun `still_watching_default follows the household default and ignores what a client sends`() {
        val svc = service()
        assertEquals(10, svc.getConfig("viewer").stillWatchingDefault)
        svc.save(GLOBAL_USER_ID, RaviloConfig(stillWatchingEpisodes = 7, stillWatchingDefault = 3))
        assertEquals(7, svc.getGlobalConfig().stillWatchingDefault)
        assertEquals(7, svc.getConfig("viewer").stillWatchingDefault)
        svc.viewerPicks("viewer", 20)
        assertEquals(7, svc.getConfig("viewer").stillWatchingDefault, "the viewer's own count does not move it")
        assertEquals(20, svc.getConfig("viewer").stillWatchingEpisodes)
        svc.save(GLOBAL_USER_ID, RaviloConfig(stillWatchingEpisodes = 150))
        assertEquals(99, svc.getConfig("viewer").stillWatchingDefault)
    }

    @Test
    fun `an out of range value already in the store is clamped on resolve`() {
        val svc = service()
        svc.getGlobalConfig()   // seed
        svc.saveBehaviourOverlay("viewer", BehaviourOverlay(stillWatchingEpisodes = 150, stillWatchingEpisodesWriter = "viewer"))
        assertEquals(99, svc.getConfig("viewer").stillWatchingEpisodes)
        assertEquals(99, svc.resolveBehaviour("viewer").stillWatchingEpisodes.value)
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
