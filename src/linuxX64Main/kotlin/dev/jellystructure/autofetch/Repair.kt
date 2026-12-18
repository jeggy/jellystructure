package dev.jellystructure.autofetch

/**
 * DEB-8877 (FR-17.8) — *Saved without asking only when nothing moves.* A repaired recipe may number the page's items differently from the one it replaces;
 * if it does to an episode already in the library, the file's name and the item's number part ways, so the admin decides (the review) and nothing is saved.
 */
object RepairNumbering {
    /**
     * The placed items of [placed] whose number the repaired recipe's [proof] changes: the item as the new listing names it (by id, else by link, else by an
     * unambiguous title) is numbered otherwise, or not at all. An item the new listing no longer shows is not moved by it; the engine's own checks keep a new
     * item off a number a placed file holds. Titles of the invented kind in tests, never a library's.
     */
    fun moved(placed: List<FetchItem>, proof: ProofResult): List<FetchItem> {
        val numbers = proof.numbered.associate { (item, se) -> item to se }
        val byId = proof.items.filter { itemKeyOf(it).isNotEmpty() }.groupBy { itemKeyOf(it) }
        val byLink = proof.items.filter { !it.link.isNullOrBlank() }.groupBy { it.link }
        val byTitle = proof.items.filter { !it.title.isNullOrBlank() }.groupBy { it.title!!.trim().lowercase() }
        return placed.filter { it.placedPath != null }.mapNotNull { row ->
            val had = row.approved ?: (if (row.season != null && row.episode != null) SeasonEpisode(row.season, row.episode) else null) ?: return@mapNotNull null
            val match = byId[row.itemId]?.singleOrNull() ?: byLink[row.link]?.singleOrNull()
                ?: row.title?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }?.let { byTitle[it]?.singleOrNull() }
                ?: return@mapNotNull null
            if (numbers[match] == had) null else row
        }
    }
}
