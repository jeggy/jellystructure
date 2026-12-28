package dev.jellystructure.ravilo.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.sun.net.httpserver.HttpServer
import dev.jellystructure.ravilo.ui.i18n.LocalLang
import dev.jellystructure.ravilo.ui.theme.LayoutFamily
import dev.jellystructure.ravilo.ui.theme.LocalHandset
import dev.jellystructure.ravilo.ui.theme.LocalLayoutFamily
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import dev.jellystructure.shared.tv.BrowseCard
import dev.jellystructure.shared.tv.MediaCard
import dev.jellystructure.shared.tv.MediaKind
import dev.jellystructure.shared.tv.PersonProfile
import dev.jellystructure.shared.tv.RaviloWireJson
import dev.jellystructure.shared.tv.SeededBrowseResponse
import dev.jellystructure.shared.tv.TvApiClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import java.net.InetSocketAddress
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.roundToInt
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * DEB-8824 (DEB-8652, FR-5's TV amendment, FR-4, FR-6) — C · Header photo on the person page when it is not a handset: the portrait and
 * *More* on DEB-7398's one line, and *More*'s panel. Invented people and titles only. D-pad focus on a real TV is QA's.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class PersonHeaderPhotoTest {
    private val longBio = (1..40).joinToString(" ") { "Sentence number $it of an invented biography." } +
        "\n\nA second paragraph, set apart from the first.\n\nSentence number 99 closes the invented biography."
    private val lived = PersonProfile(id = 7, name = "Invented Person", birthday = "1938-03-14", deathday = "2019-01-11")

    private val profileGate = AtomicInteger(0)   // 0 = hold the profile request, 1 = answer it, 2 = answer 404
    private val profileBody = java.util.concurrent.atomic.AtomicReference("")
    private val release = CountDownLatch(1)

    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).also { srv ->
        srv.executor = Executors.newCachedThreadPool()
        srv.createContext("/") { ex ->
            val path = ex.requestURI.path
            var status = 404
            var body = ""
            when {
                path == "/api/tv/browse/seeded" -> {
                    status = 200
                    body = RaviloWireJson.encodeToString(SeededBrowseResponse.serializer(), SeededBrowseResponse(items = (1..24).map { card(it) }, total = 24))
                }
                path == "/api/tv/browse/person/7/profile" -> {
                    if (profileGate.get() == 0) release.await(20, TimeUnit.SECONDS)
                    if (profileGate.get() != 2) { status = 200; body = profileBody.get() }
                }
            }
            val bytes = body.toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(status, if (bytes.isEmpty()) -1 else bytes.size.toLong())
            if (bytes.isEmpty()) ex.close() else ex.responseBody.use { it.write(bytes) }
        }
        srv.start()
    }
    private val api = TvApiClient(
        HttpClient(OkHttp) { install(HttpTimeout) { requestTimeoutMillis = 25_000; socketTimeoutMillis = 25_000; connectTimeoutMillis = 5_000 } },
        "http://127.0.0.1:${server.address.port}", { "token" }, platform = "tv",
    )

    @AfterTest fun stop() { release.countDown(); server.stop(0) }

    private fun card(i: Int) = BrowseCard(
        card = MediaCard(id = "m$i", kind = MediaKind.MOVIE, title = "Invented Film $i", year = 2000 + i, genre = null, rating = null, posterUrl = null, backdropUrl = null),
        genres = listOf("Drama"), channels = emptyList(), quality = "HD", people = emptyList(),
    )

    private fun answer(profile: PersonProfile) {
        profileBody.set(RaviloWireJson.encodeToString(PersonProfile.serializer(), profile.copy(imageUrl = "http://127.0.0.1:1/h632/p.jpg")))
    }

    private fun store() = SeededBrowseStore(
        api, dev.jellystructure.shared.tv.ConditionGroup(children = listOf(dev.jellystructure.shared.tv.Condition(facet = "cast_crew", op = "is_any_of", values = listOf("7")))),
        null, personTmdbId = 7,
    )

    private fun ComposeUiTest.page(
        store: SeededBrowseStore, name: String = "Invented Person", family: LayoutFamily = LayoutFamily.TV, lang: String = "en", image: String? = "http://127.0.0.1:1/w185/p.jpg",
    ) = setContent {
        CompositionLocalProvider(LocalHandset provides false, LocalLayoutFamily provides family, LocalLang provides lang) {
            RaviloTheme {
                Box(Modifier.width(960.dp).height(540.dp)) {
                    SeededBrowseScreen(
                        store = store, title = name, breadcrumb = "Invented Film", subtitle = null,
                        showTypeFacet = true, showFacetBar = true, displayName = "Tester", onBack = {}, onItemSelect = {},
                        personRoleLine = "Detective", personImageUrl = image,
                    )
                }
            }
        }
    }

    private fun ComposeUiTest.bounds(tag: String): Rect = onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    private fun ComposeUiTest.has(tag: String) = onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun ComposeUiTest.waitForFacetBar() = waitUntil(timeoutMillis = 15_000) { has(SEEDED_FACET_BAR_TAG) }
    /** Where a node really starts, unclipped: `boundsInRoot` is cut to the scroller's viewport, so a scrolled-off top would read as the viewport's. */
    private fun ComposeUiTest.originY(tag: String): Float = onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().positionInRoot.y

    private fun ComposeUiTest.facetY() = bounds(SEEDED_FACET_BAR_TAG).top

    // ── the line, before and after the answer ─────────────────────────────────────────────────────

    @Test fun `the line draws the portrait then the name, 68 dp tall, with no More while the request runs`() = runComposeUiTest {
        val s = store()
        page(s)
        waitForFacetBar()
        val line = bounds(BROWSE_HEADER_LINE)
        val photo = bounds(PERSON_PHOTO_TAG)
        val title = bounds(BROWSE_HEADER_TITLE)
        assertEquals(68f, line.height, 0.5f, "FR-5: the line is 136 px, 68 dp")
        assertEquals(35f, photo.width, 0.5f, "FR-5: the portrait is 70 px, 35 dp wide")
        assertEquals(52f, photo.height, 0.5f, "FR-5: and 104 px, 52 dp tall (2:3)")
        assertEquals(line.left, photo.left, 0.5f)
        assertEquals(line.top + (68f - 52f) / 2, photo.top, 0.5f, "FR-5: vertically centred on the line")
        assertEquals(photo.right + 11f, title.left, 0.5f, "FR-5: 22 px, 11 dp, between the photo and the name")
        assertFalse(has(PERSON_MORE_TAG), "FR-4: no pill until the answer lands")
        assertFalse(has(PERSON_PHOTO_INITIAL_TAG), "the carried-in picture stands in the box")
        assertFalse(has(PERSON_PROFILE_TAG), "the handset's row is not drawn on a TV")
    }

    @Test fun `a person with no picture gets the initial in the same box`() = runComposeUiTest {
        profileGate.set(2)
        page(store(), image = null)
        waitForFacetBar()
        onNodeWithTag(PERSON_PHOTO_INITIAL_TAG, useUnmergedTree = true).assertIsDisplayed()
        assertEquals(35f, bounds(PERSON_PHOTO_TAG).width, 0.5f)
        assertEquals(52f, bounds(PERSON_PHOTO_TAG).height, 0.5f)
    }

    @Test fun `More lands after the name when the answer has a biography, and nothing else on the line or the page moves`() = runComposeUiTest {
        val s = store()
        page(s)
        waitForFacetBar()
        val lineBefore = bounds(BROWSE_HEADER_LINE)
        val photoBefore = bounds(PERSON_PHOTO_TAG)
        val titleBefore = bounds(BROWSE_HEADER_TITLE)
        val clusterBefore = bounds(BROWSE_HEADER_CLUSTER)
        val facetBefore = facetY()
        profileGate.set(1)
        answer(lived.copy(biography = longBio))
        release.countDown()
        waitUntil(timeoutMillis = 15_000) { has(PERSON_MORE_TAG) }
        waitForIdle()
        val more = bounds(PERSON_MORE_TAG)
        assertEquals(22f, more.height, 0.5f, "FR-5: More is 44 px, 22 dp tall")
        assertEquals(bounds(BROWSE_HEADER_TITLE).right + 11f, more.left, 0.5f, "FR-5: 22 px after the name")
        assertEquals(lineBefore, bounds(BROWSE_HEADER_LINE), "FR-4: the line's box does not change")
        assertEquals(photoBefore, bounds(PERSON_PHOTO_TAG))
        assertEquals(titleBefore.left, bounds(BROWSE_HEADER_TITLE).left, 0.5f)
        assertEquals(clusterBefore, bounds(BROWSE_HEADER_CLUSTER), "the cluster stays right-aligned where it was")
        assertEquals(facetBefore, facetY(), 0.5f, "FR-4: the facet bar does not move")
        assertTrue(more.right <= bounds(BROWSE_HEADER_CLUSTER).left, "More and the cluster do not overlap")
    }

    @Test fun `a birth date alone is enough for More, a name alone is not`() {
        runComposeUiTest {
            profileGate.set(1)
            answer(PersonProfile(id = 7, name = "Invented Person", birthday = "1981-03-14"))
            page(store())
            waitUntil(timeoutMillis = 15_000) { has(PERSON_MORE_TAG) }
        }
        runComposeUiTest {
            profileGate.set(1)
            answer(PersonProfile(id = 7, name = "Invented Person"))
            val s = store()
            page(s)
            waitUntil(timeoutMillis = 15_000) { s.profile.value is PersonProfileState.Done }
            waitForIdle()
            assertFalse(has(PERSON_MORE_TAG), "FR-5: no biography and no birth date, no pill")
            assertEquals(68f, bounds(BROWSE_HEADER_LINE).height, 0.5f, "and the line is as tall as ever")
        }
    }

    @Test fun `a server that answers 404 leaves the portrait, the name and the cluster and no pill`() = runComposeUiTest {
        profileGate.set(2)
        val s = store()
        page(s)
        waitUntil(timeoutMillis = 15_000) { s.profile.value is PersonProfileState.Done }
        waitForFacetBar()
        waitForIdle()
        assertFalse(has(PERSON_MORE_TAG))
        onNodeWithTag(PERSON_PHOTO_TAG, useUnmergedTree = true).assertIsDisplayed()
        onNodeWithTag(BROWSE_HEADER_CLUSTER).assertIsDisplayed()
    }

    @Test fun `a long name gives way first, and More and the cluster stay whole`() {
        var shortMoreW = 0f
        runComposeUiTest {
            profileGate.set(1)
            answer(lived.copy(biography = longBio))
            page(store())
            waitUntil(timeoutMillis = 15_000) { has(PERSON_MORE_TAG) }
            waitForIdle()
            shortMoreW = bounds(PERSON_MORE_TAG).width
        }
        runComposeUiTest {
            profileGate.set(1)
            answer(lived.copy(biography = longBio))
            page(store(), name = "An Invented Person With An Extremely Long Name That Cannot Possibly Fit Beside Everything Else On The Line")
            waitUntil(timeoutMillis = 15_000) { has(PERSON_MORE_TAG) }
            waitForIdle()
            val more = bounds(PERSON_MORE_TAG)
            val cluster = bounds(BROWSE_HEADER_CLUSTER)
            assertEquals(shortMoreW, more.width, 0.5f, "FR-5: More never truncates")
            assertTrue(more.right <= cluster.left + 0.5f, "More ends before the cluster")
            assertTrue(bounds(BROWSE_HEADER_TITLE).right + 11f <= more.left + 0.5f, "the name ellipsises, More follows it")
            assertEquals(68f, bounds(BROWSE_HEADER_LINE).height, 0.5f)
            onNodeWithTag(BROWSE_HEADER_COUNT).assertIsDisplayed()
        }
    }

    @Test fun `a computer's window scales the portrait and the line to its 30 sp title`() = runComposeUiTest {
        profileGate.set(1)
        answer(lived.copy(biography = longBio))
        page(store(), family = LayoutFamily.DESKTOP)
        waitUntil(timeoutMillis = 15_000) { has(PERSON_MORE_TAG) }
        waitForIdle()
        val k = 30f / 28f
        assertEquals(52f * k, bounds(PERSON_PHOTO_TAG).height, 0.6f)
        assertEquals(35f * k, bounds(PERSON_PHOTO_TAG).width, 0.6f)
        assertEquals(68f * k, bounds(BROWSE_HEADER_LINE).height, 0.6f)
        assertEquals(22f * k, bounds(PERSON_MORE_TAG).height, 0.6f)
    }

    // ── More's panel ──────────────────────────────────────────────────────────────────────────────

    private fun ComposeUiTest.openPanel(biography: String = longBio) {
        profileGate.set(1)
        answer(lived.copy(biography = biography))
        page(store())
        waitUntil(timeoutMillis = 15_000) { has(PERSON_MORE_TAG) }
        waitForIdle()
        onNodeWithTag(PERSON_MORE_TAG).performClick()
        waitUntil(timeoutMillis = 5_000) { has(PERSON_PANEL_TAG) }
        waitForIdle()
    }

    @Test fun `More opens the panel with the portrait, the facts and the whole biography, Close focused, and the page does not move`() = runComposeUiTest {
        profileGate.set(1)
        answer(lived.copy(biography = longBio))
        val s = store()
        page(s)
        waitUntil(timeoutMillis = 15_000) { has(PERSON_MORE_TAG) }
        waitForIdle()
        val before = facetY()
        assertFalse(has(PERSON_PANEL_TAG))
        onNodeWithTag(PERSON_MORE_TAG).performClick()
        waitUntil(timeoutMillis = 5_000) { has(PERSON_PANEL_TAG) }
        waitForIdle()
        val panel = bounds(PERSON_PANEL_TAG)
        assertEquals(780f, panel.width, 0.5f, "FR-5: the panel is 1560 px, 780 dp, wide")
        assertTrue(panel.height <= 460f + 0.5f, "FR-5: and at most 920 px, 460 dp, tall")
        assertEquals(110f, bounds(PERSON_PANEL_PHOTO_TAG).width, 0.5f, "the panel's portrait is 220 px, 110 dp")
        assertEquals(165f, bounds(PERSON_PANEL_PHOTO_TAG).height, 0.5f, "and 330 px, 165 dp")
        onNodeWithTag(PERSON_PANEL_NAME_TAG, useUnmergedTree = true).assertIsDisplayed()
        assertEquals(1, onAllNodesWithText("Born 14 March 1938", useUnmergedTree = true).fetchSemanticsNodes().size)
        assertEquals(1, onAllNodesWithText("Died 11 January 2019 (aged 80)", useUnmergedTree = true).fetchSemanticsNodes().size)
        assertEquals(1, onAllNodesWithText("Sentence number 99 closes the invented biography.", useUnmergedTree = true).fetchSemanticsNodes().size, "the last paragraph is in the panel")
        // DEB-11330 (FR-2): Close is focused on open and takes the TV face, grown 1.05 — a 26 dp pill is drawn 27.3 dp tall.
        assertEquals(26f * 1.05f, bounds(PERSON_PANEL_CLOSE_TAG).height, 0.5f, "FR-5: Close is a 52 px pill, grown 1.05 by the face")
        onNodeWithTag(PERSON_PANEL_CLOSE_TAG).assertIsFocused()
        assertEquals(before, facetY(), 0.5f, "the page under the panel does not move")
    }

    @Test fun `a long biography scrolls with Down while Close holds focus, and Close stays at the foot`() = runComposeUiTest {
        openPanel()
        val closeBefore = bounds(PERSON_PANEL_CLOSE_TAG)
        val bioBefore = bounds(PERSON_PANEL_BIO_TAG)
        val originBefore = originY(PERSON_PANEL_BIO_TAG)
        onNodeWithTag(PERSON_PANEL_CLOSE_TAG).performKeyInput { pressKey(Key.DirectionDown) }
        waitForIdle()
        mainClock.advanceTimeBy(500)
        waitForIdle()
        assertTrue(originY(PERSON_PANEL_BIO_TAG) < originBefore - 1f, "Down scrolled the text up")
        assertEquals(closeBefore, bounds(PERSON_PANEL_CLOSE_TAG), "Close does not move")
        onNodeWithTag(PERSON_PANEL_CLOSE_TAG).assertIsFocused()
    }

    /** FR-5 (DEB-8967): the biography's viewport is a whole number of lines tall (a line is 16.8 sp, which is 16.8 px at this test's density 1), and a step scrolls by whole lines. */
    @Test fun `the biography shows whole lines only - its viewport and every scroll stop are a whole number of lines`() = runComposeUiTest {
        openPanel((1..14).joinToString("\n\n") { p -> (1..12).joinToString(" ") { "Paragraph $p, sentence $it of a long invented life." } })
        val view = bounds(PERSON_PANEL_BIO_VIEW_TAG).height
        val top = bounds(PERSON_PANEL_BIO_VIEW_TAG).top
        // The text layout reports the line it really drew (the desktop rounds 16.8 px to 17); one Down is five of them.
        onNodeWithTag(PERSON_PANEL_CLOSE_TAG).performKeyInput { pressKey(Key.DirectionDown) }
        waitForIdle()
        mainClock.advanceTimeBy(500)
        waitForIdle()
        val line = (top - originY(PERSON_PANEL_BIO_TAG)) / PERSON_PANEL_STEP_LINES
        assertTrue(line in 16.5f..17.5f, "a line is about 16.8 px, was $line")
        fun wholeLines(px: Float, what: String) {
            val lines = px / line
            assertEquals(lines.roundToInt().toFloat(), lines, 0.04f, "FR-5: $what is a whole number of $line px lines, was $px px")
        }
        wholeLines(view, "the text area's height")
        assertTrue(view > 2 * line, "the text area is more than a couple of lines")
        repeat(2) {
            onNodeWithTag(PERSON_PANEL_CLOSE_TAG).performKeyInput { pressKey(Key.DirectionDown) }
            waitForIdle()
            mainClock.advanceTimeBy(500)
            waitForIdle()
            val scrolled = top - originY(PERSON_PANEL_BIO_TAG)
            assertTrue(scrolled > 1f, "Down scrolled the text")
            wholeLines(scrolled, "the scroll offset after a Down")
        }
        onNodeWithTag(PERSON_PANEL_CLOSE_TAG).performKeyInput { pressKey(Key.DirectionUp) }
        waitForIdle()
        mainClock.advanceTimeBy(500)
        waitForIdle()
        wholeLines(top - originY(PERSON_PANEL_BIO_TAG), "the scroll offset after an Up")
    }

    @Test fun `Close, Back and Escape shut the panel and put focus back on More`() {
        for (how in listOf("close", "back", "escape")) runComposeUiTest {
            openPanel()
            when (how) {
                "close" -> onNodeWithTag(PERSON_PANEL_CLOSE_TAG).performKeyInput { pressKey(Key.DirectionCenter) }
                "back" -> onNodeWithTag(PERSON_PANEL_CLOSE_TAG).performKeyInput { pressKey(Key.Back) }
                else -> onNodeWithTag(PERSON_PANEL_CLOSE_TAG).performKeyInput { pressKey(Key.Escape) }
            }
            waitUntil(timeoutMillis = 5_000) { !has(PERSON_PANEL_TAG) }
            waitForIdle()
            onNodeWithTag(PERSON_MORE_TAG).assertIsFocused()
        }
    }

    @Test fun `a click on Close shuts the panel`() = runComposeUiTest {
        openPanel()
        onNodeWithTag(PERSON_PANEL_CLOSE_TAG).performClick()
        waitUntil(timeoutMillis = 5_000) { !has(PERSON_PANEL_TAG) }
        waitForIdle()
        onNodeWithTag(PERSON_MORE_TAG).assertIsFocused()
    }

    @Test fun `the panel reads Close in Danish`() = runComposeUiTest {
        profileGate.set(1)
        answer(lived.copy(biography = longBio))
        page(store(), lang = "da")
        waitUntil(timeoutMillis = 15_000) { has(PERSON_MORE_TAG) }
        waitForIdle()
        onNodeWithTag(PERSON_MORE_TAG).performClick()
        waitUntil(timeoutMillis = 5_000) { has(PERSON_PANEL_TAG) }
        waitForIdle()
        assertEquals(1, onAllNodesWithText("Luk", useUnmergedTree = true).fetchSemanticsNodes().size)
        assertEquals(1, onAllNodesWithText("Født 14. marts 1938", useUnmergedTree = true).fetchSemanticsNodes().size)
    }
}
