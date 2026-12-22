package dev.jellystructure.ravilo.ui.music

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.jellystructure.ravilo.ui.components.LocalDesktopTitle
import dev.jellystructure.ravilo.ui.isMacPlatform
import dev.jellystructure.ravilo.ui.theme.LayoutFamily
import dev.jellystructure.ravilo.ui.theme.LocalLayoutFamily
import dev.jellystructure.shared.tv.MusicSearch
import dev.jellystructure.shared.tv.TvApiClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * DEB-9941 (R337, FR-R337-5) — the header bar names the page that is showing. Music's search results take the Browse
 * page's place, so the frame still hands the bar the chip's name (*Albums*); the page says *Search* itself.
 */
@OptIn(ExperimentalTestApi::class)
class MusicSearchHeaderTitleTest {
    private fun store() = MusicBrowseStore(TvApiClient(HttpClient(OkHttp), "http://127.0.0.1:1", { "token" }, platform = "tv"))
        .also { it.searchMusic = { MusicSearch() } }

    /** The Browse page as the desktop's frame draws it on Albums: the frame's title is the chip's. */
    private fun ComposeUiTest.page(family: LayoutFamily, externalQuery: () -> String?, ownField: Boolean = false, store: MusicBrowseStore = store()) {
        setContent {
            CompositionLocalProvider(LocalLayoutFamily provides family, LocalDesktopTitle provides "Albums") {
                Box(Modifier.requiredSize(1280.dp, 800.dp)) {
                    MusicBrowseScreen(store = store, chip = "albums", onChip = {}, focusInput = false, onFocusInputConsumed = {},
                        onProfile = {}, onOpenAlbum = {}, onOpenArtist = {}, onOpenPlaylist = {}, onTrackMore = {}, scrollToTopTick = 0,
                        externalQuery = externalQuery(), ownField = ownField)
                }
            }
        }
    }

    @Test fun `a query is the search page, and so is the rail's own field`() {
        assertFalse(browseShowsAsSearch(query = "", externalQuery = "", ownField = false), "the sidebar's field empty: the chip's page")
        assertTrue(browseShowsAsSearch(query = "word", externalQuery = "word", ownField = false), "typed in the sidebar's field")
        assertTrue(browseShowsAsSearch(query = "word", externalQuery = null, ownField = false), "typed in the page's own field")
        assertTrue(browseShowsAsSearch(query = "", externalQuery = null, ownField = true), "the rail's Search item, nothing typed yet")
        assertFalse(browseShowsAsSearch(query = "", externalQuery = "", ownField = true), "the sidebar is back: its field is the search, and it is empty")
        assertFalse(browseShowsAsSearch(query = "   ", externalQuery = "   ", ownField = false), "spaces are no query")
    }

    @Test fun `typing in the sidebar's field titles the header bar Search, and emptying it gives the chip's name back`() = runComposeUiTest {
        if (isMacPlatform) return@runComposeUiTest   // the Mac's toolbar has no title
        var typed by mutableStateOf("")
        page(LayoutFamily.DESKTOP, { typed })
        onNodeWithTag("desk-toolbar-title").assertTextEquals("Albums")
        typed = "word"
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithTag("desk-toolbar-title").fetchSemanticsNodes().single().config.toString().contains("Search") }
        onNodeWithTag("desk-toolbar-title").assertTextEquals("Search")
        typed = ""
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithTag("desk-toolbar-title").fetchSemanticsNodes().single().config.toString().contains("Albums") }
        onNodeWithTag("desk-toolbar-title").assertTextEquals("Albums")
    }

    @Test fun `the rail's search page is titled Search before a word is typed and after`() = runComposeUiTest {
        if (isMacPlatform) return@runComposeUiTest
        val store = store()
        page(LayoutFamily.DESKTOP, { null }, ownField = true, store = store)
        onNodeWithTag("desk-toolbar-title").assertTextEquals("Search")
        store.onQuery("word")
        waitForIdle()
        onNodeWithTag("desk-toolbar-title").assertTextEquals("Search")
    }

    @Test fun `off the desktop layout a search adds no page name to the bar`() = runComposeUiTest {
        val store = store()
        page(LayoutFamily.TV, { null }, store = store)
        store.onQuery("word")
        waitForIdle()
        assertEquals(0, onAllNodesWithTag("desk-toolbar-title").fetchSemanticsNodes().size)
        assertEquals(0, onAllNodes(androidx.compose.ui.test.hasText("· Search")).fetchSemanticsNodes().size, "R136's page-context label is not a search's")
    }
}
