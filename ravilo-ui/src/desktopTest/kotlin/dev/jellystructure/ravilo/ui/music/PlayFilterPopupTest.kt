package dev.jellystructure.ravilo.ui.music

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.jellystructure.ravilo.ui.theme.LayoutFamily
import dev.jellystructure.ravilo.ui.theme.LocalLayoutFamily
import dev.jellystructure.shared.tv.MusicSelection
import dev.jellystructure.shared.tv.MusicTrackItem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** DEB-8599 (DEB-8577 FR-1, FR-3, FR-5, FR-6) — the artist page's ▾ rows with their ⋯, and the popup's rows, count line and button. */
@OptIn(ExperimentalTestApi::class)
class PlayFilterPopupTest {
    private fun song(id: String, vararg v: String) = MusicTrackItem(id = id, title = "Song $id", versions = v.toList())
    private val plain = (1..5).map { song("p$it") }
    private val live = listOf(song("l1", "live"), song("l2", "live"))
    private val remix = listOf(song("r1", "remix"))
    private val set = plain + live + remix   // 8 songs: No version 5, Live 2, Remix 1

    private class Store {
        val m = HashMap<String, String>()
        val memory = PlayFilterMemory({ m[it] }, { k, v -> if (v == null) m.remove(k) else m[k] = v })
    }

    private fun view(unticked: Set<String>, rows: List<PlayFilterRow>? = playFilterRows(set), verb: String = "Play") =
        PlayFilterView("Oldest first", "Stand-in Artist", rows, unticked, playFilter(set, unticked).size, set.size, verb)

    @Test fun `the popup lists No version first, then the types the set has, with the count line and an enabled button`() = runComposeUiTest {
        setContent { Box(Modifier.width(320.dp)) { PlayFilterBody(view(emptySet()), onToggle = {}, onPlay = {}, desk = true, firstFocus = null) } }
        onNodeWithTag("filter-heading").assertTextEquals("Oldest first")
        val tags = onAllNodesWithTag("filter-row-none", useUnmergedTree = true).fetchSemanticsNodes().size +
            listOf("live", "remix", "acoustic", "session", "interlude").sumOf { onAllNodesWithTag("filter-row-$it", useUnmergedTree = true).fetchSemanticsNodes().size }
        assertEquals(3, tags, "No version, Live and Remix: a type the set has no song of is not listed")
        val none = onNodeWithTag("filter-row-none").fetchSemanticsNode().boundsInRoot.top
        val liveTop = onNodeWithTag("filter-row-live").fetchSemanticsNode().boundsInRoot.top
        val remixTop = onNodeWithTag("filter-row-remix").fetchSemanticsNode().boundsInRoot.top
        assertTrue(none < liveTop && liveTop < remixTop, "No version first, then 292's order")
        onNodeWithTag("filter-count").assertTextEquals("8 of 8 songs")
        onNodeWithTag("filter-button").assertIsEnabled()
    }

    @Test fun `a tap on a row toggles it, the count line follows, and nothing left reads the empty line and kills the button`() = runComposeUiTest {
        setContent {
            var unticked by remember { mutableStateOf(emptySet<String>()) }
            Box(Modifier.width(320.dp)) {
                PlayFilterBody(view(unticked), onToggle = { k -> unticked = if (k in unticked) unticked - k else unticked + k }, onPlay = {}, desk = true, firstFocus = null)
            }
        }
        onNodeWithTag("filter-row-live").performClick()
        onNodeWithTag("filter-count").assertTextEquals("6 of 8 songs")
        onNodeWithTag("filter-row-live").performClick()
        onNodeWithTag("filter-count").assertTextEquals("8 of 8 songs")
        for (k in listOf("none", "live", "remix")) onNodeWithTag("filter-row-$k").performClick()
        onNodeWithTag("filter-count").assertTextEquals("Nothing left to play")
        onNodeWithTag("filter-button").assertIsNotEnabled()
    }

    @Test fun `while the route answers the popup shows the wait, no count line, and a dead button`() = runComposeUiTest {
        setContent { Box(Modifier.width(320.dp)) { PlayFilterBody(view(emptySet(), rows = null), onToggle = {}, onPlay = {}, desk = true, firstFocus = null) } }
        onNodeWithTag("filter-loading").assertExists()
        assertEquals(0, onAllNodesWithTag("filter-count").fetchSemanticsNodes().size)
        onNodeWithTag("filter-button").assertIsNotEnabled()
    }

    private class Rig {
        val asked = mutableListOf<PlayAllRequest>()
        val played = mutableListOf<Triple<List<MusicTrackItem>, Int, Boolean>>()
        var answer: MusicSelection? = null
        val playAll = PlayAll(
            fetch = { r, _ -> asked += r; answer ?: error("no answer") },
            play = { tracks, index, _, shuffle -> played += Triple(tracks, index, shuffle) },
            pick = { 0 },
        )
    }

    private fun androidx.compose.ui.test.ComposeUiTest.artistControl(rig: Rig, store: Store, topTracks: List<MusicTrackItem>) = setContent {
        CompositionLocalProvider(LocalLayoutFamily provides LayoutFamily.DESKTOP) {
            var pick by remember { mutableStateOf<ArtistPick?>(null) }
            Box(Modifier.width(400.dp)) {
                ArtistPlayAll(rig.playAll, "hl", MusicContext("artist", "Stand-in Artist", "hl"), topTracks, Modifier, pick, "Stand-in Artist", store.memory) { pick = it }
            }
        }
    }

    @Test fun `the menu has Newest, Oldest, Most played and Shuffle, each with a dots button named with its row`() = runComposeUiTest {
        artistControl(Rig(), Store(), set)
        onNodeWithTag("artist-play-more").performClick()
        for ((order, label) in listOf("newest" to "Newest first", "oldest" to "Oldest first", "most_played" to "Most played", "shuffle" to "Shuffle")) {
            onNodeWithTag("artist-row-$order").assertExists()
            onNodeWithTag("artist-filter-$order").assertExists()
            onNode(hasContentDescription("Choose songs, $label")).assertExists()
        }
    }

    @Test fun `the dots on Oldest first open the popup at once, ask the route, and Play queues the filtered set and remembers the unticked types`() = runComposeUiTest {
        val rig = Rig().apply { answer = MusicSelection(set, set.size, false) }
        val store = Store()
        artistControl(rig, store, emptyList())
        onNodeWithTag("artist-play-more").performClick()
        onNodeWithTag("artist-filter-oldest").performClick()
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithTag("filter-row-live").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(listOf(PlayAllRequest("artist", sort = "oldest", artist = "hl")), rig.asked)
        onNodeWithTag("filter-count").assertTextEquals("8 of 8 songs")
        onNodeWithTag("filter-row-live").performClick()
        onNodeWithTag("filter-row-remix").performClick()
        onNodeWithTag("filter-count").assertTextEquals("5 of 8 songs")
        assertEquals(emptyMap(), store.m, "ticking stores nothing")
        onNodeWithTag("filter-button").performClick()
        assertEquals(1, rig.played.size)
        assertEquals(plain, rig.played.single().first, "the order kept, the unticked types left out")
        assertEquals(0, rig.played.single().second)
        assertEquals(false, rig.played.single().third)
        assertEquals(setOf("live", "remix"), store.memory.read("artist:hl"))
    }

    @Test fun `a reopened popup starts from the remembered ticks, and Shuffle plays shuffled from a random song`() = runComposeUiTest {
        val rig = Rig()
        val store = Store().apply { memory.write("artist:hl", setOf("live")) }
        artistControl(rig, store, set)
        onNodeWithTag("artist-play-more").performClick()
        onNodeWithTag("artist-filter-shuffle").performClick()
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithTag("filter-row-live").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(emptyList(), rig.asked, "a local row makes no request")
        onNodeWithTag("filter-count").assertTextEquals("6 of 8 songs")
        onNodeWithTag("filter-button").assertTextEquals("Shuffle")
        onNodeWithTag("filter-button").performClick()
        assertEquals(Triple(plain + remix, 0, true), rig.played.single())
    }

    @Test fun `a failed request closes the popup and plays nothing`() = runComposeUiTest {
        val rig = Rig()   // no answer: the fetch throws
        artistControl(rig, Store(), set)
        onNodeWithTag("artist-play-more").performClick()
        onNodeWithTag("artist-filter-newest").performClick()
        waitUntil(timeoutMillis = 5_000) { rig.asked.isNotEmpty() }
        waitForIdle()
        assertEquals(0, onAllNodesWithTag("filter-popup").fetchSemanticsNodes().size)
        assertEquals(emptyList(), rig.played)
    }
}
