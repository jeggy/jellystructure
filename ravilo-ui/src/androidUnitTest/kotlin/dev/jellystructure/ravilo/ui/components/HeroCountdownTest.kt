package dev.jellystructure.ravilo.ui.components

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import dev.jellystructure.shared.tv.Hero
import dev.jellystructure.shared.tv.MediaCard
import dev.jellystructure.shared.tv.MediaKind
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * DEB-10684 (R374 FR-R374-5..9) — on a TV, the focused Home hero's current pill counts down to the next slide; a focused hero
 * that does not advance wakes its dots; a focused one-slide hero shows the OK hint. Down takes all three away again.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp")
@OptIn(ExperimentalTestApi::class)
class HeroCountdownTest {
    @get:Rule val rule = createComposeRule()

    private fun hero(id: String, title: String) = Hero(
        item = MediaCard(id = id, kind = MediaKind.MOVIE, title = title, year = 2020, genre = null, rating = null,
            posterUrl = null, backdropUrl = null),
        taglineKicker = null, backdropUrl = "", logoUrl = null, badge = null,
    )

    private val two = listOf(hero("a", "Stand-in Lighthouse"), hero("b", "Stand-in Ferry"))

    private fun render(items: List<Hero>, seconds: Int) {
        dev.jellystructure.ravilo.ui.RaviloAppContext.init(androidx.test.core.app.ApplicationProvider.getApplicationContext())
        rule.mainClock.autoAdvance = false
        rule.setContent {
            val heroFR = remember { FocusRequester() }
            val belowFR = remember { FocusRequester() }
            Column {
                HeroCarousel(items = items, focusRequester = heroFR, heightDp = 300.dp, autoAdvanceSeconds = seconds,
                    onDown = { belowFR.requestFocus() })
                Box(Modifier.size(100.dp).testTag("below").focusRequester(belowFR).focusable())
            }
            LaunchedEffect(Unit) { heroFR.requestFocus() }   // what Home does on arrival
        }
        rule.mainClock.advanceTimeByFrame()
    }

    private fun press(key: Key) {
        rule.onRoot().performKeyInput { pressKey(key) }
        rule.mainClock.advanceTimeByFrame()
    }

    private fun fraction(): Float =
        rule.onNodeWithTag("hero-countdown", useUnmergedTree = true).fetchSemanticsNode().config[HeroCountdownFraction]()

    private fun exists(tag: String) = rule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    @Test fun `the focused pill counts down the real interval, is gone after Down and restarts after Right`() {
        render(two, seconds = 7)
        rule.mainClock.advanceTimeBy(3_000)
        assertEquals(0.43f, fraction(), 0.02f)

        press(Key.DirectionDown)
        rule.mainClock.advanceTimeBy(500)
        assertEquals(false, exists("hero-countdown"))

        press(Key.DirectionUp)   // the bar is the count's own, not a fresh one: 3.5 s into the interval
        rule.mainClock.advanceTimeByFrame()
        assertEquals(0.5f, fraction(), 0.03f)

        press(Key.DirectionRight)
        rule.mainClock.advanceTimeBy(100)
        assertEquals(0.0f, fraction(), 0.03f)
        rule.mainClock.advanceTimeBy(3_500)
        assertEquals(0.5f, fraction(), 0.03f)
    }

    @Test fun `with no auto-advance a focused hero wakes its dots and Down puts them back`() {
        render(two, seconds = 0)
        assertEquals(false, exists("hero-countdown"))
        assertEquals(true, exists("hero-dots-awake"))
        press(Key.DirectionDown)
        assertEquals(false, exists("hero-dots-awake"))
    }

    @Test fun `a one-slide hero with focus shows the OK hint and Down takes it away`() {
        render(listOf(hero("a", "Stand-in Lighthouse")), seconds = 7)
        rule.mainClock.advanceTimeBy(400)
        assertEquals(true, exists("hero-key-hint"))
        assertEquals(false, exists("hero-countdown"))
        press(Key.DirectionDown)
        rule.mainClock.advanceTimeBy(400)
        assertEquals(false, exists("hero-key-hint"))
    }
}
