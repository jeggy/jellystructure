package dev.jellystructure.server.routes

import dev.jellystructure.media.MediaStore
import dev.jellystructure.model.OwnPersonEntry
import dev.jellystructure.model.OwnPersonName
import dev.jellystructure.model.OwnPersonVideo
import dev.jellystructure.auth.DeviceData
import dev.jellystructure.server.respondCachedBytes
import dev.jellystructure.shared.tv.PersonProfile
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.patch
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import io.ktor.server.routing.route

/** The most an uploaded photo may be (FR-11): the admin sends a 512 px JPEG, a few tens of KB, so this is generous. */
internal const val OWN_PHOTO_MAX_BYTES = 5 * 1024 * 1024

/** A JPEG starts FF D8 FF. The admin crops and re-encodes in the browser, so this is the only shape the server stores. */
internal fun looksLikeJpeg(b: ByteArray): Boolean = b.size > 3 && b[0] == 0xFF.toByte() && b[1] == 0xD8.toByte() && b[2] == 0xFF.toByte()

/**
 * DEB-11111 (DEB-11072 FR-10, FR-11) — the admin's own-people editor: list, add, rename, delete, and a photo. Admin-authenticated like every
 * `/api` route that is not under `/api/tv/`. Credits are added and removed through the existing `PATCH /api/media/{id}/cast`.
 *
 * Nothing here is sent to Jellyfin, an NFO, TMDB or an AI.
 */
fun Route.ownPeopleRoutes(store: MediaStore) {
    val people = store.ownPeople
    route("/own-people") {
        get {
            val videos = store.allItems().filter { it.kind == dev.jellystructure.model.MediaKind.HOME_VIDEO }
            call.respond(people.all().map { p ->
                OwnPersonEntry(p.id, p.name, p.photo, videos.filter { v -> v.cast.any { it.tmdbId == p.id } || v.crew.any { it.tmdbId == p.id } }.map { OwnPersonVideo(it.id, it.title) })
            })
        }
        post {
            val body = runCatching { call.receive<OwnPersonName>() }.getOrNull() ?: return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "name required"))
            val made = people.create(body.name) ?: return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "name required"))
            store.noteOwnPeopleChanged()
            call.respond(HttpStatusCode.Created, made)
        }
        patch("/{id}") {
            val id = call.parameters["id"]?.toIntOrNull()?.takeIf { it < 0 } ?: return@patch call.respond(HttpStatusCode.BadRequest)
            val body = runCatching { call.receive<OwnPersonName>() }.getOrNull() ?: return@patch call.respond(HttpStatusCode.BadRequest, mapOf("error" to "name required"))
            if (people.get(id) == null) return@patch call.respond(HttpStatusCode.NotFound)
            if (!people.rename(id, body.name)) return@patch call.respond(HttpStatusCode.BadRequest, mapOf("error" to "name required"))
            store.renameOwnCredits(id, people.get(id)!!.name)
            store.noteOwnPeopleChanged()
            call.respond(people.get(id)!!)
        }
        delete("/{id}") {
            val id = call.parameters["id"]?.toIntOrNull()?.takeIf { it < 0 } ?: return@delete call.respond(HttpStatusCode.BadRequest)
            if (people.get(id) == null) return@delete call.respond(HttpStatusCode.NotFound)
            val removed = store.removeOwnCredits(id)
            people.delete(id)
            store.noteOwnPeopleChanged()
            call.respond(mapOf("removed_from" to removed))
        }
        put("/{id}/photo") {
            val id = call.parameters["id"]?.toIntOrNull()?.takeIf { it < 0 } ?: return@put call.respond(HttpStatusCode.BadRequest)
            if (people.get(id) == null) return@put call.respond(HttpStatusCode.NotFound)
            val bytes = runCatching { call.receive<ByteArray>() }.getOrNull() ?: return@put call.respond(HttpStatusCode.BadRequest)
            if (bytes.size > OWN_PHOTO_MAX_BYTES) return@put call.respond(HttpStatusCode.PayloadTooLarge, mapOf("error" to "photo is over 5 MB"))
            if (!looksLikeJpeg(bytes)) return@put call.respond(HttpStatusCode.UnsupportedMediaType, mapOf("error" to "photo must be a JPEG"))
            people.setPhoto(id, bytes)
            store.noteOwnPeopleChanged()
            call.respond(people.get(id)!!)
        }
        delete("/{id}/photo") {
            val id = call.parameters["id"]?.toIntOrNull()?.takeIf { it < 0 } ?: return@delete call.respond(HttpStatusCode.BadRequest)
            if (!people.removePhoto(id)) return@delete call.respond(HttpStatusCode.NotFound)
            store.noteOwnPeopleChanged()
            call.respond(people.get(id)!!)
        }
    }
}

/**
 * DEB-11111 (DEB-11072 FR-12) — an own person's photo at `/tv/image/own-person/<id>?exp=…&sig=…`. Unlike every other path under `/tv/image/` it is not
 * public by its id: the URL carries an expiry and an HMAC the server made when it put the URL in a response (and only for a viewer who can see a
 * crediting title), and a request without a valid, unexpired one gets 404. `private`, so no shared cache holds it for someone without a signature.
 */
fun Route.ownPersonImageRoute(store: MediaStore?) {
    get("/tv/image/own-person/{id}") {
        val id = call.parameters["id"]?.toIntOrNull()?.takeIf { it < 0 } ?: return@get call.respond(HttpStatusCode.NotFound)
        val people = store?.ownPeople ?: return@get call.respond(HttpStatusCode.NotFound)
        val q = call.request.queryParameters
        if (!people.verify(id, q["exp"]?.toLongOrNull(), q["sig"])) return@get call.respond(HttpStatusCode.NotFound)
        val bytes = people.photoBytes(id) ?: return@get call.respond(HttpStatusCode.NotFound)
        call.respondCachedBytes(bytes, ContentType.Image.JPEG, maxAgeSeconds = 3600, private = true)
    }
}

/**
 * DEB-11111 (DEB-11072 FR-12; the person page's A-1) — `GET /tv/browse/person/{id}/profile` for a negative id: the name and the signed photo, every other fact
 * null, answered from the server's own file and never from TMDB. 404 to a viewer who can see no home video that credits the person, so a hidden person's
 * name never reaches them.
 */
suspend fun respondOwnPersonProfile(call: ApplicationCall, store: MediaStore?, device: DeviceData, id: Int) {
    val own = store?.ownPeople?.get(id)?.takeIf { store.ownPersonVisibleTo(device, id) }
        ?: return call.respond(HttpStatusCode.NotFound, mapOf("error" to "no profile for this person"))
    call.respond(PersonProfile(id = own.id, name = own.name, imageUrl = store.ownPeople.signedPhotoUrl(own.id)))
}

/** DEB-11111 (DEB-11072 FR-11) — `GET /api/people/{id}/image` for a negative id: the admin's own copy of the photo, from the server's file; TMDB is never asked. */
suspend fun respondOwnPersonAdminImage(call: ApplicationCall, store: MediaStore, id: Int) {
    val bytes = store.ownPeople.photoBytes(id) ?: return call.respond(HttpStatusCode.NotFound)
    call.respondCachedBytes(bytes, ContentType.Image.JPEG, maxAgeSeconds = 0)   // a replaced photo shows at once; the ETag keeps it cheap
}
