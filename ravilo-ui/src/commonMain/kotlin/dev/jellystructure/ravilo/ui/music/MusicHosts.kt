package dev.jellystructure.ravilo.ui.music

import dev.jellystructure.ravilo.ui.theme.LayoutFamily

/** DEB-11041 (FR-R322-11) — where the song's ⋯ sheet and the playlist picker are drawn: everywhere but a real TV, a wide browser window included. */
fun hostsMusicSheets(isTvPlatform: Boolean, family: LayoutFamily): Boolean = !isTvPlatform
