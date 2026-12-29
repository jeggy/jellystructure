package dev.jellystructure.ravilo.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import dev.jellystructure.ravilo.ui.LocalTileScale
import dev.jellystructure.ravilo.ui.i18n.WithLocale
import dev.jellystructure.ravilo.ui.theme.AuroraColors
import dev.jellystructure.ravilo.ui.theme.LayoutFamily
import dev.jellystructure.ravilo.ui.theme.LocalLayoutFamily
import dev.jellystructure.ravilo.ui.theme.LocalRaviloColors
import dev.jellystructure.ravilo.ui.theme.MidnightColors
import dev.jellystructure.ravilo.ui.theme.NoirColors
import dev.jellystructure.ravilo.ui.theme.RaviloColors
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.datetime.TimeZone

/**
 * DEB-11489 (FR-5, FR-5a, FR-6) — the upcoming badge is never cut off. Each of the six strings goes on a poster in each of the
 * four rooms the corner row leaves it (TV 109 dp, TV at Compact 81 dp at 11 sp; computer 92 dp and phone 70 dp at 10 sp), with and
 * without the watched ✓, and no badge text is cut. `Ley • S01E01` is one line on the TV and two on the phone beside the ✓.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class UpcomingBadgeFitTest {
    // Monday 2026-12-14 at noon UTC: Saturday is 5 days on (a weekday), 22 Dec 8 days on and 28 Dec 14 days on (dates).
    private val clock = Instant.parse("2026-12-14T12:00:00Z") to TimeZone.UTC

    /** A string the owner's list names: its language, the air instant (null = the safety net), the code, and the one-line text it reads as. */
    private data class Case(val lang: String, val air: String?, val label: String, val oneLine: String)

    private val cases = listOf(
        Case("fo", "2026-12-19T19:00:00Z", "S01E01", "Ley • S01E01"),
        Case("en", "2026-12-17T19:00:00Z", "S01E07", "Thu • S01E07"),
        Case("fo", "2026-12-22T19:00:00Z", "S38E14", "22. Des • S38E14"),
        Case("fo", null, "S12E104", "Skjótt • S12E104"),
        Case("fo", "2026-12-22T19:00:00Z", "S2026E145", "22. Des • S2026E145"),
        Case("fo", "2026-12-28T19:00:00Z", "S2026E366", "28. Des • S2026E366"),
    )

    /** One of the four rooms: the poster's width is the room plus the row's 16 dp inset, the 24 dp ✓ and the 6 dp gap. */
    private data class Room(val name: String, val family: LayoutFamily, val room: Float, val scale: Float = 1f)

    private val rooms = listOf(
        Room("TV", LayoutFamily.TV, 109f),
        Room("TV Compact", LayoutFamily.TV, 81.1f, scale = 0.82f),
        Room("computer", LayoutFamily.DESKTOP, 92f),
        Room("phone", LayoutFamily.PHONE, 70f),
    )

    /** The box the text got is narrower than the text, or its line is ellipsized: it would be drawn cut. (`hasVisualOverflow` is
     *  true for any `softWrap = false` text, whose paragraph is laid out at the constraint's width.) */
    private fun TextLayoutResult.cut() = size.width < kotlin.math.ceil(multiParagraph.maxIntrinsicWidth).toInt() || isLineEllipsized(0)

    private fun SemanticsNode.layout(): TextLayoutResult? = config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.let { get ->
        val out = mutableListOf<TextLayoutResult>()
        if (get(out)) out.first() else null
    }

    private fun ComposeUiTest.badge(
        room: Room, case: Case, watched: Boolean, colors: RaviloColors = AuroraColors, episodeBadge: String? = null, label: String = case.label,
    ) = setContent {
        CompositionLocalProvider(
            LocalRaviloColors provides colors, LocalLayoutFamily provides room.family, LocalTileScale provides room.scale,
            LocalUpcomingClock provides clock,
        ) {
            WithLocale(case.lang) {
                // Phone and desktop: a poster of the room's own width (room + 16 + 6 + 24 beside the ✓); the TV's own 155 dp poster is scaled by [Room.scale].
                val size = if (room.family == LayoutFamily.TV) null else DpSize((room.room + 16f + 6f + 24f).dp, 200.dp)
                Box { Tile(title = "T", posterUrl = null, watched = watched, upcomingLabel = label, upcomingAirUtc = case.air, episodeBadge = episodeBadge, posterSize = size) }
            }
        }
    }

    /** The text nodes the badge drew, by the strings it can show. */
    private fun ComposeUiTest.drawn(case: Case): Map<String, TextLayoutResult> {
        val (whenText, _) = case.oneLine.split(" • ", limit = 2).let { it[0] to it[1] }
        return listOf(case.oneLine, whenText, case.label).distinct().mapNotNull { t ->
            onAllNodes(hasText(t), useUnmergedTree = true).fetchSemanticsNodes().firstNotNullOfOrNull { it.layout() }?.let { t to it }
        }.toMap()
    }

    @Test fun `no badge text is cut off in any room, with or without the check`() {
        for (room in rooms) for (case in cases) for (watched in listOf(false, true)) runComposeUiTest {
            badge(room, case, watched)
            val drawn = drawn(case)
            assertTrue(drawn.isNotEmpty(), "${room.name} ${case.oneLine}: the badge draws")
            for ((text, layout) in drawn) {
                assertTrue(!layout.cut(), "${room.name} watched=$watched '$text' is cut: box ${layout.size.width} px of ${layout.multiParagraph.maxIntrinsicWidth}")
                assertEquals(1, layout.lineCount, "${room.name} watched=$watched '$text' is one line")
            }
            // One line (the whole text in one node) or two (the day and the code in their own); never a separator in the two-line form.
            val oneLine = case.oneLine in drawn
            assertTrue(oneLine != (case.label in drawn && case.oneLine.substringBefore(" • ") in drawn), "${room.name} ${case.oneLine}: one form, not both")
        }
    }

    @Test fun `Ley is one line on the TV and two on the phone beside the check`() {
        val ley = cases[0]
        runComposeUiTest { badge(rooms[0], ley, watched = true); assertTrue(ley.oneLine in drawn(ley), "TV 109 dp: one line") }
        runComposeUiTest {
            badge(rooms[3], ley, watched = true)
            val d = drawn(ley)
            assertTrue(ley.oneLine !in d && "Ley" in d && "S01E01" in d, "phone 70 dp beside the ✓: the day over the code, was ${d.keys}")
        }
    }

    @Test fun `a Continue tile keeps its episode badge and the upcoming badge takes the rest, never cut`() {
        for (room in rooms) for (case in cases) runComposeUiTest {
            badge(room, case, watched = false, episodeBadge = "S17:E8")
            val d = drawn(case)
            assertTrue(d.isNotEmpty(), "${room.name} ${case.oneLine}: the badge draws beside the episode badge")
            for ((text, layout) in d) assertTrue(!layout.cut(), "${room.name} '$text' is cut beside S17:E8: box ${layout.size.width} px of ${layout.multiParagraph.maxIntrinsicWidth}")
        }
    }

    @Test fun `the badge's ink is the theme's onAccent - dark on noir and midnight, white on aurora`() {
        fun inkOn(colors: RaviloColors): Color {
            var ink = Color.Unspecified
            runComposeUiTest {
                badge(rooms[0], cases[1], watched = false, colors = colors)
                ink = onAllNodes(hasText("Thu • S01E07"), useUnmergedTree = true).fetchSemanticsNodes().first().layout()!!.layoutInput.style.color
            }
            return ink
        }
        assertEquals(Color(0xFF08070A), inkOn(NoirColors))
        assertEquals(Color(0xFF04101A), inkOn(MidnightColors))
        assertEquals(Color.White, inkOn(AuroraColors))
    }

    @Test fun `the plan prefers one line, then two, then a tighter gap`() {
        assertEquals(UpcomingPlan(UpcomingForm.ONE_LINE, 6f), planUpcomingBadge(room = 109f, oneLine = 70f, twoLines = 50f))
        assertEquals(UpcomingPlan(UpcomingForm.TWO_LINES, 6f), planUpcomingBadge(room = 70f, oneLine = 90f, twoLines = 68.5f))
        assertEquals(UpcomingPlan(UpcomingForm.TWO_LINES, 2f), planUpcomingBadge(room = 70f, oneLine = 90f, twoLines = 71f))
    }
}
