package dev.jellystructure.ravilo.ui.screens

import dev.jellystructure.ravilo.ui.downloads.ControlState
import dev.jellystructure.ravilo.ui.downloads.DownloadPhase
import dev.jellystructure.ravilo.ui.downloads.controlState
import dev.jellystructure.ravilo.ui.downloads.percent

/*
 * DEB-9839 (DEB-10127) — the film and series page in tabs on the phone: FR-18 to FR-20. The rules here are pure, so a test holds them to the
 * dp; the composables that draw them are in PhoneTitleParts.kt, and the two pages in PhoneMoviePage.kt and PhoneSeriesPage.kt.
 */

/** FR-18 item 2 — the primary line's geometry, in dp. */
internal object PhoneLine {
    const val PRIMARY_H = 52f
    const val ICON = 52f
    const val ICON_GAP = 8f
    /** The primary's side padding; a label fits when its width plus both sides is within the button. */
    const val PRIMARY_PAD = 18f
    /** The hero's height: the tab row reaches the first screen (FR-18 item 1). */
    const val HERO = 330f
    /** FR-18 item 4 — the tab row. */
    const val TAB_ROW = 48f
    /** FR-20 — every hit area. */
    const val HIT = 48f

    /** The primary takes the line's width that the icon buttons leave: 252 dp at 412 on a series (2 icons), 140 dp at 360 on a film (3). */
    fun primaryWidth(lineDp: Float, icons: Int): Float = lineDp - icons * (ICON + ICON_GAP)
}

/**
 * FR-18 item 2 — what the primary button says, minutes left out (they are the line under the row). [verb] and [code] are set only when the
 * label has an episode code, which is what may go on two lines; [spoken] is FR-4's whole label, minutes included.
 */
internal data class PhonePrimaryLabel(val text: String, val spoken: String = text, val verb: String? = null, val code: String? = null)

internal enum class PrimaryFit {
    /** The whole label on one line. */
    ONE_LINE,
    /** The verb above at 15 sp, the episode code under it at 13 sp, the code whole (Faroese *Byrja av nýggjum / S01E01* at 360 dp). */
    TWO_LINES,
    /** A label with no episode code that does not fit: its last part is cut with an ellipsis, never the verb. */
    ELLIPSIS,
}

/**
 * FR-18 item 2 — how the label sits in a button [widthDp] wide. [measureDp] gives a text's width at the size it is drawn: 15 sp for a whole
 * label and for the verb, 13 sp for the code.
 */
internal fun primaryFit(label: PhonePrimaryLabel, widthDp: Float, measureDp: (text: String, sizeSp: Float) -> Float): PrimaryFit {
    val room = widthDp - 2 * PhoneLine.PRIMARY_PAD
    if (measureDp(label.text, 15f) <= room) return PrimaryFit.ONE_LINE
    return if (label.verb != null && label.code != null) PrimaryFit.TWO_LINES else PrimaryFit.ELLIPSIS
}

/**
 * FR-19 — the season line, *Season 2 ▾ · {w} of {n} watched*, then two round buttons at its right end. **When the line does not fit, the
 * count gives way**; the control and both buttons stay. [trailingDp] is the buttons' width with their gap (44 + 8 + 44, or 44 alone).
 */
internal fun seasonLineShowsCount(lineDp: Float, pillDp: Float, countDp: Float, trailingDp: Float): Boolean =
    pillDp + COUNT_GAP + countDp + MIN_SPACER + trailingDp <= lineDp

private const val COUNT_GAP = 12f
private const val MIN_SPACER = 12f

/** FR-19 — the five words of the film's Download button; the glyph is the state, this is what it speaks and what the status line reads. */
internal enum class PhoneDownloadWord(val key: String) {
    DOWNLOAD("download.action"), QUEUED("download.queued"), DOWNLOADED("download.downloaded"), RETRY("download.retry"),
}

/** The word a state speaks; the percent is [phoneDownloadSpoken]'s. */
internal fun ControlState.phoneWord(): PhoneDownloadWord? = when (this) {
    ControlState.DOWNLOAD -> PhoneDownloadWord.DOWNLOAD
    ControlState.QUEUED -> PhoneDownloadWord.QUEUED
    ControlState.DOWNLOADED -> PhoneDownloadWord.DOWNLOADED
    ControlState.RETRY -> PhoneDownloadWord.RETRY
    ControlState.PERCENT -> null
}

/** FR-19 — what a screen reader says for the Download button in [phase]: the word, or the percent while it runs (*42 %*). */
internal fun phoneDownloadSpoken(phase: DownloadPhase, word: (PhoneDownloadWord) -> String): String {
    val state = phase.controlState()
    return state.phoneWord()?.let(word) ?: "${phase.percent()} %"
}

/**
 * FR-19 — what goes on the line under the primary line, after the minutes: while downloading the percent (the button shows only the ring);
 * otherwise today's wait or failure text. [text] resolves a key. Null when nothing needs saying.
 */
internal fun phoneDownloadStatus(phase: DownloadPhase, wait: String?, text: (String) -> String): String? = when (phase) {
    is DownloadPhase.Running -> "${phase.percent()} %"
    is DownloadPhase.Paused -> "${phase.percent()} % · ${text("download.paused")}"
    DownloadPhase.WaitingServer -> wait
    else -> phase.statusKeyOrNull()?.let(text)
}

private fun DownloadPhase.statusKeyOrNull(): String? = when (this) {
    DownloadPhase.WaitingWifi -> "download.waiting_wifi"
    DownloadPhase.WaitingNetwork -> "download.waiting_network"
    is DownloadPhase.Failed -> "download.failed"
    else -> null
}

/**
 * FR-18 item 3 — More's sheet, in order: *Trailer* when the title has one; on a film *Mark Watched* / *Mark Unwatched*; then the Continue
 * Watching item when there is one. Empty means there is no *More* at all.
 */
internal enum class PhoneMoreKind { TRAILER, MARK, CONTINUE }

internal fun phoneMoreKinds(hasTrailer: Boolean, film: Boolean, hasContinueItem: Boolean): List<PhoneMoreKind> = buildList {
    if (hasTrailer) add(PhoneMoreKind.TRAILER)
    if (film) add(PhoneMoreKind.MARK)
    if (hasContinueItem) add(PhoneMoreKind.CONTINUE)
}

/** FR-18 item 4 — the open tab's content is at least a screen tall under the stuck row, so a short tab does not move the page. */
internal fun phoneTabBodyMinDp(viewportDp: Float, barDp: Float): Float = (viewportDp - barDp - PhoneLine.TAB_ROW).coerceAtLeast(0f)

/** FR-18 item 4 — how far the tab row is moved down so that it rests under the top bar once the page has scrolled past it. */
internal fun stickyOffsetPx(scrollPx: Float, rowTopPx: Float, barPx: Float): Float = (scrollPx - rowTopPx + barPx).coerceAtLeast(0f)
