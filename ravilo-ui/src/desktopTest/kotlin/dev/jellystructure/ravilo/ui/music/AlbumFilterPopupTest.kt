package dev.jellystructure.ravilo.ui.music

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.jellystructure.ravilo.ui.theme.LayoutFamily
import dev.jellystructure.ravilo.ui.theme.LocalLayoutFamily
import dev.jellystructure.shared.tv.MusicAlbumCard
import dev.jellystructure.shared.tv.MusicAlbumDetail
import dev.jellystructure.shared.tv.MusicTrackItem
import kotlin.test.Test
import kotlin.test.assertEquals

/** DEB-8600 (DEB-8577 FR-1, FR-2, FR-3, FR-5, FR-6) — the album page's ▾ rows with their ⋯, and the popup's set. */
@OptIn(ExperimentalTestApi::class)
class AlbumFilterPopupTest {
    private fun song(id: String, vararg v: String) = MusicTrackItem(id = id, title = "Song $id", versions = v.toList())
    private val official = listOf(song("o1"), song("o2", "live"), song("o3", "remix"), song("o4"))
    private val extra = song("e1", "live")
    private val bside = song("b1", "acoustic")
    private val detail = MusicAlbumDetail(
        album = MusicAlbumCard("alb", "Stand-in Album"), tracks = official + extra,
        officialIds = official.map { it.id }, extraIds = listOf(extra.id), bsideTracks = listOf(bside),
    )
    private val plain = MusicAlbumDetail(album = MusicAlbumCard("pl", "Plain Album"), tracks = official)

    private class Store {
        val m = HashMap<String, String>()
        val memory = PlayFilterMemory({ m[it] }, { k, v -> if (v == null) m.remove(k) else m[k] = v })
    }

    private val played = mutableListOf<Triple<List<String>, Int, Boolean>>()

    private fun androidx.compose.ui.test.ComposeUiTest.page(d: MusicAlbumDetail, store: Store, family: LayoutFamily = LayoutFamily.DESKTOP) {
        val loader = MusicLoader<MusicAlbumDetail>(seed = d) { d }
        setContent {
            CompositionLocalProvider(LocalLayoutFamily provides family) {
                Box(Modifier.requiredSize(1024.dp, 768.dp)) {
                    MusicAlbumScreen(loader, onBack = {}, onOpenArtist = {}, onOpenAlbum = {}, onTrackMore = {},
                        onPlayQueue = { l, i, _, s -> played += Triple(l.map { it.id }, i, s) }, filterMemory = store.memory)
                }
            }
        }
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithTag("album-play").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun `every row of the menu has a dots button named with its row, and a tap on the row still plays`() = runComposeUiTest {
        played.clear()
        page(detail, Store())
        onNodeWithTag("album-play-more").performClick()
        for ((row, label) in listOf("play" to "Play album", "shuffle" to "Shuffle", "play_official" to "Play album – without extras", "shuffle_official" to "Shuffle – without extras")) {
            onNodeWithTag("album-row-$row").assertExists()
            onNodeWithTag("album-filter-$row").assertExists()
            onNode(hasContentDescription("Choose songs, $label")).assertExists()
        }
        onNodeWithTag("album-row-play").performClick()
        assertEquals(listOf("o1", "o2", "o3", "o4", "e1", "b1"), played.single().first, "a plain tap on Play album plays the extended order")
        assertEquals(0, onAllNodesWithTag("filter-popup").fetchSemanticsNodes().size)
    }

    @Test fun `a plain album's two rows have dots too`() = runComposeUiTest {
        page(plain, Store())
        onNodeWithTag("album-play-more").performClick()
        onNodeWithTag("album-filter-play").assertExists()
        onNodeWithTag("album-filter-shuffle").assertExists()
        assertEquals(0, onAllNodesWithTag("album-filter-play_official").fetchSemanticsNodes().size)
    }

    @Test fun `the popup's set is what albumPlayFor gives that row, and Play queues the filtered set and remembers under album id`() = runComposeUiTest {
        played.clear()
        val store = Store().apply { memory.write("artist:alb", setOf("remix")) }
        page(detail, store)
        val withExtras = albumPlayFor(detail, AlbumPlayRow.PLAY).first
        onNodeWithTag("album-play-more").performClick()
        onNodeWithTag("album-filter-play").performClick()
        onNodeWithTag("filter-heading").assertTextEquals("Play album")
        // The first open is all ticked: the artist's choice under the same id is not this page's.
        onNodeWithTag("filter-count").assertTextEquals("${withExtras.size} of ${withExtras.size} songs")
        for (k in listOf("none", "live", "remix", "acoustic")) onNodeWithTag("filter-row-$k").assertExists()
        onNodeWithTag("filter-row-live").performClick()
        onNodeWithTag("filter-count").assertTextEquals("4 of 6 songs")
        onNodeWithTag("filter-button").assertTextEquals("Play")
        onNodeWithTag("filter-button").performClick()
        assertEquals(Triple(listOf("o1", "o3", "o4", "b1"), 0, false), played.single())
        assertEquals(setOf("live"), store.memory.read("album:alb"))
    }

    @Test fun `the official rows list only the official album's types, and a shuffle row's button shuffles`() = runComposeUiTest {
        played.clear()
        page(detail, Store())
        onNodeWithTag("album-play-more").performClick()
        onNodeWithTag("album-filter-shuffle_official").performClick()
        onNodeWithTag("filter-heading").assertTextEquals("Shuffle – without extras")
        assertEquals(albumPlayFor(detail, AlbumPlayRow.SHUFFLE_OFFICIAL).first.size, 4)
        assertEquals(0, onAllNodesWithTag("filter-row-acoustic").fetchSemanticsNodes().size, "the B-side's type is not in the official album")
        onNodeWithTag("filter-count").assertTextEquals("4 of 4 songs")
        onNodeWithTag("filter-button").assertTextEquals("Shuffle")
        onNodeWithTag("filter-row-remix").performClick()
        onNodeWithTag("filter-button").performClick()
        val (ids, start, shuffle) = played.single()
        assertEquals(setOf("o1", "o2", "o4"), ids.toSet())
        assertEquals(true, shuffle)
        assertEquals(true, start in ids.indices)
    }

    @Test fun `dismissing the popup plays nothing and remembers nothing, and a reopened one starts from the remembered ticks`() = runComposeUiTest {
        played.clear()
        val store = Store().apply { memory.write("album:alb", setOf("live", "none")) }
        page(detail, store)
        onNodeWithTag("album-play-more").performClick()
        onNodeWithTag("album-filter-play_official").performClick()
        onNodeWithTag("filter-count").assertTextEquals("1 of 4 songs")
        onNodeWithTag("filter-row-live").performClick()
        // Escape closes: nothing played, and the stored choice is as it was.
        onNodeWithTag("filter-popup").performKeyInput { pressKey(androidx.compose.ui.input.key.Key.Escape) }
        waitForIdle()
        assertEquals(emptyList(), played)
        assertEquals(setOf("live", "none"), store.memory.read("album:alb"))
    }
}
