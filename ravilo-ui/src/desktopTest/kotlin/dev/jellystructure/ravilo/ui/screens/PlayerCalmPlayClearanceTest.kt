package dev.jellystructure.ravilo.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import dev.jellystructure.ravilo.ui.i18n.LocalLang
import dev.jellystructure.ravilo.ui.seams.SoundPlace
import dev.jellystructure.ravilo.ui.theme.DaylightColors
import dev.jellystructure.ravilo.ui.theme.RaviloMotion
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * DEB-11124 (DEB-11122, FR-21, FR-22) — nothing on the new player's row comes within 16 dp of ▶, in any of the three languages and with any speaker name. The row is composed at
 * the surface's own width and every bound is read from the laid-out nodes; a pill that is focused grows toward ▶, so its left edge is moved out by [RaviloMotion.CALM_FOCUS_SCALE]'s half-step.
 */
@OptIn(ExperimentalTestApi::class)
class PlayerCalmPlayClearanceTest {
    private val shortRoom = "Stue"
    private val longRoom = "Stofan á fyrsta gólvinum, við vatnið"   // 36 characters

    private val rightFocuses = listOf(PlFocus.TRACKS, PlFocus.NEXT_EP, PlFocus.SPEAKERS, PlFocus.PIP, PlFocus.FULLSCREEN)

    private class Row(val step: Int, val dropsIcons: Boolean, val items: List<CalmRowItem>)

    /** Composes the chrome on [surface] at [width]; returns what the row reported once it has laid out. */
    private fun androidx.compose.ui.test.ComposeUiTest.stage(
        surface: CalmSurface, width: Int, lang: String, room: String?, episode: Boolean = true, offerIcons: Boolean = false,
    ): Row {
        val items = calmRowItems(surface, episode, hasNextEp = episode, hasSpeakers = room != null, hasPip = offerIcons, hasFullscreen = offerIcons, hasPrevious = episode)
        var dropped = false
        TvSpeakers.filmPlace = room?.let { SoundPlace("id", it) }
        setContent {
            CompositionLocalProvider(LocalLang provides lang) {
                Box(Modifier.size(width.dp, 540.dp)) {
                    PlayerCalmChrome(
                        colors = DaylightColors, itemTitle = "t", episodeLine = "S03E01 · t", logoUrl = null, logoInk = null, seriesName = null,
                        positionMs = 600_000L, durationMs = 3_600_000L, bufferedMs = 0L, scrubbing = false, scrubPos = 0L, scrubPreview = null,
                        isPlaying = true, focus = PlFocus.SEEK_BAR, items = items, previousCode = "S02E10", stallActive = false, surface = surface,
                        onControlClick = {}, onControlHover = {}, onSeekStart = {}, onSeekDrag = {}, onSeekEnd = {},
                        onDropsIcons = { dropped = it },
                    )
                }
            }
        }
        waitForIdle()
        val drawn = if (dropped) calmWithoutIcons(items) else items
        return Row(step = stepOf(room, dropped), dropsIcons = dropped, items = drawn)
    }

    /** Which step the row landed on, read from what Speakers draws. */
    private fun androidx.compose.ui.test.ComposeUiTest.stepOf(room: String?, dropped: Boolean): Int {
        if (room == null) return if (dropped) 1 else 0
        val texts = speakersTexts()
        return when {
            texts.isEmpty() -> if (dropped) 1 else 0
            texts.any { it.endsWith("…") || it.contains("… +") } -> 3
            texts.any { it == room } -> 2
            dropped -> 1
            else -> 0
        }
    }

    private fun androidx.compose.ui.test.ComposeUiTest.speakersTexts(): List<String> =
        onAllNodesWithTag(calmPillTag(PlFocus.SPEAKERS)).let { all ->
            if (all.fetchSemanticsNodes().isEmpty()) emptyList()
            else onAllNodes(hasAnyAncestor(hasTestTag(calmPillTag(PlFocus.SPEAKERS))) and SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true)
                .fetchSemanticsNodes().flatMap { n -> n.config[SemanticsProperties.Text].map { it.text } }
        }

    private fun androidx.compose.ui.test.ComposeUiTest.tagOf(f: PlFocus) = when (f) {
        PlFocus.EPISODES -> PLAYER_EPISODES_TAG
        PlFocus.PREVIOUS_EP -> PLAYER_PREVIOUS_TAG
        else -> calmPillTag(f)
    }

    private fun androidx.compose.ui.test.ComposeUiTest.bounds(f: PlFocus): DpRect = onNodeWithTag(tagOf(f)).getUnclippedBoundsInRoot()
    private fun androidx.compose.ui.test.ComposeUiTest.playBounds(): DpRect = onNodeWithTag(PLAYER_PLAY_TAG).getUnclippedBoundsInRoot()

    private fun grown(b: DpRect): Float = (RaviloMotion.CALM_FOCUS_SCALE - 1f) / 2f * b.width.value

    private fun androidx.compose.ui.test.ComposeUiTest.assertRightClear(row: Row, what: String) {
        val play = playBounds()
        for (f in rightFocuses) {
            if (CalmRowItem.entries.none { it.focus == f && it in row.items }) continue
            val b = bounds(f)
            assertTrue(b.left.value - grown(b) - play.right.value >= 16f - 0.5f, "$what: $f at its focused size stays 16 dp clear of play: pill=$b play=$play")
        }
    }

    private fun androidx.compose.ui.test.ComposeUiTest.assertLeftClear(what: String) {
        val play = playBounds()
        for (f in listOf(PlFocus.PREVIOUS_EP, PlFocus.EPISODES)) {
            val b = bounds(f)
            assertTrue(play.left.value - (b.right.value + grown(b)) >= 16f - 0.5f, "$what: $f at its focused size stays 16 dp clear of play: pill=$b play=$play")
        }
    }

    @Test fun `the TV at 960 dp, in en da and fo, keeps every pill 16 dp clear of play with a short and with a long room`() {
        try {
            for (lang in listOf("en", "da", "fo")) for (room in listOf(shortRoom, longRoom)) {
                runComposeUiTest {
                    val row = stage(CalmSurface.TV, 960, lang, room)
                    assertRightClear(row, "$lang/$room (step ${row.step})")
                    assertLeftClear("$lang/$room")
                    if (room == longRoom) assertEquals(3, row.step, "$lang: the long room is shortened")
                    if (lang == "en" && room == shortRoom) assertEquals(0, row.step, "en with a short room fits whole")
                }
            }
        } finally { TvSpeakers.filmPlace = null }
    }

    @Test fun `Danish and Faroese give way by dropping Speakers' word before they shorten the room`() {
        try {
            for (lang in listOf("da", "fo")) runComposeUiTest {
                val row = stage(CalmSurface.TV, 960, lang, shortRoom)
                assertTrue(row.step in 0..2, "$lang with a 4-character room never needs the room shortened: step ${row.step}")
                assertRightClear(row, lang)
            }
        } finally { TvSpeakers.filmPlace = null }
    }

    @Test fun `with picture in picture and full screen on offer they go first, and the key walk drops them with the drawing`() {
        try {
            for (lang in listOf("en", "da", "fo")) runComposeUiTest {
                val row = stage(CalmSurface.TV, 960, lang, shortRoom, offerIcons = true)
                assertTrue(row.dropsIcons, "$lang: two icon pills and Speakers do not fit in 960 dp")
                val walk = calmRowOrder(true, true, true, hasPip = true, hasFullscreen = true, hasPrevious = true, dropIcons = row.dropsIcons)
                val drawn = (rightFocuses + PlFocus.PREVIOUS_EP + PlFocus.EPISODES).filter { f -> onAllNodesWithTag(tagOf(f)).fetchSemanticsNodes().isNotEmpty() }.toSet()
                assertEquals(walk.filter { it != PlFocus.PLAY }.toSet(), drawn, "$lang: the key walk is the drawn row")
                assertRightClear(row, lang)
            }
        } finally { TvSpeakers.filmPlace = null }
    }

    @Test fun `Speakers' spoken name stays Speakers dot room whatever is drawn`() {
        try {
            for (room in listOf(shortRoom, longRoom)) runComposeUiTest {
                val row = stage(CalmSurface.TV, 960, "en", room)
                onNodeWithTag(calmPillTag(PlFocus.SPEAKERS)).assertContentDescriptionEquals("Speakers · $room")
                assertTrue(row.step == 0 || row.step == 3, "the two rooms land on steps 0 and 3 in English: ${row.step}")
            }
            for (lang in listOf("da", "fo")) runComposeUiTest {
                stage(CalmSurface.TV, 960, lang, longRoom)
                assertTrue(onNodeWithTag(calmPillTag(PlFocus.SPEAKERS)).fetchSemanticsNode().config[SemanticsProperties.ContentDescription].single().endsWith("· $longRoom"))
            }
        } finally { TvSpeakers.filmPlace = null }
    }

    @Test fun `the phone held sideways at 640 dp keeps Audio and Subs clear of the centre group`() = runComposeUiTest {
        val row = stage(CalmSurface.PHONE, 640, "en", null)
        val centreRight = onNodeWithTag(PLAYER_SKIP_FWD_TAG).getUnclippedBoundsInRoot().right
        val tracks = bounds(PlFocus.TRACKS)
        assertTrue(tracks.left.value - centreRight.value >= 16f - 0.5f, "Audio & Subs stands 16 dp clear of +30: $tracks vs $centreRight (${row.items})")
    }

    @Test fun `the phone's Audio and Subs draws its glyph alone at 640 dp and the word again at 900 dp, its spoken name whole`() {
        runComposeUiTest {
            stage(CalmSurface.PHONE, 640, "en", null)
            onAllNodesWithText("Audio & Subs").assertCountEquals(0)
            onNodeWithTag(calmPillTag(PlFocus.TRACKS)).assertContentDescriptionEquals("Audio & Subs")
        }
        runComposeUiTest {
            val row = stage(CalmSurface.PHONE, 900, "en", null)
            onNodeWithText("Audio & Subs").assertIsDisplayed()
            val centreRight = onNodeWithTag(PLAYER_SKIP_FWD_TAG).getUnclippedBoundsInRoot().right
            assertTrue(bounds(PlFocus.TRACKS).left.value - centreRight.value >= 16f - 0.5f, "clear at 900 dp too (${row.items})")
        }
    }
}
