package dev.jellystructure.server.routes

import dev.jellystructure.media.ArtworkAdminWrites
import dev.jellystructure.media.ArtworkDownloader
import dev.jellystructure.media.ArtworkSnapshots
import dev.jellystructure.media.ArtworkTargets
import dev.jellystructure.media.ArtworkWrite
import dev.jellystructure.media.MediaHistory
import dev.jellystructure.media.MediaStore
import dev.jellystructure.media.RecipeToKeep
import dev.jellystructure.media.SniffedImage
import dev.jellystructure.media.SnapshotDto
import dev.jellystructure.media.SnapshotRefused
import dev.jellystructure.media.StoredRecipe
import dev.jellystructure.media.sniffImageSignature
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.PartData
import io.ktor.http.content.forEachPart
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytes
import io.ktor.server.request.receiveMultipart
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import io.ktor.utils.io.readRemaining
import kotlinx.io.readByteArray
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** What *Edit* reopens the studio with (FR-14.2): the studio's own recipe JSON, and its source picture as a fresh token when the file is still kept. */
@Serializable
private data class RecipeAnswer(val target: String, val recipe: JsonElement, val source: SnapshotDto? = null, val savedAt: Long = 0L)

private val studioJson = Json { ignoreUnknownKeys = true }

/** The studio's own picture is a JPEG, or a PNG for a logo; a recipe is the studio's own JSON, a small object. */
private const val MAX_RECIPE_BYTES = 256_000
private const val MAX_FILE_BYTES = 30_000_000

/** A target as a route carries it: `season:2` or, for a path that dislikes the colon, `season-2`. */
private fun routeTarget(raw: String?): String? = raw?.let { ArtworkTargets.parse(it.replaceFirst("season-", "season:")) }

/**
 * DEB-10842 (studio FR-5, FR-14; home-video spec A-1, A-2) — the artwork studio's save, recipe and *Previous* routes. Admin session only: they
 * sit under `/api/media`, which the auth plugin gates to the admin cookie, never under `/api/tv/`. Nothing here is on the Ravilo wire.
 *
 * The save is [ArtworkAdminWrites.write], the same code `POST …/artwork/upload` runs, so a studio save and an upload cannot differ in the
 * file, the `.manual` marker, `lockedArtwork`, the library-root refusal or the Jellyfin refresh.
 */
fun Route.artworkStudioRoutes(store: MediaStore, artwork: ArtworkDownloader, writes: ArtworkAdminWrites, snapshots: ArtworkSnapshots, mediaHistory: MediaHistory) {
    route("/media/{id}/artwork") {
        // POST …/artwork/studio — multipart: target, file, recipe (FR-5.1).
        post("/studio") {
            val item = store.resolve(call.parameters["id"] ?: return@post call.respond(HttpStatusCode.BadRequest))
                ?: return@post call.respond(HttpStatusCode.NotFound)
            var targetText = ""
            var recipeText: String? = null
            var bytes: ByteArray? = null
            call.receiveMultipart().forEachPart { part ->
                when (part) {
                    is PartData.FormItem -> when (part.name) { "target" -> targetText = part.value; "recipe" -> recipeText = part.value }
                    is PartData.FileItem -> if (part.name == "file") bytes = part.provider().readRemaining().readByteArray()
                    else -> {}
                }
                part.dispose()
            }
            val target = ArtworkTargets.parse(targetText)
                ?: return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "target must be poster, backdrop, clearlogo or season:<n>"))
            val file = bytes?.takeIf { it.isNotEmpty() }
                ?: return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "no file data received"))
            if (file.size > MAX_FILE_BYTES) return@post call.respond(HttpStatusCode.PayloadTooLarge, mapOf("error" to "That picture is larger than ${MAX_FILE_BYTES / 1_000_000} MB."))
            // FR-5.1: the browser renders a JPEG, or a PNG for a logo; anything else is not what the studio made.
            val want = if (target == "clearlogo") SniffedImage.PNG else SniffedImage.JPEG
            if (sniffImageSignature(file) != want) {
                return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "A $target must be a ${want.name} picture."))
            }
            val recipe = recipeText?.takeIf { it.isNotBlank() }
            val parsed: JsonObject? = recipe?.let {
                if (it.length > MAX_RECIPE_BYTES) return@post call.respond(HttpStatusCode.PayloadTooLarge, mapOf("error" to "The recipe is too large."))
                runCatching { studioJson.parseToJsonElement(it).jsonObject }.getOrNull()
                    ?: return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "The recipe is not a JSON object."))
            }

            // The recipe's source picture is copied from its token before the save drops the session's tokens (FR-14.1, FR-5.3).
            val token = parsed?.get("source")?.let { runCatching { it.jsonObject["token"]?.jsonPrimitive?.contentOrNull }.getOrNull() }
            val described = token?.let { snapshots.describe(item.id, it) }
            val sourceBytes = token?.let { snapshots.read(item.id, it) }
            val keep = recipe?.let { RecipeToKeep(StoredRecipe(it, described?.source, described?.at, described?.episode), sourceBytes) }

            when (val result = writes.write(item, target, file, keep)) {
                is ArtworkWrite.Refused -> call.respond(HttpStatusCode.fromValue(result.status), mapOf("error" to result.message))
                is ArtworkWrite.Written -> {
                    snapshots.discard(item.id)   // FR-2.7: the studio's frames go when it saves
                    mediaHistory.record(item.id, "artwork_made", madeDetail(target, described))   // FR-5.4
                    call.respond(artwork.check(result.item))
                }
            }
        }

        // GET …/artwork/recipes — the targets that have a recipe, for the tab's *Edit* (FR-14.2).
        get("/recipes") {
            val item = store.resolve(call.parameters["id"] ?: return@get call.respond(HttpStatusCode.BadRequest))
                ?: return@get call.respond(HttpStatusCode.NotFound)
            call.respond(writes.vault?.recipeTargets(item.id).orEmpty())
        }

        // GET …/artwork/recipe/{target} — the recipe, with its source picture as a new token (FR-14.2).
        get("/recipe/{target}") {
            val item = store.resolve(call.parameters["id"] ?: return@get call.respond(HttpStatusCode.BadRequest))
                ?: return@get call.respond(HttpStatusCode.NotFound)
            val target = routeTarget(call.parameters["target"]) ?: return@get call.respond(HttpStatusCode.BadRequest)
            val stored = writes.vault?.readRecipe(item.id, target) ?: return@get call.respond(HttpStatusCode.NotFound, mapOf("error" to "There is no recipe for this picture."))
            val recipe = runCatching { studioJson.parseToJsonElement(stored.recipe) }.getOrNull() ?: return@get call.respond(HttpStatusCode.NotFound)
            val source = writes.vault.recipeSource(item.id, target)?.let {
                try { snapshots.ingest(item, it, stored.source ?: "snapshot", stored.at, stored.episode) } catch (_: SnapshotRefused) { null }
            }
            call.response.header(HttpHeaders.CacheControl, "no-store")
            call.respond(RecipeAnswer(target, recipe, source, stored.savedAt))
        }

        // GET …/artwork/history — every target's previous files (FR-14.3).
        get("/history") {
            val item = store.resolve(call.parameters["id"] ?: return@get call.respond(HttpStatusCode.BadRequest))
                ?: return@get call.respond(HttpStatusCode.NotFound)
            call.respond(writes.vault?.listAll(item.id).orEmpty())
        }

        get("/history/{target}") {
            val item = store.resolve(call.parameters["id"] ?: return@get call.respond(HttpStatusCode.BadRequest))
                ?: return@get call.respond(HttpStatusCode.NotFound)
            val target = routeTarget(call.parameters["target"]) ?: return@get call.respond(HttpStatusCode.BadRequest)
            call.respond(writes.vault?.list(item.id, target).orEmpty())
        }

        get("/history/{target}/{entry}") {
            val item = store.resolve(call.parameters["id"] ?: return@get call.respond(HttpStatusCode.BadRequest))
                ?: return@get call.respond(HttpStatusCode.NotFound)
            val target = routeTarget(call.parameters["target"]) ?: return@get call.respond(HttpStatusCode.BadRequest)
            val (ext, bytes) = writes.vault?.picture(item.id, target, call.parameters["entry"].orEmpty()) ?: return@get call.respond(HttpStatusCode.NotFound)
            call.response.header(HttpHeaders.CacheControl, "no-store")
            call.respondBytes(bytes, if (ext == "png") ContentType.Image.PNG else ContentType.Image.JPEG)
        }

        // POST …/artwork/history/{target}/{entry}/restore — through the same write and lock; the current file goes into history first (FR-14.3).
        post("/history/{target}/{entry}/restore") {
            val item = store.resolve(call.parameters["id"] ?: return@post call.respond(HttpStatusCode.BadRequest))
                ?: return@post call.respond(HttpStatusCode.NotFound)
            val target = routeTarget(call.parameters["target"]) ?: return@post call.respond(HttpStatusCode.BadRequest)
            when (val result = writes.restore(item, target, call.parameters["entry"].orEmpty())) {
                is ArtworkWrite.Refused -> call.respond(HttpStatusCode.fromValue(result.status), mapOf("error" to result.message))
                is ArtworkWrite.Written -> {
                    mediaHistory.record(item.id, "artwork_restore", "target=$target")
                    call.respond(artwork.check(result.item))
                }
            }
        }
    }
}

/** FR-5.4 — the target and the source: the snapshot's moment and episode, or *current poster*, *current backdrop* or *upload*; FR-13.2's enlargement says so too. */
internal fun madeDetail(target: String, source: SnapshotDto?): String {
    val from = when (source?.source) {
        null -> "none"
        "snapshot" -> buildString {
            append("snapshot")
            source.at?.let { append(" at ${clock(it)}") }
            source.episode?.let { append(" of $it") }
        }
        "poster", "backdrop" -> "current ${source.source}"
        else -> source.source
    }
    val enlarged = source?.enlarged?.let { " (Enlarged ×${it.factor.toString().removeSuffix(".0")} from ${it.fromWidth} × ${it.fromHeight})" }.orEmpty()
    return "target=$target source=$from$enlarged"
}

private fun clock(sec: Int): String =
    if (sec >= 3600) "${sec / 3600}:${(sec / 60 % 60).toString().padStart(2, '0')}:${(sec % 60).toString().padStart(2, '0')}"
    else "${sec / 60}:${(sec % 60).toString().padStart(2, '0')}"
