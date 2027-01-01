package dev.jellystructure.ravilo.ui.music

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import dev.jellystructure.shared.tv.MusicTrackItem
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import dev.jellystructure.ravilo.ui.i18n.WithLocale
import dev.jellystructure.ravilo.ui.screens.TitleTabsTags
import dev.jellystructure.ravilo.ui.theme.LayoutFamily
import dev.jellystructure.ravilo.ui.theme.LocalCompact
import dev.jellystructure.ravilo.ui.theme.LocalHandset
import dev.jellystructure.ravilo.ui.theme.LocalLayoutFamily
import dev.jellystructure.ravilo.ui.theme.LocalReducedMotion
import dev.jellystructure.shared.tv.MediaCard
import dev.jellystructure.shared.tv.MediaKind
import dev.jellystructure.shared.tv.MovieDetail
import dev.jellystructure.shared.tv.MusicArtistCard
import dev.jellystructure.shared.tv.MusicArtistDetail
import dev.jellystructure.shared.tv.MusicVideoCard
import dev.jellystructure.shared.tv.TvExtra
import androidx.compose.ui.geometry.Size
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DEB-11677 (DEB-11501, a-title-shows-its-extras FR-8, owner decision c28a3b7d: A, a small page) — a concert with extras says **+ n extras ›** under its card
 * and opens its small page on a tap; one with none plays on a tap. The small page holds Play and the extras, plays an extra as the title page does, and
 * remembers which one so the page can focus that card when the player is left. The names are invented.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class, androidx.compose.ui.InternalComposeUiApi::class)
class MusicVideoPageTest {
    private val wide = Size(1280f, 900f)
    private val phone = Size(412f, 900f)
    private val withExtras = MusicVideoCard("v1", "Live at the Quay", 2010, 5_820_000L, null, extraCount = 2)
    private val one = MusicVideoCard("v3", "Harbour Session", 2012, 2_400_000L, null, extraCount = 1)
    private val plain = MusicVideoCard("v2", "Unplugged", 2014, 3_600_000L, null)

    private fun x(id: String, name: String) = TvExtra(id = id, title = name, kind = "extra", runtimeMs = 11 * 60_000L)

    private fun detail(extras: List<TvExtra>) = MovieDetail(
        card = MediaCard(id = "v1", kind = MediaKind.MOVIE, title = "Live at the Quay", year = 2010, genre = null, rating = null, posterUrl = null, backdropUrl = null),
        synopsis = null, runtime = 97, cast = emptyList(), related = emptyList(), extras = extras,
    )

    private fun SkikoComposeUiTest.has(tag: String) = onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun SkikoComposeUiTest.show(family: LayoutFamily, content: @androidx.compose.runtime.Composable () -> Unit) = setContent {
        val handset = family == LayoutFamily.PHONE
        CompositionLocalProvider(LocalLayoutFamily provides family, LocalCompact provides handset, LocalHandset provides handset, LocalReducedMotion provides true) {
            WithLocale("en") { content() }
        }
    }

    // ── Back lands where the artist page was (DEB-11971) ──

    @Test fun `the artist page comes back scrolled to its Videos row after the concert's page is left`() {
        runSkikoComposeUiTest(size = Size(412f, 420f), density = Density(1f)) {
            val tracks = (1..5).map { MusicTrackItem(id = "t$it", title = "Song $it", album = "Harbour Album") }
            val artist = MusicArtistDetail(artist = MusicArtistCard("a1", "Harbour Lights"), topTracks = tracks, videos = listOf(withExtras, plain))
            val kept = LazyListState()   // what the app keeps beside the artist's loader
            var onArtistPage by mutableStateOf(true)
            var scope: CoroutineScope? = null
            show(LayoutFamily.PHONE) {
                scope = rememberCoroutineScope()
                if (onArtistPage) MusicArtistScreen(MusicLoader(seed = artist) { artist }, onBack = {}, onOpenAlbum = {}, onPlayVideo = {}, onOpenVideo = {},
                    onTrackMore = {}, playAll = PlayAll(fetch = { _, _ -> error("not called") }), listState = kept)
            }
            waitForIdle()
            runOnIdle { scope!!.launch { kept.scrollToItem(kept.layoutInfo.totalItemsCount - 1) } }
            waitForIdle()
            val at = kept.firstVisibleItemIndex
            assertTrue(at > 0 && has("video-extras-v1"), "the page is scrolled down to the Videos row")
            onArtistPage = false; waitForIdle()   // the small page (or the player) takes the screen
            onArtistPage = true; waitForIdle()    // Back
            assertEquals(at, kept.firstVisibleItemIndex, "Back shows the artist page where it was, not at the top")
            assertTrue(has("video-extras-v1"), "the concert's card is on screen")
        }
    }

    // ── the row ──

    @Test fun `a concert with extras says how many under its card and a tap opens its page, not the player`() {
        val opened = mutableListOf<String>(); val played = mutableListOf<String>()
        runSkikoComposeUiTest(size = phone, density = Density(1f)) {
            val artist = MusicArtistDetail(artist = MusicArtistCard("a1", "Harbour Lights"), videos = listOf(withExtras, one, plain))
            show(LayoutFamily.PHONE) {
                MusicArtistScreen(MusicLoader(seed = artist) { artist }, onBack = {}, onOpenAlbum = {}, onPlayVideo = { played += it.id }, onOpenVideo = { opened += it.id },
                    onTrackMore = {}, playAll = PlayAll(fetch = { _, _ -> error("not called") }))
            }
            waitForIdle()
            assertTrue(has("video-extras-v1") && has("video-extras-v3"), "the two concerts with extras draw the line")
            assertTrue(!has("video-extras-v2"), "a concert with none draws none")
            onNodeWithTag("video-extras-v1", useUnmergedTree = true).performClick()   // the line is inside the tile, and the tile is the target
            onNodeWithTag("video-extras-v3", useUnmergedTree = true).performClick()
            assertEquals(listOf("v1", "v3"), opened)
            assertTrue(played.isEmpty(), "a tap on a concert with extras never plays it")
        }
    }

    // ── the small page ──

    @Test fun `the page plays the concert on Play, and an extra on its row, and holds that extra for the way back`() {
        val played = mutableListOf<String>(); var concert = 0
        val back = MusicVideoPageReturn()
        runSkikoComposeUiTest(size = phone, density = Density(1f)) {
            val d = detail(listOf(x("e1", "On the road"), x("e2", "Soundcheck")))
            show(LayoutFamily.PHONE) {
                MusicVideoPageScreen(MusicLoader(seed = d) { d }, withExtras, "Harbour Lights", back, onBack = {}, onPlay = { concert++ }, onPlayExtra = { _, e -> played += e.id })
            }
            waitForIdle()
            assertTrue(has("music-video-extras-heading"))
            onNodeWithTag("music-video-play").performClick()
            assertEquals(1, concert)
            onNodeWithTag(TitleTabsTags.extra("e2")).performClick()
            assertEquals(listOf("e2"), played)
            assertEquals("e2", back.take(), "the page is told which card to focus when the player is left")
            assertNull(back.take(), "and only once")
        }
    }

    @Test fun `on the computer the extras are the tab's grid and a click plays one`() {
        val played = mutableListOf<String>()
        runSkikoComposeUiTest(size = wide, density = Density(1f)) {
            val d = detail(listOf(x("e1", "On the road"), x("e2", "Soundcheck")))
            show(LayoutFamily.DESKTOP) {
                MusicVideoPageScreen(MusicLoader(seed = d) { d }, withExtras, "Harbour Lights", MusicVideoPageReturn(), onBack = {}, onPlay = {}, onPlayExtra = { _, e -> played += e.id })
            }
            waitForIdle()
            assertTrue(has(TitleTabsTags.EXTRAS) && has(TitleTabsTags.extra("e1")) && has(TitleTabsTags.extra("e2")))
            onNodeWithTag(TitleTabsTags.extra("e1")).performClick()
            assertEquals(listOf("e1"), played)
        }
    }

    @Test fun `a page whose read failed still plays the concert and draws no extras`() {
        var concert = 0
        runSkikoComposeUiTest(size = phone, density = Density(1f)) {
            show(LayoutFamily.PHONE) {
                MusicVideoPageScreen(MusicLoader<MovieDetail> { error("down") }, withExtras, "Harbour Lights", MusicVideoPageReturn(), onBack = {}, onPlay = { concert++ }, onPlayExtra = { _, _ -> })
            }
            waitForIdle()
            assertTrue(!has("music-video-extras-heading"))
            onNodeWithTag("music-video-play").performClick()
            assertEquals(1, concert)
        }
    }
}
