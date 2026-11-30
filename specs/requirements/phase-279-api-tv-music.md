# Phase 279 — `/api/tv/music/**`: what the phone reads and plays

## Scope

Written 2026-09-28 from the research report §2.4, §4.1, §5.1–§5.3 and §6.5, and the phone mockup's
data needs (`design/ravilo/mobile/ravilo-music.js`). **Dev-reviewed 2026-09-28 against `main` `728f22ea`** (below). Builds on **275–277**,
`PlaybackService`/`StreamTicket` (180), **218** (the session ceiling) and **R319** (wire discipline). It serves
**R321** and **R322**. **281** extends it for audiobooks.

## Requirements

**FR-279-1 — New paths, new DTOs, nothing changed.** Everything below is on new `/api/tv/music/**` paths with
new DTOs (`MusicAlbumCard`, `MusicArtistCard`, `MusicTrack`, `MusicAlbumDetail`, `MusicArtistDetail`,
`MusicHome`, `MusicSearch`). No existing DTO gains a field. Every endpoint is scoped to the device's viewer
(275 FR-275-4). An installed app without music never calls them.

**FR-279-2 — `GET /music/home`.** The **Listen** tab's rows, server-composed, fixed and localised (no admin
editor in v1):

1. *Recently added* — albums.
2. *Recently played* — five tracks, from Jellyfin's `LastPlayedDate` for this viewer.
3. *Artists* — album artists with a picture first.
4. *A mix from your library* — **only when the library is large enough to mix** (Jellyfin's InstantMix of this
   household returns the whole library; lean: at least 300 tracks, dev tunes).
5. One row per genre with ≥ 3 albums.

An empty library returns no rows (the phone shows one sentence). Owner, 2026-09-27: Listen has **no
Now-playing card** — the mini bar already shows it.

**Amended 2026-10-27 (DEB-2628):** with `?radio=1`, the rows gain *Radio* (`key = "radio"`): the viewer's shown Live
TV radio stations, in a new `MusicRow.stations` list (default empty). It is the last row, after the genres, and it is present only when the viewer has a station.
Without `radio=1`, the answer is exactly today's, because an installed client would draw an unknown row as an empty
heading. See [`radio-plays-beside-the-live-channels-and-on-music-home.md`](../ravilo/requirements/radio-plays-beside-the-live-channels-and-on-music-home.md)
FR-2 and FR-9.

**FR-279-3 — Browse.** `GET /music/albums|artists|tracks?sort=&page=`, with sort `added` (default) · `title`
· `year` · `played` (most played). `GET /music/genres` returns names with album counts, and `?genre=` filters
albums. `GET /music/playlists` returns this viewer's Jellyfin playlists (name, count, four covers).
Creating and editing playlists is phase 2 (R321 FR-R321-10).

**FR-279-4 — Detail.** `GET /music/album/{id}` returns the cover, title, album artist(s) with ids, year, type,
the track list (position, title, credits incl. *feat.*, duration, `has_lyrics`) and *more from this artist*.
`GET /music/artist/{id}` returns the image, background, name, type, span, the biography (plain text; the
source name **stripped** — a viewer never reads a provider's name), albums grouped by type, songs by play count,
and `videos[]` (277 FR-277-9: title, kind, year, length and the `media` id the video player opens), empty when
none.

**FR-279-5 — Search.** `GET /music/search?q=` returns **Songs · Albums · Artists**, each group with a total, and
the phone caps each at three with *See all*. An empty query returns *Recently played* and *Artists* (R321
FR-R321-8).

**FR-279-6 — Play.** `POST /music/play {track_id, capabilities}` → `PlaybackService.startPlayback` with an
**audio** device profile built from what the phone declares. It returns the existing `StreamTicket`:
`direct_play` for MP3/FLAC/Ogg/Opus/AAC/ALAC/WAV, or an `hls_url` (AAC 256 kbps stereo) for what the phone
cannot demux (WMA). Progress and stop use the existing endpoints, so Jellyfin's `PlayCount` and
`LastPlayedDate` move. A queue advance is a stop and a start, so every play is one session. **Audio encodes do
not count against 218's session ceiling** (research §7-8 lean — an audio encode is a fraction of a core).

**FR-279-7 — Loudness.** `MusicTrack` carries `track_gain_db` and `album_gain_db` from 275. The phone chooses
(R322 FR-R322-9).

**FR-279-8 — Lyrics.** `GET /music/track/{id}/lyrics` returns `{ synced: [{ t_ms, line }] }` or
`{ plain: "…" }`, or 404 when there are none. The phone's lyrics glyph is absent on 404 — never greyed.

**FR-279-9 — Favourites.** The existing favourite endpoint accepts track and album ids, and My List on the
phone shows them (Jellyfin's `IsFavorite`, as films).

**FR-279-10 — Nothing a viewer reads names a provider or a delivery.** No *MusicBrainz*, *Jellyfin*, codec,
bitrate or *transcode* in any string these endpoints return for display. A viewer never learns that 38 songs
re-encode.

**FR-279-11 — The last-played track** (for R322 FR-R322-3's *Playing tab with nothing playing*):
`GET /music/last-played` returns the viewer's most recent track, its album context and the position left off,
or 204.

## Acceptance

1. A WMA track returns an HLS ticket, an MP3 track returns direct play, and both report progress to Jellyfin.
2. `home` for the household library has no Mix row. A synthetic 400-track library has one.
3. A viewer without the music grant gets empty responses on every path.
4. `WireCompatTest` passes: no existing DTO changed.
5. An artist with a music video returns `videos[]` whose id plays in the video player.

## Open questions

1. The Mix threshold (FR-279-2). Lean ≥ 300 tracks, tuned on real libraries.
2. Should `last-played` read Jellyfin's `LastPlayedDate` (cross-device) or the phone's own store (per device,
   like the mode)? Lean: Jellyfin — it is the viewer's.
   **Answered by the owner 2026-09-28:** Jellyfin — the same on every device the viewer uses.

## Dev review (2026-09-28, against `main` `728f22ea`)

Buildable. Ten items; three corrections (2, 3, 5).

1. **An audio device profile is new.** `deviceProfile(capabilities)` (`auth/JellyfinClient.kt:55-100`) emits
   only `Type: "Video"` direct-play profiles and a video HLS transcoding profile → an
   `audioDeviceProfile(capabilities)` sibling: `DirectPlayProfiles` of `Type: "Audio"` from the phone's
   `containers` (`mp3, flac, ogg, oga, opus, m4a, mp4, wav, mka, webm`) with its `audioCodecs`, and one
   `TranscodingProfile {Container ts, Type Audio, AudioCodec aac, Protocol hls, MaxAudioChannels 2}` — the
   shape measured in the research (§2.4: MP3 direct, WMA → `/audio/{id}/master.m3u8`).
   `startPlayback(device, jellyfinId, capabilities, …)` (`tv/PlaybackService.kt:461`) gets a sibling or a
   `mediaType` parameter.
2. **Visibility and favourites are `MediaStore`-bound.** `requireVisible` (`PlaybackService.kt:442-450`)
   resolves the id through `mediaStore` (movies, then episodes) and throws for anything else — a track id
   would be refused; `setFavorite` (`:820-827`) calls it first. **Correction:** the music start and favourite
   paths use 275's `libraryVisible(libraryId, device)` on the `music_track` row (or a `/music/favorite`
   route); Jellyfin's `markFavorite` itself accepts any item id ✓.
3. **218's ceiling is cast-only by construction.** It filters on `DeviceData.kind == "cast"`
   (`PlaybackService.kt:249, 314, 475`), so a phone's audio encode never counted. FR-279-6's last sentence
   is true as written — drop the "lean", it is a fact.
4. **Recently played needs a new query.** `getRecentlyPlayed` hardcodes `IncludeItemTypes=Movie,Episode`
   (`JellyfinClient.kt:747`) → `getRecentlyPlayedAudio(userId)` with `IncludeItemTypes=Audio&SortBy=DatePlayed`,
   the per-user token via `tvToken` as today.
5. **`last-played` cannot return "the position left off" from Jellyfin.** Jellyfin keeps **no** position for
   `Audio` (`PlaybackPositionTicks` is 0 on every track — research §1.1). **Correction:** the server answers
   *which* track (from `LastPlayedDate`) and its album context; *where* lives on the phone with the queue
   (R322's per-device queue store, which `onPlaybackResumption` needs anyway). Open question 2 is answered
   by that split.
6. **Lyrics:** `GET /Audio/{id}/Lyrics` → `LyricDto{Metadata, Lyrics[{Text, Start, Cues}]}` (12.1 OpenAPI);
   `Start` is in ticks → `t_ms = Start / 10_000`. New `JellyfinClient.getLyrics`.
7. **DTOs and R319.** The new DTOs are additive; add them to `WIRE_ROOTS`
   (`shared/src/linuxX64Test/…/wire/WireRoots.kt:6`) so later changes are guarded, and re-record the baseline
   at the next release (`scripts/record-wire-baseline.sh`).
8. **`TvApiClient`** gains `getMusicHome`, `browseMusic`, `getMusicAlbum`, `getMusicArtist`, `searchMusic`,
   `playMusic`, `getLyrics`, `lastPlayed`; the platform header is unchanged.
9. **The Mix threshold:** InstantMix on the 60-track library returns the whole library (measured) — ≥ 300
   tracks as the lean, tuned later; the server decides ✓.
10. **Wire:** no existing DTO changes ✓.

## Build notes (2026-09-28)

Built on `main` after 278. Backend, `:shared` (linuxX64/wasm/js) and the admin compile; the music tests (a new
`MusicTvServiceTest`) and `:shared`'s `WireCompatTest` pass. **Not deployed; not called from a phone yet** (R321/R322
are the client).

1. **New paths, new DTOs** (`shared/…/tv/Music.kt`): `MusicHome`/`MusicRow`, `MusicList` (one page of albums,
   artists or tracks), `MusicAlbumCard`, `MusicArtistCard`, **`MusicTrackItem`** (the spec's `MusicTrack`, renamed —
   the backend already has a library row by that name), `MusicAlbumDetail`, `MusicArtistDetail`/`MusicAlbumGroup`/
   `MusicVideoCard`, `MusicSearch`, `MusicGenreCount`, `MusicPlaylist`, `TrackLyrics`/`LyricLine`,
   `MusicLastPlayed`, and the two requests. Kinds are strings, never enums. **Added to `WIRE_ROOTS`** (through
   `scripts/wire_roots.py`'s lists); the baseline is re-recorded at the next release (dev review 7). No existing DTO
   changed. `TvApiClient` gained `getMusicHome`, `browseMusic`, `getMusicGenres`, `getMusicPlaylists`,
   `getMusicAlbum`, `getMusicArtist(lang)`, `searchMusic`, `playMusic`, `getLyrics`, `lastPlayedMusic`,
   `setMusicFavorite`.
2. **Scope (FR-279-1, acceptance 3):** every answer is built from the viewer's view of 275's rows — a song, album or
   artist whose library the viewer may not open is not there (275's `musicVisible`); play and favourite refuse it
   (dev review 2 — the films' `requireVisible` only knows films).
3. **Home (FR-279-2):** *Recently added* (12), *Recently played* (5, from the viewer's own `IsPlayed` items in
   Jellyfin, newest first), *Artists* (album artists, pictures first), *A mix from your library* only at ≥ **300**
   songs (open question 1 → the lean; Jellyfin's InstantMix around the last song played, shown only when at least
   five of its songs are visible), then one row per genre with ≥ 3 albums (six at most). Rows carry a `key`; the phone
   titles the fixed ones in its language, a genre row by its name. An empty library answers no rows.
4. **Browse (FR-279-3):** 60 a page; `added` · `title` · `year` · `played` (the viewer's `PlayCount`s); `?genre=`
   filters albums by the genres an album shows (276's pick); playlists are the viewer's own from Jellyfin with up to
   four album covers.
5. **Detail (FR-279-4):** an album with its songs (disc, position, credits, length, `has_lyrics`, gains, favourite)
   and *more from this artist*; an artist with the picture, background, type, span, the biography in `?lang=` else
   English (source never named), albums grouped `album · single · compilation · live · soundtrack` **plus
   `appears_on`** for someone else's album they are credited on, the ten most played songs, and `videos[]` from 277's
   linker — ids the video player opens (`jellyfinId`, as a film card's).
6. **Play (FR-279-6):** `POST /tv/music/play` → `PlaybackService.startMusicPlayback` with the new
   `audioDeviceProfile` (direct play for what the phone declares — MP3/FLAC/Ogg/Opus/AAC/ALAC/WAV by default — else
   one HLS/AAC stereo transcode at 256 kbps). Direct play is Jellyfin's `/Audio/{id}/stream?Static=true`; a transcode
   is Jellyfin's own `TranscodingUrl`. Progress and stop are the films' endpoints with the song's id, so Jellyfin's
   `PlayCount`/`LastPlayedDate` move; a song's stop **does not rebuild the film Home feed**. Not under 218's ceiling
   (cast-only by construction, dev review 3). A song starts at 0 unless the phone passes its own position.
7. **Lyrics (FR-279-8):** Jellyfin's `GET /Audio/{id}/Lyrics` (`Start` ticks → `t_ms`); when Jellyfin has none yet
   our own `.lrc`/`.txt` sidecar is read (the album refresh that makes Jellyfin see it may not have run). 404 when
   neither exists.
8. **Favourites (FR-279-9):** `POST /tv/music/favorite` (songs and albums, Jellyfin's `IsFavorite`); My List on the
   phone is R321's.
9. **Last played (FR-279-11, dev review 5):** which song and its album; *where in it* stays on the phone. 204 when
   none.
10. **Images:** `/api/tv/image/music/{album|artist|background}/{id}?w=` — under the open `/api/tv/image/` prefix,
    resized and cached by the same service as posters; art only inside the files is Jellyfin's own image.
11. **FR-279-10:** no string these endpoints return names a provider, a codec or a delivery. The viewer's own numbers
    (play counts, favourites) are cached 30 s per viewer and dropped on a play or a favourite change.
12. **Added with R321 (2026-09-28):** `GET /tv/music/playlist/{id}` (a playlist's songs, for R321's playlist page) and
    `TvApiClient.getMusicPlaylist`; an artist's `top_tracks` now carries every song of theirs (≤ 200, most played
    first), because *Play all* plays them.

## Amendment 2026-10-23 — playlist writes (DEB-2254)

FR-279-3's *"Creating and editing playlists is phase 2"* is superseded by
`specs/ravilo/requirements/playlists-you-make-and-change-in-ravilo-music.md` (Task: DEB-2254). Its FR-15 lists the
additions on `/api/tv/music/**`:
- **routes:** `POST /tv/music/playlists`, `PUT` and `DELETE /tv/music/playlist/{id}`,
  `POST /tv/music/playlist/{id}/items`, `DELETE /tv/music/playlist/{id}/items/{entry_id}` and
  `POST /tv/music/playlist/{id}/move`;
- **fields:** `MusicPlaylist.mine`, `MusicList.mine` and `MusicTrackItem.entry_id`.

FR-279-1's discipline holds: new paths and new fields only, nothing renamed or retyped. Every write runs with the
viewer's own token (`tvTokenForClient`), never the server key, and only on a playlist the viewer owns. The reads keep
`tvToken` as today.


## Amendment 2026-11-28 — a song on a slow line gets the lighter copy (DEB-5531)

Task: DEB-5531. The owner, on the three-day log review (2026-11-25), was asked whether a slow line should get a smaller
copy of a song so it starts in seconds. He answered *"Yes, a smaller copy on a slow line only; the original everywhere
else"*. The case: the Mac, on a line from the office of about 1.42 Mbps, direct-played FLAC files of 1.34–1.80 Mbps, and
songs could not start (`specs/ravilo/requirements/a-song-that-stops-moving-picks-itself-up.md`, *Amendment 2026-11-25*).

FR-279-6 says a song direct-plays whenever the device declares its codec. That stays true on any line that can carry
the file. This adds one exception.

- **FR-279-12 — The line decides the copy.** At a song's start (`startMusicPlayback`), the server looks up the
  device's **line figure**: the `observed=<bps>` of that device's latest song `waiting` report
  (`a-song-that-waits-says-so.md`, FR-2) that carried one. The figure counts only when it is under 30 minutes old and
  the report came from the same client address as this start (`LoginRateLimiter.clientKey`, as the sign-in routes
  read it). A song **fits** the line when its file's bitrate is at most 0.8 × the line figure. A song that does not fit
  gets FR-279-6's existing stereo AAC 256 kbps HLS copy instead of direct play. A song that fits, or a start with no
  line figure, behaves exactly as today.
- **What the lighter copy is.** It is the transcode that already exists for a WMA, and it gets the same treatment
  everywhere: `StreamTicket.direct_play = false`, Jellyfin's own `TranscodingUrl`, and outside 218's session ceiling.
  `checkCeiling` acts on cast devices only, and they post no song waits.
- **Back to the original.** The line figure expires after 30 minutes and is replaced when the client address changes,
  for example when the Mac moves from the office to home. The first song after that is tried as the original again. If
  the line is still slow, that song waits, which makes a new figure. On a line that stays bad, that costs one wait of
  about 6 s every 30 minutes (the client side is the song spec's FR-9).
- **Nothing on the wire changes.** There is no new field or route. The figure is held in memory per device, so a server
  restart forgets it, and the next wait makes it again. FR-279-10 holds: nothing a viewer reads says that a song was
  converted.

**Acceptance (added).**
- A `linuxX64Test` on the fit rule covers four cases: a figure of 1.42 Mbps with a 1.34 Mbps file gives the lighter
  copy; with a 320 kbps file, direct play; a figure 31 min old, direct play; a figure from another address, direct play.
- On prod, the server log's `PlaybackInfo (music)` line shows `transcode=true` for the first FLAC start after a capped
  Mac's song has waited. An uncapped control leg shows `directPlay=true`.

## Amendment 2026-11-30 — a reload of the same song is not a second play (DEB-6454)

Task: DEB-6454. Found by QA on DEB-6062 (1 Mbps cap, Mac, v1.76). When the desktop engine reloaded a song that had
stalled (the song spec's FR-3 restart), Jellyfin's activity showed a second `AudioPlayback` row for it, with the stop
and the new start 35 ms apart. Jellyfin counts a play at every playback start, so the viewer's play count for that song
doubled. `startMusicPlayback` posts `startPlaybackSession` on every call. That includes the song spec's FR-9 re-ask,
which joins the live session and sends no stop, so that path counts a second play too.

- **FR-279-13 — One song played is one Jellyfin start.** A music start that joins the device's live session for the
  same item (`PlaybackSessions.onStart`'s join: same owner, same item, and no stop between the two starts) posts no new
  Jellyfin playback start. It still resolves a fresh `PlaybackInfo`, so FR-279-12's line figure can pick the copy, and
  it still frees the replaced stream through the supersede path. A start with no live session to join behaves exactly
  as today. This covers a viewer playing the song again, a repeat-one and an old app, all of which send a stop first.
- **Nothing on the wire changes.** There is no new field or route. The Jellyfin play-session id for
  `/Sessions/Playing*` is already per device and item (`playSessionIdFor`), so the joined start keeps reporting progress
  and its final stop against the session Jellyfin already holds. The transcode's own `PlaySessionId` (the
  `jellyfinPlaySessionId` that `stopActiveEncoding` releases) is the new answer's, as it is today.

**Acceptance (added).**
- A `linuxX64Test` beside `PlaybackStopIntegrationTest`: two music starts for the same device and item with no stop
  between them post one Jellyfin playback start and no stop. A start, then a stop, then a start posts two starts.
- On prod (QA, with the song spec's amendment of 2026-11-30): in Jellyfin's activity, a capped Mac's first song, which
  waits and is reloaded as the lighter copy, has one `AudioPlayback` row.
