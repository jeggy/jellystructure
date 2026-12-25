package dev.jellystructure.ravilo.ui.screens

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.down
import androidx.compose.ui.test.moveTo
import androidx.compose.ui.test.up
import androidx.compose.ui.geometry.Offset
import dev.jellystructure.ravilo.ui.remote.OneRemote
import dev.jellystructure.ravilo.ui.remote.RemoteExtras
import dev.jellystructure.ravilo.ui.remote.RemoteModel
import dev.jellystructure.ravilo.ui.seams.CastRemoteStatus
import dev.jellystructure.ravilo.ui.theme.LocalReducedMotion
import dev.jellystructure.shared.tv.ScrubPreviews
import kotlinx.coroutines.CompletableDeferred
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * DEB-8865 (DEB-8849 FR-6) — the phone as the remote of a cast: dragging the scrubber shows FR-4's tile with the dark bubble under it when the
 * session's row carries a descriptor, the bubble alone when it does not, the title steps aside for any drag, and nothing is fetched before the
 * finger moves.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h900dp-mdpi")
class OneRemoteSeekPreviewTest {
    @get:Rule val rule = createComposeRule()

    private val cut = ScrubPreviews("/api/tv/previews/i/s/320/{sheet}.jpg", 320, 180, 10, 10, 19, 10_000)
    private val film = CastRemoteStatus(itemId = "f", title = "Stand-in Title", positionMs = 100_000, durationMs = 3_600_000, playing = true, loaded = true)

    private fun draw(status: CastRemoteStatus, extras: RemoteExtras) {
        dev.jellystructure.ravilo.ui.RaviloAppContext.init(androidx.test.core.app.ApplicationProvider.getApplicationContext())
        val model = RemoteModel(sessionId = "s", placeName = "Stue TV", placeIcon = "tv", status = status, kind = "film", ops = setOf("play", "pause", "seek", "stop"), ownerName = "Olivar")
        val remote = OneRemote(model, NoActions, extras)
        rule.setContent {
            CompositionLocalProvider(LocalReducedMotion provides true) {
                OneRemoteScreen(remote = remote, onBack = {}, onPlayAgain = {}, onPlayHere = { _, _, _ -> }, desktop = false)
            }
        }
        rule.waitForIdle()
    }

    private fun count(tag: String) = rule.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().size
    private fun titleAlpha(): Float = rule.onNodeWithTag(REMOTE_TITLE_TAG).fetchSemanticsNode().config.getOrNull(HandsetStepAsideAlpha)!!

    private fun drag(then: () -> Unit) {
        rule.onNodeWithTag(REMOTE_SEEK_TAG).performTouchInput { down(Offset(width * 0.2f, centerY)); moveTo(Offset(width * 0.5f, centerY)) }
        rule.waitForIdle()
        then()
        rule.onNodeWithTag(REMOTE_SEEK_TAG).performTouchInput { up() }
        rule.waitForIdle()
    }

    @Test fun `a descriptor on the row draws the tile above the bubble, and a sheet is asked for only once the finger moves`() {
        // the loader runs on Dispatchers.Default (OneRemoteScreen), so the lambda writes from a worker thread
        val asked = java.util.Collections.synchronizedList(mutableListOf<Int>())
        val never = CompletableDeferred<ByteArray?>()
        draw(film.copy(scrubPreviews = cut), RemoteExtras(scrubSheet = { _, n -> asked += n; never.await() }))
        assertEquals(emptyList(), asked, "nothing is fetched before the drag")
        drag {
            assertEquals(1, count(SCRUB_TILE_TAG), "the tile shows while the finger is down")
            assertEquals(1, count(HANDSET_BUBBLE_TAG))
            val tile = rule.onNodeWithTag(SCRUB_TILE_TAG).fetchSemanticsNode().boundsInRoot
            val bubble = rule.onNodeWithTag(HANDSET_BUBBLE_TAG).fetchSemanticsNode().boundsInRoot
            assertEquals(160f, tile.width, 1.5f); assertEquals(90f, tile.height, 1.5f)
            assertTrue(tile.bottom <= bubble.top, "the tile is above the bubble: $tile $bubble")
            rule.waitUntil(2_000) { asked.isNotEmpty() } // the fetch hops to Dispatchers.Default; waitForIdle() does not wait for it
            assertEquals(0f, titleAlpha(), "the title steps aside")
        }
        assertEquals(0, count(SCRUB_TILE_TAG)); assertEquals(0, count(HANDSET_BUBBLE_TAG))
        assertEquals(1f, titleAlpha(), "and comes back on release")
    }

    @Test fun `a row with no descriptor draws the bubble alone and still steps the title aside`() {
        draw(film, RemoteExtras(scrubSheet = { _, _ -> error("no descriptor, no fetch") }))
        drag {
            assertEquals(0, count(SCRUB_TILE_TAG))
            assertEquals(1, count(HANDSET_BUBBLE_TAG))
            assertEquals(0f, titleAlpha())
        }
    }

    @Test fun `a descriptor but no way to fetch is the bubble alone, never an empty frame`() {
        draw(film.copy(scrubPreviews = cut), RemoteExtras())
        drag {
            assertEquals(0, count(SCRUB_TILE_TAG))
            assertEquals(1, count(HANDSET_BUBBLE_TAG))
        }
    }
}
