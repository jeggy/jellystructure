package dev.jellystructure.ravilo.ui.seams

import dev.jellystructure.shared.tv.CastLoadData

/**
 * DEB-5249 (R370 owner decision 1) — the receiver's status answers the relay's own LOAD: it names the relayed item (or, for a
 * radio station or a song queue, is that kind of session) and is loaded or failed. A status left from the cast before reads
 * `loaded` too; the relay must not leave on it, or the receiver loses its only sender while it is still enrolling the caster.
 */
fun relayLanded(status: CastRemoteStatus?, load: CastLoadData): Boolean {
    if (status == null || !(status.loaded || status.failed)) return false
    return when {
        load.radio != null -> status.radio
        load.tracks.isNotEmpty() -> status.music
        else -> status.itemId == load.itemId
    }
}
