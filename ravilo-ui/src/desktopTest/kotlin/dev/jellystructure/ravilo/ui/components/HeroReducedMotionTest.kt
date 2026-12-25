package dev.jellystructure.ravilo.ui.components

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runComposeUiTest
import dev.jellystructure.ravilo.ui.theme.LocalReducedMotion
import dev.jellystructure.shared.tv.Hero
import dev.jellystructure.shared.tv.MediaCard
import dev.jellystructure.shared.tv.MediaKind
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** DEB-5838 (FR-7) — under reduced motion the hero stays on one slide, does not drift and changes slide as a cut. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class, kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class HeroReducedMotionTest {
    private fun hero(id: String, title: String) = Hero(
        item = MediaCard(id = id, kind = MediaKind.MOVIE, title = title, year = 2020, genre = null, rating = null,
            posterUrl = null, backdropUrl = null),
        taglineKicker = null, backdropUrl = "", logoUrl = null, badge = null,
    )

    private val slides = listOf(hero("a", "Stand-in Lighthouse"), hero("b", "Stand-in Ferry"))

    @Test fun `the policy asks for no auto-advance under reduced motion and none for one slide`() {
        assertTrue(heroAutoAdvances(7, 2, reducedMotion = false))
        assertFalse(heroAutoAdvances(7, 2, reducedMotion = true))
        assertFalse(heroAutoAdvances(0, 2, reducedMotion = false))
        assertFalse(heroAutoAdvances(7, 1, reducedMotion = false))
    }

    @Test fun `a slide change is a cut under reduced motion and a crossfade otherwise`() {
        val cut = heroSlideTransition(true)
        assertEquals(EnterTransition.None, cut.targetContentEnter)
        assertEquals(ExitTransition.None, cut.initialContentExit)
        assertTrue(heroSlideTransition(false).targetContentEnter != EnterTransition.None)
    }

    @Test fun `the hero stays on one slide for 20 s under reduced motion, and Right changes slide in one frame`() = runComposeUiTest {
        mainClock.autoAdvance = false
        setContent {
            CompositionLocalProvider(LocalReducedMotion provides true) {
                val fr = remember { FocusRequester() }
                Box { HeroCarousel(items = slides, focusRequester = fr, autoAdvanceSeconds = 7) }
                androidx.compose.runtime.LaunchedEffect(Unit) { fr.requestFocus() }
            }
        }
        mainClock.advanceTimeByFrame()
        mainClock.advanceTimeBy(20_000)
        onNode(hasText("Stand-in Lighthouse")).assertExists()
        onNode(hasText("Stand-in Ferry")).assertDoesNotExist()

        onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        mainClock.advanceTimeByFrame()
        onNode(hasText("Stand-in Ferry")).assertExists()
        onNode(hasText("Stand-in Lighthouse")).assertDoesNotExist()   // a cut: the old slide is gone in the same frame
    }

    @Test fun `with the setting off the hero still advances by itself`() = runComposeUiTest {
        mainClock.autoAdvance = false
        setContent {
            val fr = remember { FocusRequester() }
            HeroCarousel(items = slides, focusRequester = fr, autoAdvanceSeconds = 7)
        }
        mainClock.advanceTimeByFrame()
        mainClock.advanceTimeBy(7_500)
        onNode(hasText("Stand-in Ferry")).assertExists()
    }

    @Test fun `a pointer over the hero holds the slide and leaving restarts a full interval`() = kotlinx.coroutines.test.runTest {
        val hovered = androidx.compose.runtime.mutableStateOf(true)
        var due = false
        val job = kotlinx.coroutines.CoroutineScope(coroutineContext).launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
            awaitHeroAdvance(7_000L) { !hovered.value }; due = true
        }
        advanceTimeBy(30_000L); runCurrent()
        assertFalse(due, "held while the pointer is over the hero")
        hovered.value = false; androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications(); runCurrent()
        advanceTimeBy(6_999L); runCurrent()
        assertFalse(due, "the interval restarts on leaving")
        advanceTimeBy(1L); runCurrent()
        assertTrue(due)
        job.cancel()
    }

    @Test fun `hover enter and exit events toggle the hold`() {
        val enter = androidx.compose.foundation.interaction.HoverInteraction.Enter()
        assertTrue(heroHoverAfter(false, enter))
        assertFalse(heroHoverAfter(true, androidx.compose.foundation.interaction.HoverInteraction.Exit(enter)))
        assertTrue(heroHoverAfter(true, androidx.compose.foundation.interaction.PressInteraction.Cancel(
            androidx.compose.foundation.interaction.PressInteraction.Press(Offset.Zero))))
    }

    /** DEB-10667 (FR-7, am. 2026-12-25) — drives two slides on a 7 s interval; [act] runs after focus, returns the ids opened. */
    private fun runGrace(act: androidx.compose.ui.test.ComposeUiTest.() -> Unit): List<String> {
        val opened = mutableListOf<String>()
        runComposeUiTest {
            mainClock.autoAdvance = false
            setContent {
                val fr = remember { FocusRequester() }
                Box { HeroCarousel(items = slides, focusRequester = fr, autoAdvanceSeconds = 7, onOpenDetail = { opened += it.id }) }
                androidx.compose.runtime.LaunchedEffect(Unit) { fr.requestFocus() }
            }
            mainClock.advanceTimeByFrame()
            act()
        }
        return opened
    }

    @Test fun `OK within 1500 ms of an auto-advance opens the slide shown before it and leaves that slide showing`() {
        val opened = runGrace {
            mainClock.advanceTimeBy(7_500)
            onNode(hasText("Stand-in Ferry")).assertExists()
            onRoot().performKeyInput { pressKey(Key.Enter) }
            mainClock.advanceTimeByFrame()
            onNode(hasText("Stand-in Lighthouse")).assertExists()   // Back from the title shows the slide that was read
        }
        assertEquals(listOf("a"), opened)
    }

    @Test fun `OK 1500 ms after an auto-advance opens the slide that is showing`() {
        val opened = runGrace {
            mainClock.advanceTimeBy(7_000 + HERO_SELECT_GRACE_MS + 100)
            onRoot().performKeyInput { pressKey(Key.Enter) }
            mainClock.advanceTimeByFrame()
        }
        assertEquals(listOf("b"), opened)
    }

    @Test fun `a slide changed by hand has no grace`() {
        val opened = runGrace {
            mainClock.advanceTimeBy(7_500)
            onRoot().performKeyInput { pressKey(Key.DirectionRight) }
            mainClock.advanceTimeByFrame()
            onRoot().performKeyInput { pressKey(Key.Enter) }
            mainClock.advanceTimeByFrame()
        }
        assertEquals(listOf("a"), opened)   // 7.5 s: b showed, Right wrapped to a; the new slide opens at once
    }
}
