# Phase 277 — Covers, artist images, `album.nfo` / `artist.nfo`, and lyrics

## Scope

Written 2026-09-28 from the admin music brief (§B3 Artwork/Genres/NFO, §C2, §E2, §H6, §H7), the research report
§2.3, §3.4, §3.5 and §4.2, and the mockups `design/app/album.js` and `artist.js`. **Dev-reviewed 2026-09-28
against `main` `728f22ea`** (below). Builds on **275**, **276**, **133/151** (per-asset locks), **175** (the
foreign-NFO rule) and the drift detector. Amended 2026-10-17 (an artist Jellyfin keeps no library folder for),
2026-12-04 (a live song's lyrics, DEB-7427) and 2026-12-07 (Discogs as the last picture source, DEB-7916, which
overrides the research report's *not recommended* for Discogs as an image source), at the end.

## Decisions (round 1 — leans; not yet answered)

| # | Question | Lean |
|---|---|---|
| H6 | Fetch lyrics by default | **On** — `fetch_lyrics` is a run step and the Tracks tab fills in |
| H7 | Write MusicBrainz ids into the audio files | **Not drawn at all.** NFO + sidecars are enough for Jellyfin and Kodi, and nothing touches a media file without being asked. The alternative is a per-album action behind a confirmation |
| — | Artist images | fanart.tv with a free project key, Wikimedia Commons without one (research §7-3) |

## Requirements

**FR-277-1 — `fetch_music_artwork`.** A run step after `match_musicbrainz`:

- **Albums:** the Cover Art Archive's approved **front** for the release-group → `{album}/cover.jpg`.
- **Artists:** fanart.tv `artistthumb` → `{artist}/folder.jpg`, `artistbackground` → `backdrop.jpg` and
  `hdmusiclogo` → `logo.png` (with a key). Without a key, Wikimedia Commons (the licence line travels in
  `artist.nfo`).

It never overwrites a locked asset. **Manual upload** works as it does for films. A matched album with **no**
CAA front is a triage item, not an error (*No cover on the Cover Art Archive for this release-group · Upload…*).

**FR-277-2 — Artwork tabs.** The album's Artwork tab has these groups:

- **Currently in use** — the file name, the size, *lock* and *Clear*, plus an upload tile.
- **Cover Art Archive** — front · back · booklet thumbs, *approved* marked, *Use*.
- **fanart.tv** — `albumcover` and `cdart`.

The artist's tab has *in use* (thumb 1:1, backdrop 16:9), fanart.tv (thumb, background, a transparent logo on a
checkerboard) and Commons (with its licence). Unmatched albums say *A match fills this from the Cover Art
Archive*.

**FR-277-3 — The wordmark rule.** No cover anywhere a **viewer** looks ⇒ the title set as a wordmark on a
gradient, never a "no cover" badge. On the **admin** side a missing cover *is* a work item: the same wordmark
cell plus a small `--warn` dot, and the *Cover* facet.

**FR-277-4 — `write_music_nfo`.** `album.nfo` in the album folder and `artist.nfo` in the artist folder, in
Kodi's schema (research §2.3). The album NFO holds title, artist, album artist, year, type, the release-group and
release ids, the album-artist id, label, the ticked genres (276 FR-276-7), and one `<track>` per track on disk
(position, title, duration, `musicBrainzTrackID`). The artist NFO holds name, sort name, id, type, formed,
disambiguation, the biography, and its albums. Writes are atomic, and 175's foreign-NFO rule applies.
Unmatched albums get **no** NFO (*not written yet* on the NFO tab).

**FR-277-5 — Save / Sync as films.** The album and artist pages keep the split button (*Save & Sync* ·
*Save → NFO* · *Sync Jellyfin*). `sync_jellyfin` refreshes the album and artist items after a write.

**FR-277-6 — Biography.** From the artist's MusicBrainz URL relationships → Wikipedia (the viewer's language
if present, else English) → the lead section, or Wikidata's description. The source is named under the text
(*Source: Wikipedia (da) · via MusicBrainz's URL relationships*). With no relationship there is an inline
editor (*No biography found … Write one*) whose text is written into `artist.nfo`.

**FR-277-7 — Drift for music.** `detect_drift` covers the two new NFO shapes. When Jellyfin's own NFO saver
rewrites an `album.nfo` (275 FR-275-5), the album page shows 139's drift banner with the time, how many fields
differ, *Re-assert NFO → Jellyfin*, and a link to the Musik card's finding (*this will keep happening until…*).

**FR-277-8 — `fetch_lyrics`.** Present in the run only when *Fetch lyrics* is on (H6). LRCLIB by artist,
title, album and duration → a synced `.lrc` sidecar beside the track, or plain text when only that exists.
Nothing found ⇒ nothing written. The Tracks tab shows *synced ✓ / plain ✓ / none · Fetch*, and with the switch
off it shows *none* and no link. *Fetch missing lyrics (n)* acts on the album. The run summary counts songs
with lyrics.

**FR-277-9 — Music videos by artist.** A `music_artist` may reference `media` rows of kind `MUSIC_VIDEO`
whose filename artist (phase 168's `artist – title` parse) matches its name or alias. The admin Artist page
gets a **Videos** group (16:9 tiles, *Music video · 2003 · 3:58*) that links to each video's `media.html`,
**absent** when none. The storage models are not merged. This is phase 2 content, drawn once.

**FR-277-10 — Albums the library lacks (H4).** Lean: **not shown**; the Artist page lists what is on disk.
The drawn alternative greys out MusicBrainz's other release-groups (*not in library*) and requests nothing.

## Acceptance

1. A matched album gets `cover.jpg` from the CAA's approved front. A matched album with none is in triage with
   *Upload…*.
2. `album.nfo` for a partial album lists only the tracks on disk. Jellyfin re-reads it and shows the ids.
3. With Jellyfin's NFO saver on, a run followed by Jellyfin's own save shows the drift banner. With the saver
   off, it never appears.
4. *Fetch lyrics* off ⇒ no `fetch_lyrics` step in the run and no *Fetch* links. On ⇒ synced lyrics appear on
   the Tracks tab and on the phone (R322 FR-R322-7).
5. An artist with a music video in the music-video library has a Videos group linking to it. An artist without
   one has no group.

## Mockup

`design/app/album.html?a=salt-on-the-window` (full album, drift banner, fanart.tv candidates, lyrics),
`?a=foghorn-lullabies&tab=artwork` (no cover after a match), `design/app/artist.html?ar=harbour-lights`
(biography, Videos, artwork), `?ar=kvold` (no picture, no biography), `design/app/settings.html#mu-libcard`.

## Open questions

1. Does Jellyfin set anything on `Audio` items from `<track>` entries in `album.nfo` (research §9)? If not, the
   recording ids live in our table only, and the NFO keeps them for Kodi.
2. `cover.jpg` vs `folder.jpg` — Jellyfin reads both; lean `cover.jpg` (first in its list).

## Dev review (2026-09-28, against `main` `728f22ea`)

Buildable. Nine items; two need code the spec assumed existed (1, 2) and one Jellyfin call needs a flag (4).

1. **The artwork writer is `MediaItem`-typed.** `ArtworkDownloader.fetch(item)`, `check(item)` and `mediaDir()`
   dispatch on `MediaKind` (`media/ArtworkDownloader.kt:115, 162, 308`); a `MusicArtworkWriter` for
   `{album}/cover.jpg` and `{artist}/folder.jpg | backdrop.jpg | logo.png` is new code — but the per-asset
   lock is **path-level** (`isManual(imagePath)` / `markManual(imagePath)`, `:143-147`), so 133/151's locks
   work unchanged.
2. **The NFO writer dispatches on `MediaKind`.** `NfoWriter.buildXml` (`nfo/NfoWriter.kt:17-20`) → a separate
   `MusicNfoWriter` (album · artist), the same atomic `.tmp` + rename. 175's foreign rule is
   `PipelineStepOps.writeNfo` comparing the on-disk hash with the row's `nfoHash` (`media/PipelineStepOps.kt:217-235`),
   and `detectDrift` (`:471-479`) reads the same fields — hence 275's `nfo_written_at`/`nfo_hash` columns.
3. **Jellyfin reads it — confirmed in its source.** `AlbumNfoProvider` → `{album}/album.nfo`,
   `ArtistNfoProvider` → `{artist}/artist.nfo`; provider ids by element name (`musicbrainzalbumid`,
   `musicbrainzreleasegroupid`, `musicbrainzartistid`, `musicbrainzalbumartistid`). Jellyfin's own saver writes
   `<track><disc><position><title><duration>`, so `<track>` is in its vocabulary; whether its **parser** sets
   anything on `Audio` items from it is unconfirmed — open question 1 stands, test on the demo Jellyfin.
4. **The refresh call is deliberately non-recursive.** `refreshItem(base, token, id, full)` sends no
   `Recursive` (`auth/JellyfinClient.kt:685-697`). An album refresh must re-read `album.nfo` **and** the
   tracks' new `.lrc` sidecars → add `recursive: Boolean = false` (Jellyfin's `Recursive` query) and use it
   for albums only.
5. **Lyrics:** LRCLIB verified (research §3.5). The sidecar is `{track basename}.lrc`; the library's
   `SaveLyricsWithMedia` is on and Jellyfin's resolver picks it up on the refresh in item 4.
6. **The biography is a new outbound host.** Wikipedia's REST summary (`/api/rest_v1/page/summary/{title}`,
   the viewer's language, else `en`) and Wikidata's description, found through the artist's MusicBrainz URL
   relationships — `OutboundHttp` BACKGROUND, a descriptive User-Agent (Wikimedia asks for one), cached per
   artist per run.
7. **fanart.tv's response shape** (v3 `albums` as a map vs v3.2 as an array) — verify on the first call
   (research §9) and pin the version in the URL.
8. **Videos by artist (FR-277-9):** `MUSIC_VIDEO` rows carry the artist in `director` from 168's parse
   (`media/Scanner.kt:145`, `parseMusicVideoArtistTitle`) → match by normalised name or MusicBrainz alias ✓.
9. **Wire:** none.

## Build notes (2026-09-28)

Built on `main` after 276. Compiles (backend + admin); the music/config tests pass. **Not deployed**, so nothing has
been fetched or written against the household library yet, and open questions 1–2 stay open until the demo Jellyfin
run. The admin pages that show all of this are 278.

1. **Three run steps, seeded like 275's** (`MusicSteps.ARTWORK` `fetch_music_artwork`, `LYRICS` `fetch_lyrics`,
   `NFO` `write_music_nfo`), after `match_musicbrainz` and before the trailing wait/notify; all three run even when
   no film changed and never in a single-item run. `fetch_lyrics` is **filtered out of `effectivePipeline` while
   *Fetch lyrics* is off** (acceptance 4), so the pre-run dialog doesn't list it; a hand-started run with it off
   says *lyrics are off in Settings*.
2. **Covers (FR-277-1).** Matched albums only: the CAA's approved front at 1200 px by release-group
   (`/release-group/{mbid}/front-1200`; the 307 redirect is followed) → `{album}/cover.jpg` (open question 2 went
   with the lean). A locked path is never touched — the lock is 133/151's path-level one, so it works unchanged. A
   release-group with no front is flagged `coverMissingOnCaa` for triage, not an error. `missing` scope (the
   default) skips albums that already have a cover file; `all` re-fetches unlocked ones.
3. **Artist pictures.** With a fanart.tv key: `artistthumb` → `folder.jpg`, `artistbackground` → `backdrop.jpg`,
   `hdmusiclogo` → `logo.png` (v3 URL pinned; `albums` read as either shape, dev review 7). Without one:
   the Wikimedia Commons file from the artist's MusicBrainz `image` relationship, with its author · licence as
   `imageCredit`, which `artist.nfo` carries as a comment.
4. **Biographies (FR-277-6).** Wikidata sitelinks from the artist's MusicBrainz URL relationships → Wikipedia's REST
   summary lead in **en, da and fo** (all three stored; the page picks the viewer's language, else English), else
   Wikidata's description. Fetched once per artist (`all` refreshes), a descriptive User-Agent on every Wikimedia
   call. An admin-typed biography (`biographyEdited`) always wins and is never overwritten.
5. **NFOs (FR-277-4).** `album.nfo` for matched albums only: title, artists, year, type (`compilation` from the
   secondary types), the release-group and release ids, album-artist ids, label, the effective genres, one `<track>`
   per song **on disk** (a partial album lists what it holds). `artist.nfo`: name, sort name, id, type,
   `formed`/`disbanded` for a group and `born`/`died` for a person, disambiguation, biography, albums. Lowercase
   provider-id elements for Jellyfin plus Kodi's camel-case ones. Atomic `.tmp` + rename.
6. **175's foreign-NFO rule, and drift (FR-277-7).** A file whose hash is not the one written here is left alone
   unless `behavior.overwrite_nfo`, and the fields that differ are counted onto the album (`nfoDriftAt`,
   `nfoDriftFields`); *Save → NFO* / *Re-assert* always overwrites, because the admin asked. The page also asks on
   read (`albumDrift`), so Jellyfin's own saver rewriting a file between runs shows up without a run.
7. **Jellyfin refresh (FR-277-5, dev review 4).** `refreshItem` gained `recursive` (default false, so nothing else
   changes); each written or re-covered album is refreshed **recursively** so the tracks' `.lrc` sidecars are read,
   each changed artist non-recursively.
8. **Lyrics (FR-277-8, H6 → on).** LRCLIB `get` by artist · title · album · duration → `{track}.lrc` when synced,
   `{track}.txt` when only plain text exists, nothing when not found or instrumental. A song without lyrics is
   asked again after **30 days**, not every run. An existing sidecar is never overwritten; *Fetch missing lyrics*
   on an album (`POST /api/music/album/{id}/lyrics`) retries that album's songs now.
9. **H7 → no tag writing.** Nothing in this phase opens an audio file for writing.
10. **FR-277-9, the videos link:** `MusicVideoLinks.forArtist` matches `MUSIC_VIDEO` rows by 168's filename artist
    against the artist's name, sort names and aliases (letters and digits only); tested. The route that serves it
    is 278's artist page. **FR-277-10 → not shown** (the lean).
11. **Routes** (all under the admin session): album/artist artwork candidates · use · upload · clear · lock, the
    image files themselves (`/api/music/image/…`, private, short cache), the two NFO views with drift, album/artist
    save (with or without sync), album sync, and the biography editor.

## Amendment (2026-10-17) — an artist Jellyfin keeps no library folder for has no folder here (DEB-1645)

**What was wrong.** Jellyfin gives an artist that has no folder in the library a path inside **its own** metadata
store, `/config/metadata/artists/<name>`. `MusicIngest.localPath` passes any path outside the library's
`jellyfin_path` through unchanged (that fallback is for a library both containers see at the same path), so that
Jellyfin-container path is stored as the artist's folder. Inside jellystructure's container `/config` is
jellystructure's own config mount, where no such folder exists. So for every such artist:

- each `fetch_music_artwork` pass with a fanart.tv key tries to write `folder.jpg`, `backdrop.jpg` and `logo.png`
  there and fails (*"Failed to open /config/metadata/artists/…/folder.jpg.tmp with No such file or directory"*,
  19 warnings across 7 artists in one pass on 2026-10-16, DEB-1574), and asks fanart.tv again on the next run;
- `write_music_nfo` cannot write its `artist.nfo`, and the admin's *Upload* and *Use* on its Artwork tab fail with
  *That image couldn't be used*;
- `music.artist_images_missing` and the triage list's *no picture* items count it as work that can never be done.

**Creating that folder would not help**, and is not the fix: Jellyfin never reads jellystructure's `/config`, so a
picture written there lands where nobody looks.

Measured on a read-only copy of prod's DB (2026-10-17, ~17:20Z): of 377 artists, **335** have a folder under the
music library, **2** are credit-only (no path), and **40** carry a Jellyfin metadata path. Of those 40, 21 are
matched (18 show Jellyfin's own picture, 3 have none) and 19 are not. **16 of the 75** that
`artist_images_missing` counts are these artists. The 276 folder-backed artists with a picture file are unaffected,
so artist artwork as a whole works; only the folderless artists are stuck.

**FR-277-1a — An artist with no folder in the library has no folder here.** When Jellyfin reports an artist item
whose path does **not** lie inside its library's folder (the library mapping's `jellyfin_path`, when one is set),
the artist's `path` is **null**: it is treated exactly as FR-277-1 already treats a credit-only artist.

1. **A path already stored is cleared.** The scan's carry rule keeps an earlier folder when a sighting has none
   (*"a credit-only sighting never erases a folder an earlier scan saw"*). That rule stays for a credit-only
   sighting, but a stored path that lies outside the library's folder is not a folder an earlier scan saw: the
   first scan after this change sets it to null. Its `imageState` becomes what Jellyfin shows (`jellyfin`, or none);
   its backdrop and logo states become none. Its match, MusicBrainz id, biography and every other field are kept.
2. **What follows is the existing no-folder behaviour, unchanged:** no artwork download, no `artist.nfo`, no
   Jellyfin refresh for it from this step, not counted by `artist_images_missing`, not a *no picture* triage item,
   and the admin's Artwork tab shows its no-folder line instead of *Upload* and *Use*.
3. **The admin's no-folder line drops "only a credit"**, because it now covers both cases: *"This artist has no
   folder of their own in the library, so there is nowhere to put a picture."* Admin only, English only.
4. **Unchanged:** a library whose `jellyfin_path` is blank (both containers see it at one path); every artist whose
   path is inside the library's folder; the picture Jellyfin, Ravilo and the admin's lists show for any artist; the
   wire (`path` is already null for credit-only artists, so no client meets a new value).

**Not in this amendment:** giving a folderless artist a fanart.tv or Commons picture through Jellyfin's own image
API (`POST /Items/{id}/Images/{type}`). That is new code, and it would replace Jellyfin's own picture on the 18
artists that show one today, which viewers see. It is a separate decision.

*Since 2026-12-27* an `mb-` artist (a person MusicBrainz names with no Jellyfin row, `one-person-is-one-artist.md`
FR-1) is not folderless in this sense: it has a folder in jellystructure's data folder and gets a picture and a
biography (that file's FR-8, FR-9, DEB-11030). A folderless Jellyfin row is unchanged.

**Tests** (`linuxX64Test`, `dev.jellystructure.music`):

1. Ingest, library `jellyfin_path = "/media/music/"`: an artist at `/config/metadata/artists/X` gets a null path;
   one at `/media/music/X` gets the mapped local path; with a blank `jellyfin_path` a path passes unchanged.
2. Carry: a stored artist whose path is `/config/metadata/artists/X` and whose fresh sighting is the same item is
   left with a null path; a stored artist with a real folder seen again only as a credit keeps its folder.
3. `fetchArtwork` with a fanart.tv key does not call the artwork download for a matched folderless artist, and
   `writeNfos` writes no `artist.nfo` for it.
4. `artist_images_missing` and the triage *no picture* list leave it out.

**Acceptance** (QA, after a deploy and the first scan and `fetch_music_artwork` pass past it; `prod-backend` plus a
browser, no device). A read-only DB copy from before the deploy is the "before"; never name an artist in the
report.

1. The log of that `fetch_music_artwork` pass has no line containing `Failed to open /config/metadata/`.
2. Every artist whose Jellyfin path lies outside the music library has a null `path`; every artist that had a
   picture file before still has one; no `imageState` went from `file` to anything else.
3. `music.artist_images_missing` fell by the number of folderless artists with no picture (16 on 2026-10-17),
   give or take artists added or matched in between. Report both numbers.
4. In the admin, a matched folderless artist's Artwork tab shows the no-folder line with no *Upload*, and its
   picture in the artist list is the same as before. A folder-backed artist's Artwork tab is unchanged.
5. In Ravilo on the web, that folderless artist's page shows the same picture as before.


## Amendment (2026-12-04) — a live song gets the words, never the timing (DEB-7427)

**What was wrong.** FR-277-8 writes LRCLIB's synced lyrics whenever an entry answers within its length tolerance,
and never asks whether the timing belongs to *this* recording. On a live recording it almost never does: LRCLIB's
crowd copies the studio timing onto entries for live albums, so the length lookup matches while every line is late
or early. The owner reported a live album whose songs drift (DEB-7427). Measured on 2026-12-04 against a
read-only copy of prod's DB and LRCLIB:

- On that album, **all 4 synced sidecars carry a studio timing.** LRCLIB holds byte-identical timestamps on a
  version of a different length (a 252 s live song on a 164 s timing, whose last line sits at 2:41). Three came
  from LRCLIB entries made for the live album itself, and one came from the studio album through the search fallback.
- Across the library, there are **650 live songs with a synced sidecar: 591 written by jellystructure and 59 found
  there.** In a random sample of 60 of ours, **34 (57 %) share their exact timing with another LRCLIB entry
  whose length differs by more than 3 s**. One timing fits one length, so those are certainly wrong. The other 26
  cannot be told apart from a copy.

This is class 2 of the 2026-10-01 lyrics research (`research-reports/music-lyrics-that-do-not-belong-2026-10-01.md`,
idea C). The owner chose (DEB-7427, 2026-12-04) the rule below over keeping the timings that are not provably
copied: *rather nothing than something wrong*, and words without timing cannot drift.

**FR-277-8a — A live song gets the words, never the timing.** A song is *live* when its shown version set (292,
`MusicVersions.of`) matches Live, which means Live or Session, from **any** source: MusicBrainz, the title, or the
owner's tick. 292's `matches(LIVE)` is the one test. Give `MusicVersions.Answer` a `wordsOnly` property beside
`blocksLyrics`, so every reader asks the same function. `blocksLyrics` still comes first: an instrumental live
song, a no-words piece or a `BLOCKED` song gets nothing, as today.

1. **A new lookup.** When LRCLIB answers a live song with synced lyrics, `fetch_lyrics` writes `{track}.txt` and
   never `{track}.lrc`. The text is LRCLIB's `plainLyrics` when it is not blank. Otherwise it is the synced text
   with its timing removed (item 3). The track records `lyricsState = plain`, `lyricsSource = lrclib`, the LRCLIB
   id, the hash of what was written as today, and a new `lyricsWordsOnly = true` (track JSON, no migration).
2. **What is already on disk.** On every `fetch_lyrics` run, a live song whose sidecar is a `.lrc` or `.elrc`
   that jellystructure wrote is converted: its source is `lrclib` and the file's hash still matches `lyricsHash`.
   The run writes `{track}.txt` from that file by item 3's rule (no LRCLIB request), deletes the `.lrc`/`.elrc`,
   and records `plain`, the new hash and `lyricsWordsOnly = true`. If a `.txt` that is not ours is already there,
   the run only deletes our `.lrc` and keeps their `.txt`. Every album touched is refreshed in Jellyfin
   recursively, as FR-277-8's refresh already does, and its History says *Timing removed from {n} live songs —
   the words are kept*. **A sidecar jellystructure did not write is never touched:** source `found`, or a hash
   that no longer matches.
3. **Removing the timing** is one pure function in commonMain, tested on its own:
   - Drop the ID-tag lines (`[ar:…]`, `[ti:…]`, `[al:…]`, `[au:…]`, `[by:…]`, `[length:…]`, `[offset:…]`, `[re:…]`,
     `[ve:…]`, `[#:…]`).
   - Drop every `[mm:ss]`/`[mm:ss.xx]` line tag and every enhanced-LRC `<mm:ss.xx>` word tag.
   - A line carrying several line tags appears once per tag, in time order. Blank lines between verses are kept,
     and leading and trailing blank lines are trimmed.
4. **The way back is the owner's Live tick.** When a song stops being live, because the owner unticks Live or
   Session or because a run no longer finds it automatically, the change clears its `lyricsCheckedAt`, the same
   way 292's `afterChange` already does for a song that stops being Instrumental. On the next run, a song with
   `lyricsWordsOnly = true` whose `.txt` is still ours (hash matches) is asked LRCLIB again:
   - a synced answer writes `.lrc`, deletes our `.txt` and sets `lyricsWordsOnly = false`;
   - a plain-only answer keeps the `.txt` and sets `lyricsWordsOnly = false`;
   - no answer keeps everything as it is.

   This is FR-277-8's one exception to *an existing sidecar is never overwritten*, and it applies only to a file
   this rule wrote. Ticking Live back converts the song again (item 2).
5. **Unchanged:**
   - studio songs, and every song that is not live;
   - the 30-day retry;
   - 292's Instrumental, no-words and *Remove the lyrics* rules;
   - embedded lyrics, and sidecars jellystructure did not write;
   - Ravilo's lyrics route (Jellyfin first, then our sidecar), which now finds words and shows them as plain body
     text (R322 FR-R322-7);
   - the admin's Tracks tab, which shows *plain ✓* as for any plain song;
   - the wire: no DTO is added, removed or retyped.

**Not in this amendment:**
- dropping a studio song's timing that LRCLIB shares with another length (the research's idea C for every song);
- the 59 live songs whose synced sidecar jellystructure did not write;
- a per-song *this timing fits* lock (the research's idea D). Unticking Live is the override for now.

**Tests** (`linuxX64Test`, `dev.jellystructure.music` and the commonMain model):

1. The strip function covers:
   - ID tags dropped, line tags and word tags removed;
   - a line with two tags appearing twice in time order;
   - verse gaps kept;
   - a text with no tags passing through unchanged.
2. `MusicVersions.of`'s `wordsOnly` covers:
   - true for Live from MusicBrainz, from the title, from the owner's tick, and for Session alone;
   - false when the owner removed an automatic Live;
   - false for a studio song;
   - `blocksLyrics` winning for a live instrumental.
3. `fetchLyrics` with a fake LRCLIB answer for a live song with a synced entry writes `.txt` (`plainLyrics` when
   present, stripped synced text when not), no `.lrc`, and `lyricsWordsOnly = true`. A studio song still gets `.lrc`.
4. The conversion covers:
   - a live song with our `.lrc` (hash matches) ends with `.txt`, no `.lrc`, and its album refreshed;
   - a `found` `.lrc` and an edited one (hash differs) are left byte-identical;
   - a live song with our `.lrc` and someone else's `.txt` loses only the `.lrc`.
5. The way back covers:
   - unticking Live clears `lyricsCheckedAt`;
   - the next run with a synced answer replaces our `.txt` with `.lrc`;
   - a `.txt` that is not ours, or was edited, is never replaced.

**Acceptance** (QA, after a deploy and the first `fetch_lyrics` run past it; `prod-backend` plus a browser for
the admin, no device). A read-only DB copy from before the deploy is the "before". **Never name an album, an artist or a song in
the report.**

1. **The reported album:** the album in DEB-7427's link.
   - The 4 songs that had synced lyrics show *plain ✓* on the Tracks tab.
   - On disk, each has a `.txt` with the words and no `.lrc`.
   - The 5 songs that were plain before are byte-identical.
2. **What every client is served:** for each of those 4 songs, `GET /api/tv/music/track/{id}/lyrics` with a QA
   device token answers `plain` and no `synced`. That route feeds every Ravilo client, and R322's plain lyrics
   are body text with no lit line. Corrected 2026-12-04: the browser is not the place to check this, because
   Ravilo on the web has no music player at all (its `MusicEngine` is a `supported = false` stub).
3. **The library:**
   - live songs whose `.lrc`/`.elrc` jellystructure wrote: 0 (591 before);
   - live songs with a `found` synced sidecar: unchanged (59 on 2026-12-04);
   - songs that are not live and have a synced sidecar: unchanged, give or take songs added in between.

   Report each before and after.
4. **The override:**
   - On one of the album's songs, untick Live in the admin and press *Fetch missing lyrics* on the album. That
     song's `.lrc` comes back.
   - Tick Live again and run *Fetch missing lyrics* once more. It is words only again.
   - The album ends as it started (QA may induce this reversible state, and must undo it).


## Amendment (2026-12-07) — Discogs fills a cover or an artist picture no other source has (DEB-7916)

**What the owner asked.** An album's Discogs page showed a cover that jellystructure never fetched, and the owner asked
for Discogs lookups *"for fanart etc"* (DEB-7916, 2026-12-07). After the investigation note on that task, the owner
chose all of it: an automatic fallback and Discogs picks on the Artwork tabs (comments `b8ac6d52`, `f0338533`). The
owner also settled the licence question: *"we should be fully fine in downloading images from discogs"*.

**What happens today.** FR-277-1 takes an album's cover from the Cover Art Archive alone, keyed by release-group. An
artist's picture comes from fanart.tv with a key, and from Wikimedia Commons only **without** one
(`MusicMediaService.fetchArtwork`). So with a fanart.tv key set, an artist fanart.tv has no picture for never reaches
Commons. Measured on a read-only copy of prod's DB and the live APIs (2026-12-07):

- The reported album is matched (from its tags), and the CAA answers 404 for both its release-group and its release.
  MusicBrainz links the **release** to a Discogs release. We never see that link, because album URL relationships
  are read from the **release-group** only, and MusicBrainz files a Discogs *release* link on the release (a
  Discogs *master* link sits on the release-group).
- Albums: 8 matched albums have no cover. 3 of them carry a Discogs release link on MusicBrainz, and none carries a
  master link on the release-group. The other 46 coverless albums are unmatched or waiting on the admin, and no
  source keyed on a match reaches them. **Not in this amendment:** a Discogs *search* by artist and title for them.
  Discogs lists every pressing separately, and a compilation is where a title match would be wrong most often.
- Artists: 77 matched artists with a folder have no picture. **67 of them carry a Discogs link** on MusicBrainz, and
  10 of those also carry a Commons `image` link that is never tried today.
- Discogs refuses every API call without authentication (`GET /releases/{id}` answers 401). A free **personal
  access token** is enough, at 60 requests a minute.

**FR-277-1b — The picture chain, one source at a time.** Each asset tries its sources in this order. A source is
asked only when every earlier one has nothing for that asset, and the first image found is the one written:

| Asset | 1 | 2 | 3 |
|---|---|---|---|
| Album cover (`cover.jpg`) | the CAA's approved front for the release-group (unchanged) | — | Discogs (FR-277-1c) |
| Artist picture (`folder.jpg`) | fanart.tv `artistthumb` (with a key) | Wikimedia Commons, through the artist's `image` relationship, **now also when a fanart.tv key is set** | Discogs (FR-277-1c) |

Backdrop and logo stay fanart.tv only. Everything FR-277-1 and FR-277-1a say about locks, the `missing`/`all`
scopes, folderless artists and Jellyfin refreshes holds for every source. The record says which source wrote the
file: `coverSource = "discogs"` on an album, `imageSource = "discogs"` on an artist.

**FR-277-1c — Discogs as the last source.** It needs a Discogs personal access token (FR-277-1d). With no token,
nothing in this amendment calls Discogs, and the chain behaves as before (apart from Commons in FR-277-1b).

1. **Only through MusicBrainz's own link.** Discogs is never searched.
   - **An album** uses the Discogs **release** linked from its matched release's URL relationships. jellystructure
     reads those relationships (`/release/{mbid}?inc=url-rels`) only for an album the CAA had no front for, and
     keeps the release id on the album. Without a release link, it uses the Discogs **master** linked from the
     release-group (`urls["discogs"]` when that URL is a master).
   - **An artist** uses the Discogs **artist** linked from its own URL relationships (`urls["discogs"]`).
   - The id is the number after `/release/`, `/master/` or `/artist/` in the URL, ignoring any slug after it.
2. **Never for MusicBrainz's special-purpose artists.** That means *Various Artists*
   (`89ad4ac3-39f7-470e-963a-56509c546377`), *[unknown]* (`125ec42a-7229-4250-afc5-e057484327fe`) and the rest of
   MusicBrainz's published list (`musicbrainz.org/doc/Style/Unknown_and_untitled/Special_purpose_artist`), kept as
   one constant. Their Discogs page is a placeholder, not a picture of anyone.
3. **The image** is the entry in the answer's `images[]` whose `type` is `primary`, else the first. With no images,
   the asset stays without a picture.
4. **Pacing.** One Discogs request a second, image downloads included, under phase 183's outbound pacing, with a
   User-Agent that names jellystructure and its version (Discogs refuses generic ones). A 429 ends Discogs for the
   rest of the pass, with one log line. A 404 or an answer with no image is recorded as a known failure, the way the
   CAA's 404 is, so the scheduled pass does not ask again every six hours. A release MusicBrainz links to no Discogs page is
   recorded the same way, so the scheduled pass does not read its relationships every six hours either.
5. **Discogs is the last resort, so better sources take over.** An unlocked album whose cover came from Discogs,
   or an unlocked artist whose picture came from Discogs, counts as *missing* to the earlier sources on every
   pass. When one of them has an image, it replaces the Discogs one. A locked file is never replaced: *Use* and
   *Upload* lock as before (FR-277-2).
6. **Triage and the step's summary.** A matched album with no cover after all of this stays in triage. The text
   becomes *"No cover on the Cover Art Archive or Discogs"*. With no Discogs token, the text is unchanged and adds
   *"A Discogs token in Settings → Music providers can fill some of these."* The `fetch_music_artwork` summary adds
   `"<n> from Discogs"` when that count is above zero.

**FR-277-1d — The token, beside the fanart.tv key.** Settings → Music providers gets a Discogs row shaped like the
fanart.tv row:

- a password field with *Remove*, and the line *"A key is saved."* or *"Without a token, Discogs is not asked."*;
- a link to `https://www.discogs.com/settings/developers` (*Get a personal token*);
- the row's dot from a key check, `GET https://api.discogs.com/oauth/identity` with the token: 200 is OK, 401 is
  refused, and anything else is no answer. Real Discogs calls record their answer, as fanart.tv's do.

The token is stored as `api_keys.discogs_token` in the config. The admin's providers answer gains
`discogsTokenSet`, and its save request gains an optional `discogsToken`. Both are added fields, and nothing is
removed or retyped. The token is never sent to a client.

**FR-277-2a — Discogs on the Artwork tabs.** The album's tab gains a group **Candidates · Discogs** after
fanart.tv. It shows every image of the Discogs release, or of the master when there is no release link, each with
*Use*, exactly like the CAA and fanart.tv tiles. The artist's tab gains the same group with the Discogs artist's
images. *Use* writes and locks the file, and sets the source to `discogs`. The group's empty lines:

- no token: *"Add a Discogs token in Settings → Music providers to see Discogs images."*;
- no link: *"MusicBrainz links this album to no Discogs release."* (on an artist: *"…links this artist to no
  Discogs page."*);
- a link with no images: *"Discogs has no image for this release."*

The CAA-missing note above the candidates (`MusicAlbum.kt`) keeps its *Upload…* button, and its text names Discogs
as well when the Discogs group has images. These reuse the existing `mu-sec` group heading and the `artGrid` tiles the other
sources use. There is no new component and no design round.

**Unchanged:** Ravilo and every client. A cover or artist picture is a file in the folder whichever source wrote it,
and `/api/tv/image/music/*` serves it as before. No wire field a client reads changes.

**Tests** (`linuxX64Test`, `dev.jellystructure.music`; a fake HTTP layer, no network):

1. The URL parser: `/release/1234567`, `/release/1234567-Some-Title`, `/master/765432-…` and `/artist/12345-Name`
   give the type and the number. A URL of any other shape gives nothing.
2. Album chain: the CAA answers 404, the release has a Discogs release link, and the token is set → `cover.jpg` is
   written from the `primary` image, with `coverSource = "discogs"`. Without the token, Discogs is not called. When
   the CAA has a front, Discogs is not called.
3. Album fallback to the master: no release link, and the release-group's `discogs` URL is a master → the master's
   image is used.
4. Artist chain: a fanart.tv key with no thumb → Commons is tried (FR-277-1b). With no Commons link either → the
   Discogs artist's image is written with `imageSource = "discogs"`. The *Various Artists* MBID is never sent to
   Discogs.
5. Takeover: an unlocked album with `coverSource = "discogs"` whose CAA now has a front gets the CAA file in the
   `missing` scope. A locked one does not.
6. Pacing and failures: a 429 stops Discogs calls for the rest of the pass. A 404 is recorded and skipped by the
   next scheduled pass, and *Fetch covers* asks again.
7. The key check: 200 → OK, 401 → refused, 500 → no answer.

**Acceptance** (QA, after a deploy, with the owner's Discogs token saved in Settings and one `fetch_music_artwork`
pass; `prod-backend` plus a browser for the admin, no device). A read-only DB copy from before the deploy is the
"before". **Never name an album or an artist in the report.**

1. **The reported album** (the one linked on DEB-7916) has a `cover.jpg` whose source reads Discogs. Ravilo on the
   web shows that cover on the album's page and in the album list.
2. **The library:**
   - matched albums with no cover fell by the number that carry a Discogs release link (3 on 2026-12-07);
   - matched, folder-backed artists with no picture fell (77 on 2026-12-07; up to 67 carry a Discogs link, and 10
     have a Commons link);
   - no album or artist that had a file before has a different file now, except where a Discogs file gave way to
     an earlier source.

   Report each before and after.
3. The *Various Artists* artist has no Discogs picture.
4. In the admin, the album's Artwork tab shows the Discogs group with its images. Pressing *Use* on a different
   Discogs image changes the cover and locks it. Then *Clear* returns the album to the state before *Use* (QA may
   induce this reversible state, and must undo it).
5. Settings → Music providers shows the Discogs row with a green dot.

## Amendment (2026-12-29) — an uploaded picture may be WebP, and `cover.jpg` is always a JPEG (DEB-11492)

**What is true today.** The album's upload tile says *JPG or PNG, square*, so an admin never tries WebP. An install
outside the household asked for WebP on DEB-11492. The server does accept WebP already, and also GIF and SVG. It
checks only the file's signature and writes the bytes unchanged as `cover.jpg`, or as the artist's `folder.jpg`,
`backdrop.jpg` or `logo.png` (`MusicMediaService.writeImage`). So a PNG or WebP upload today is a file whose format
does not match its name. When *Embed cover* is on (phase 284), those bytes go into every song, and many players
cannot show a WebP picture inside an audio file.

**FR-277-U1 — An upload takes JPEG, PNG and WebP, and the file holds the format its name says.**

1. **What is accepted.** The album's cover upload and the artist's picture, backdrop and logo uploads accept JPEG,
   PNG and WebP. Any other file (GIF, SVG, or not an image) answers 400 and changes nothing. The admin's toast then
   says *Use a JPG, PNG or WebP picture*.
2. **What is written.** A picture already in the format of the file it is written to is written byte for byte.
   Any other picture is converted first:
   - for `cover.jpg`, `folder.jpg` and `backdrop.jpg`, to a JPEG at high quality and the same pixel size;
   - for `logo.png`, to a PNG, keeping transparency.

   If the conversion fails, the upload answers 400 and the file already there is left as it was.
3. **The admin.** The album's upload tile reads *JPG, PNG or WebP, square*. The album and artist file pickers offer
   those three (`accept="image/jpeg,image/png,image/webp"`).
4. **Nothing else changes.** The lock (FR-277-2), the history line, the Jellyfin refresh and the file names stay as
   they are. This amendment does not change pictures fetched from a source (Cover Art Archive, fanart.tv, Wikimedia
   Commons, Discogs).

**Tests** (`linuxX64Test`):

1. A WebP and a PNG upload to an album each leave a `cover.jpg` whose signature is JPEG, at the source's pixel size.
2. A JPEG upload is written byte for byte.
3. A WebP logo becomes a PNG with its alpha kept.
4. A GIF, an SVG and a truncated WebP each answer 400 and leave the existing `cover.jpg` unchanged.

**Acceptance** (QA after a deploy; `prod-backend` and a browser). Upload a WebP picture as the cover of one album the
QA seat picks. In the admin and in one Ravilo client the cover shows, and the album folder's `cover.jpg` is a JPEG
(`file` on the host says so). Then put the album's previous cover back: QA may induce this reversible state, and
must undo it. Never name the album in the report.
