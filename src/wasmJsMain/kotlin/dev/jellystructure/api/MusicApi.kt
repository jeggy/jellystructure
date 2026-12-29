package dev.jellystructure.api

import dev.jellystructure.model.MusicAlbum
import dev.jellystructure.model.MusicAlbumPageDto
import dev.jellystructure.model.MusicArtCandidate
import dev.jellystructure.model.MusicArtUseRequest
import dev.jellystructure.model.MusicArtist
import dev.jellystructure.model.MusicArtistArtworkDto
import dev.jellystructure.model.MusicArtistPageDto
import dev.jellystructure.model.MusicArtworkDto
import dev.jellystructure.model.MusicBiographyRequest
import dev.jellystructure.model.MusicBrowseDto
import dev.jellystructure.model.MusicBulkRequest
import dev.jellystructure.model.MusicBulkResult
import dev.jellystructure.model.MusicConvertPlan
import dev.jellystructure.model.MusicConvertRequest
import dev.jellystructure.model.MusicGenreRow
import dev.jellystructure.model.MusicNfoDto
import dev.jellystructure.model.MusicStreamDto
import dev.jellystructure.model.MusicCandidateDto
import dev.jellystructure.model.MusicGenresRequest
import dev.jellystructure.model.MusicLockRequest
import dev.jellystructure.model.MusicMatchRequest
import dev.jellystructure.model.MusicProvidersDto
import dev.jellystructure.model.MusicRefreshDto
import dev.jellystructure.model.MusicRefreshRequest
import dev.jellystructure.model.MusicProvidersUpdate
import dev.jellystructure.model.ProviderTestResult
import dev.jellystructure.model.MusicRecordingOption
import dev.jellystructure.model.MusicRecordingRequest
import dev.jellystructure.model.MusicReleaseOption
import dev.jellystructure.model.MusicSearchRequest
import dev.jellystructure.model.MusicSoundResult
import dev.jellystructure.model.MusicStatusDto
import dev.jellystructure.model.MusicTrack
import dev.jellystructure.model.MusicUseRequest
import dev.jellystructure.model.MusicVersionBulkPreview
import dev.jellystructure.model.MusicVersionBulkRequest
import dev.jellystructure.model.MusicVersionPanelDto
import dev.jellystructure.model.MusicVersionSetRequest
import dev.jellystructure.model.MusicVersionTypePatch
import dev.jellystructure.model.MusicVersionTypesDto
import io.ktor.client.call.body
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.http.isSuccess
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.encodeURLParameter
import io.ktor.http.isSuccess
import kotlinx.serialization.Serializable

/** Phases 275/276 — the admin's music calls (`/api/music/…`). Null / false = the call failed (the page says so). */
object MusicApi {
    suspend fun status(): MusicStatusDto? = runCatching { httpClient.get("/api/music/status").body<MusicStatusDto>() }.getOrNull()

    suspend fun matchNow(albumIds: List<String>? = null, scope: String = "missing"): Boolean = runCatching {
        httpClient.post("/api/music/match") { contentType(ContentType.Application.Json); setBody(MusicMatchRequest(albumIds, scope)) }.status.isSuccess()
    }.getOrDefault(false)

    suspend fun search(albumId: String, query: String?, url: String?): List<MusicCandidateDto>? = runCatching {
        val r = httpClient.post("/api/music/album/${albumId.encodeURLParameter()}/search") { contentType(ContentType.Application.Json); setBody(MusicSearchRequest(query, url)) }
        if (r.status.isSuccess()) r.body<List<MusicCandidateDto>>() else null
    }.getOrNull()

    suspend fun releases(albumId: String, rg: String): List<MusicReleaseOption>? = runCatching {
        val r = httpClient.get("/api/music/album/${albumId.encodeURLParameter()}/releases?rg=${rg.encodeURLParameter()}")
        if (r.status.isSuccess()) r.body<List<MusicReleaseOption>>() else null
    }.getOrNull()

    /** FR-276-A2 — *Refresh from MusicBrainz*: the candidate rescored and its pressings, or null when MusicBrainz did not answer (502). */
    suspend fun refresh(albumId: String, rg: String): MusicRefreshDto? = runCatching {
        val r = httpClient.post("/api/music/album/${albumId.encodeURLParameter()}/refresh") { contentType(ContentType.Application.Json); setBody(MusicRefreshRequest(rg)) }
        if (r.status.isSuccess()) r.body<MusicRefreshDto>() else null
    }.getOrNull()

    suspend fun identify(albumId: String): MusicSoundResult? = runCatching {
        httpClient.post("/api/music/album/${albumId.encodeURLParameter()}/identify").body<MusicSoundResult>()
    }.getOrNull()

    suspend fun use(albumId: String, releaseGroup: String, release: String?, lock: Boolean): MusicAlbum? = runCatching {
        val r = httpClient.post("/api/music/album/${albumId.encodeURLParameter()}/use") { contentType(ContentType.Application.Json); setBody(MusicUseRequest(releaseGroup, release, lock)) }
        if (r.status.isSuccess()) r.body<MusicAlbum>() else null
    }.getOrNull()

    suspend fun lock(albumId: String, locked: Boolean): MusicAlbum? = runCatching {
        httpClient.post("/api/music/album/${albumId.encodeURLParameter()}/lock") { contentType(ContentType.Application.Json); setBody(MusicLockRequest(locked)) }.body<MusicAlbum>()
    }.getOrNull()

    /** FR-276-B2 — mark an album *Not on MusicBrainz* (`on`), or Undo it. */
    suspend fun notOnMusicBrainz(albumId: String, on: Boolean): MusicAlbum? = runCatching {
        httpClient.post("/api/music/album/${albumId.encodeURLParameter()}/not-on-musicbrainz") { contentType(ContentType.Application.Json); setBody(MusicLockRequest(on)) }.body<MusicAlbum>()
    }.getOrNull()

    suspend fun clear(albumId: String): MusicAlbum? = runCatching {
        httpClient.post("/api/music/album/${albumId.encodeURLParameter()}/clear").body<MusicAlbum>()
    }.getOrNull()

    suspend fun setGenres(albumId: String, genres: List<String>?): MusicAlbum? = runCatching {
        httpClient.put("/api/music/album/${albumId.encodeURLParameter()}/genres") { contentType(ContentType.Application.Json); setBody(MusicGenresRequest(genres)) }.body<MusicAlbum>()
    }.getOrNull()

    suspend fun recordings(trackId: String): List<MusicRecordingOption>? = runCatching {
        val r = httpClient.get("/api/music/track/${trackId.encodeURLParameter()}/recordings")
        if (r.status.isSuccess()) r.body<List<MusicRecordingOption>>() else null
    }.getOrNull()

    suspend fun useRecording(trackId: String, recording: String): MusicTrack? = runCatching {
        httpClient.post("/api/music/track/${trackId.encodeURLParameter()}/recording") { contentType(ContentType.Application.Json); setBody(MusicRecordingRequest(recording)) }.body<MusicTrack>()
    }.getOrNull()

    suspend fun providers(): MusicProvidersDto? = runCatching { httpClient.get("/api/music/providers").body<MusicProvidersDto>() }.getOrNull()

    suspend fun saveProviders(update: MusicProvidersUpdate): Boolean = runCatching {
        httpClient.put("/api/music/providers") { contentType(ContentType.Application.Json); setBody(update) }.status.isSuccess()
    }.getOrDefault(false)

    suspend fun testProvider(name: String): ProviderTestResult = runCatching {
        httpClient.post("/api/music/providers/test/${name.encodeURLParameter()}").body<ProviderTestResult>()
    }.getOrDefault(ProviderTestResult("The test could not be run"))

    // ── Phase 277: artwork, NFO, biography, lyrics ──

    suspend fun albumArtwork(albumId: String): MusicArtworkDto? = runCatching {
        val r = httpClient.get("/api/music/album/${albumId.encodeURLParameter()}/artwork")
        if (r.status.isSuccess()) r.body<MusicArtworkDto>() else null
    }.getOrNull()

    suspend fun artistArtwork(artistId: String): MusicArtistArtworkDto? = runCatching {
        httpClient.get("/api/music/artist/${artistId.encodeURLParameter()}/artwork").body<MusicArtistArtworkDto>()
    }.getOrNull()

    suspend fun useAlbumCover(albumId: String, c: MusicArtCandidate): Boolean = runCatching {
        httpClient.post("/api/music/album/${albumId.encodeURLParameter()}/artwork/use") { contentType(ContentType.Application.Json); setBody(MusicArtUseRequest(c.url, c.kind, c.source, c.credit)) }.status.isSuccess()
    }.getOrDefault(false)

    suspend fun useArtistImage(artistId: String, c: MusicArtCandidate): Boolean = runCatching {
        val kind = when (c.kind) { "background" -> "background"; "logo" -> "logo"; else -> "thumb" }
        httpClient.post("/api/music/artist/${artistId.encodeURLParameter()}/artwork/use") { contentType(ContentType.Application.Json); setBody(MusicArtUseRequest(c.url, kind, c.source, c.credit)) }.status.isSuccess()
    }.getOrDefault(false)

    suspend fun clearAlbumCover(albumId: String): Boolean = runCatching {
        httpClient.post("/api/music/album/${albumId.encodeURLParameter()}/artwork/clear").status.isSuccess()
    }.getOrDefault(false)

    suspend fun lockAlbumCover(albumId: String, locked: Boolean): Boolean = runCatching {
        httpClient.post("/api/music/album/${albumId.encodeURLParameter()}/artwork/lock") { contentType(ContentType.Application.Json); setBody(MusicLockRequest(locked)) }.status.isSuccess()
    }.getOrDefault(false)

    suspend fun clearArtistImage(artistId: String, kind: String): Boolean = runCatching {
        httpClient.post("/api/music/artist/${artistId.encodeURLParameter()}/artwork/clear?kind=$kind").status.isSuccess()
    }.getOrDefault(false)

    suspend fun lockArtistImage(artistId: String, kind: String, locked: Boolean): Boolean = runCatching {
        httpClient.post("/api/music/artist/${artistId.encodeURLParameter()}/artwork/lock?kind=$kind") { contentType(ContentType.Application.Json); setBody(MusicLockRequest(locked)) }.status.isSuccess()
    }.getOrDefault(false)

    suspend fun setBiography(artistId: String, text: String?): MusicArtist? = runCatching {
        httpClient.put("/api/music/artist/${artistId.encodeURLParameter()}/biography") { contentType(ContentType.Application.Json); setBody(MusicBiographyRequest(text)) }.body<MusicArtist>()
    }.getOrNull()

    suspend fun albumNfo(albumId: String): MusicNfoDto? = runCatching { httpClient.get("/api/music/album/${albumId.encodeURLParameter()}/nfo").body<MusicNfoDto>() }.getOrNull()
    suspend fun artistNfo(artistId: String): MusicNfoDto? = runCatching { httpClient.get("/api/music/artist/${artistId.encodeURLParameter()}/nfo").body<MusicNfoDto>() }.getOrNull()

    /** Save → NFO (and Sync when [sync]); the answer is `written` · `unchanged` · `no_folder` · `failed`. */
    suspend fun saveAlbum(albumId: String, sync: Boolean, files: Boolean = false): String? = runCatching {
        httpClient.post("/api/music/album/${albumId.encodeURLParameter()}/save?sync=${if (sync) 1 else 0}${if (files) "&files=1" else ""}").body<OutcomeResult>().outcome
    }.getOrNull()

    // Phase 284 — the Files tab, *Write tags*, and the bulk confirm line's counts.
    suspend fun files(albumId: String): dev.jellystructure.model.MusicFilesDto? = runCatching {
        httpClient.get("/api/music/album/${albumId.encodeURLParameter()}/files").body<dev.jellystructure.model.MusicFilesDto>()
    }.getOrNull()

    suspend fun writeTags(albumId: String, req: dev.jellystructure.model.MusicWriteTagsRequest): String? = runCatching {
        val r = httpClient.post("/api/music/album/${albumId.encodeURLParameter()}/write-tags") { contentType(ContentType.Application.Json); setBody(req) }
        if (r.status.isSuccess()) null else runCatching { r.body<Map<String, String>>()["error"] }.getOrNull() ?: "The server said no"
    }.getOrElse { "The server didn’t answer" }

    suspend fun tagsPreview(albumIds: List<String>): dev.jellystructure.model.MusicTagsPreview? = runCatching {
        httpClient.post("/api/music/bulk/tags-preview") { contentType(ContentType.Application.Json); setBody(MusicBulkRequest("tags", albumIds)) }.body<dev.jellystructure.model.MusicTagsPreview>()
    }.getOrNull()

    suspend fun saveArtist(artistId: String, sync: Boolean): String? = runCatching {
        httpClient.post("/api/music/artist/${artistId.encodeURLParameter()}/save${if (sync) "?sync=1" else ""}").body<OutcomeResult>().outcome
    }.getOrNull()

    /** Phase 283 (FR-283-4) — *This is right* on one flag, and *Show it again*. */
    suspend fun setFlagDismissed(albumId: String, kind: String, dismissed: Boolean): Boolean = runCatching {
        val url = "/api/music/album/${albumId.encodeURLParameter()}/flags/${kind.encodeURLParameter()}/dismiss"
        (if (dismissed) httpClient.post(url) else httpClient.delete(url)).status.isSuccess()
    }.getOrDefault(false)

    suspend fun syncAlbum(albumId: String): Boolean = runCatching {
        httpClient.post("/api/music/album/${albumId.encodeURLParameter()}/sync").status.isSuccess()
    }.getOrDefault(false)

    suspend fun fetchLyrics(albumId: String): String? = runCatching {
        httpClient.post("/api/music/album/${albumId.encodeURLParameter()}/lyrics").body<LyricsResult>().result
    }.getOrNull()

    // ── Phase 278: the pages ──

    /** [facets] maps a facet key to the values ticked. */
    suspend fun browse(
        view: String, query: String?, facets: Map<String, Set<String>>, sort: String? = null, filter: String? = null,
        hidden: Map<String, Set<String>> = emptyMap(), artist: String? = null,
        /** Phase 305 (FR-305-13) — *Show every copy*. */
        everyCopy: Boolean = false,
        /** Phase 278 (FR-278-14) — the Songs window; the server applies it to the Songs rows only, so it is safe to
         *  ask for one before the server has said which view a Dashboard key chose. Null means the whole list. */
        page: Int? = null,
        pageSize: Int? = null,
    ): MusicBrowseDto? = runCatching {
        val qs = buildList {
            add("view=$view")
            if (everyCopy) add("copies=all")
            page?.let { add("page=$it") }
            pageSize?.let { add("page_size=$it") }
            filter?.let { add("filter=${it.encodeURLParameter()}") }   // Phase 293 — a Dashboard row's key
            // Phase 292 (FR-292-11) — *Hide* beside *Only*, and Songs by one artist.
            hidden.filterValues { it.isNotEmpty() }.forEach { (k, v) -> add("x.$k=${v.joinToString(",") { it.encodeURLParameter() }}") }
            artist?.let { add("artist=${it.encodeURLParameter()}") }
            query?.takeIf { it.isNotBlank() }?.let { add("q=${it.encodeURLParameter()}") }
            sort?.let { add("sort=$it") }
            facets.filterValues { it.isNotEmpty() }.forEach { (k, v) -> add("f.$k=${v.joinToString(",") { it.encodeURLParameter() }}") }
        }.joinToString("&")
        httpClient.get("/api/music/browse?$qs").body<MusicBrowseDto>()
    }.getOrNull()

    suspend fun albumPage(albumId: String): MusicAlbumPageDto? = runCatching {
        val r = httpClient.get("/api/music/album/${albumId.encodeURLParameter()}/page")
        if (r.status.isSuccess()) r.body<MusicAlbumPageDto>() else null
    }.getOrNull()

    suspend fun artistPage(artistId: String): MusicArtistPageDto? = runCatching {
        val r = httpClient.get("/api/music/artist/${artistId.encodeURLParameter()}/page")
        if (r.status.isSuccess()) r.body<MusicArtistPageDto>() else null
    }.getOrNull()

    suspend fun genres(): List<MusicGenreRow>? = runCatching { httpClient.get("/api/music/genres").body<List<MusicGenreRow>>() }.getOrNull()

    suspend fun bulk(action: String, albumIds: List<String>): String? = runCatching {
        val r = httpClient.post("/api/music/bulk") { contentType(ContentType.Application.Json); setBody(MusicBulkRequest(action, albumIds)) }
        if (r.status.isSuccess()) r.body<MusicBulkResult>().sentence else null
    }.getOrNull()

    suspend fun lockArtist(artistId: String, locked: Boolean): MusicArtist? = runCatching {
        httpClient.post("/api/music/artist/${artistId.encodeURLParameter()}/lock") { contentType(ContentType.Application.Json); setBody(MusicLockRequest(locked)) }.body<MusicArtist>()
    }.getOrNull()

    suspend fun clearArtist(artistId: String): MusicArtist? = runCatching {
        httpClient.post("/api/music/artist/${artistId.encodeURLParameter()}/clear").body<MusicArtist>()
    }.getOrNull()

    suspend fun convertPlan(req: MusicConvertRequest): MusicConvertPlan? = runCatching {
        val r = httpClient.post("/api/music/convert/plan") { contentType(ContentType.Application.Json); setBody(req) }
        if (r.status.isSuccess()) r.body<MusicConvertPlan>() else null
    }.getOrNull()

    suspend fun convert(req: MusicConvertRequest): MusicConvertPlan? = runCatching {
        val r = httpClient.post("/api/music/convert") { contentType(ContentType.Application.Json); setBody(req) }
        if (r.status.isSuccess()) r.body<MusicConvertPlan>() else null
    }.getOrNull()

    // ── Phase 292: a song's version ──

    suspend fun versionPanel(trackId: String): MusicVersionPanelDto? = runCatching {
        val r = httpClient.get("/api/music/track/${trackId.encodeURLParameter()}/versions")
        if (r.status.isSuccess()) r.body<MusicVersionPanelDto>() else null
    }.getOrNull()

    suspend fun setVersion(trackId: String, type: String, on: Boolean): MusicVersionPanelDto? = runCatching {
        val r = httpClient.put("/api/music/track/${trackId.encodeURLParameter()}/versions/${type.encodeURLParameter()}") { contentType(ContentType.Application.Json); setBody(MusicVersionSetRequest(on)) }
        if (r.status.isSuccess()) r.body<MusicVersionPanelDto>() else null
    }.getOrNull()

    suspend fun resetVersions(trackId: String): MusicVersionPanelDto? = runCatching {
        val r = httpClient.delete("/api/music/track/${trackId.encodeURLParameter()}/versions")
        if (r.status.isSuccess()) r.body<MusicVersionPanelDto>() else null
    }.getOrNull()

    /** FR-292-16 — with a [filter] the server counts the whole set itself, so the dialog's number is honest at 10 723. */
    suspend fun versionPreview(trackIds: List<String>, filter: dev.jellystructure.model.MusicSongFilter? = null): MusicVersionBulkPreview? = runCatching {
        val r = httpClient.post("/api/music/versions/preview") { contentType(ContentType.Application.Json); setBody(MusicVersionBulkRequest(trackIds, filter = filter)) }
        if (r.status.isSuccess()) r.body<MusicVersionBulkPreview>() else null
    }.getOrNull()

    /** FR-292-16 — a [filter] says in one sentence what a list of every shown id would say in ~350 KB. */
    suspend fun versionBulk(trackIds: List<String>, add: List<String>, remove: List<String>, filter: dev.jellystructure.model.MusicSongFilter? = null): String? = runCatching {
        val r = httpClient.post("/api/music/versions/bulk") { contentType(ContentType.Application.Json); setBody(MusicVersionBulkRequest(trackIds, add, remove, filter)) }
        if (r.status.isSuccess()) r.body<MusicBulkResult>().sentence else null
    }.getOrNull()

    // ── DEB-3704 (DEB-3701 FR-5–FR-9): jellystructure tags on albums and songs ──

    /** The server's own sentence, or its refusal (*‹tag› is not used for Music*); never throws. */
    class JtResult(val ok: Boolean, val message: String)

    internal suspend fun jtResult(r: io.ktor.client.statement.HttpResponse, okText: (io.ktor.client.statement.HttpResponse) -> String = { "" }): JtResult =
        if (r.status.isSuccess()) JtResult(true, okText(r)) else JtResult(false, runCatching { r.body<Map<String, String>>()["error"] }.getOrNull() ?: "The server said no")

    suspend fun jsTagAdd(kind: String, id: String, tag: String): JtResult = runCatching {
        jtResult(httpClient.post("/api/music/$kind/${id.encodeURLParameter()}/js-tags") { contentType(ContentType.Application.Json); setBody(dev.jellystructure.model.MusicJsTagRequest(tag)) })
    }.getOrElse { JtResult(false, "The server didn’t answer") }

    suspend fun jsTagRemove(kind: String, id: String, tag: String): JtResult = runCatching {
        jtResult(httpClient.delete("/api/music/$kind/${id.encodeURLParameter()}/js-tags/${tag.encodeURLParameter()}"))
    }.getOrElse { JtResult(false, "The server didn’t answer") }

    suspend fun jsTagApplyPreview(albumId: String, tag: String): dev.jellystructure.model.MusicJsTagApplyPreview? = runCatching {
        val r = httpClient.get("/api/music/album/${albumId.encodeURLParameter()}/js-tags/${tag.encodeURLParameter()}/apply")
        if (r.status.isSuccess()) r.body<dev.jellystructure.model.MusicJsTagApplyPreview>() else null
    }.getOrNull()

    suspend fun jsTagApply(albumId: String, tag: String): JtResult = runCatching {
        val r = httpClient.post("/api/music/album/${albumId.encodeURLParameter()}/js-tags/${tag.encodeURLParameter()}/apply")
        if (r.status.isSuccess()) JtResult(true, r.body<MusicBulkResult>().sentence) else jtResult(r)
    }.getOrElse { JtResult(false, "The server didn’t answer") }

    suspend fun jsTagPreview(req: dev.jellystructure.model.MusicJsTagBulkRequest): dev.jellystructure.model.MusicJsTagPreview? = runCatching {
        val r = httpClient.post("/api/music/js-tags/preview") { contentType(ContentType.Application.Json); setBody(req) }
        if (r.status.isSuccess()) r.body<dev.jellystructure.model.MusicJsTagPreview>() else null
    }.getOrNull()

    suspend fun jsTagBulk(req: dev.jellystructure.model.MusicJsTagBulkRequest): JtResult = runCatching {
        val r = httpClient.post("/api/music/js-tags/bulk") { contentType(ContentType.Application.Json); setBody(req) }
        if (r.status.isSuccess()) JtResult(true, r.body<MusicBulkResult>().sentence) else jtResult(r)
    }.getOrElse { JtResult(false, "The server didn’t answer") }

    suspend fun jsTagGone(tag: String): List<dev.jellystructure.model.MusicJsTagGoneRow> = runCatching {
        httpClient.get("/api/music/js-tags/${tag.encodeURLParameter()}/gone").body<List<dev.jellystructure.model.MusicJsTagGoneRow>>()
    }.getOrDefault(emptyList())

    suspend fun versionTypes(): MusicVersionTypesDto? = runCatching { httpClient.get("/api/music/version-types").body<MusicVersionTypesDto>() }.getOrNull()

    suspend fun patchVersionType(key: String, color: String? = null, meaning: String? = null): MusicVersionTypesDto? = runCatching {
        val r = httpClient.patch("/api/music/version-types") { contentType(ContentType.Application.Json); setBody(MusicVersionTypePatch(key, color, meaning)) }
        if (r.status.isSuccess()) r.body<MusicVersionTypesDto>() else null
    }.getOrNull()

    /** FR-292-15 — the Dashboard row's two by-hand actions. */
    suspend fun removeInstrumentalLyrics(): String? = runCatching {
        val r = httpClient.post("/api/music/lyrics/remove-instrumental")
        if (r.status.isSuccess()) r.body<MusicBulkResult>().sentence else null
    }.getOrNull()

    /** 307 (FR-307-2) — *Queue for LRCLIB*: queues, never sends. */
    suspend fun queueForLrclib(): String? = runCatching {
        val r = httpClient.post("/api/music/lyrics/tell-lrclib")
        if (r.status.isSuccess()) r.body<MusicBulkResult>().sentence else null
    }.getOrNull()

    suspend fun streamUrl(trackId: String): String? = runCatching {
        val r = httpClient.get("/api/music/track/${trackId.encodeURLParameter()}/stream")
        if (r.status.isSuccess()) r.body<MusicStreamDto>().url else null
    }.getOrNull()

    // ── Phase 305: the official album, singles' homes, one copy of every song ──

    /** *Change…*'s pressings. */
    suspend fun pressings(albumId: String): List<dev.jellystructure.model.MusicPressingDto>? = runCatching {
        val r = httpClient.get("/api/music/album/${albumId.encodeURLParameter()}/releases?official=1")
        if (r.status.isSuccess()) r.body<List<dev.jellystructure.model.MusicPressingDto>>() else null
    }.getOrNull()

    /** *Use as the official album*; null release = *Back to automatic*. True when it was saved. */
    suspend fun setOfficial(albumId: String, release: String?): Boolean = runCatching {
        val path = "/api/music/album/${albumId.encodeURLParameter()}/official"
        val r = if (release == null) httpClient.delete(path) else httpClient.put(path) { contentType(ContentType.Application.Json); setBody(dev.jellystructure.model.MusicOfficialRequest(release)) }
        r.status.isSuccess()
    }.getOrDefault(false)

    /** *Move to…*: an album id, or null for *No album*; [automatic] = *Back to automatic*. */
    suspend fun setHome(singleId: String, albumId: String?, automatic: Boolean = false): Boolean = runCatching {
        val path = "/api/music/album/${singleId.encodeURLParameter()}/home"
        val r = if (automatic) httpClient.delete(path) else httpClient.put(path) { contentType(ContentType.Application.Json); setBody(dev.jellystructure.model.MusicHomeRequest(albumId)) }
        r.status.isSuccess()
    }.getOrDefault(false)

    suspend fun copies(trackId: String): dev.jellystructure.model.MusicCopiesDto? = runCatching {
        val r = httpClient.get("/api/music/track/${trackId.encodeURLParameter()}/copies")
        if (r.status.isSuccess()) r.body<dev.jellystructure.model.MusicCopiesDto>() else null
    }.getOrNull()

    /** *Same song as…* / *Not the same song* / *Yes, one song* / *No, two songs*. */
    suspend fun sameSong(a: String, b: String, same: Boolean): Boolean = runCatching {
        httpClient.put("/api/music/same-song") { contentType(ContentType.Application.Json); setBody(dev.jellystructure.model.MusicSameSongRequest(a, b, if (same) "same" else "not_same")) }.status.isSuccess()
    }.getOrDefault(false)

    suspend fun sameSongSuggestions(): List<dev.jellystructure.model.MusicSamePairDto>? = runCatching {
        val r = httpClient.get("/api/music/same-song/suggestions")
        if (r.status.isSuccess()) r.body<List<dev.jellystructure.model.MusicSamePairDto>>() else null
    }.getOrNull()
}

@Serializable private data class OutcomeResult(val outcome: String = "")
@Serializable private data class LyricsResult(val result: String = "")

