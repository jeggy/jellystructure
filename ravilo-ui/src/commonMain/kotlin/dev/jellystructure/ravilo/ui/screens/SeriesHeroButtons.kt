package dev.jellystructure.ravilo.ui.screens

/** DEB-10861 (FR-28) — one button of the series hero's row on the TV and the computer, in the order [seriesHeroButtons] lays them. */
internal enum class SeriesHeroButton { PRIMARY, ANOTHER, SHUFFLE, MY_LIST, TRAILER, MORE }

/** [buttons] are drawn left to right; [trailerInMore] says *Trailer* is the first row of *More* instead of a button. */
internal data class SeriesHeroRow(val buttons: List<SeriesHeroButton>, val trailerInMore: Boolean)

/** The most buttons the row holds inside the gutter (FR-28: six end at 1852 px, past it). */
internal const val SERIES_HERO_MAX_BUTTONS = 5

/**
 * DEB-10861 (FR-28) — the series hero's row on every layout but the phone: the primary button · *Another one* (a *Surprise me* page) ·
 * *Shuffle* · *My List* · *Trailer* · *More*. Still at most five: when the row would hold six, *Trailer* moves into *More*, whose
 * first row it becomes; with five or fewer it stays a button. *More* is drawn when the playstate gives a *Continue Watching* item
 * ([hasContinueItem], FR-4) or *Trailer* is in it. [hasPrimary] is false on a series with nothing to play (*My List* is then the first stop).
 */
internal fun seriesHeroButtons(
    hasPrimary: Boolean,
    another: Boolean,
    shuffle: Boolean,
    trailer: Boolean,
    hasContinueItem: Boolean,
): SeriesHeroRow {
    val fixed = listOfNotNull(
        SeriesHeroButton.PRIMARY.takeIf { hasPrimary },
        SeriesHeroButton.ANOTHER.takeIf { another },
        SeriesHeroButton.SHUFFLE.takeIf { shuffle },
        SeriesHeroButton.MY_LIST,
    )
    val asButtons = fixed.size + (if (trailer) 1 else 0) + (if (hasContinueItem) 1 else 0)
    val trailerInMore = trailer && asButtons > SERIES_HERO_MAX_BUTTONS
    return SeriesHeroRow(
        buttons = fixed +
            listOfNotNull(
                SeriesHeroButton.TRAILER.takeIf { trailer && !trailerInMore },
                SeriesHeroButton.MORE.takeIf { hasContinueItem || trailerInMore },
            ),
        trailerInMore = trailerInMore,
    )
}
