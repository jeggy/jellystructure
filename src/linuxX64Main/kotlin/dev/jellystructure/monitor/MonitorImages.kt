package dev.jellystructure.monitor

import dev.jellystructure.auth.JellyfinClient
import dev.jellystructure.audiobooks.AudiobooksMediaService
import dev.jellystructure.audiobooks.AudiobooksStore
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.model.MonitorImage
import dev.jellystructure.model.MusicArt
import dev.jellystructure.music.MusicMediaService
import dev.jellystructure.music.MusicStore
import dev.jellystructure.tv.ChannelLogoStore
import dev.jellystructure.tv.LiveTvService
import dev.jellystructure.tv.RaviloArtworkService

/** DEB-9226 (FR-33) — the width an album or book cover is served at; a poster's is the route default, which the pipeline has pre-sized. */
internal const val MONITOR_COVER_WIDTH = 320

/** DEB-9226 — what the monitor asks of its pictures; [MonitorImages] is the real one, a test supplies its own. */
interface MonitorImageSource {
    /** FR-32 — is a picture behind [image]? */
    suspend fun available(image: MonitorImage): Boolean

    /** FR-33 — the picture's bytes and content type, or null when there is none. */
    suspend fun serve(type: String, id: String): Pair<ByteArray, String>?
}

/**
 * DEB-9226 (FR-33) — the bytes behind `GET /api/monitor/image/{type}/{id}`, from the same artwork service and cache keys the
 * `/api/tv/image` routes use, so a picture the apps already fetched costs no new resize. Nothing here judges whether the monitor
 * may show it: [MonitorHub.imageServable] does, before this is asked. The sources are nullable because music, audiobooks and Live TV
 * may be off; a type without its source is no picture.
 */
class MonitorImages(
    private val images: RaviloArtworkService?,
    private val music: Pair<MusicStore, MusicMediaService>?,
    private val audiobooks: Pair<AudiobooksStore, AudiobooksMediaService?>?,
    private val liveTv: LiveTvService?,
    private val channelLogos: ChannelLogoStore?,
    private val jellyfin: JellyfinClient,
    private val configStore: ConfigStore,
) : MonitorImageSource {
    /** Only a poster can be missing at this point: an album, a book or a channel is mapped only when it has one. */
    override suspend fun available(image: MonitorImage): Boolean = when (image.type) {
        "poster" -> images?.hasSource(image.id, "poster") == true
        else -> true
    }

    /** Null when there is none: the route answers 404 `not_playing`, the same as for an id it does not hold. */
    override suspend fun serve(type: String, id: String): Pair<ByteArray, String>? = when (type) {
        "poster" -> images?.serve(id, "poster", null)
        "album" -> album(id)
        "audiobook" -> audiobook(id)
        "channel" -> channel(id)
        else -> null
    }

    // The same two sources `/tv/image/music/album/{id}` serves: the cover file beside the music, else Jellyfin's own image of the album.
    private suspend fun album(id: String): Pair<ByteArray, String>? {
        val (store, media) = music ?: return null
        val a = store.album(id) ?: return null
        val path = media.existingCover(a)
        if (path != null && images != null) return images.serveMusicFile(path, "music-album-$id-$MONITOR_COVER_WIDTH", "poster", MONITOR_COVER_WIDTH)
        if (a.coverState != MusicArt.JELLYFIN) return null
        val cfg = configStore.current
        return jellyfin.getItemPrimaryImage(cfg.apiKeys.jellyfinUrl, cfg.apiKeys.jellyfinToken, id, MONITOR_COVER_WIDTH)
    }

    // The same sources `/tv/image/audiobook/{id}` serves: the cover file in the book's folder, else Jellyfin's image of the folder or of a part.
    private suspend fun audiobook(id: String): Pair<ByteArray, String>? {
        val (store, media) = audiobooks ?: return null
        val b = store.book(id) ?: return null
        val path = media?.existingCover(b)
        if (path != null && images != null) return images.serveMusicFile(path, "audiobook-${b.id}-$MONITOR_COVER_WIDTH", "poster", MONITOR_COVER_WIDTH)
        if (b.coverState != MusicArt.JELLYFIN) return null
        val cfg = configStore.current
        val ids = listOf(b.splitFrom ?: b.id).filter { !it.startsWith("f:") } + store.parts(b.id).filter { it.missingSince == null }.sortedBy { it.position }.map { it.id }
        for (partId in ids) {
            jellyfin.getItemPrimaryImage(cfg.apiKeys.jellyfinUrl, cfg.apiKeys.jellyfinToken, partId, MONITOR_COVER_WIDTH)?.let { return it }
        }
        return null
    }

    // A channel's logo as the logo routes serve it: the admin's upload when the channel has one, else the cached Jellyfin logo.
    private suspend fun channel(id: String): Pair<ByteArray, String>? {
        val svc = liveTv ?: return null
        val own = svc.lineup().firstOrNull { it.channelId == id }?.logoUrl ?: return null
        val upload = own.removePrefix("/api/tv/channel-logos/").takeIf { own.startsWith("/api/tv/channel-logos/") }
        if (upload != null) {
            val logos = channelLogos ?: return null
            val bytes = logos.read(upload) ?: return null
            return bytes to logos.contentType(upload)
        }
        return svc.serveLogo(id)
    }
}
