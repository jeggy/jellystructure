package dev.jellystructure.subtitles

import dev.jellystructure.db.Subtitle_check
import dev.jellystructure.model.Episode
import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.MediaKind
import dev.jellystructure.model.Track
import dev.jellystructure.model.TrackKind
import dev.jellystructure.shared.tv.Condition
import dev.jellystructure.shared.tv.ConditionGroup
import dev.jellystructure.shared.tv.QueryJoin
import dev.jellystructure.tv.ConditionEvaluator
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** DEB-8861 (DEB-8848, FR-1–FR-4, FR-6) — which subtitle languages a title has, and that the condition agrees with the list. */
class SubtitleLanguageTest {

    @AfterTest
    fun reset() {
        SubtitleVerdicts.load(emptyList())
        SubtitleVerdicts.reportOnly = { false }
    }

    private fun sub(
        language: String?, forced: Boolean = false, sdh: Boolean = false, external: Boolean = false, path: String? = null,
    ) = Track(
        streamIndex = 0, specifier = "0:s:0", kind = TrackKind.SUBTITLE, codec = "subrip", language = language,
        title = null, default = false, forced = forced, sdh = sdh, external = external, externalPath = path,
    )

    private fun audio(language: String) = Track(0, "0:a:0", TrackKind.AUDIO, "aac", language, null, true, false)

    private fun film(tracks: List<Track>) = MediaItem(
        id = "film", title = "Stand-in Film", year = null, kind = MediaKind.MOVIE, path = "/x", tmdbId = null,
        originalLanguage = null, posterPath = null, overview = null, tracks = tracks, issueCount = 0, scannedAt = 0L,
    )

    private fun episode(n: Int, tracks: List<Track>) = Episode(
        filename = "E$n.mkv", path = "/x/E$n.mkv", seasonNumber = 1, episodeNumber = n, tracks = tracks, issueCount = 0,
    )

    private fun series(vararg eps: Episode) = MediaItem(
        id = "series", title = "Stand-in Series", year = null, kind = MediaKind.TV_SHOW, path = "/x", tmdbId = null,
        originalLanguage = null, posterPath = null, overview = null, tracks = emptyList(), episodes = eps.toList(), issueCount = 0, scannedAt = 0L,
    )

    private fun cond(op: String, vararg values: String) =
        ConditionGroup(QueryJoin.AND, children = listOf(Condition("subtitle_language", op, values.toList())))

    private fun matches(item: MediaItem, op: String, vararg values: String) =
        ConditionEvaluator.matches(item, cond(op, *values), emptySet())

    private fun hide(sidecarName: String) = SubtitleVerdicts.load(listOf(
        Subtitle_check(
            sidecar_path = "/x/$sidecarName", video_path = "/x/film.mkv", item_id = "film", language = null, forced = 0, hi = 0,
            sidecar_size = 1, sidecar_mtime = 1, video_size = 1, video_mtime = 1, verdict = "not_this_video", reason = null,
            reference = null, rho = null, z = null, scale = null, shift_ms = null, worst_ms = null, drift_ms_per_hour = null,
            match_video_path = null, match_label = null, cues = 0, last_cue_ms = null, content_hash = "", provider = null,
            subs_id = null, detail = "", checked_at = 1, cues_past_end = 0,
        ),
    ))

    @Test
    fun `an embedded dan track and a sidecar da track give one da value`() {
        val item = film(listOf(sub("dan"), sub("da", external = true, path = "/x/film.da.srt")))
        assertEquals(listOf("da"), SubtitleLanguages.of(item))
    }

    @Test
    fun `a forced-only language is absent`() {
        val item = film(listOf(sub("eng"), sub("dan", forced = true)))
        assertEquals(listOf("en"), SubtitleLanguages.of(item))
        assertFalse(matches(item, "is_any_of", "da"))
        assertTrue(matches(item, "is_none_of", "da"))
    }

    @Test
    fun `a language with a forced track and a full track is present`() {
        assertEquals(listOf("da"), SubtitleLanguages.of(film(listOf(sub("dan", forced = true), sub("dan")))))
    }

    @Test
    fun `an sdh track counts like any other`() {
        assertEquals(listOf("fo"), SubtitleLanguages.of(film(listOf(sub("fao", sdh = true)))))
    }

    @Test
    fun `an unoffered sidecar's language is absent`() {
        hide("film.hr.srt")
        val item = film(listOf(sub("eng"), sub("hr", external = true, path = "/x/film.hr.srt")))
        assertEquals(listOf("en"), SubtitleLanguages.of(item))
        assertFalse(matches(item, "is_any_of", "hr"))
    }

    @Test
    fun `an unoffered sidecar is still counted on Only report`() {
        hide("film.hr.srt")
        SubtitleVerdicts.reportOnly = { true }
        assertEquals(listOf("hr"), SubtitleLanguages.of(film(listOf(sub("hr", external = true, path = "/x/film.hr.srt")))))
    }

    @Test
    fun `a series lists a language only its third episode carries in episode order`() {
        val item = series(episode(1, listOf(sub("eng"))), episode(2, listOf(sub("eng"), sub("dan"))), episode(3, listOf(sub("fao"))))
        assertEquals(listOf("en", "da", "fo"), SubtitleLanguages.of(item))
        assertTrue(matches(item, "is_any_of", "fo"))
    }

    @Test
    fun `an untagged track gives no language but matches the untagged value`() {
        val item = film(listOf(sub("und"), sub(null), sub("  ")))
        assertEquals(emptyList(), SubtitleLanguages.of(item))
        assertTrue(matches(item, "is_any_of", "untagged"))
        assertFalse(matches(film(listOf(sub("eng"))), "is_any_of", "untagged"))
    }

    @Test
    fun `an audio-only title has no subtitle language`() {
        val item = film(listOf(audio("dan")))
        assertEquals(emptyList(), SubtitleLanguages.of(item))
        assertFalse(matches(item, "is_any_of", "da"))
        assertTrue(matches(item, "is_none_of", "da"))
    }

    @Test
    fun `a condition saved as dan matches a da track and the other way round`() {
        assertTrue(matches(film(listOf(sub("da", external = true, path = "/x/film.da.srt"))), "is_any_of", "dan"))
        assertTrue(matches(film(listOf(sub("dan"))), "is_any_of", "da"))
        assertTrue(matches(film(listOf(sub("ger"))), "is_any_of", "DE"))
        assertFalse(matches(film(listOf(sub("dan"))), "is_none_of", "dan"))
    }

    @Test
    fun `is any of and is none of agree with the card list for the same items`() {
        val items = listOf(
            film(listOf(sub("dan"), sub("eng"))),
            film(listOf(sub("dan", forced = true))),
            film(listOf(sub("und"))),
            film(emptyList()),
            series(episode(1, listOf(sub("eng"))), episode(2, listOf(sub("fao")))),
        )
        for (lang in listOf("da", "en", "fo", "sv")) {
            for (item in items) {
                val has = lang in SubtitleLanguages.of(item)
                assertEquals(has, matches(item, "is_any_of", lang), "is_any_of $lang on ${SubtitleLanguages.of(item)}")
                assertEquals(!has, matches(item, "is_none_of", lang), "is_none_of $lang on ${SubtitleLanguages.of(item)}")
            }
        }
    }

    // ─── DEB-8872 (FR-2a) — one helper, and audio reads the same reduction ────────

    @Test
    fun `FR-2a reduces the 639-2B codes to one value`() {
        assertEquals(listOf("fa"), SubtitleLanguages.of(film(listOf(sub("per"), sub("fa")))))
        assertEquals(listOf("ka"), SubtitleLanguages.of(film(listOf(sub("geo")))))
        assertEquals(listOf("no"), SubtitleLanguages.of(film(listOf(sub("nb"), sub("no")))))
        assertEquals(listOf("am"), SubtitleLanguages.of(film(listOf(sub("amh")))))
        assertTrue(matches(film(listOf(sub("geo"))), "is_any_of", "ka"))
    }

    private fun aud(language: String?) = Track(
        streamIndex = 1, specifier = "0:a:0", kind = TrackKind.AUDIO, codec = "ac3", language = language,
        title = null, default = false, forced = false,
    )

    private fun audioMatches(item: MediaItem, op: String, vararg values: String) = ConditionEvaluator.matches(
        item, ConditionGroup(QueryJoin.AND, children = listOf(Condition("audio_language", op, values.toList()))), emptySet(),
    )

    @Test
    fun `audio_language judges every episode of a series`() {
        val s = series(episode(1, listOf(aud("eng"))), episode(2, listOf(aud("eng"))), episode(3, listOf(aud("dan"))))
        assertTrue(audioMatches(s, "is_any_of", "da"))
        assertFalse(audioMatches(s, "is_none_of", "da"))
    }

    @Test
    fun `audio_language compares by language so dan and da agree`() {
        assertTrue(audioMatches(film(listOf(aud("da"))), "is_any_of", "dan"))
        assertTrue(audioMatches(film(listOf(aud("dan"))), "is_any_of", "da"))
        assertTrue(audioMatches(film(listOf(aud("geo"))), "is_any_of", "ka"))
    }

    @Test
    fun `audio_language untagged matches an untagged track in a later episode`() {
        val s = series(episode(1, listOf(aud("eng"))), episode(2, listOf(aud(null))))
        assertTrue(audioMatches(s, "is_any_of", "untagged"))
        assertFalse(audioMatches(film(listOf(aud("eng"))), "is_any_of", "untagged"))
    }
}
