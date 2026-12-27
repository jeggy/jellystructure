package dev.jellystructure.ravilo.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import dev.jellystructure.ravilo.ui.i18n.LocalLang
import dev.jellystructure.ravilo.ui.theme.DaylightColors
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * DEB-11125 (DEB-11122, FR-21, the desktop and Ravilo Web) — the new player's desktop row keeps 16 dp clear of −10 · ▶ · +30 at any window width its ladder can hold. The row is composed at the
 * window's own width (an episode; full screen on the Mac and Linux, and picture in picture as well on the web) and every bound is read from the laid-out nodes. A pointer's pill does not grow,
 * so there is no focused size to add.
 */
@OptIn(ExperimentalTestApi::class)
class PlayerCalmDesktopLadderTest {
    /** What the row landed on, read from what is drawn: the step, and which words are still there. */
    private class Landed(val step: Int, val words: Set<PlFocus>, val sideways: Boolean, val volumeFolded: Boolean, val items: List<CalmRowItem>, val tight: Boolean = false)

    private val wordTags = mapOf(PlFocus.TRACKS to calmPillTag(PlFocus.TRACKS), PlFocus.EPISODES to PLAYER_EPISODES_TAG, PlFocus.NEXT_EP to calmPillTag(PlFocus.NEXT_EP))
    private val en = mapOf(PlFocus.TRACKS to "Audio & Subs", PlFocus.EPISODES to "Episodes", PlFocus.NEXT_EP to "Next")
    private val da = mapOf(PlFocus.TRACKS to "Lyd & undertekster", PlFocus.EPISODES to "Episoder", PlFocus.NEXT_EP to "Næste")

    private fun androidx.compose.ui.test.ComposeUiTest.drawn(tag: String) = onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    private fun androidx.compose.ui.test.ComposeUiTest.bounds(tag: String): DpRect = onNodeWithTag(tag).getUnclippedBoundsInRoot()

    /** Composes the chrome on the desktop surface at [width]; [widthState] lets a test resize the window afterwards. */
    private fun androidx.compose.ui.test.ComposeUiTest.stage(
        width: Int, lang: String, episode: Boolean = true, web: Boolean = false, widthState: androidx.compose.runtime.MutableState<Int> = mutableStateOf(width),
        sideways: androidx.compose.runtime.MutableState<Boolean> = mutableStateOf(false), tight: androidx.compose.runtime.MutableState<Boolean> = mutableStateOf(false),
    ): List<CalmRowItem> {
        val items = calmRowItems(CalmSurface.DESKTOP, episode, hasNextEp = episode, hasPip = web, hasFullscreen = true)
        widthState.value = width
        setContent {
            CompositionLocalProvider(LocalLang provides lang) {
                Box(Modifier.size(widthState.value.dp, 540.dp)) {
                    PlayerCalmChrome(
                        colors = DaylightColors, itemTitle = "t", episodeLine = "S03E01 · t", logoUrl = null, logoInk = null, seriesName = null,
                        positionMs = 600_000L, durationMs = 3_600_000L, bufferedMs = 0L, scrubbing = false, scrubPos = 0L, scrubPreview = null,
                        isPlaying = true, focus = PlFocus.SEEK_BAR, items = items, previousCode = "S02E10", stallActive = false, surface = CalmSurface.DESKTOP,
                        onControlClick = {}, onControlHover = {}, onSeekStart = {}, onSeekDrag = {}, onSeekEnd = {},
                        onSideways = { sideways.value = it }, onTight = { tight.value = it },
                    )
                }
            }
        }
        waitForIdle()
        return items
    }

    private fun androidx.compose.ui.test.ComposeUiTest.landed(items: List<CalmRowItem>, lang: String, sideways: Boolean, tight: Boolean = false): Landed {
        val words = if (lang == "da") da else en
        val present = wordTags.filter { (_, tag) -> drawn(tag) }.keys
        val shown = present.filter { f -> onAllNodesWithText(words.getValue(f)).fetchSemanticsNodes().isNotEmpty() }.toSet()
        val folded = drawn(CALM_MUTE_TAG) && !drawn(CALM_VOLUME_SLIDER_TAG)
        val step = when {
            tight -> 4
            sideways -> 3
            folded -> 2
            present.any { it !in shown } -> 1
            else -> 0
        }
        return Landed(step, shown, sideways, folded, items, tight)
    }

    private fun androidx.compose.ui.test.ComposeUiTest.assertClear(what: String) {
        val back = bounds(PLAYER_SKIP_BACK_TAG)
        val fwd = bounds(PLAYER_SKIP_FWD_TAG)
        if (drawn(CALM_VOLUME_TAG)) {
            val v = bounds(CALM_VOLUME_TAG)
            assertTrue(back.left.value - v.right.value >= 16f - 0.5f, "$what: the volume stands 16 dp clear of −10: volume=$v −10=$back")
        }
        for (f in listOf(PlFocus.TRACKS, PlFocus.EPISODES, PlFocus.NEXT_EP, PlFocus.PIP, PlFocus.FULLSCREEN)) {
            val tag = if (f == PlFocus.EPISODES) PLAYER_EPISODES_TAG else calmPillTag(f)
            if (!drawn(tag)) continue
            val b = bounds(tag)
            assertTrue(b.left.value - fwd.right.value >= 16f - 0.5f, "$what: $f stands 16 dp clear of +30: $f=$b +30=$fwd")
        }
        if (drawn(CALM_MORE_TAG)) assertTrue(bounds(CALM_MORE_TAG).left.value - fwd.right.value >= 16f - 0.5f, "$what: ⋯ stands 16 dp clear of +30")
    }

    private fun run(width: Int, lang: String, episode: Boolean = true, web: Boolean = false, check: androidx.compose.ui.test.ComposeUiTest.(Landed) -> Unit) =
        runDesktopComposeUiTest(width = 1280, height = 720) {
            val sideways = mutableStateOf(false)
            val tight = mutableStateOf(false)
            val items = stage(width, lang, episode, web, sideways = sideways, tight = tight)
            check(landed(items, lang, sideways.value, tight.value))
        }

    @Test fun `an episode on a Mac or Linux window lands on the English steps and stays 16 dp clear of the centre group`() {
        // 1280: whole · 960: Next and Episodes lose their words, Audio & Subs keeps its own · 720: every word gone · 600 and 492: the phone's sideways row · 491 and below: step 4.
        val expected = mapOf(1280 to 0, 960 to 1, 816 to 1, 720 to 1, 600 to 3, 492 to 3, 491 to 4, 420 to 4, 360 to 4)
        for ((w, step) in expected) run(w, "en") { l ->
            assertEquals(step, l.step, "en at $w dp: $l")
            assertClear("en at $w dp (step ${l.step})")
        }
    }

    @Test fun `the same episode in Danish gives way a step earlier, because its words are longer`() {
        for (w in listOf(1280, 960, 720, 600, 492, 360)) run(w, "da") { l ->
            assertClear("da at $w dp (step ${l.step})")
            if (w == 1280) assertTrue(l.step <= 1, "da at 1280: ${l.step}")
        }
        run(960, "da") { l -> assertEquals(1, l.step, "da at 960: Audio & Subs has lost its word too, or Episodes and Next have: step ${l.step}"); assertFalse(PlFocus.EPISODES in l.words) }
        run(600, "da") { l -> assertEquals(3, l.step, "da at 600: ${l.step}") }
    }

    @Test fun `the words drop from the right, Next then Episodes then Audio and Subs, and each keeps its glyph in a 44 dp target`() {
        val dropped = mutableListOf<Set<PlFocus>>()
        for (w in listOf(1280, 1100, 1000, 960, 900, 816, 720)) run(w, "en") { l ->
            dropped += l.words
            for ((f, tag) in wordTags) { assertTrue(drawn(tag), "$f is on the row at $w dp"); if (f !in l.words) assertEquals(44f, bounds(tag).let { it.right.value - it.left.value }, "$f without its word is a 44 dp target at $w dp") }
            val kept = listOf(PlFocus.TRACKS, PlFocus.EPISODES, PlFocus.NEXT_EP).takeWhile { it in l.words }.toSet()
            assertEquals(kept, l.words, "the words that stay are the leftmost ones: ${l.words} at $w dp")
        }
        assertEquals(wordTags.keys, dropped.first(), "1280 dp keeps every word")
        assertTrue(dropped.last().isEmpty(), "720 dp has none left")
    }

    @Test fun `a film folds the volume to its speaker button before the row becomes the sideways row`() {
        // Audio & Subs and full screen only: the group is small enough to stay on the row when the 124 dp slider has gone.
        run(560, "en", episode = false) { l ->
            assertEquals(2, l.step, "a film at 560 dp: $l")
            assertTrue(drawn(CALM_MUTE_TAG) && !drawn(CALM_VOLUME_SLIDER_TAG), "the speaker stands alone, the slider is not drawn")
            assertEquals(44f, bounds(CALM_MUTE_TAG).let { it.right.value - it.left.value })
            assertClear("a film at 560 dp")
        }
        run(1280, "en", episode = false) { l -> assertEquals(0, l.step); assertTrue(drawn(CALM_VOLUME_SLIDER_TAG)) }
    }

    @Test fun `the web's picture in picture is one more control and the ladder still holds`() {
        for (w in listOf(1280, 960, 816, 720, 600, 492)) run(w, "en", web = true) { l ->
            assertClear("web en at $w dp (step ${l.step})")
            if (w == 960) assertEquals(1, l.step)
            if (w == 720) assertEquals(3, l.step, "the web's two icons need a wider row than the Mac's one")
        }
    }

    @Test fun `at 360 dp, step 4, only the centre group and a dots button on the right, 16 dp margins, clear of +30`() {
        for (lang in listOf("en", "da")) for (web in listOf(false, true)) run(360, lang, web = web) { l ->
            assertEquals(4, l.step, "$lang at 360 dp")
            assertTrue(l.words.isEmpty() && !drawn(CALM_VOLUME_TAG) && !drawn(PLAYER_EPISODES_TAG) && !drawn(calmPillTag(PlFocus.NEXT_EP)) && !drawn(calmPillTag(PlFocus.TRACKS)), "$lang at 360 dp: −10 · ▶ · +30 and ⋯")
            assertTrue(drawn(CALM_MORE_TAG), "⋯ holds Audio & Subs, Episodes and Next")
            assertClear("$lang at 360 dp")
            assertEquals(344f, bounds(CALM_MORE_TAG).right.value, "the side margin is 16 dp")
            assertEquals(180f, (bounds(PLAYER_SKIP_BACK_TAG).left.value + bounds(PLAYER_SKIP_FWD_TAG).right.value) / 2f, "▶ stays in the middle of the row")
        }
    }

    @Test fun `step 4 puts Audio and Subs first in the dots list and takes it off the key walk, and step 3 does neither`() {
        assertEquals(CalmMoreItem.TRACKS, calmMoreItems(true, true, false, hasFullscreen = true, hasLock = false, hasTracks = true).first())
        assertEquals(listOf(CalmMoreItem.TRACKS, CalmMoreItem.EPISODES, CalmMoreItem.NEXT, CalmMoreItem.FULLSCREEN), calmMoreItems(true, true, false, hasFullscreen = true, hasLock = false, hasTracks = true))
        assertFalse(CalmMoreItem.TRACKS in calmMoreItems(true, true, false, hasFullscreen = true, hasLock = false))
        assertEquals(listOf(CalmRowItem.SKIP_BACK, CalmRowItem.PLAY, CalmRowItem.SKIP_FWD, CalmRowItem.MORE), CalmSidewaysTightItems)
        run(360, "en") { l -> assertEquals(CalmSidewaysTightItems.mapNotNull { it.focus }.toSet(), listOf(PLAYER_SKIP_BACK_TAG to PlFocus.SKIP_BACK, PLAYER_PLAY_TAG to PlFocus.PLAY, PLAYER_SKIP_FWD_TAG to PlFocus.SKIP_FWD).filter { drawn(it.first) }.map { it.second }.toSet(), "step 4's walk is −10, ▶, +30 (${l.items})") }
    }

    @Test fun `every control's spoken name stays whole at every step`() {
        for ((lang, words) in listOf("en" to en, "da" to da)) for (w in listOf(1280, 960, 720, 600, 360)) run(w, lang) { l ->
            for ((f, tag) in wordTags) if (drawn(tag)) onNodeWithTag(tag).assertContentDescriptionEquals(words.getValue(f))
            if (drawn(CALM_MUTE_TAG)) onNodeWithTag(CALM_MUTE_TAG).assertContentDescriptionEquals(if (lang == "da") "Lydstyrke" else "Volume")
            assertTrue(l.step in 0..4)
        }
    }

    @Test fun `the key walk is the drawn row at every step`() {
        for (w in listOf(1280, 960, 720, 600, 360)) run(w, "en") { l ->
            val walk = calmRowOrder(true, true, false, hasPip = false, hasFullscreen = true, surface = if (l.sideways) CalmSurface.PHONE else CalmSurface.DESKTOP).filter { !(l.tight && it == PlFocus.TRACKS) }
            val tags = mapOf(
                PlFocus.SKIP_BACK to PLAYER_SKIP_BACK_TAG, PlFocus.PLAY to PLAYER_PLAY_TAG, PlFocus.SKIP_FWD to PLAYER_SKIP_FWD_TAG, PlFocus.TRACKS to calmPillTag(PlFocus.TRACKS),
                PlFocus.EPISODES to PLAYER_EPISODES_TAG, PlFocus.NEXT_EP to calmPillTag(PlFocus.NEXT_EP), PlFocus.FULLSCREEN to calmPillTag(PlFocus.FULLSCREEN),
            )
            assertEquals(tags.filterValues { drawn(it) }.keys, walk.toSet(), "the walk at $w dp (step ${l.step}) is what is drawn")
        }
    }

    @Test fun `the steps come back in reverse order when the window grows`() = runDesktopComposeUiTest(width = 1280, height = 720) {
        val width = mutableStateOf(1280)
        val sideways = mutableStateOf(false)
        val tight = mutableStateOf(false)
        val items = stage(1280, "en", widthState = width, sideways = sideways, tight = tight)
        val seen = mutableListOf<Int>()
        for (w in listOf(1280, 960, 720, 600, 492, 491, 360, 491, 492, 600, 720, 960, 1280)) {
            width.value = w
            waitForIdle()
            seen += landed(items, "en", sideways.value, tight.value).step
            assertClear("resizing, at $w dp")
        }
        assertEquals(listOf(0, 1, 1, 3, 3, 4, 4, 4, 3, 3, 1, 1, 0), seen, "down and up the same ladder, step 4 coming back before step 3")
        assertTrue(drawn(CALM_VOLUME_SLIDER_TAG) && onAllNodesWithText("Episodes").fetchSemanticsNodes().isNotEmpty(), "the slider and the words are back")
    }

    @Test fun `the model gives way in FR-21's order and only when the step before is not enough`() {
        val right = listOf(CalmRowItem.TRACKS, CalmRowItem.EPISODES, CalmRowItem.NEXT, CalmRowItem.FULLSCREEN)
        fun width(item: CalmRowItem, wordless: Boolean) = if (item == CalmRowItem.FULLSCREEN || wordless) 44f else 100f
        fun fit(budget: Float) = calmDesktopFit(right, budget, 10f, 172f, 44f, ::width, sidewaysTracksWordless = false)
        // Worded: 3 × 100 + 44 + 30 = 374. Without Next: 318. Without Episodes: 262. Without any: 206.
        assertEquals(0, fit(374f).step)
        assertEquals(setOf(CalmRowItem.NEXT), fit(373f).wordless)
        assertEquals(setOf(CalmRowItem.NEXT, CalmRowItem.EPISODES), fit(317f).wordless)
        assertEquals(setOf(CalmRowItem.NEXT, CalmRowItem.EPISODES, CalmRowItem.TRACKS), fit(261f).wordless)
        assertEquals(1, fit(206f).step)
        assertFalse(fit(206f).volumeFolded)
        // The volume is 172 wide; folded 44. The group of 206 is the larger, so below it the row goes sideways before the volume folds.
        assertEquals(3, fit(205f).step)
        assertTrue(fit(205f).sideways && fit(205f).volumeFolded)
        // A small group (Audio & Subs, full screen): the volume folds first.
        val small = calmDesktopFit(listOf(CalmRowItem.TRACKS, CalmRowItem.FULLSCREEN), 150f, 10f, 172f, 44f, ::width, false)
        assertEquals(2, small.step)
        assertTrue(small.volumeFolded && !small.sideways)
        // Step 3's group not fitting is what sends the row to step 4, with the margin tight; otherwise it stays step 3.
        val tight = calmDesktopFit(right, 100f, 10f, 172f, 44f, ::width, sidewaysTracksWordless = true, sidewaysFits = false)
        assertTrue(tight.step == 4 && tight.tight && tight.sideways && tight.tracksWordless, "$tight")
        assertEquals(3, calmDesktopFit(right, 100f, 10f, 172f, 44f, ::width, sidewaysTracksWordless = true, sidewaysFits = true).step)
    }
}
