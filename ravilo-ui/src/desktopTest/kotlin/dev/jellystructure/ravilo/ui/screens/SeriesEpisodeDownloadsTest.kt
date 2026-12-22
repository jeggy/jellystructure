package dev.jellystructure.ravilo.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.jellystructure.ravilo.ui.components.EpisodeCard
import dev.jellystructure.ravilo.ui.components.MultiEpisodeCard
import dev.jellystructure.ravilo.ui.downloads.DownloadPhase
import dev.jellystructure.ravilo.ui.downloads.DownloadTarget
import dev.jellystructure.ravilo.ui.downloads.EpisodeDownloadRef
import dev.jellystructure.ravilo.ui.downloads.EpisodeDownloadTags
import dev.jellystructure.ravilo.ui.downloads.EpisodeDownloadControl
import dev.jellystructure.ravilo.ui.downloads.PageRig
import dev.jellystructure.ravilo.ui.downloads.formatBytes
import dev.jellystructure.ravilo.ui.downloads.rememberCardWord
import dev.jellystructure.ravilo.ui.downloads.rememberEpisodeDownloadRail
import dev.jellystructure.ravilo.ui.i18n.WithLocale
import dev.jellystructure.ravilo.ui.i18n.str
import dev.jellystructure.ravilo.ui.i18n.t
import dev.jellystructure.shared.tv.DownloadOption
import dev.jellystructure.shared.tv.Episode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DEB-5501 (DEB-3995 FR-5, FR-7, FR-8; acceptance 30 to 37) — one episode downloads from the series page's rail: the icon-only control in each
 * phase, the sheets it opens, the card's second line, and a file of two episodes. The season line's two buttons (the old chip row) are PhoneTitlePageTest's (DEB-10127, FR-19).
 */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class SeriesEpisodeDownloadsTest {
    private val target = DownloadTarget(itemId = "e5", kind = "episode", title = "Foss", seriesId = "s", seriesTitle = "Nordvest", season = 1, episode = 5)

    private fun rig(phase: DownloadPhase? = null, bytes: Long = 650_000_000L) = PageRig().apply {
        api.original = DownloadOption("original", 1080, 650_000_000L, exact = true)
        if (phase != null) add("alice", "e5", phase, bytes, title = "Foss", kind = "episode", seriesId = "s", seriesTitle = "Nordvest", season = 1, episode = 5)
    }

    private fun ep(n: Int, title: String = "Episode $n") =
        Episode(id = "e$n", episodeNumber = n, title = title, runtime = 11, overview = null, stillUrl = null, file = "/f/e$n.mkv", airDate = "2026-03-0$n")

    // ── The control: six looks, one size (acceptance 30, 31, 37) ──────────────────────────────────────────

    @Test fun `every phase draws the control at 58 by 44 dp, and a screen reader hears the code`() = runComposeUiTest {
        val phases = listOf(
            DownloadPhase.None, DownloadPhase.Queued, DownloadPhase.WaitingWifi, DownloadPhase.WaitingNetwork, DownloadPhase.WaitingServer,
            DownloadPhase.Running(42), DownloadPhase.Paused(42), DownloadPhase.Downloaded, DownloadPhase.Failed(500),
        )
        setContent {
            WithLocale("en") {
                Column { phases.forEachIndexed { i, p -> EpisodeDownloadControl(p, "S01E0${i + 1}", {}) } }
            }
        }
        val said = listOf(
            "Download S01E01", "S01E02, Queued", "S01E03, Queued", "S01E04, Queued", "S01E05, Queued",
            "S01E06, 42 %", "S01E07, 42 %", "S01E08, Downloaded", "S01E09, Retry",
        )
        said.forEach { d ->
            val box = onNodeWithContentDescription(d).fetchSemanticsNode().size
            assertEquals(with(density) { 58.dp.roundToPx() }, box.width, "$d: width")
            assertEquals(with(density) { 44.dp.roundToPx() }, box.height, "$d: height")
        }
    }

    @Test fun `the control is the same width in Danish and Faroese`() = runComposeUiTest {
        var lang by mutableStateOf("da")
        setContent { WithLocale(lang) { EpisodeDownloadControl(DownloadPhase.None, "S01E05", {}) } }
        val da = onNodeWithContentDescription("Hent S01E05").fetchSemanticsNode().size.width
        lang = "fo"; waitForIdle()
        val fo = onNodeWithContentDescription("Tak S01E05 niður").fetchSemanticsNode().size.width
        assertEquals(with(density) { 58.dp.roundToPx() }, da)
        assertEquals(da, fo)
    }

    // ── What a tap does (acceptance 30, 32, 33) ───────────────────────────────────────────────────────

    private fun androidx.compose.ui.test.ComposeUiTest.rail(r: PageRig, phase: DownloadPhase? = null, played: MutableList<String> = mutableListOf()) {
        setContent {
            WithLocale("en") {
                val rail = rememberEpisodeDownloadRail(r.controller)
                val ref = EpisodeDownloadRef(target, "S01E05") { played += "e5" }
                Box { rail.Control(ref); rail.Overlays() }
            }
        }
    }

    @Test fun `a tap on an untouched episode opens the quality sheet for that one episode, and confirming queues it`() = runComposeUiTest {
        val r = rig(); rail(r)
        onNodeWithTag(EpisodeDownloadTags.control("e5")).performClick(); waitForIdle()
        onNodeWithText("Nordvest · S01E05").assertIsDisplayed()   // the sheet names the series and the code, not the episode's own title
        onNodeWithText("Choose a quality").assertIsDisplayed()
        onNodeWithText("Download · ${formatBytes(650_000_000L)}").performClick(); waitForIdle()
        assertNotNull(r.library.get("alice", "e5"), "the Downloads page lists that one episode")
    }

    @Test fun `a tap on a running episode opens Pause and Cancel download, and Cancel removes it at once`() = runComposeUiTest {
        val r = rig(DownloadPhase.Running(42)); rail(r)
        onNodeWithTag(EpisodeDownloadTags.control("e5")).performClick(); waitForIdle()
        onNodeWithText("Nordvest · S01E05").assertIsDisplayed()
        onNodeWithText("Pause").assertIsDisplayed()
        onNodeWithText("Cancel download").assertIsDisplayed()
        onNodeWithText("Cancel download").performClick(); waitForIdle()
        assertNull(r.library.get("alice", "e5"))
        assertEquals(1, r.engine.removed.size)
    }

    @Test fun `Pause keeps the control's number and the sheet then says Resume`() = runComposeUiTest {
        val r = rig(DownloadPhase.Running(42)); rail(r)
        onNodeWithTag(EpisodeDownloadTags.control("e5")).performClick(); waitForIdle()
        onNodeWithText("Pause").performClick(); waitForIdle()
        val paused = r.controller.phases.value["e5"]
        assertTrue(paused is DownloadPhase.Paused, "$paused")
        onNodeWithContentDescription("S01E05, ${paused.percent} %").assertIsDisplayed()   // the control keeps its number
        onNodeWithTag(EpisodeDownloadTags.control("e5")).performClick(); waitForIdle()
        onNodeWithText("Resume").assertIsDisplayed()
    }

    @Test fun `a copy waiting for the server shows the server's reason first in the sheet`() = runComposeUiTest {
        val r = rig(DownloadPhase.WaitingServer); rail(r)
        onNodeWithTag(EpisodeDownloadTags.control("e5")).performClick(); waitForIdle()
        onNodeWithText("Waiting for the server").assertIsDisplayed()
        val reasonY = onNodeWithText("Waiting for the server").fetchSemanticsNode().boundsInRoot.top
        val pauseY = onNodeWithText("Pause").fetchSemanticsNode().boundsInRoot.top
        assertTrue(reasonY < pauseY, "the reason ($reasonY) is above Pause ($pauseY)")
    }

    @Test fun `a downloaded episode offers Play and Delete, and Delete names the series, the code and the size`() = runComposeUiTest {
        val played = mutableListOf<String>()
        val r = rig(DownloadPhase.Downloaded); rail(r, played = played)
        onNodeWithTag(EpisodeDownloadTags.control("e5")).performClick(); waitForIdle()
        onNodeWithText("Play").assertIsDisplayed()
        onNodeWithText("Delete").performClick(); waitForIdle()
        onNodeWithText("Delete Nordvest · S01E05? This frees ${formatBytes(650_000_000L)}.").assertIsDisplayed()
        onNodeWithText("Cancel").performClick(); waitForIdle()
        assertNotNull(r.library.get("alice", "e5"), "Cancel in the confirm puts everything back as it was")
    }

    @Test fun `Play on a downloaded episode plays that card`() = runComposeUiTest {
        val played = mutableListOf<String>()
        val r = rig(DownloadPhase.Downloaded); rail(r, played = played)
        onNodeWithTag(EpisodeDownloadTags.control("e5")).performClick(); waitForIdle()
        onNodeWithText("Play").performClick(); waitForIdle()
        assertEquals(listOf("e5"), played)
    }

    @Test fun `a failed episode retries on a tap, without a sheet`() = runComposeUiTest {
        val r = rig(DownloadPhase.Failed(500)); rail(r)
        onNodeWithTag(EpisodeDownloadTags.control("e5")).performClick(); waitForIdle()
        assertTrue(onAllNodesWithText("Cancel download").fetchSemanticsNodes().isEmpty())
    }

    // ── The card's second line (acceptance 31) ────────────────────────────────────────────────────────

    @Test fun `a card reads the phase's word in its air date's place, and a card at rest keeps its date`() = runComposeUiTest {
        val words = mapOf(
            "Queued" to DownloadPhase.Queued, "Waiting for Wi-Fi" to DownloadPhase.WaitingWifi, "Waiting for a connection" to DownloadPhase.WaitingNetwork,
            "Waiting for the server" to DownloadPhase.WaitingServer, "Paused" to DownloadPhase.Paused(30), "The download didn't finish" to DownloadPhase.Failed(),
        )
        val r = PageRig()
        words.values.forEachIndexed { i, p -> r.add("alice", "e${i + 1}", p, 1_000_000L, kind = "episode", seriesId = "s", season = 1, episode = i + 1) }
        setContent {
            WithLocale("en") {
                Column {
                    (1..8).forEach { n ->
                        val word = rememberCardWord(r.controller, "e$n")
                        EpisodeCard(episode = ep(n), seasonNumber = 1, wordLine = word?.let { str(it.key) }, wordFailed = word?.failed == true)
                    }
                }
            }
        }
        words.keys.forEach { w -> assertEquals(1, onAllNodesWithText(w).fetchSemanticsNodes().size, w) }
        // Episodes 7 and 8 are at rest: they keep the air date and carry no word.
        assertEquals(2, onAllNodesWithText("Mar", substring = true).fetchSemanticsNodes().size)
        assertTrue(onAllNodesWithText("Mar 1", substring = true).fetchSemanticsNodes().isEmpty(), "episodes 1 to 6 drop their dates for the word")
    }

    @Test fun `a running or finished download leaves the card's line alone`() = runComposeUiTest {
        val r = PageRig()
        r.add("alice", "e1", DownloadPhase.Running(40), 1_000_000L, kind = "episode")
        r.add("alice", "e2", DownloadPhase.Downloaded, 1_000_000L, kind = "episode")
        var words: List<Any?> = emptyList()
        setContent { words = listOf(rememberCardWord(r.controller, "e1"), rememberCardWord(r.controller, "e2"), rememberCardWord(null, "e1")) }
        waitForIdle()
        assertEquals(listOf<Any?>(null, null, null), words)
    }

    @Test fun `the card's body takes the min-height only when asked, and a word adds no height`() = runComposeUiTest {
        setContent {
            WithLocale("en") {
                androidx.compose.foundation.layout.Row {   // side by side: the test window is too short for three cards stacked
                    Box(Modifier.width(320.dp).testTag("c1")) { EpisodeCard(episode = ep(1).copy(airDate = null), seasonNumber = 1) }
                    Box(Modifier.width(320.dp).testTag("c2")) { EpisodeCard(episode = ep(2).copy(airDate = null), seasonNumber = 1, bodyMinHeight = 106.dp) }
                    Box(Modifier.width(320.dp).testTag("c3")) { EpisodeCard(episode = ep(3), seasonNumber = 1, bodyMinHeight = 106.dp, wordLine = "Paused") }
                }
            }
        }
        val h = { tag: String -> onNodeWithTag(tag).fetchSemanticsNode().size.height }
        assertTrue(h("c2") > h("c1"), "106 dp lifts a one-line body: ${h("c1")} vs ${h("c2")}")
        assertEquals(h("c2"), h("c3"), "a card with a word is as tall as one without")
    }

    // ── A file that holds two episodes is one download (acceptance 34) ────────────────────────────────

    @Test fun `a card holding two episodes draws one mark and says its word once`() = runComposeUiTest {
        val group = listOf(ep(1).copy(id = "jf", file = "/f/x.mkv"), ep(2).copy(id = "jf", file = "/f/x.mkv", partIndex = 1))
        setContent {
            WithLocale("en") {
                MultiEpisodeCard(episodes = group, seasonNumber = 1, downloaded = true, bodyMinHeight = 106.dp, wordLine = "Paused")
            }
        }
        assertEquals(1, onAllNodesWithContentDescription("Downloaded").fetchSemanticsNodes().size)
        assertEquals(1, onAllNodesWithText("Paused").fetchSemanticsNodes().size)
        assertTrue(onAllNodesWithText("2 episodes", substring = true).fetchSemanticsNodes().isEmpty(), "the word takes the file line's place")
    }

    private fun androidx.compose.ui.test.ComposeUiTest.onAllNodesWithContentDescription(d: String) =
        onAllNodes(androidx.compose.ui.test.hasContentDescription(d))

    private fun androidx.compose.ui.test.ComposeUiTest.onAllNodesWithTag(tag: String) = onAllNodes(androidx.compose.ui.test.hasTestTag(tag)).fetchSemanticsNodes()
}
