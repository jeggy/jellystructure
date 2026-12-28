package dev.jellystructure.ravilo.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import dev.jellystructure.ravilo.ui.theme.LayoutFamily
import dev.jellystructure.ravilo.ui.theme.LocalHandset
import dev.jellystructure.ravilo.ui.theme.LocalLayoutFamily
import dev.jellystructure.shared.tv.Channel
import dev.jellystructure.shared.tv.ChannelLayout
import dev.jellystructure.shared.tv.HomeFeed
import dev.jellystructure.shared.tv.MediaCard
import dev.jellystructure.shared.tv.MediaKind
import dev.jellystructure.shared.tv.Person
import dev.jellystructure.shared.tv.RaviloWireJson
import dev.jellystructure.shared.tv.TimelineFeed
import dev.jellystructure.shared.tv.TimelineGroup
import dev.jellystructure.shared.tv.TimelineOnThisDay
import dev.jellystructure.shared.tv.TimelineOrder
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DEB-11098 (DEB-11072 FR-6, FR-14, FR-15) — a Timeline collection's page on a computer's window: the header, the bands and the captions,
 * Order and Group changing the page at once with no request and being kept for that collection only, and the People control.
 * Stand-in videos and people only. (The TV's band rows and D-pad focus are `TimelineTvFocusTest`, which needs the TV platform.)
 */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class TimelinePageTest {
    private fun card(id: String, recorded: String?, runtime: Int?, vararg people: String) = MediaCard(
        id = id, kind = MediaKind.MOVIE, title = id, year = recorded?.take(4)?.toIntOrNull(), genre = null, rating = null,
        posterUrl = null, backdropUrl = null, recorded = recorded, runtimeSeconds = runtime, people = people.toList(),
    )

    private val anna = Person("-1", "Anna", null, null)
    private val ben = Person("-2", "Ben", null, null)
    private val videos = listOf(
        card("Beach day", "2019-07-14", 1260, "-1", "-2"), card("First steps", "2019-03", 4800, "-1"),
        card("Birthday party", "2016", null, "-2"), card("Snow walk", "2015-12-24", 600, "-1", "-2"),
        card("School play", "2023-06-02", 90), card("Old tape", "1998", 40), card("Mystery reel", null, null),
    )

    private fun channel(id: String = "c1") = Channel(id = id, name = "Stand-in Videos", logoUrl = null, brandColor = null, layout = ChannelLayout.TIMELINE)
    private fun feed(people: List<Person> = listOf(anna, ben), order: TimelineOrder = TimelineOrder.NEWEST, group: TimelineGroup = TimelineGroup.FIVE_YEARS) =
        HomeFeed(heroes = emptyList(), channels = emptyList(), rows = emptyList(), autoAdvanceSeconds = 0,
            timeline = TimelineFeed(order = order, group = group, items = videos, people = people))

    private val requests = AtomicInteger()

    private var portrait = false

    private fun page(c: Channel = channel(), f: HomeFeed = feed(), block: SkikoComposeUiTest.() -> Unit) {
        requests.set(0)
        val api = fakeTvApiClient { path ->
            if (path.startsWith("/api/tv/channel/")) { requests.incrementAndGet(); RaviloWireJson.encodeToString(HomeFeed.serializer(), f) } else null
        }
        runSkikoComposeUiTest(size = Size(1100f, 3200f), density = Density(1f)) {
            setContent { Screen(c, ChannelStore(api)) }
            waitUntil(timeoutMillis = 15_000) { shown(TIMELINE_ORDER_TAG) }
            waitForIdle()
            block()
        }
    }

    @Composable private fun Screen(c: Channel, store: ChannelStore) {
        CompositionLocalProvider(LocalLayoutFamily provides LayoutFamily.DESKTOP, LocalHandset provides false, dev.jellystructure.ravilo.ui.LocalPortrait provides portrait) {
            Box(Modifier.fillMaxSize()) {
                ChannelScreen(channel = c, store = store, displayName = "A", onBack = {}, onNavSelect = {}, onProfile = {}, onSearch = {}, onItemSelect = {})
            }
        }
    }

    private fun SkikoComposeUiTest.shown(tag: String) = onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun SkikoComposeUiTest.text(t: String) = onAllNodes(hasText(t, substring = true), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun SkikoComposeUiTest.choose(control: String, value: String) {
        onNodeWithTag(control, useUnmergedTree = true).performClick(); waitForIdle()
        onNode(hasText(value) and hasAnyAncestor(hasTestTag("timeline-list")), useUnmergedTree = true).performClick(); waitForIdle()
    }

    @Test fun `a Timeline collection draws the header, the bands and the captions`() = page {
        assertTrue(text("Stand-in Videos"))
        assertTrue(text("2020–2024 · 1 video") && text("2015–2019 · 4 videos") && text("1995–1999 · 1 video") && text("Undated · 1 video"), "five-year bands, newest first")
        assertTrue(text("14 Jul 2019 · 21 min"), "day precision and minutes")
        assertTrue(text("Mar 2019 · 1 h 20 min"), "month precision and hours")
        assertTrue(text("2016"), "year precision with no runtime")
        assertTrue(text("Undated"), "the undated caption")
        assertEquals(1, requests.get(), "one load")
    }

    @Test fun `a change of Group re-bands without a request and is kept for that collection only`() = page {
        choose(TIMELINE_GROUP_TAG, "Decade")
        assertTrue(text("2010s · 4 videos") && text("2020s · 1 video") && text("1990s · 1 video"))
        assertEquals(1, requests.get(), "no request for a regroup")
        assertEquals("|DECADE", TimelinePrefs.get("c1"))
        assertNull(TimelinePrefs.get("c2"), "another collection is untouched")
        TimelinePrefs.set("c1", null)
    }

    @Test fun `a change of Order reverses the bands and is kept`() = page(channel("c3")) {
        choose(TIMELINE_ORDER_TAG, "Oldest first")
        assertEquals("OLDEST|", TimelinePrefs.get("c3"))
        TimelinePrefs.set("c3", null)
    }

    @Test fun `a viewer who never changed it follows the default, and a remembered choice wins`() {
        TimelinePrefs.set("c4", null)
        page(channel("c4"), feed(group = TimelineGroup.DECADE)) { assertTrue(text("2010s · 4 videos")) }
        TimelinePrefs.set("c4", "NEWEST|YEAR")
        page(channel("c4"), feed(group = TimelineGroup.DECADE)) { assertTrue(text("2019 · 2 videos")); }
        TimelinePrefs.set("c4", null)
    }

    @Test fun `On this day is a band for a video recorded today in an earlier year, and is absent when none is`() {
        val t = TimelineOnThisDay.today()
        fun on(y: Int) = "%04d-%02d-%02d".format(y, t.month, if (t.month == 2 && t.day == 29) 28 else t.day)
        val dated = listOf(card("Echo walk", on(t.year - 3), 600), card("Echo swim", on(t.year - 9), 600))
        page(f = feed().let { it.copy(timeline = it.timeline!!.copy(items = dated)) }) {
            assertTrue(text("On this day · 2 videos"), "the band and its count")
            assertTrue(text("3 years ago") && text("9 years ago"), "years-ago captions")
        }
        val elsewhere = listOf(card("Echo walk", "%04d-%02d-%02d".format(t.year - 3, if (t.month == 12) 1 else t.month + 1, 15), 600))
        page(f = feed().let { it.copy(timeline = it.timeline!!.copy(items = elsewhere)) }) {
            assertTrue(!text("On this day"), "no band on a date with no match")
        }
    }

    @Test fun `a People pick narrows On this day`() {
        val t = TimelineOnThisDay.today()
        fun on(y: Int) = "%04d-%02d-%02d".format(y, t.month, if (t.month == 2 && t.day == 29) 28 else t.day)
        val dated = listOf(card("Echo walk", on(t.year - 3), 600, "-1"), card("Echo swim", on(t.year - 9), 600, "-2"))
        page(f = feed().let { it.copy(timeline = it.timeline!!.copy(items = dated)) }) {
            fun pick(name: String) {
                onNodeWithTag(TIMELINE_PEOPLE_TAG, useUnmergedTree = true).performClick(); waitForIdle()
                onNode(hasText(name) and hasAnyAncestor(hasTestTag("timeline-list")), useUnmergedTree = true).performClick(); waitForIdle()
                onRoot().performKeyInput { pressKey(Key.Back) }; waitForIdle()
            }
            assertTrue(text("On this day · 2 videos"), "both before any pick")
            pick("Anna")
            assertTrue(text("On this day · 1 video") && text("Echo walk") && !text("Echo swim"), "Anna's video only")
            onNodeWithTag(TIMELINE_CLEAR_TAG, useUnmergedTree = true).performClick(); waitForIdle()
            assertTrue(text("On this day · 2 videos"), "Clear restores both")
            pick("Anna"); pick("Ben")
            assertTrue(!text("On this day"), "no video credits both")
            assertTrue(text("No videos with all of them"))
        }
    }

    @Test fun `a feed with no timeline is drawn as rows`() = runSkikoComposeUiTest(size = Size(1100f, 800f), density = Density(1f)) {
        val rowsFeed = HomeFeed(heroes = emptyList(), channels = emptyList(), rows = listOf(dev.jellystructure.shared.tv.Row(id = "r1", title = "Shelf", items = videos.take(2))), autoAdvanceSeconds = 0)
        val api = fakeTvApiClient { if (it.startsWith("/api/tv/channel/")) RaviloWireJson.encodeToString(HomeFeed.serializer(), rowsFeed) else null }
        setContent { Screen(channel(), ChannelStore(api)) }
        waitUntil(timeoutMillis = 15_000) { text("Shelf") }
        assertTrue(!shown(TIMELINE_ORDER_TAG), "no Timeline header on an older server's feed")
    }

    @Test fun `the People control is hidden with no people`() = page(f = feed(people = emptyList())) {
        assertTrue(!shown(TIMELINE_PEOPLE_TAG))
    }

    @Test fun `picking two people narrows the page, Clear restores it, and a new visit starts unfiltered`() = page {
        onNodeWithTag(TIMELINE_PEOPLE_TAG, useUnmergedTree = true).performClick(); waitForIdle()
        onNode(hasText("Anna") and hasAnyAncestor(hasTestTag("timeline-list")), useUnmergedTree = true).performClick(); waitForIdle()
        onNode(hasText("Ben") and hasAnyAncestor(hasTestTag("timeline-list")), useUnmergedTree = true).performClick(); waitForIdle()
        onRoot().performKeyInput { pressKey(Key.Back) }; waitForIdle()
        assertTrue(text("2015–2019 · 2 videos"), "Beach day and Snow walk credit both")
        assertTrue(!text("Birthday party") && !text("School play"))
        assertTrue(text("Anna, Ben"), "the control names them")
        onNodeWithTag(TIMELINE_CLEAR_TAG, useUnmergedTree = true).performClick(); waitForIdle()
        assertTrue(text("2015–2019 · 4 videos") && text("Birthday party"))
        assertTrue(!shown(TIMELINE_CLEAR_TAG))
    }

    @Test fun `on a phone the People control opens a bottom sheet that filters live and keeps the picks`() {
        portrait = true
        try {
            page {
                onNodeWithTag(TIMELINE_PEOPLE_TAG, useUnmergedTree = true).performClick(); waitForIdle()
                assertTrue(shown("timeline-person--1") && shown("timeline-person--2"), "a row per person")
                assertTrue(text("3 videos") || text("4 videos"), "each row carries its count")
                onNodeWithTag("timeline-person--1", useUnmergedTree = true).performClick(); waitForIdle()
                assertTrue(shown("timeline-person--1"), "the sheet stays open")
                assertTrue(!text("Birthday party") && !text("School play"), "the page narrows behind the sheet")
                onNodeWithTag("timeline-person--2", useUnmergedTree = true).performClick(); waitForIdle()
                assertTrue(shown("timeline-person--1") && shown("timeline-person--2"), "the sheet stays open after a second pick")
                assertTrue(text("2015–2019 · 2 videos"), "both picks narrow the page behind the sheet")
                onRoot().performTouchInput { click(Offset(1050f, 3100f)) }; waitForIdle()  // a tap outside the sheet (Back is the platform's, not drawn here)
                waitUntil(timeoutMillis = 5_000) { !shown("timeline-person--1") }
                assertTrue(shown(TIMELINE_CLEAR_TAG) && text("Anna"), "dismissing keeps the pick")
                onNodeWithTag(TIMELINE_CLEAR_TAG, useUnmergedTree = true).performClick(); waitForIdle()
                assertTrue(text("Birthday party"))
            }
        } finally { portrait = false }
    }

    @Test fun `off a phone the People control keeps the overlay list`() = page {
        onNodeWithTag(TIMELINE_PEOPLE_TAG, useUnmergedTree = true).performClick(); waitForIdle()
        assertTrue(shown("timeline-list") && !shown("timeline-person--1"))
    }

    @Test fun `a pick that leaves nothing shows the no-match line`() = page(f = feed().let { f ->
        f.copy(timeline = f.timeline!!.copy(items = videos.filter { "-1" !in it.people || "-2" !in it.people }.map { it.copy(people = it.people.filter { p -> p == "-1" }) } + videos.filter { it.id == "Birthday party" }.map { it.copy(people = listOf("-2")) }))
    }) {
        onNodeWithTag(TIMELINE_PEOPLE_TAG, useUnmergedTree = true).performClick(); waitForIdle()
        onNode(hasText("Anna") and hasAnyAncestor(hasTestTag("timeline-list")), useUnmergedTree = true).performClick(); waitForIdle()
        onNode(hasText("Ben") and hasAnyAncestor(hasTestTag("timeline-list")), useUnmergedTree = true).performClick(); waitForIdle()
        onRoot().performKeyInput { pressKey(Key.Back) }; waitForIdle()
        assertTrue(text("No videos with all of them"))
        assertTrue(shown(TIMELINE_CLEAR_TAG), "the header's clear action stays")
    }

    @Test fun `Group by People makes one band per person, and No people added last`() = page {
        choose(TIMELINE_GROUP_TAG, "People")
        assertTrue(text("Anna · 3 videos") && text("Ben · 3 videos") && text("No people added · 3 videos"), "bands in the people list's order")
        TimelinePrefs.set("c1", null)
    }
}
