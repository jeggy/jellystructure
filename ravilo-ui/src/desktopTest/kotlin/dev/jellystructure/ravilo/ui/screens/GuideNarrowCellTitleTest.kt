package dev.jellystructure.ravilo.ui.screens

import kotlin.test.Test
import dev.jellystructure.shared.tv.LiveTvGuideProgram
import kotlin.test.assertTrue

/** DEB-10679 (FR-1, FR-2). */
class GuideNarrowCellTitleTest {
    @Test fun aTenMinuteCellShowsItsTitle() = assertTrue(guideCellShowsTitle(10 * 4.4f))
    @Test fun aThreeMinuteCellShowsItsTitle() = assertTrue(guideCellShowsTitle(3 * 4.4f))
    @Test fun theFocusedLineNamesTheProgramme() {
        val line = guideFocusedLine(LiveTvGuideProgram("c", "Invented Show", 0L, 600_000L))
        assertTrue(line.startsWith("Invented Show  "), line)
    }
}
