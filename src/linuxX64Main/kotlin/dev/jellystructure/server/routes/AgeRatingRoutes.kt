package dev.jellystructure.server.routes

import dev.jellystructure.auth.SessionKey
import dev.jellystructure.config.AppConfig
import dev.jellystructure.media.MediaHistory
import dev.jellystructure.media.MediaStore
import dev.jellystructure.model.AgeRatingAnswer
import dev.jellystructure.model.AgeRatingBulkAnswer
import dev.jellystructure.model.AgeSetHere
import dev.jellystructure.model.AgeSetHereAnswer
import dev.jellystructure.model.AgeSetKind
import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.AgeTitleRow
import dev.jellystructure.model.MediaKind
import dev.jellystructure.model.NoRatingRow
import dev.jellystructure.model.SetHereRow
import dev.jellystructure.resolver.AgeSource
import dev.jellystructure.resolver.CertificationResolver
import io.ktor.http.HttpStatusCode
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** DEB-6462 (FR-1) — `PUT /api/media/{id}/age-rating`'s body. The kind is never sent: the server decides it. */
@Serializable
private data class AgeRatingRequest(val age: Int)

/** DEB-6462 (FR-9) — `POST /api/media/age-rating-bulk`'s body: one age onto every listed title. */
@Serializable
private data class AgeRatingBulkRequest(val ids: List<String>, val age: Int)

internal fun AgeSetKind.wire(): String = when (this) {
    AgeSetKind.UNTIL_TMDB -> "until_tmdb"
    AgeSetKind.REPLACES_TMDB -> "replaces_tmdb"
}

internal fun ageRatingAnswerOf(item: MediaItem, cfg: AppConfig): AgeRatingAnswer {
    val cascade = cfg.metadata.ageRatingCascade
    val map = cfg.metadata.ageRatingMap
    val resolved = CertificationResolver.resolveAge(cascade, map, item.certifications, item.ageSetHere)
    val tmdb = CertificationResolver.resolve(cascade, item.certifications)
    return AgeRatingAnswer(
        age = resolved.age,
        source = resolved.source.wire,
        tmdbTookOver = resolved.tookOver,
        tmdbRegion = tmdb?.region,
        tmdbCode = tmdb?.code,
        tmdbAge = resolved.tmdbAge,
        setHere = item.ageSetHere?.let { AgeSetHereAnswer(it.age, it.kind.wire(), it.setBy, it.setAt) },
    )
}

private val answerJson = Json { encodeDefaults = true }

/** `GET /api/media/{id}`'s body with `age_rating` beside the item's own fields. Only gained fields (FR-6). */
internal fun withAgeRating(base: JsonElement, item: MediaItem, cfg: AppConfig): JsonElement {
    if (base !is JsonObject || item.kind == MediaKind.MUSIC_VIDEO || item.kind == MediaKind.HOME_VIDEO || dev.jellystructure.media.LibraryMatching.keptOut(item, cfg)) return base   // DEB-9433 (FR-3)
    return JsonObject(base + ("age_rating" to answerJson.encodeToJsonElement(AgeRatingAnswer.serializer(), ageRatingAnswerOf(item, cfg))))
}

/** FR-1 — [item] with [age] stored on it, its kind decided from the title's state right now. */
internal fun MediaItem.withAgeSetHere(age: Int, cfg: AppConfig, by: String?, nowSec: Long): MediaItem =
    copy(ageSetHere = AgeSetHere(
        age = age,
        kind = CertificationResolver.kindFor(cfg.metadata.ageRatingCascade, cfg.metadata.ageRatingMap, certifications),
        setBy = by,
        setAt = nowSec,
    ))

private fun adminNameOf(call: io.ktor.server.application.ApplicationCall): String? =
    call.attributes.getOrNull(SessionKey)?.jellyfinUsername

private fun nowSeconds(): Long = kotlin.time.Clock.System.now().epochSeconds

private fun validAge(age: Int) = age in 0..18

private fun settable(item: MediaItem) = item.kind == MediaKind.MOVIE || item.kind == MediaKind.TV_SHOW

/**
 * DEB-6462 (FR-1, FR-5) — `PUT` / `DELETE /api/media/{id}/age-rating`. Registered inside `/api/media/{id}`. A save stores the
 * age with the kind the server decides now; a clear removes it at once. Both write with the carry-forward guard off (this
 * is the route that changes the field), touch no file and make no Jellyfin call (FR-7), then [onChanged] tells every
 * connected device to re-pull Home (FR-3). The answer is the card's [AgeRatingAnswer].
 */
internal fun Route.ageRatingItemRoutes(store: MediaStore, mediaHistory: MediaHistory, configStore: dev.jellystructure.config.ConfigStore, onChanged: () -> Unit) {
    put("/age-rating") {
        val id = call.parameters["id"] ?: return@put call.respond(HttpStatusCode.BadRequest)
        val item = store.resolve(id) ?: return@put call.respond(HttpStatusCode.NotFound)
        if (!settable(item)) return@put call.respond(HttpStatusCode.BadRequest, mapOf("error" to "only a movie or a series has an age rating"))
        val req = runCatching { call.receive<AgeRatingRequest>() }.getOrElse {
            return@put call.respond(HttpStatusCode.BadRequest, mapOf("error" to "invalid request"))
        }
        if (!validAge(req.age)) return@put call.respond(HttpStatusCode.BadRequest, mapOf("error" to "an age is 0 to 18"))
        val cfg = configStore.current
        val before = ageRatingAnswerOf(item, cfg)
        val saved = item.withAgeSetHere(req.age, cfg, adminNameOf(call), nowSeconds())
        store.updateOne(saved, respectAgeSetHere = false)
        mediaHistory.record(
            item.id, "age_rating_set",
            "age ${req.age} (${saved.ageSetHere!!.kind.wire()}); was ${before.age} from ${before.source}",
        )
        onChanged()
        call.respond(ageRatingAnswerOf(saved, cfg))
    }
    delete("/age-rating") {
        val id = call.parameters["id"] ?: return@delete call.respond(HttpStatusCode.BadRequest)
        val item = store.resolve(id) ?: return@delete call.respond(HttpStatusCode.NotFound)
        val cfg = configStore.current
        if (item.ageSetHere != null) {
            val before = ageRatingAnswerOf(item, cfg)
            val cleared = item.copy(ageSetHere = null)
            store.updateOne(cleared, respectAgeSetHere = false)
            mediaHistory.record(item.id, "age_rating_cleared", "cleared age ${item.ageSetHere.age} (${item.ageSetHere.kind.wire()}); was ${before.age} from ${before.source}")
            onChanged()
            return@delete call.respond(ageRatingAnswerOf(cleared, cfg))
        }
        call.respond(ageRatingAnswerOf(item, cfg))
    }
}

/**
 * DEB-6462 (FR-9) — `POST /api/media/age-rating-bulk`: one age onto every listed title in one request. Each title's kind is
 * decided separately (FR-1). One `home_changed` at the end, not one per title.
 */
internal fun Route.ageRatingBulkRoute(store: MediaStore, mediaHistory: MediaHistory, configStore: dev.jellystructure.config.ConfigStore, onChanged: () -> Unit) {
    post("/age-rating-bulk") {
        val req = runCatching { call.receive<AgeRatingBulkRequest>() }.getOrElse {
            return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "invalid request"))
        }
        if (!validAge(req.age)) return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "an age is 0 to 18"))
        if (req.ids.isEmpty()) return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "no titles"))
        val cfg = configStore.current
        val by = adminNameOf(call)
        val set = mutableListOf<String>()
        val skipped = mutableListOf<String>()
        for (id in req.ids.distinct()) {
            val item = store.resolve(id)?.takeIf { settable(it) }
            if (item == null) { skipped += id; continue }
            val before = ageRatingAnswerOf(item, cfg)
            val saved = item.withAgeSetHere(req.age, cfg, by, nowSeconds())
            store.updateOne(saved, respectAgeSetHere = false)
            mediaHistory.record(item.id, "age_rating_set", "age ${req.age} (${saved.ageSetHere!!.kind.wire()}, bulk); was ${before.age} from ${before.source}")
            set += id
        }
        if (set.isNotEmpty()) onChanged()
        call.respond(AgeRatingBulkAnswer(set, skipped))
    }
}

// ── FR-8: the two lists on Metadata → Age ratings ─────────────────────────────────────────────────────────────────

private fun MediaItem.titleRow() = AgeTitleRow(
    id = jellyfinId ?: id, title = title, year = year,
    kind = if (kind == MediaKind.TV_SHOW) "series" else "movie", posterPath = posterPath,
)

/** FR-8 — how many movies and series the library holds: the "n of N" the section states. */
internal fun ageRatableCount(items: List<MediaItem>): Int = items.count { settable(it) && !it.missingFromSource }

/** FR-8 — every movie and series with no TMDB rating because the cascade resolves nothing, and no age set here in use. */
internal fun noRatingRows(items: List<MediaItem>, cfg: AppConfig): List<NoRatingRow> {
    val cascade = cfg.metadata.ageRatingCascade
    return items.asSequence()
        .filter { settable(it) && !it.missingFromSource }
        .filter { CertificationResolver.resolve(cascade, it.certifications) == null }
        .filter { CertificationResolver.resolveAge(cascade, cfg.metadata.ageRatingMap, it.certifications, it.ageSetHere).source != AgeSource.SET_HERE }
        .map { item ->
            val outside = item.certifications.filterValues { v -> v.isNotBlank() }.entries.sortedBy { e -> e.key }.map { e -> "${e.key} ${e.value}" }
            NoRatingRow(item.titleRow(), if (outside.isEmpty()) "none" else "outside_cascade", outside)
        }
        .sortedBy { it.title.title.lowercase() }
        .toList()
}

/** FR-8 — every title holding an age set here: ones TMDB took over first, then newest first. */
internal fun setHereRows(items: List<MediaItem>, cfg: AppConfig): List<SetHereRow> =
    items.asSequence()
        .filter { it.ageSetHere != null && settable(it) }
        .map { item ->
            val set = item.ageSetHere!!
            val r = CertificationResolver.resolveAge(cfg.metadata.ageRatingCascade, cfg.metadata.ageRatingMap, item.certifications, set)
            SetHereRow(item.titleRow(), set.age, set.kind.wire(), set.setBy, set.setAt, r.tookOver, r.tmdbAge)
        }
        .sortedWith(compareByDescending<SetHereRow> { it.tookOver }.thenByDescending { it.setAt })
        .toList()
