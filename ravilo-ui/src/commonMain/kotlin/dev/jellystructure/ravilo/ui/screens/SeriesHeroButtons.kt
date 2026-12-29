package dev.jellystructure.ravilo.ui.screens

/** DEB-10861 (FR-28), DEB-11497 (FR-30) — one button of the series hero's row on the TV and the computer, in the order [seriesHeroButtons] lays them. */
internal enum class SeriesHeroButton { PRIMARY, ANOTHER, SHUFFLE, TRAILER, MORE }

/** [buttons] are drawn left to right; [trailerInMore] says *Trailer* is the first row of *More* instead of a button (never, since FR-30). */
internal data class SeriesHeroRow(val buttons: List<SeriesHeroButton>, val trailerInMore: Boolean)

/** The most buttons the row holds inside the gutter (FR-28: six end at 1852 px, past it). */
internal const val SERIES_HERO_MAX_BUTTONS = 5

/**
 * DEB-10861 (FR-28), DEB-11497 (FR-30) — the series hero's row on every layout but the phone: the primary button · *Another one* (a *Surprise me*
 * page) · *Shuffle* · *Trailer* · *More*. *My List* is not a button: it is *More*'s first row, so *More* is on every page. At most five, so
 * FR-28's *Trailer moves into More* can no longer fire; the cap stays as the function's own guard. [hasPrimary] is false on a series with
 * nothing to play (*More* is then the first stop).
 */
internal fun seriesHeroButtons(
    hasPrimary: Boolean,
    another: Boolean,
    shuffle: Boolean,
    trailer: Boolean,
): SeriesHeroRow {
    val fixed = listOfNotNull(
        SeriesHeroButton.PRIMARY.takeIf { hasPrimary },
        SeriesHeroButton.ANOTHER.takeIf { another },
        SeriesHeroButton.SHUFFLE.takeIf { shuffle },
    )
    val trailerInMore = trailer && fixed.size + 2 > SERIES_HERO_MAX_BUTTONS
    return SeriesHeroRow(
        buttons = fixed + listOfNotNull(SeriesHeroButton.TRAILER.takeIf { trailer && !trailerInMore }, SeriesHeroButton.MORE),
        trailerInMore = trailerInMore,
    )
}
