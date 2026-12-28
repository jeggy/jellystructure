package dev.jellystructure.ravilo.ui.music

import dev.jellystructure.ravilo.ui.theme.LayoutFamily

/** DEB-11041 (FR-R322-11) — where the song's ⋯ sheet and the playlist picker are drawn: everywhere but a real TV, a wide browser window included. */
fun hostsMusicSheets(isTvPlatform: Boolean, family: LayoutFamily): Boolean = !isTvPlatform

/** The music sheets a Back can close, topmost first. */
enum class MusicSheet { NAME, PICKER, TRACK }

/**
 * DEB-11242 (FR-R322-11) — which sheet a browser Back closes before it leaves the page: the name sheet (opened from the
 * picker), then the picker, then the song's ⋯ sheet. Null when none is up, and Back leaves the page.
 */
fun musicSheetToCloseOnBack(nameUp: Boolean, pickerUp: Boolean, trackSheetUp: Boolean): MusicSheet? = when {
    nameUp -> MusicSheet.NAME
    pickerUp -> MusicSheet.PICKER
    trackSheetUp -> MusicSheet.TRACK
    else -> null
}
