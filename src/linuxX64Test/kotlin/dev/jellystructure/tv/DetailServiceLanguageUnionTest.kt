package dev.jellystructure.tv

import dev.jellystructure.model.Episode
import dev.jellystructure.model.Track
import dev.jellystructure.model.TrackKind
import dev.jellystructure.db.Subtitle_check
import dev.jellystructure.shared.tv.SubtitleVariant
import dev.jellystructure.subtitles.SubtitleVerdicts
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Phase 200 (FR-200-4) — the series flag strip must be the union of every episode's languages, not
 * episode 1's alone. Measured live: 64 of 182 multi-episode series disagree between episodes (Modern
 * Family's strip showed `eng` while 20 more languages, including `dan`/`swe`/`nor`/`fin`, sat on other
 * episodes unseen).
 */
class DetailServiceLanguageUnionTest {

    private fun track(kind: TrackKind, lang: String?) = Track(
        streamIndex = 0, specifier = "0:${if (kind == TrackKind.AUDIO) "a" else "s"}:0",
        kind = kind, codec = "srt", language = lang, title = null, default = false, forced = false,
    )

    private fun episode(season: Int, ep: Int, tracks: List<Track>) = Episode(
        filename = "S${season}E${ep}.mkv", path = "/mnt/tv/Show/S${season}E${ep}.mkv",
        seasonNumber = season, episodeNumber = ep, tracks = tracks, issueCount = 0,
    )

    @Test
    fun `languages present only on a later episode are still included`() {
        val eps = listOf(
            episode(1, 1, listOf(track(TrackKind.SUBTITLE, "eng"))),
            episode(1, 2, listOf(track(TrackKind.SUBTITLE, "eng"), track(TrackKind.SUBTITLE, "dan"))),
        )

        assertEquals(listOf("eng", "dan"), unionLanguagesInFirstSeenOrder(eps, TrackKind.SUBTITLE))
    }

    @Test
    fun `order follows the first episode that has each language and not alphabetical`() {
        val eps = listOf(
            episode(1, 1, listOf(track(TrackKind.AUDIO, "swe"))),
            episode(1, 2, listOf(track(TrackKind.AUDIO, "eng"), track(TrackKind.AUDIO, "dan"))),
        )

        assertEquals(listOf("swe", "eng", "dan"), unionLanguagesInFirstSeenOrder(eps, TrackKind.AUDIO))
    }

    @Test
    fun `a repeated language across episodes is not duplicated`() {
        val eps = listOf(
            episode(1, 1, listOf(track(TrackKind.AUDIO, "eng"))),
            episode(1, 2, listOf(track(TrackKind.AUDIO, "eng"))),
        )

        assertEquals(listOf("eng"), unionLanguagesInFirstSeenOrder(eps, TrackKind.AUDIO))
    }

    @Test
    fun `an untagged track never contributes a null entry`() {
        val eps = listOf(episode(1, 1, listOf(track(TrackKind.SUBTITLE, null), track(TrackKind.SUBTITLE, "fao"))))

        assertEquals(listOf("fao"), unionLanguagesInFirstSeenOrder(eps, TrackKind.SUBTITLE))
    }

    @Test
    fun `no episodes returns an empty list`() {
        assertEquals(emptyList(), unionLanguagesInFirstSeenOrder(emptyList(), TrackKind.AUDIO))
    }

    @Test
    fun `the wrong kind never leaks in`() {
        val eps = listOf(episode(1, 1, listOf(track(TrackKind.AUDIO, "eng"))))

        assertEquals(emptyList(), unionLanguagesInFirstSeenOrder(eps, TrackKind.SUBTITLE))
    }

    // ── DEB-10266 (DEB-9839, FR-21) — subtitle_variants: the same tracks, split by SDH ───────────────

    private fun sub(lang: String?, title: String? = null, sdh: Boolean = false, external: Boolean = false, path: String? = null) = Track(
        streamIndex = 0, specifier = "0:s:0", kind = TrackKind.SUBTITLE, codec = "srt", language = lang, title = title,
        default = false, forced = false, external = external, externalPath = path, sdh = sdh,
    )

    private fun hide(sidecarName: String) = SubtitleVerdicts.load(listOf(
        Subtitle_check(
            sidecar_path = "/x/$sidecarName", video_path = "/x/film.mkv", item_id = "film", language = null, forced = 0, hi = 0,
            sidecar_size = 1, sidecar_mtime = 1, video_size = 1, video_mtime = 1, verdict = "not_this_video", reason = null,
            reference = null, rho = null, z = null, scale = null, shift_ms = null, worst_ms = null, drift_ms_per_hour = null,
            match_video_path = null, match_label = null, cues = 0, last_cue_ms = null, content_hash = "", provider = null,
            subs_id = null, detail = "", checked_at = 1, cues_past_end = 0,
        ),
    ))

    @AfterTest
    fun clearVerdicts() = SubtitleVerdicts.load(emptyList())

    private fun plain(l: String) = SubtitleVariant(l, sdh = false)
    private fun sdh(l: String) = SubtitleVariant(l, sdh = true)

    @Test
    fun `a film's plain and sidecar SDH English are two entries with plain first and the language list is unchanged`() {
        val tracks = listOf(
            sub("eng", sdh = true, external = true, path = "/x/film.en.sdh.srt"),
            sub("eng"), sub("dan"),
        )
        assertEquals(listOf(plain("eng"), sdh("eng"), plain("dan")), subtitleVariantsInFirstSeenOrder(listOf(tracks)))
        assertEquals(listOf("eng", "dan"), unionLanguagesInFirstSeenOrder(listOf(episode(1, 1, tracks)), TrackKind.SUBTITLE))
    }

    @Test
    fun `a series takes the union across its episodes in the language list's order`() {
        val eps = listOf(
            episode(1, 1, listOf(sub("eng"))),
            episode(1, 2, listOf(sub("dan"), sub("eng", title = "English SDH"))),
        )
        assertEquals(listOf(plain("eng"), sdh("eng"), plain("dan")), subtitleVariantsInFirstSeenOrder(eps.map { it.tracks }))
        assertEquals(listOf("eng", "dan"), unionLanguagesInFirstSeenOrder(eps, TrackKind.SUBTITLE))
    }

    @Test
    fun `a sidecar the player will not offer is in neither list`() {
        hide("film.hr.srt")
        val tracks = listOf(sub("eng"), sub("hr", sdh = true, external = true, path = "/x/film.hr.srt"))
        assertEquals(listOf(plain("eng")), subtitleVariantsInFirstSeenOrder(listOf(tracks)))
        assertEquals(listOf("eng"), unionLanguagesInFirstSeenOrder(listOf(episode(1, 1, tracks)), TrackKind.SUBTITLE))
    }

    @Test
    fun `an embedded track titled English SDH counts as SDH`() {
        val tracks = listOf(sub("eng", title = "English SDH"))
        assertEquals(listOf(sdh("eng")), subtitleVariantsInFirstSeenOrder(listOf(tracks)))
        assertEquals(listOf("eng"), unionLanguagesInFirstSeenOrder(listOf(episode(1, 1, tracks)), TrackKind.SUBTITLE))
    }

    @Test
    fun `a language with SDH tracks only has one entry`() {
        val tracks = listOf(sub("fao", sdh = true), sub("fao", title = "Faroese HI"))
        assertEquals(listOf(sdh("fao")), subtitleVariantsInFirstSeenOrder(listOf(tracks)))
        assertEquals(listOf("fao"), unionLanguagesInFirstSeenOrder(listOf(episode(1, 1, tracks)), TrackKind.SUBTITLE))
    }

    @Test
    fun `an untagged track or an audio track or no tracks give nothing`() {
        assertEquals(emptyList(), subtitleVariantsInFirstSeenOrder(listOf(listOf(sub(null), track(TrackKind.AUDIO, "eng")))))
        assertEquals(emptyList(), subtitleVariantsInFirstSeenOrder(emptyList()))
    }
}
