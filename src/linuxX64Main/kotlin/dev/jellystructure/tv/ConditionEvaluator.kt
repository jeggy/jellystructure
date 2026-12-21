package dev.jellystructure.tv

import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.MediaKind
import dev.jellystructure.model.TrackKind
import dev.jellystructure.model.franchiseId
import dev.jellystructure.model.meetsMinVotes
import dev.jellystructure.media.JellyfinCollectionsSnapshot
import dev.jellystructure.model.rating
import dev.jellystructure.resolver.CertificationResolver
import dev.jellystructure.shared.tv.Condition
import dev.jellystructure.shared.tv.ConditionGroup
import dev.jellystructure.shared.tv.MatchMode
import dev.jellystructure.shared.tv.QueryJoin
import dev.jellystructure.shared.tv.QueryNode
import dev.jellystructure.shared.tv.RowConfig
import dev.jellystructure.shared.tv.ageBounds
import dev.jellystructure.shared.tv.effectiveQuery
import dev.jellystructure.shared.tv.isLive
import dev.jellystructure.shared.tv.migrateFlatQuery
import dev.jellystructure.shared.tv.CardPlayState
import dev.jellystructure.shared.tv.ratingThreshold
import dev.jellystructure.shared.tv.ratingVoteCeiling
import dev.jellystructure.shared.tv.runtimeBounds
import dev.jellystructure.shared.tv.yearBounds

/**
 * Evaluates a Phase 140 workbench query tree against a [MediaItem] (recursive AND/OR blocks with
 * per-block NOT and nestable sub-blocks — see `:shared`'s `QueryTree.kt`). Facets mirror the
 * Phase-30 axes (studio/network/genre/tag) plus audio-track facets (audio_language incl. an
 * `untagged` value, audio_codec, track_title contains), the Ravilo-layout `hero_item` membership
 * facet, the Phase-106 `age_rating` facet (the region-cascade-resolved certification code), and
 * the R190 `cast_crew` facet (person tmdbId, drawn from item.cast + item.crew — no name matching,
 * the client always resolves a person to their tmdbId before building the condition).
 *
 * Phase R86 — WS-I Tier 1: [matches] precomputes a lowercased [ItemFacets] per item before
 * recursing the tree, so [evalOne] uses allocation-free [Set.contains] instead of re-lowercasing
 * the item's facet lists on every condition call. The precompute happens exactly once per item
 * regardless of how deep/wide the tree is.
 *
 * Phase 140 — one evaluator, no parallel code path: the legacy flat `(match, conditions)` overload
 * is a thin wrapper that migrates to a tree ([migrateFlatQuery]) and recurses the same way.
 */
object ConditionEvaluator {

    /** [heroIds] = item ids (jellyfinId and/or slug) currently in the viewer's hero carousel.
     *  [ageRatingCascade] = the admin-configured region cascade (Phase 106); age_rating conditions
     *  match against the resolved certification code for that cascade.
     *  [collections] = the Jellyfin collections a `jellyfin_collection` condition reads (DEB-7144, FR-2); the caller takes one snapshot per build. */
    fun matches(item: MediaItem, match: MatchMode, conditions: List<Condition>, heroIds: Set<String>, ageRatingCascade: List<String> = emptyList(), ageRatingMap: Map<String, Int> = emptyMap(), collections: JellyfinCollectionsSnapshot = JellyfinCollectionsSnapshot.EMPTY, playstate: Map<String, CardPlayState>? = null): Boolean {
        if (conditions.isEmpty()) return true
        return matches(item, migrateFlatQuery(match, conditions), heroIds, ageRatingCascade, ageRatingMap, collections, playstate)
    }

    /** Phase 140 — the tree-native entry point; the flat overload above is a thin wrapper over this. */
    fun matches(item: MediaItem, root: ConditionGroup, heroIds: Set<String>, ageRatingCascade: List<String> = emptyList(), ageRatingMap: Map<String, Int> = emptyMap(), collections: JellyfinCollectionsSnapshot = JellyfinCollectionsSnapshot.EMPTY, playstate: Map<String, CardPlayState>? = null): Boolean {
        val facets = ItemFacets.of(item, ageRatingCascade, ageRatingMap)
        return evalGroup(item, facets, root, heroIds, collections, playstate)
    }

    // Precomputed lowercased sets for one MediaItem. Built once per matches() call so every node
    // in the tree for a given item shares the same sets rather than re-lowercasing per condition.
    private class ItemFacets(
        val studio: Set<String>,
        val network: Set<String>,
        val genres: Set<String>,
        val tags: Set<String>,
        val audioLanguages: Set<String>,
        val audioCodecs: Set<String>,
        // DEB-8861 (FR-1, FR-2, FR-4) — every qualifying subtitle language across all episodes, in the FR-2 form; "untagged" for a blank tag.
        val subtitleLanguages: Set<String>,
        val ageRating: Set<String>,
        val castCrew: Set<String>,
        // DEB-2837 (FR-5) — the TMDB collection id of a film, as a one-element set; empty for a series.
        val franchise: Set<String>,
        // Phase 184 (FR-184-8) — a singleton set so the existing setMatch() helper works unchanged;
        // "automatic" is a synthetic value (never a real ISO-639-1 code) standing in for a null
        // metadataLanguage, so `is_any_of [automatic]` finds every title that was never hand-set and
        // `is_any_of [en, automatic]` finds "chosen English, or left automatic" in one condition —
        // covering the spec's "is any of / is none of plus a chosen/automatic distinction" with the
        // existing checklist-facet UI, no second control needed.
        val metadataLanguage: Set<String>,
        // DEB-6616 (FR-2) — the title's resolved age, the number every other age reader uses.
        val age: Int,
        // DEB-9688 (FR-4) — the title's themes, read only when a `keyword` condition asks.
        private val themesOf: () -> Set<String>,
    ) {
        val themes: Set<String> by lazy(themesOf)

        companion object {
            fun of(item: MediaItem, ageRatingCascade: List<String>, ageRatingMap: Map<String, Int>): ItemFacets {
                val audio = (if (item.kind == MediaKind.TV_SHOW) item.episodes.flatMap { it.tracks } else item.tracks).filter { it.kind == TrackKind.AUDIO }
                val resolvedCode = CertificationResolver.resolve(ageRatingCascade, item.certifications)?.code
                return ItemFacets(
                    // Phase 216 (FR-216-9) — the four taxonomy facets key through TaxonomyKey (trim,
                    // collapse whitespace, lowercase), the same resolver BrowseService.facets() counts
                    // with, so a value's count and its seeded grid cannot disagree over a spelling.
                    studio         = (listOfNotNull(item.studio) + item.secondaryStudios).mapTo(HashSet()) { TaxonomyKey.key(it) },
                    network        = setOfNotNull(item.network?.let { TaxonomyKey.key(it) }),
                    // Phase 271 (FR-271-4) — by genre identity (`#35`), so a filter saved as `Komedie`
                    // matches a comedy whose metadata came in English; a hand-added genre keeps its name key.
                    genres         = dev.jellystructure.media.GenreCatalog.keys(item),
                    tags           = item.tags.mapTo(HashSet()) { TaxonomyKey.key(it) },
                    audioLanguages = audio.mapTo(HashSet()) {
                        val tag = it.language?.trim()?.lowercase()
                        if (tag.isNullOrEmpty() || tag == "und") "untagged" else dev.jellystructure.subtitles.SubtitleLanguages.normalize(tag)
                    },
                    audioCodecs    = audio.mapTo(HashSet()) { it.codec.lowercase() },
                    subtitleLanguages = dev.jellystructure.subtitles.SubtitleLanguages.valuesOf(item),
                    ageRating      = setOfNotNull(resolvedCode?.lowercase()),
                    castCrew       = (item.cast + item.crew).mapTo(HashSet()) { it.tmdbId.toString() },
                    franchise      = setOfNotNull(item.franchiseId()),
                    metadataLanguage = setOf(item.metadataLanguage?.lowercase() ?: "automatic"),
                    age            = CertificationResolver.resolveAge(ageRatingCascade, ageRatingMap, item.certifications, item.ageSetHere).age,
                    themesOf       = { ThemeIndex.of(item) },
                )
            }
        }
    }

    /** Recursive group eval: filters to *live* children first (a not-yet-filled-in condition or an
     *  empty sub-block is skipped, never contributes `false` to an AND block — this deliberately
     *  replaces the old flat evaluator's quirk where an empty-values `is_any_of` condition evaluated
     *  to `false`; see [Condition]/`isLive`'s docs in QueryTree.kt). No live children = neutral
     *  (matches everything), regardless of [ConditionGroup.not] — an exclusion over nothing excludes
     *  nothing (deliberately diverges from the design mockup's literal `matchNode`). */
    private fun evalGroup(item: MediaItem, facets: ItemFacets, g: ConditionGroup, heroIds: Set<String>, collections: JellyfinCollectionsSnapshot, playstate: Map<String, CardPlayState>?): Boolean {
        val live = g.children.filter { it.isLive() }
        if (live.isEmpty()) return true
        val hit = if (g.join == QueryJoin.OR) live.any { evalNode(item, facets, it, heroIds, collections, playstate) }
                  else live.all { evalNode(item, facets, it, heroIds, collections, playstate) }
        return if (g.not) !hit else hit
    }

    private fun evalNode(item: MediaItem, facets: ItemFacets, n: QueryNode, heroIds: Set<String>, collections: JellyfinCollectionsSnapshot, playstate: Map<String, CardPlayState>?): Boolean = when (n) {
        is Condition -> evalOne(item, facets, n, heroIds, collections, playstate)
        is ConditionGroup -> evalGroup(item, facets, n, heroIds, collections, playstate)
    }

    private fun evalOne(item: MediaItem, facets: ItemFacets, c: Condition, heroIds: Set<String>, collections: JellyfinCollectionsSnapshot, playstate: Map<String, CardPlayState>?): Boolean {
        val vals = c.values.map { it.lowercase() }
        // Phase 216 (FR-216-9) — taxonomy conditions compare under the same key their facet sets were
        // built with (see ItemFacets.of); every other facet keeps plain lowercasing.
        val taxoVals = c.values.map { TaxonomyKey.key(it) }
        return when (c.facet) {
            "studio"         -> setMatch(facets.studio, taxoVals, c.op)
            "network"        -> setMatch(facets.network, taxoVals, c.op)
            "genre"          -> setMatch(facets.genres, c.values.map { dev.jellystructure.media.GenreCatalog.keyOf(it, item.kind) }, c.op)
            "tag"            -> setMatch(facets.tags, taxoVals, c.op)
            "audio_language" -> setMatch(facets.audioLanguages, vals.map { if (it == "untagged") it else dev.jellystructure.subtitles.SubtitleLanguages.normalize(it) }, c.op)
            "audio_codec"    -> setMatch(facets.audioCodecs, vals, c.op)
            // DEB-8861 (FR-2, FR-4) — compared by the normalised code, so a condition saved as `dan` matches a `da` track.
            "subtitle_language" -> setMatch(facets.subtitleLanguages, c.values.map { dev.jellystructure.subtitles.SubtitleLanguages.normalize(it) }, c.op)
            "age_rating"     -> setMatch(facets.ageRating, vals, c.op)
            "cast_crew"      -> setMatch(facets.castCrew, vals, c.op)
            "franchise"      -> setMatch(facets.franchise, vals, c.op)
            "metadata_language" -> setMatch(facets.metadataLanguage, vals, c.op)
            // DEB-9688 (FR-4) — TMDB keyword names plus ai_theme themes, lower-cased and trimmed.
            "keyword"        -> setMatch(facets.themes, c.values.map { it.trim().lowercase() }, c.op)
            // DEB-9688 (FR-6) — a film, and a series with no status, matches neither value.
            "series_status"  -> setMatch(setOfNotNull(item.sonarrStatus?.takeIf { item.kind == MediaKind.TV_SHOW }?.trim()?.lowercase()), vals.map { it.trim() }, c.op)
            // DEB-9684 (FR-7) — the requesting viewer's own state, from their PlaystateCache map; no viewer (null) = true.
            "played"         -> playstate?.let { setMatch(setOf(PlayedRule.statusOf(item, it)), vals, c.op) } ?: true
            // DEB-9688 (FR-3) — inclusive minutes; no runtime, a runtime of 0 and every series match nothing.
            "runtime" -> {
                val (from, to) = c.runtimeBounds()
                val m = item.runtime
                item.kind != MediaKind.TV_SHOW && m != null && m > 0 && (from == null || m >= from) && (to == null || m <= to)
            }
            // DEB-6223 (FR-1, FR-2) — exact match on the Jellyfin id or the row id; an id not in the library matches nothing.
            "media_item" -> {
                val any = c.values.any { it == item.jellyfinId || it == item.id }
                if (c.op == "is_none_of") !any else any
            }
            // DEB-7144 (FR-1, FR-4) — a mapped member of at least one listed Jellyfin collection, compared by jfKey. An id that is
            // no longer a collection has no members: is_any_of matches nothing, is_none_of every title.
            "jellyfin_collection" -> {
                val any = collections.isMemberOfAny(item.id, c.values.mapTo(HashSet()) { JellyfinCollectionsSnapshot.jfKey(it) })
                if (c.op == "is_none_of") !any else any
            }
            // DEB-2837 (FR-2) — an inclusive year range; a title with no year matches no range.
            "year" -> {
                val (from, to) = c.yearBounds()
                val y = item.year
                y != null && (from == null || y >= from) && (to == null || y <= to)
            }
            // DEB-6616 (FR-1, FR-2) — an inclusive age range over the resolved age; an unrated title counts as 18.
            "age" -> {
                val (from, to) = c.ageBounds()
                (from == null || facets.age >= from) && (to == null || facets.age <= to)
            }
            // DEB-2837 (FR-3) — at least r, from a source with at least m votes (FR-1's rule).
            "rating" -> {
                val (min, votes) = c.ratingThreshold() ?: return false
                // DEB-9688 (FR-5) — an optional third value caps the votes; blank or absent = no ceiling.
                val ceiling = c.ratingVoteCeiling()
                item.meetsMinVotes(votes) && (ceiling == null || (item.rating()?.second ?: return false) <= ceiling) && (item.rating()?.first ?: return false) >= min
            }
            "track_title" -> {
                val needle = vals.firstOrNull() ?: return c.op == "not_contains"
                val has = item.tracks.any { it.title?.lowercase()?.contains(needle) == true }
                if (c.op == "not_contains") !has else has
            }
            "hero_item" -> {
                val featured = (item.jellyfinId != null && heroIds.contains(item.jellyfinId)) || heroIds.contains(item.id)
                val wantFeatured = vals.contains("featured")
                val wantNot = vals.contains("not_featured")
                when {
                    wantFeatured && !wantNot -> featured
                    wantNot && !wantFeatured -> !featured
                    else -> true
                }
            }
            // R87: membership in any of the referenced content rows — evaluated by the same per-title
            // matcher (recursively), so "is_none_of <a channel's rows>" yields the row-coverage gap.
            "content_row" -> {
                if (c.rows.isEmpty()) return c.op == "is_none_of"
                val hit = c.rows.any { row -> rowMatches(item, facets, row, heroIds, collections, playstate) }
                if (c.op == "is_none_of") !hit else hit
            }
            else -> true
        }
    }

    /** The [MediaKind] a stored Include string ("MOVIE" / "SERIES" / "MUSIC_VIDEO") names; null for
     *  null and for any other string (DEB-2847, FR-172-1 — an unknown value reads as All). */
    fun kindOf(mediaKind: String?): MediaKind? = when (mediaKind) {
        "MOVIE" -> MediaKind.MOVIE
        "SERIES" -> MediaKind.TV_SHOW
        "MUSIC_VIDEO" -> MediaKind.MUSIC_VIDEO
        else -> null
    }

    /** DEB-2847 (FR-172-2) — the one Include check a row and a collection share: does [item] belong to
     *  the kind [mediaKind] names? A null or unknown [mediaKind] admits every item. It only excludes. */
    fun kindAdmits(item: MediaItem, mediaKind: String?): Boolean = kindOf(mediaKind).let { it == null || item.kind == it || (it == MediaKind.MOVIE && item.kind == MediaKind.HOME_VIDEO) }   // DEB-9243 (FR-3): a home video is a film

    /** R87: does [item] fall inside one content row's filter — its include (mediaKind) + its own
     *  query tree, reusing the precomputed [facets] for this item. [RowConfig.effectiveQuery] migrates
     *  the row's legacy `match`/`conditions` on the fly if it hasn't been migrated yet, so an embedded
     *  row from an old saved filter still evaluates correctly. */
    private fun rowMatches(item: MediaItem, facets: ItemFacets, row: RowConfig, heroIds: Set<String>, collections: JellyfinCollectionsSnapshot, playstate: Map<String, CardPlayState>?): Boolean {
        if (!kindAdmits(item, row.mediaKind)) return false
        return evalGroup(item, facets, row.effectiveQuery(), heroIds, collections, playstate)
    }

    /** is_any_of / is_none_of over a pre-lowercased set; allocation-free Set.contains lookup. Note:
     *  the `vals.isEmpty()` branch below is now unreachable via the tree path (a condition with no
     *  values is filtered out by [evalGroup]'s live-children check before evalOne ever runs) — kept
     *  only as a defensive fallback for any future direct caller. */
    private fun setMatch(have: Set<String>, vals: List<String>, op: String): Boolean {
        if (vals.isEmpty()) return op == "is_none_of"
        val any = vals.any { v -> have.contains(v) }
        return if (op == "is_none_of") !any else any
    }
}
