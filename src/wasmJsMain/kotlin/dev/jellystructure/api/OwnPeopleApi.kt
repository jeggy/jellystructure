@file:OptIn(ExperimentalWasmJsInterop::class)

package dev.jellystructure.api

import dev.jellystructure.model.OwnPerson
import dev.jellystructure.model.OwnPersonEntry
import dev.jellystructure.model.OwnPersonName
import io.ktor.client.call.body
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlin.js.JsAny

/** DEB-11111 (DEB-11072 FR-11) — the admin's own-people calls. Every answer is the server's: the page draws what came back, never what it sent. */
object OwnPeopleApi {
    suspend fun list(): List<OwnPersonEntry>? = runCatching { httpClient.get("/api/own-people").body<List<OwnPersonEntry>>() }.getOrNull()

    suspend fun create(name: String): OwnPerson? = runCatching {
        httpClient.post("/api/own-people") { contentType(ContentType.Application.Json); setBody(OwnPersonName(name)) }.body<OwnPerson>()
    }.getOrNull()

    suspend fun rename(id: Int, name: String): OwnPerson? = runCatching {
        httpClient.patch("/api/own-people/$id") { contentType(ContentType.Application.Json); setBody(OwnPersonName(name)) }.body<OwnPerson>()
    }.getOrNull()

    suspend fun delete(id: Int): Boolean = runCatching { httpClient.delete("/api/own-people/$id").status.value in 200..299 }.getOrDefault(false)

    suspend fun removePhoto(id: Int): Boolean = runCatching { httpClient.delete("/api/own-people/$id/photo").status.value in 200..299 }.getOrDefault(false)
}

/** `PUT /api/own-people/{id}/photo` with the cropped JPEG [blob] as the body; [done] gets the HTTP status (0 when the request failed). */
internal fun putOwnPhoto(id: Int, blob: JsAny, done: (Int) -> Unit): Unit =
    js("""{ fetch('/api/own-people/' + id + '/photo', { method: 'PUT', body: blob, headers: { 'Content-Type': 'image/jpeg' }, credentials: 'same-origin' })
        .then(r => done(r.status)).catch(() => done(0)); }""")
