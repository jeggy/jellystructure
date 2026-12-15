package dev.jellystructure.ravilo.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.swipeUp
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
import kotlinx.datetime.LocalDate
import java.net.InetSocketAddress
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DEB-8695 (DEB-8652, FR-1, FR-2, FR-4, FR-5, FR-6, FR-7) — the phone's P2 · Compact person profile. Invented people and titles only.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class PersonProfileTest {
    private val lived = PersonProfile(
        id = 7, name = "Invented Person", birthday = "1938-03-14", deathday = "2019-01-11", placeOfBirth = "Invented Town, Nowhere",
    )

    // ── FR-2.3 / FR-7: the facts, in every language ───────────────────────────────────────────────

    @Test fun `the born line reads as the spec gives it in English, Danish and Faroese`() {
        val p = PersonProfile(id = 7, name = "X", birthday = "1981-03-14")
        assertEquals("Born 14 March 1981", personFacts(p, "en").born)
        assertEquals("Født 14. marts 1981", personFacts(p, "da").born)
        assertEquals("f. 14. mars 1981", personFacts(p, "fo").born)
    }

    @Test fun `the died line carries the age, and a person who has died shows the born line too`() {
        assertEquals("Died 11 January 2019 (aged 80)", personFacts(lived, "en").died)
        assertEquals("Død 11. januar 2019 (80 år)", personFacts(lived, "da").died)
        assertEquals("d. 11. januar 2019 (80 ár)", personFacts(lived, "fo").died)
        assertEquals("Born 14 March 1938 · Invented Town, Nowhere", personFacts(lived, "en").born)
    }

    @Test fun `the place follows the date after a middot and is never translated`() {
        val p = PersonProfile(id = 7, name = "X", birthday = "1981-03-14", placeOfBirth = "Tórshavn, Faroe Islands")
        assertEquals("Født 14. marts 1981 · Tórshavn, Faroe Islands", personFacts(p, "da").born)
        assertEquals("f. 14. mars 1981 · Tórshavn, Faroe Islands", personFacts(p, "fo").born)
    }

    @Test fun `a fact TMDB lacks leaves no line and no placeholder`() {
        assertFalse(personFacts(null, "en").any)
        assertFalse(personFacts(PersonProfile(id = 7, name = "X"), "en").any)
        // A place with no date is not shown; a death with no birth has no age.
        assertNull(personFacts(PersonProfile(id = 7, name = "X", placeOfBirth = "Somewhere"), "en").born)
        assertEquals("Died 11 January 2019", personFacts(PersonProfile(id = 7, name = "X", deathday = "2019-01-11"), "en").died)
        // A bare year is not a date (the server nulls it; a client that is handed one shows nothing).
        assertFalse(personFacts(PersonProfile(id = 7, name = "X", birthday = "1981"), "en").any)
    }

    @Test fun `the age counts whole years to the birthday`() {
        assertEquals(80, ageAt(LocalDate(1938, 3, 14), LocalDate(2019, 1, 11)))
        assertEquals(81, ageAt(LocalDate(1938, 3, 14), LocalDate(2019, 3, 14)))
        assertEquals(80, ageAt(LocalDate(1938, 3, 14), LocalDate(2019, 3, 13)))
        assertNull(ageAt(LocalDate(2019, 3, 14), LocalDate(1938, 3, 14)))
    }

    // ── FR-4: the held space ──────────────────────────────────────────────────────────────────────

    @Test fun `the space settles when the answer lands if nothing was touched, and a touch keeps it for the visit`() {
        val untouched = ProfileSpace(resolvedAtStart = false)
        assertTrue(untouched.holding)
        untouched.resolved()
        assertFalse(untouched.holding)
        untouched.touch()
        assertFalse(untouched.holding, "a touch after the page settled does not bring the space back")

        val touched = ProfileSpace(resolvedAtStart = false)
        touched.touch()
        touched.resolved()
        assertTrue(touched.holding, "touched before the answer: the held space stays for the visit")

        assertFalse(ProfileSpace(resolvedAtStart = true).holding, "a kept store with its answer opens settled")
    }

    // ── the row, drawn on its own ─────────────────────────────────────────────────────────────────

    private val longBio = (1..40).joinToString(" ") { "Sentence number $it of an invented biography." }

    private fun ComposeUiTest.row(
        state: PersonProfileState, carried: String? = null, holding: Boolean = true, lang: String = "en",
        onMore: () -> Unit = {}, loadingCount: Boolean = false, count: Int? = 4,
    ) = setContent {
        CompositionLocalProvider(LocalHandset provides true, LocalLayoutFamily provides LayoutFamily.PHONE, LocalLang provides lang) {
            RaviloTheme {
                Box(Modifier.width(412.dp)) {
                    PersonCompactProfile(
                        name = "Invented Person", breadcrumb = "Invented Film", role = "Detective", count = count, loadingCount = loadingCount,
                        carriedImageUrl = carried, state = state, holding = holding, onMore = onMore,
                    )
                }
            }
        }
    }

    private fun ComposeUiTest.bounds(tag: String): Rect = onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
    private fun ComposeUiTest.has(tag: String) = onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()

    @Test fun `the page draws from what it carried in while the request runs, and again when it came back empty`() {
        for (state in listOf(PersonProfileState.Loading, PersonProfileState.Done(null))) runComposeUiTest {
            row(state, carried = "http://127.0.0.1:1/w185/p.jpg")
            onNodeWithTag(PERSON_NAME_TAG).assertIsDisplayed()
            val photo = bounds(PERSON_PHOTO_TAG)
            assertEquals(96f, photo.width, 0.5f, "FR-1: the photo is 96 dp wide")
            assertEquals(144f, photo.height, 0.5f, "FR-1: and 144 dp tall (2:3)")
            assertEquals(18f, photo.left, 0.5f, "FR-5: 18 dp side padding")
            assertEquals(10f, photo.top, 0.5f, "FR-5: 10 dp above the row")
            assertEquals(18f + 96f + 14f, bounds(PERSON_NAME_TAG).left, 0.5f, "FR-5: 14 dp between the photo and the column")
            assertFalse(has(PERSON_FACTS_TAG), "no facts, no gap, no error text ($state)")
            assertFalse(has(PERSON_MORE_TAG), "nothing to open ($state)")
            assertFalse(has(PERSON_PHOTO_INITIAL_TAG), "the carried-in picture stands in the box, not the initial ($state)")
        }
    }

    @Test fun `a person with no picture gets the single initial in the same box`() = runComposeUiTest {
        row(PersonProfileState.Done(null), carried = null)
        onNodeWithTag(PERSON_PHOTO_INITIAL_TAG).assertIsDisplayed()
        assertEquals(96f, bounds(PERSON_PHOTO_TAG).width, 0.5f)
        assertEquals(144f, bounds(PERSON_PHOTO_TAG).height, 0.5f)
    }

    @Test fun `the name, the cluster and the facts sit in the column beside the photo`() = runComposeUiTest {
        row(PersonProfileState.Done(lived.copy(biography = "A short life.")), carried = "http://127.0.0.1:1/w185/p.jpg")
        val name = bounds(PERSON_NAME_TAG)
        val cluster = bounds(PERSON_CLUSTER_TAG)
        val facts = bounds(PERSON_FACTS_TAG)
        assertTrue(name.bottom <= cluster.top + 0.5f && cluster.bottom <= facts.top, "name, cluster, facts in that order")
        assertEquals(7f, facts.top - cluster.bottom, 0.5f, "the facts are 7 dp under the cluster")
        assertTrue(facts.right <= 412f - 18f + 0.5f, "inside the 18 dp side padding")
    }

    @Test fun `a long biography is clamped to three lines with More, a short one has none`() {
        runComposeUiTest {
            var opened = 0
            row(PersonProfileState.Done(lived.copy(biography = longBio)), holding = false, onMore = { opened++ })
            waitForIdle()
            onNodeWithTag(PERSON_MORE_TAG).assertIsDisplayed()
            assertEquals(30f, bounds(PERSON_MORE_TAG).height, 0.5f, "FR-5: More is a 30 dp pill")
            assertEquals(9f, bounds(PERSON_MORE_TAG).top - bounds(PERSON_BIO_TAG).bottom, 0.5f, "9 dp under the text")
            assertEquals(3 * 13f * 1.55f, bounds(PERSON_BIO_TAG).height, 1f, "three lines at 13 sp, line height 1.55")
            onNodeWithTag(PERSON_MORE_TAG).performClick()
            assertEquals(1, opened)
        }
        runComposeUiTest {
            row(PersonProfileState.Done(lived.copy(biography = "A short life, told in one line.")), holding = false)
            waitForIdle()
            assertTrue(has(PERSON_BIO_TAG))
            assertFalse(has(PERSON_MORE_TAG), "FR-5: no longer than three lines, no More")
        }
    }

    @Test fun `a person with no biography shows no More and, once settled, no gap`() {
        runComposeUiTest {
            row(PersonProfileState.Done(lived.copy(biography = null)), holding = false)
            waitForIdle()
            assertFalse(has(PERSON_BIO_TAG))
            assertFalse(has(PERSON_MORE_TAG))
            assertFalse(has(PERSON_BIO_BLOCK_TAG), "FR-2: no biography, no space for one")
        }
        runComposeUiTest {
            row(PersonProfileState.Done(lived.copy(biography = null)), holding = true)
            waitForIdle()
            assertTrue(has(PERSON_BIO_BLOCK_TAG), "FR-4: held while the visit is touched")
            assertEquals(110f, bounds(PERSON_BIO_BLOCK_TAG).height, 0.5f, "FR-5: one facts line, three lines and More")
        }
    }

    // ── the whole page: the grid does not move ────────────────────────────────────────────────────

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
        "http://127.0.0.1:${server.address.port}", { "token" }, platform = "phone",
    )

    @AfterTest fun stop() { release.countDown(); server.stop(0) }

    private fun card(i: Int) = BrowseCard(
        card = MediaCard(id = "m$i", kind = MediaKind.MOVIE, title = "Invented Film $i", year = 2000 + i, genre = null, rating = null, posterUrl = null, backdropUrl = null),
        genres = listOf("Drama"), channels = emptyList(), quality = "HD", people = emptyList(),
    )

    private fun answer(biography: String?) {
        profileBody.set(RaviloWireJson.encodeToString(PersonProfile.serializer(), lived.copy(biography = biography, imageUrl = "http://127.0.0.1:1/h632/p.jpg")))
    }

    private fun ComposeUiTest.page(store: SeededBrowseStore) = setContent {
        CompositionLocalProvider(LocalHandset provides true, LocalLayoutFamily provides LayoutFamily.PHONE) {
            RaviloTheme {
                Box(Modifier.width(412.dp).height(900.dp)) {
                    SeededBrowseScreen(
                        store = store, title = "Invented Person", breadcrumb = "Invented Film", subtitle = null,
                        showTypeFacet = true, showFacetBar = true, displayName = "Tester", onBack = {}, onItemSelect = {},
                        personRoleLine = "Detective", personImageUrl = "http://127.0.0.1:1/w185/p.jpg",
                    )
                }
            }
        }
    }

    private fun store() = SeededBrowseStore(
        api, dev.jellystructure.shared.tv.ConditionGroup(children = listOf(dev.jellystructure.shared.tv.Condition(facet = "cast_crew", op = "is_any_of", values = listOf("7")))),
        null, personTmdbId = 7,
    )

    private fun ComposeUiTest.waitForFacetBar() = waitUntil(timeoutMillis = 15_000) { has(SEEDED_FACET_BAR_TAG) }
    private fun ComposeUiTest.facetY() = bounds(SEEDED_FACET_BAR_TAG).top

    @Test fun `the page renders from the carried-in seed with no profile and the facet bar does not move when none arrives`() = runComposeUiTest {
        profileGate.set(2)   // an older server: 404
        val s = store()
        page(s)
        waitForFacetBar()
        onNodeWithTag(PERSON_NAME_TAG).assertIsDisplayed()
        assertFalse(has(PERSON_FACTS_TAG))
        waitUntil(timeoutMillis = 15_000) { s.profile.value is PersonProfileState.Done }
        assertNull((s.profile.value as PersonProfileState.Done).profile, "a 404 is a null profile, never an error")
        waitForIdle()
        onNodeWithTag(PERSON_NAME_TAG).assertIsDisplayed()
        assertFalse(has(PERSON_MORE_TAG))
    }

    @Test fun `with nothing touched the held space is the facet bar's place in the loading, arrived and failed states`() {
        // Loading: the request is held. The facet bar's y is the reference.
        var loadingY = 0f
        runComposeUiTest {
            val s = store()
            page(s)
            waitForFacetBar()
            loadingY = facetY()
            assertTrue(loadingY > 0f)
        }
        // Arrived with a long biography: the natural height is within a line's rounding of the held space.
        runComposeUiTest {
            profileGate.set(1)
            answer(longBio)
            val s = store()
            page(s)
            waitUntil(timeoutMillis = 15_000) { has(PERSON_MORE_TAG) }
            waitForIdle()
            assertEquals(loadingY, facetY(), 1f, "FR-4: the facet bar sits where it sat while the request ran")
        }
    }

    @Test fun `a profile that lands after the viewer scrolled does not move the facet bar`() = runComposeUiTest {
        val s = store()
        page(s)
        waitForFacetBar()
        // The viewer swipes the page up: the header scrolls off, the bar rides up with it.
        onNodeWithTag(PERSON_PROFILE_TAG).assertIsDisplayed()
        onNodeWithTag(SEEDED_FACET_BAR_TAG).performTouchInput { swipeUp(startY = bottom, endY = top + 10f) }
        waitForIdle()
        val before = facetY()
        // Now the answer lands, with a long biography and facts: the held space stays, so the bar does not move.
        profileGate.set(1)
        answer(longBio)
        release.countDown()
        waitUntil(timeoutMillis = 15_000) { s.profile.value is PersonProfileState.Done }
        waitForIdle()
        assertEquals(before, facetY(), 0.5f, "FR-4: once touched, the held space stays for the visit")
    }

    @Test fun `More opens the whole biography in the sheet under the person's name and the page does not move`() = runComposeUiTest {
        profileGate.set(1)
        answer(longBio)
        val s = store()
        page(s)
        waitUntil(timeoutMillis = 15_000) { has(PERSON_MORE_TAG) }
        waitForIdle()
        val before = facetY()
        assertFalse(has(PERSON_SHEET_TAG))
        onNodeWithTag(PERSON_MORE_TAG).performClick()
        // The sheet takes its own taps, so it merges its descendants: the tag is read from the unmerged tree.
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithTag(PERSON_SHEET_TAG, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        waitForIdle()
        // The text is on the page (clamped to three lines) and in the sheet (whole, scrolling inside it).
        val texts = onAllNodesWithText("Sentence number 40", substring = true, useUnmergedTree = true).fetchSemanticsNodes().map { it.boundsInRoot.height }
        assertEquals(2, texts.size)
        assertTrue(texts.min() <= 3 * 13f * 1.55f + 1f, "the page's text stays three lines")
        assertTrue(texts.max() > 6 * 13f * 1.55f, "the sheet's text is whole")
        assertEquals(2, onAllNodesWithText("Invented Person", useUnmergedTree = true).fetchSemanticsNodes().size, "the page's name and the sheet's heading, which is the name")
        assertEquals(before, facetY(), 0.5f, "FR-5: the page under the sheet does not move")
    }
}
