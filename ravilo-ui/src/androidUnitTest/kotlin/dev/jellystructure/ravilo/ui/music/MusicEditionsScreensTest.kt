package dev.jellystructure.ravilo.ui.music

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import dev.jellystructure.shared.tv.MusicAlbumCard
import dev.jellystructure.shared.tv.MusicAlbumDetail
import dev.jellystructure.shared.tv.MusicArtistCard
import dev.jellystructure.shared.tv.MusicArtistDetail
import dev.jellystructure.shared.tv.MusicSinglesUnder
import dev.jellystructure.shared.tv.MusicTrackItem
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

private fun initContext() = dev.jellystructure.ravilo.ui.RaviloAppContext.init(androidx.test.core.app.ApplicationProvider.getApplicationContext())

@Composable
private fun Desktop(on: Boolean, content: @Composable () -> Unit) {
    if (!on) { content(); return }
    androidx.compose.runtime.CompositionLocalProvider(
        dev.jellystructure.ravilo.ui.theme.LocalLayoutFamily provides dev.jellystructure.ravilo.ui.theme.LayoutFamily.DESKTOP,
    ) { content() }
}

/** R373 amendment 2026-10-23 (DEB-2254) — the per-album ▾ pick is retired: a stored value is ignored, and a sign-out still clears it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RetiredAlbumPickTest {
    @Before fun setUp() { initContext(); MusicDeviceStore.put("album_pick", null) }

    @Test fun forget_listening_still_clears_a_value_an_older_build_stored() {
        MusicDeviceStore.put("album_pick", "kw")
        forgetListening()
        assertEquals(null, MusicDeviceStore.get("album_pick"))
    }
}

/** R373 (test 8, FR-R373-2) — the album page on a phone and on the desktop. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w900dp-h4000dp")
class MusicAlbumEditionsTest {
    @get:Rule val rule = createComposeRule()
    private val played = ArrayList<Pair<List<String>, Boolean>>()
    private var opened: String? = null

    @Before fun setUp() { initContext(); MusicDeviceStore.put("album_pick", null); PlaylistFlow.closePicker(); played.clear() }

    private fun render(d: MusicAlbumDetail, desktop: Boolean = false) {
        rule.setContent {
            Desktop(desktop) {
                MusicAlbumScreen(
                    loader = MusicLoader { d }, onBack = {}, onOpenArtist = {}, onOpenAlbum = { opened = it }, onTrackMore = {},
                    onPlayQueue = { l, _, _, s -> played += l.map { it.id } to s },
                )
            }
        }
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Kite Weather", substring = true).fetchSemanticsNodes().isNotEmpty() }
        rule.waitForIdle()
    }

    private fun assertKiteWeather() {
        rule.onNodeWithText("11 songs", substring = true).assertExists()
        rule.onNodeWithText("+ 1 extra", substring = true).assertExists()
        rule.onNodeWithText("Extras · Japan").assertExists()
        rule.onNodeWithText("Lantern Swing").assertExists()
        assertTrue(rule.onAllNodesWithText("Bonus").fetchSemanticsNodes().isEmpty(), "no Bonus on the album's own extras")
        assertEquals(5, rule.onAllNodesWithText("· Single", substring = true).fetchSemanticsNodes().size)
        rule.onNodeWithText("13 B-sides").assertExists()
        rule.onNodeWithText("Show").performClick()
        rule.waitForIdle()
        assertEquals(3, rule.onAllNodesWithText("from Northern Line (single)").fetchSemanticsNodes().size)
        rule.onNodeWithText("Hide").performClick()
        rule.waitForIdle()
        assertTrue(rule.onAllNodesWithText("from Northern Line (single)").fetchSemanticsNodes().isEmpty())
    }

    @Test fun kite_weather_on_a_phone() { render(KiteWeather.detail()); assertKiteWeather() }

    @Test fun the_same_page_on_the_desktop() { render(KiteWeather.detail(), desktop = true); assertKiteWeather() }

    private fun openPlayMenu() {
        rule.onNodeWithContentDescription("More ways to play").performClick()
        rule.waitForIdle()
    }

    @Test fun the_main_part_plays_the_extended_order_whatever_an_older_build_stored() {
        MusicDeviceStore.put("album_pick", "kw")   // the retired pick: ignored
        render(KiteWeather.detail())
        rule.onNodeWithTag("album-play").performClick()
        rule.waitForIdle()
        assertEquals(25, played.last().first.size); assertEquals(false, played.last().second)
        rule.onNodeWithText("Play album").assertExists()
        assertTrue(rule.onAllNodesWithText("Play album – without extras").fetchSemanticsNodes().isEmpty(), "the button never relabels")
    }

    @Test fun an_album_with_editions_has_four_rows_with_no_subtitles_and_no_tick() {
        render(KiteWeather.detail())
        openPlayMenu()
        for (row in listOf("play", "shuffle", "play_official", "shuffle_official")) rule.onNodeWithTag("album-row-$row").assertExists()
        rule.onNodeWithText("Shuffle – without extras").assertExists()
        rule.onNodeWithText("Play album – without extras").assertExists()
        assertTrue(rule.onAllNodesWithText("the official order", substring = true).fetchSemanticsNodes().isEmpty(), "no subtitles")
        assertTrue(rule.onAllNodesWithText("then the B-sides", substring = true).fetchSemanticsNodes().isEmpty(), "no subtitles")
    }

    @Test fun each_row_starts_playback_and_nothing_is_remembered() {
        render(KiteWeather.detail())
        val official = (1..11).map { "kw-$it" }
        openPlayMenu(); rule.onNodeWithTag("album-row-play").performClick(); rule.waitForIdle()
        assertEquals(25, played.last().first.size); assertEquals(false, played.last().second)
        openPlayMenu(); rule.onNodeWithTag("album-row-shuffle").performClick(); rule.waitForIdle()
        assertEquals(25, played.last().first.size); assertEquals(true, played.last().second)
        openPlayMenu(); rule.onNodeWithTag("album-row-shuffle_official").performClick(); rule.waitForIdle()
        assertEquals(official, played.last().first); assertEquals(true, played.last().second)
        // After a without-extras pick the main part still plays the extended order.
        openPlayMenu(); rule.onNodeWithTag("album-row-play_official").performClick(); rule.waitForIdle()
        rule.onNodeWithTag("album-play").performClick(); rule.waitForIdle()
        assertEquals(25, played.last().first.size); assertEquals(false, played.last().second)
        assertEquals(null, MusicDeviceStore.get("album_pick"), "nothing is stored")
    }

    /** DEB-8600 (DEB-8577 FR-1, FR-2, FR-3) — on the phone every ▾ row has a ⋯ named with its row; it opens the sheet over `albumPlayFor`'s set, which plays filtered. */
    @Test fun the_phone_menu_rows_have_dots_and_the_sheet_holds_the_rows_set() {
        val d = KiteWeather.detail()
        render(d)
        openPlayMenu()
        for (label in listOf("Play album", "Shuffle", "Play album – without extras", "Shuffle – without extras")) rule.onNodeWithContentDescription("Choose songs, $label").assertExists()
        rule.onNodeWithTag("album-filter-shuffle_official").performClick()
        rule.waitForIdle()
        val set = albumPlayFor(d, AlbumPlayRow.SHUFFLE_OFFICIAL).first
        rule.onNodeWithTag("filter-count", useUnmergedTree = true).assertTextEquals("${set.size} of ${set.size} songs")
        rule.onNodeWithTag("filter-button").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        rule.waitUntil(5_000) { played.isNotEmpty() }
        assertEquals(set.map { it.id }.toSet(), played.single().first.toSet()); assertEquals(true, played.single().second)
    }

    @Test fun a_plain_album_has_the_same_button_and_two_rows() {
        render(KiteWeather.detail(officialIds = null).copy(singles = emptyList(), bsideTracks = emptyList()))
        assertTrue(rule.onAllNodesWithText("Extras", substring = true).fetchSemanticsNodes().isEmpty())
        rule.onNodeWithText("Play album").assertExists()
        rule.onNodeWithTag("album-play").performClick()
        rule.waitForIdle()
        assertEquals(KiteWeather.detail().tracks.map { it.id }, played.last().first)
        openPlayMenu()
        rule.onNodeWithTag("album-row-play").assertExists(); rule.onNodeWithTag("album-row-shuffle").assertExists()
        assertTrue(rule.onAllNodesWithTag("album-row-play_official").fetchSemanticsNodes().isEmpty())
        assertTrue(rule.onAllNodesWithTag("album-row-shuffle_official").fetchSemanticsNodes().isEmpty())
    }

    @Test fun the_dots_hold_add_to_playlist_for_the_official_albums_songs() {
        render(KiteWeather.detail())
        rule.onNodeWithTag("album-more").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Add to playlist…").assertExists()
        rule.onNodeWithTag("album-add-to-playlist").performClick()
        rule.waitForIdle()
        val asked = PlaylistFlow.picker.value
        assertNotNull(asked)
        assertEquals(PlaylistSource.ALBUM, asked.source)
        assertEquals((1..11).map { "kw-$it" }, asked.itemIds)
    }

    @Test fun the_dots_are_there_on_the_desktop_too() {
        render(KiteWeather.detail(), desktop = true)
        rule.onNodeWithTag("album-more").assertExists()
        rule.onNodeWithTag("album-play").assertExists()
    }

    @Test fun an_album_with_no_songs_has_no_dots() {
        render(KiteWeather.detail(officialIds = null).copy(tracks = emptyList(), singles = emptyList(), bsideTracks = emptyList()))
        assertTrue(rule.onAllNodesWithTag("album-more").fetchSemanticsNodes().isEmpty())
    }

    @Test fun a_singles_page_says_single_from_and_opens_the_album() {
        val single = MusicAlbumDetail(MusicAlbumCard("s-0", "Northern Line", year = 2005, type = "single"),
            tracks = listOf(KiteWeather.track("s-0-1", "Northern Line", 1, "Northern Line", "s-0")),
            singleFrom = MusicAlbumCard("kw", "Kite Weather", year = 2006))
        rule.setContent { MusicAlbumScreen(MusicLoader { single }, {}, {}, { opened = it }, {}, { _, _, _, _ -> }) }
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Single from Kite Weather").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Single from Kite Weather").performClick()
        assertEquals("kw", opened)
    }
}

/** R373 (test 9, FR-R373-5/6) — the chips sit just left of the length; Bonus is never folded or cut. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TrackRowChipsTest {
    @get:Rule val rule = createComposeRule()
    @Before fun setUp() = initContext()

    private val song = MusicTrackItem("kw-12", "Lantern Swing", albumId = "kw", album = "Kite Weather", durationMs = 224_000, versions = listOf("live"), extra = true)

    @Test fun chips_sit_between_the_title_and_the_length() {
        rule.setContent { Box(Modifier.width(400.dp)) { TrackRow(song, onPlay = {}, onMore = {}, number = "") } }
        val title = rule.onNodeWithText("Lantern Swing", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val bonus = rule.onNodeWithText("Bonus", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val length = rule.onNodeWithText("3:44", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue(title.right <= bonus.left, "title before the chips: $title / $bonus / $length")
        assertTrue(bonus.right <= length.left, "the chips just left of the length")
        assertTrue(length.left - bonus.right < 40f, "no gap of a column between them on a phone")
    }

    @Test fun at_phone_width_the_title_ellipsizes_the_versions_fold_and_bonus_stays() {
        val long = song.copy(title = "Lantern Swing (the long instrumental reprise for the harbour)", versions = listOf("live", "acoustic", "alternate", "session"))
        rule.setContent { Box(Modifier.width(300.dp)) { TrackRow(long, onPlay = {}, onMore = {}, number = "") } }
        val title = rule.onNodeWithText(long.title, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val bonus = rule.onNodeWithText("Bonus", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue(title.right <= bonus.left, "the title ellipsizes before Bonus: $title / $bonus")
        // The versions fold to *+N* (the chips speak one sentence, so their words are not separate text nodes).
        assertNotNull(rule.onAllNodesWithContentDescription("Version", substring = true).fetchSemanticsNodes().firstOrNull())
    }

    @Test fun the_queue_panel_shows_bonus() {
        // The phone's queue rows are TrackRows with a cover; Bonus is drawn there.
        rule.setContent { Box(Modifier.width(400.dp)) { TrackRow(song, onPlay = {}, onMore = {}, showCover = true) } }
        rule.onNodeWithText("Bonus").assertExists()
    }

    @Test fun an_albums_own_extras_show_no_bonus() {
        rule.setContent { Box(Modifier.width(400.dp)) { TrackRow(song, onPlay = {}, onMore = {}, number = "", showBonus = false) } }
        assertTrue(rule.onAllNodesWithText("Bonus").fetchSemanticsNodes().isEmpty())
    }
}

/** R373 (test 10, FR-R373-4) — *Also on* at the end of the song's ⋯ sheet. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w420dp-h2000dp")
class SongSheetAlsoOnTest {
    @get:Rule val rule = createComposeRule()
    private var calls = 0
    private var opened: String? = null
    @Before fun setUp() { initContext(); calls = 0 }

    private val nl = MusicTrackItem("kw-2", "Northern Line", albumId = "kw", album = "Kite Weather", alsoOn = 3)
    private val copies = """{"copies":[
        {"track":{"id":"s-0-1","title":"Northern Line","album_id":"s-0"},"album":{"id":"s-0","title":"Northern Line","year":2006,"type":"single"}},
        {"track":{"id":"tt-1","title":"Northern Line","album_id":"tt"},"album":{"id":"tt","title":"Tide Tables 1999–2012","year":2012,"type":"compilation"}},
        {"track":{"id":"nn-1","title":"Northern Line","album_id":"nn"},"album":{"id":"nn","title":"Nordic Nights Vol. 2","year":2008,"type":"compilation"}}]}"""

    private fun render(t: MusicTrackItem, body: String?) {
        val api = dev.jellystructure.ravilo.ui.screens.fakeTvApiClient { path -> if (path.endsWith("/copies")) { calls++; body } else null }
        rule.setContent {
            TrackActionsSheet(TrackSheetRequest(t), onDismiss = {}, onGoAlbum = { opened = it }, onGoArtist = {}, onFavorite = { _, _ -> },
                loadCopies = { id -> api.getMusicCopies(id) })
        }
        rule.waitForIdle()
    }

    @Test fun northern_line_is_also_on_3_releases() {
        render(nl, copies)
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Also on 3 releases").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Single · 2006").assertExists()
        rule.waitForIdle()
        rule.onNodeWithText("Compilation · 2012").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        rule.waitForIdle()
        assertEquals("tt", opened)
    }

    @Test fun one_copy_reads_also_on_1_release() {
        render(nl.copy(alsoOn = 1), """{"copies":[{"track":{"id":"s-0-1","title":"Northern Line"},"album":{"id":"s-0","title":"Northern Line","year":2006,"type":"single"}}]}""")
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Also on 1 release").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun also_on_0_draws_no_section_and_asks_nothing() {
        render(nl.copy(alsoOn = 0), copies)
        rule.waitForIdle()
        assertTrue(rule.onAllNodesWithText("Also on", substring = true).fetchSemanticsNodes().isEmpty())
        assertEquals(0, calls)
    }

    @Test fun a_failed_copies_call_leaves_the_rest_of_the_sheet() {
        render(nl, null)
        rule.waitUntil(5_000) { calls > 0 }
        rule.waitForIdle()
        assertTrue(rule.onAllNodesWithText("Also on", substring = true).fetchSemanticsNodes().isEmpty())
        rule.onNodeWithText("Play next").assertExists()
    }
}

/** R373 (test 11, FR-R373-7) — the artist page's line, and lists drawn as sent. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w420dp-h3000dp")
class MusicArtistEditionsTest {
    @get:Rule val rule = createComposeRule()
    private var opened: String? = null
    @Before fun setUp() = initContext()

    private val asked = mutableListOf<PlayAllRequest>()
    private val played = mutableListOf<Pair<List<MusicTrackItem>, MusicContext>>()
    private val runner = PlayAll(
        fetch = { r, _ -> asked += r; dev.jellystructure.shared.tv.MusicSelection(listOf(MusicTrackItem("n-1", "Newest One")), 1, false) },
        play = { tracks, _, context, _ -> played += tracks to context },
    )

    private fun render(d: MusicArtistDetail) {
        rule.setContent { MusicArtistScreen(MusicLoader { d }, onBack = {}, onOpenAlbum = { opened = it }, onPlayVideo = {}, onTrackMore = {}, playAll = runner) }
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Harbour Lights").fetchSemanticsNodes().isNotEmpty() }
        rule.waitForIdle()
    }

    @Test fun homed_singles_leave_singles_and_eps() {
        render(MusicArtistDetail(MusicArtistCard("hl", "Harbour Lights"), singlesUnder = listOf(MusicSinglesUnder(MusicAlbumCard("kw", "Kite Weather", year = 2006), 5))))
        rule.onNodeWithText("5 singles live under their album — ", substring = true).assertExists()
        rule.onNodeWithText("Kite Weather").performClick()
        assertEquals("kw", opened)
    }

    @Test fun the_songs_list_renders_what_the_server_sent() {
        val twins = listOf(MusicTrackItem("kw-2", "Northern Line", album = "Kite Weather"), MusicTrackItem("nn-1", "Northern Line", album = "Nordic Nights Vol. 2"))
        render(MusicArtistDetail(MusicArtistCard("hl", "Harbour Lights"), topTracks = twins))
        assertEquals(2, rule.onAllNodesWithText("Northern Line").fetchSemanticsNodes().size, "the app folds nothing")
    }

    /** DEB-3619 (FR-1, FR-2) — Play all is a split button; the main half asks for newest first, the ▾ holds two rows. */
    @Test fun play_all_is_a_split_button_with_two_orders() {
        val mp = listOf(MusicTrackItem("mp-1", "Most Played One"))
        render(MusicArtistDetail(MusicArtistCard("hl", "Harbour Lights"), topTracks = mp))
        rule.onNodeWithTag("artist-play").performClick()
        rule.waitUntil(5_000) { played.isNotEmpty() }
        assertEquals(listOf(PlayAllRequest("artist", sort = "newest", artist = "hl")), asked)
        assertEquals(MusicContext("artist", "Harbour Lights", "hl"), played.last().second)

        rule.onNodeWithContentDescription("More ways to play").assertExists()
        rule.onNodeWithTag("artist-play-more").performClick()
        rule.onNodeWithText("Oldest first").assertExists()
        rule.onNodeWithText("Most played").assertExists()
        rule.onNodeWithTag("artist-row-oldest").performClick()
        rule.waitUntil(5_000) { played.size == 2 }
        assertEquals("oldest", asked.last().sort)

        rule.onNodeWithTag("artist-play-more").performClick()
        rule.onNodeWithTag("artist-row-most_played").performClick()
        rule.waitUntil(5_000) { played.size == 3 }
        assertEquals(2, asked.size, "Most played makes no request")
        assertEquals(mp, played.last().first)
    }

    /** DEB-8599 (DEB-8577 FR-1, FR-3, FR-6) — on the phone every ▾ row has a ⋯ named with its row, and it opens the bottom sheet, which plays the filtered set. */
    @Test fun the_phone_menu_rows_have_dots_and_the_sheet_plays_the_filtered_set() {
        val mp = listOf(MusicTrackItem("p1", "Plain One"), MusicTrackItem("l1", "Live One", versions = listOf("live")), MusicTrackItem("p2", "Plain Two"))
        render(MusicArtistDetail(MusicArtistCard("hl", "Harbour Lights"), topTracks = mp))
        rule.onNodeWithTag("artist-play-more").performClick()
        for (label in listOf("Newest first", "Oldest first", "Most played", "Shuffle")) rule.onNodeWithContentDescription("Choose songs, $label").assertExists()
        rule.onNodeWithTag("artist-filter-most_played").performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithTag("filter-row-live").fetchSemanticsNodes().isNotEmpty() }
        rule.waitForIdle()
        rule.onNodeWithTag("filter-count", useUnmergedTree = true).assertTextEquals("3 of 3 songs")
        rule.onNodeWithTag("filter-row-live").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        rule.waitForIdle()
        rule.onNodeWithTag("filter-count", useUnmergedTree = true).assertTextEquals("2 of 3 songs")
        // Robolectric's window is smaller than the sheet's 3000 px root, so a touch down there misses: the action is the press.
        rule.onNodeWithTag("filter-button").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        rule.waitUntil(5_000) { played.isNotEmpty() }
        assertEquals(listOf(mp[0], mp[2]), played.single().first)
    }
}
