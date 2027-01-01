# Phase 276 — MusicBrainz is the second provider: the match ladder, Find match…, lock and clear

## Scope

Written 2026-09-28 from `specs/design-brief-music-in-the-admin-2026-09-27.md` (§B1, §B2, §E2, §H2, §H5), the
research report §3.1–§3.3 and §4.3, and the mockups `design/app/album.js` (the Find match… panel) and
`design/app/settings.html#sect-musicprov`. **Dev-reviewed 2026-09-28 against `main` `728f22ea`** (below). Builds on
**275**. Numbering: see 275. Amended 2026-09-28 (the providers card's Save), 2026-10-17 (a track with no track
number) and 2026-12-26 (Find match… re-reads MusicBrainz and says when it failed, DEB-10751), all at the end.

## Decisions (round 1 — leans; not yet answered)

| # | Question | Lean |
|---|---|---|
| H2 | How a candidate's fit is shown | **A sentence** (*2 of 2 tracks agree on position and length (partial album)*); the per-track table is the alternative |
| H5 | Where the providers card lives | **Settings → Connections**, after the public address. The alternative is Download tools, after Bazarr |

## Requirements

**FR-276-1 — The model.** An album is a MusicBrainz **release-group**. The match also picks one **release**
(for the track count, label, country and date), and each track gets a **recording**. Artists are MusicBrainz
**artists**. The ids go to 277's NFO writer as Jellyfin's `MusicBrainzReleaseGroup`, `MusicBrainzAlbum`,
`MusicBrainzAlbumArtist`, `MusicBrainzArtist` and `MusicBrainzTrack` keys.

**FR-276-2 — A paced client.** One request per second per IP (MusicBrainz's rule — a fixed ceiling, not
learned). The `User-Agent` names jellystructure, its version and `[musicbrainz].contact`. A **503** backs off
and retries. Responses are cached for the run. It shows on Activity's pacing card as *MusicBrainz · now 1.0/s ·
ceiling 1.0/s · fixed by MusicBrainz*. AcoustID gets its own row (3/s).

**FR-276-3 — The ladder, per album** (`match_musicbrainz`, a run step after `scan_music`):

1. **Ids already in the tags** (Jellyfin `ProviderIds`) — taken as they are.
2. **Text search** — artist + album + year from the tags and folder. Each candidate release-group is scored on
   its releases' track lists **against the tracks on disk**: position and length (±3 s) per track, with a
   **partial album** being normal (the household holds 1–9 tracks of most albums).
3. **Pick** when the top candidate clears the bar and leads the second by a clear margin. Otherwise the album is
   **needs you** (candidates stored) or **unmatched** (nothing above the bar).
4. **AcoustID** (only with `[api_keys].acoustid_client_key`): `fpcalc` on the album's tracks → recordings →
   the release-group that holds them. It runs only when rungs 1–3 did not decide, never on every album.

A failed lookup **never blanks a good match** (131/183's rule). A **locked** album is skipped. Scope `missing`
retries only unmatched, unlocked albums. Artists are matched through their albums' album-artist credits, with
`inc=genres+url-rels+aliases`.

> **Amendment, 2026-12-27 (DEB-10996).** A credit text that joins several people (*A & B*, *A, B*) is no longer
> matched as a whole to its first name: each person in MusicBrainz's credit is one artist, by id
> ([`one-person-is-one-artist.md`](one-person-is-one-artist.md) FR-1).

**FR-276-4 — Find match… (the album page's panel).** A side panel with:

- **The query** — artist · album · year, pre-filled from the folder and editable. A MusicBrainz release-group URL
  can be pasted. *Search* shows *Searching MusicBrainz…* with the one-request-a-second reason.
- **Candidates** — thumb · title · artist · type badge · *first released* · score, plus the fit (H2). A candidate
  where **no** track agrees is shown, marked red, and **cannot be used** (*No track agrees with that candidate*).
- **Releases** of the chosen candidate — country · date · label · format · track count · how many of our tracks
  agree. The best-agreeing release is **preselected** and marked *best*.
- **Identify by sound** — *Run fpcalc on N tracks* → the result as one sentence (*2 of 2 tracks identified → 1
  release-group*). Without an AcoustID key the block says *Add an AcoustID key in Settings to identify by sound*,
  with a link. It is never greyed.
- **Use this match** / **Use and lock** / Cancel. Both are disabled until a candidate is chosen. After use, the page
  says what happens next: *Cover, genres and album.nfo will be fetched on the next run — or Run now*.

**FR-276-5 — Per-track recordings.** A track whose recording belongs to a **different release** (a single's
version on the album, say) is marked on the Tracks tab. *Match this track…* offers that artist's recordings of
the title with length and position, and *Use* fixes that one track.

**FR-276-6 — Lock and clear.** *Lock match* makes every later run leave the album alone (*Locked · won't be
re-matched*). *Clear match* forgets the ids, and the fields the match filled stay until the next run.
**Re-pull → From MusicBrainz** is disabled while the album is locked, with the reason in a tooltip — the one
place a disabled control is right, because the action exists. Bulk actions do the same on a selection
(278 FR-278-3).

**FR-276-7 — Genres from votes.** MusicBrainz's community genre votes on the release-group (album) and artist.
The album's genres are **the top four with at least 3 votes and at least a tenth of the top genre's votes**. The
admin can tick or untick any of them, and that override survives runs. Unmatched albums show the files' own genre
tags until matched. English names only (no provider localisation exists).

**FR-276-8 — The providers card.** Named **Metadata providers** once 281 adds the book rows. One row per
provider, each with a status dot, a last-call line and *Test*, plus *Test all*:

- **MusicBrainz** — no key; **Contact** (required: *MusicBrainz requires a contact in the request header — an
  e-mail or a URL*); the rate as a sentence, not a field.
- **Cover Art Archive** — nothing to configure (277).
- **AcoustID** — optional client key, with the *acoustid.org/new-application* link and what is lost without it.
- **fanart.tv** — optional project key; without it *artist pictures come from Wikimedia Commons only* (277).
- **Lyrics · LRCLIB** — no key; the *Fetch lyrics* switch (277 FR-277-8).

The card names its providers (the admin registers with them) — unlike anything a viewer reads.

**FR-276-9 — Config.** `[musicbrainz] { enabled, contact, rate_per_sec = 1.0 }`; `[api_keys]` gains
`acoustid_client_key` and `fanart_tv_key`, both optional.

## Acceptance

1. A dry run of the ladder over the household's 30 albums **before any UI** (research §9): report how many
   rung 2 decides, how many need you, and how many only AcoustID can place.
2. An album with two equally fitting candidates is *needs you*. Find match… preselects the best release of the
   chosen candidate, and *Use and lock* locks it.
3. A candidate with no agreeing track cannot be used.
4. With no AcoustID key, Find match… shows the one-line link and never a disabled fingerprint button.
5. The pacing card never shows MusicBrainz above 1.0/s. A forced 503 backs off and the run finishes.

## Mockup

`design/app/album.html?a=low-tide-radio&find=1` (needs you), `?a=summer-hits-2004` (a compilation),
`?a=kvold` (unmatched — the fence's *AcoustID key: not set* switch shows the no-key block),
`?a=glass-birds` (a track from a different release), `?a=myrkrid-og-ljosid` (locked);
`design/app/settings.html?tab=connections#sect-musicprov`; `design/app/activity.html` (pacing rows).

## Open questions

1. The pick margin and the bar — numbers after the dry run (acceptance 1), not before.
2. Does a pasted MusicBrainz *release* URL (not a release-group) resolve to its group and preselect that release?
   Lean: yes.

## Dev review (2026-09-28, against `main` `728f22ea`)

Buildable. Nine items; no blocker. The dry run (acceptance 1) is the first build step.

1. **Rate limiter:** `TmdbRateLimiter` is a `private class` inside `tmdb/TmdbClient.kt` (AIMD, `:47-110`).
   MusicBrainz's ceiling is **fixed** at 1/s (research §3.2), so the music client needs a fixed-rate bucket
   with the same 503 back-off — extract a small `RateLimiter(rate, burst)` both can use rather than a second
   copy. The `User-Agent` is `jellystructure/{version} ( {[musicbrainz].contact} )`.
2. **Pacing card:** the health JSON carries one `tmdb_pacing` object (`server/Server.kt:408-412`,
   `TmdbPacingStats`) → add `musicbrainz_pacing` and `acoustid_pacing` (admin-only JSON, additive); Activity
   renders the rows.
3. **AcoustID's fingerprint is not the one we compute.** `FfmpegRunner.computeFingerprint` runs `fpcalc -raw
   -length 120` and returns ints (`media/FfmpegRunner.kt:528-535`); AcoustID wants the **compressed** string
   plus the duration → a second helper (`fpcalc -json <file>`, no `-raw`), same `nice`/`ionice` and
   `ProcessGate` wrapping.
4. **Lock and clear:** 174's `tmdbMatchLocked` + `TmdbMatchLock.kt` are per `MediaItem`; `match_locked` on
   `music_album` (FR-275-1) carries the same meaning; *Re-pull disabled while locked* copies
   `ui/MediaDetail.kt`'s idiom.
5. **Config:** `ApiKeys` has three fields (`config/AppConfig.kt:343-347`) → add `acoustid_client_key`,
   `fanart_tv_key`; a `MusicBrainzConfig(enabled, contact, ratePerSec)` on `AppConfig` as `[musicbrainz]`;
   `ui/Settings.kt`'s `sect-apikeys` card (`:98`) gains the two keys; the providers card is a new
   `data-tab="connections"` section after `sect-public` (`:171`) — H5's lean.
6. **Genres:** a separate `music_genre(name, mbid)` list, never 271's `GenreCatalog` (TMDB ids); the admin
   override survives runs as `genres_override` JSON on the album.
7. **The dry run first** (acceptance 1): a one-off over production's 30 albums before any UI; its result sets
   the bar and margin (open question 1).
8. **A pasted release URL** resolves to its group with `/release/{mbid}?inc=release-groups` and preselects
   that release (open question 2: yes).
9. **Wire:** none.

## Build notes (2026-09-28)

Built on `main` after 275. Compiles (backend + admin), and the music/config/plan tests pass (the ladder is tested
end to end against a fake MusicBrainz). **Not deployed.**

1. **Acceptance 1 — the dry run, done first** (read-only, 1 request/second, a script mirroring rungs 1–3 over the
   household's 30 albums, numbers only): **rung 1 decides 0** (no MusicBrainz ids in any file), **rung 2 decides
   24 of 30** — every one with its best candidate strictly ahead of the second on agreeing tracks and a search score
   of 100 — **0 need you**, **6 unmatched** (3 with no candidate at all, 3 whose candidates agree on no track): the six
   only AcoustID can place. Most albums on disk hold one or two tracks.
2. **The pick rule (open question 1, from that run):** the best candidate agrees on ≥ 1 track *and* ≥ half the
   tracks on disk, has a search score ≥ 80, and agrees on more tracks than the second. A tie → *needs you*; a
   candidate agreeing on nothing is never used. Agreement = same disc (none = disc 1) and position, length within
   ±3 s, or the same title when a length is missing. The best pressing of a release-group is the one agreeing on most
   tracks, then an official one, then the track count closest to the folder's highest position.
3. **Rungs as built.** 1: Jellyfin's `MusicBrainzReleaseGroup` / `MusicBrainzAlbum` ids. 2: `releasegroup:"…" AND
   artist:"…"` (title-only if the artist finds nothing), the top three candidates each browsed once for up to 25
   pressings with track lists. 4 (with a key only): up to four tracks fingerprinted (`fpcalc` without `-raw` — the
   compressed form; a new `FfmpegRunner.acoustIdFingerprint`), AcoustID by POST at ≤ 3/s, votes on release-groups;
   the sound's own pick wins when one release-group holds at least half the fingerprinted tracks, even if lengths
   differ (another cut of the same recordings).
4. **No answer is not "nothing".** The client's list calls return null when MusicBrainz did not answer and empty when
   it found nothing; only the latter unmatches. A run leaves an album it could not reach exactly as it was (tested).
5. **Scopes.** `missing` (default): unmatched, unlocked albums **not tried in the last day** — prod runs the pipeline
   hourly and an unmatched album costs ~4 requests a try — *needs you* waits for the admin. `all`: every unlocked
   album; a matched one is **refreshed from its own ids**, never searched again. *Match now* on a selection ignores
   the day.
6. **Applying a match** writes the album (release-group, chosen release as country · date · label · format · track
   count · CAA front flag, types, genre votes, URL relationships, MusicBrainz credits), each track's recording and
   release-track id with `agrees` / `disagrees` against the release (FR-276-5; a hand-picked recording is kept), and
   every album and track artist whose name pairs with a MusicBrainz credit (type, country, life span, disambiguation,
   aliases, genre votes, URL relationships). A locked or already-matched artist is left alone.
7. **Clear match locks** (deviation, 174's rule): it forgets the ids and the tracks' recordings, keeps the fields the
   match filled, and sets the lock — otherwise the next run would find the same wrong album again. The note says so.
8. **No job-queue lane.** Matching runs inline in the step, or in one background pass from *Match now*, one pass at a
   time; the rate limit makes a parallel lane pointless. `/api/music/status` carries the pass's progress.
9. **Pacing:** a fixed-rate limiter per host (MusicBrainz 1/s, AcoustID 3/s); 183's AIMD limiter is untouched.
   `/api/health` gains `musicbrainz_pacing` and `acoustid_pacing`; the `no_tmdb_match` webhook gains
   `music_unmatched` (its firing rule stays film/series-only, FR-275-6).
10. **Config and the card (FR-276-8/9):** `[musicbrainz] {enabled, contact, rate_per_sec}` (blank contact sends the
    project's page — MusicBrainz accepts an application URL), `[api_keys] acoustid_client_key / fanart_tv_key` (masked
    on read), `[music] fetch_lyrics` (277). The **Metadata providers** card in Settings → Connections saves through
    `PUT /api/music/providers`; the general Settings save keeps the stored values, since its form model has no such
    fields (273's pattern). *Test* for MusicBrainz is one lookup of its own fixed *Various Artists* entity.
11. **Routes** (`/api/music/…`): `status`, `match`, `album/{id}/search | releases | identify | use | lock | clear |
    genres`, `track/{id}/recordings | recording`, `providers`, `providers/test/{name}`. Their shapes live in
    `commonMain` (`model/MusicApi.kt`) so the admin decodes the same classes. The Find match… panel itself is 278's.

## Amendment (2026-09-28) — the providers card has no Save of its own

**What was wrong.** Build note 10 gave the **Metadata providers** card its own *Save providers* button (and 281 added
a second, *Save audiobook providers*). Every other setting on the page is saved by the one **Save** at the top of
Settings; two card-local buttons meant a change typed into the card and followed by the top Save was silently not
saved. Owner decision: configuration is only ever saved through the top Save.

**FR-276-8, amended.** The card has **no Save button**. The page's Save sends, in order: `PUT /api/config`, then —
only if that succeeded — `PUT /api/music/providers` and `PUT /api/audiobooks/providers` (one after the other, since
each rewrites `config.toml`), each **only when something in its half of the card changed** against what the card was
rendered from, so an untouched card never overwrites a value saved elsewhere. A failed provider write reads *Saved,
except the Metadata providers — couldn't save those.* in the page's message line. *Remove* on a key still marks it
for removal; the key goes when Save is pressed (*The AcoustID key goes when you press Save.*). After a save the card
re-reads, so *A key is saved.* and the status dots are the server's.

**The fanart.tv row says where the key comes from** (same day, owner). Like AcoustID's *Get a client key*, it links
*Get a project key* → `https://fanart.tv/get-an-api-key/#project` and says how: *Free. Sign in to fanart.tv (or create an
account), open Get an API key, and request a key under Project API Keys. Paste it here and press Save: the key is then
tried against fanart.tv, and the dot turns green only when fanart.tv accepts it.* (fanart.tv issues project and personal
keys on that page. The household's saved key was answered 200 both as `api_key` and as `client_key`, so the card makes
no claim about which kind works — it tries the key and says what fanart.tv answered.)

**A green dot means the provider accepted the key** (same day, owner: *both a personal and a project key just showed a
green icon when added — I want to be fully sure it works*). Until now the three keyed rows — AcoustID, fanart.tv,
Google Books — turned green the moment a key was saved, and AcoustID's *Test* answered *Key saved — it is checked on
the first fingerprint* without calling anything. Now:

- **Each keyed row has *Test*, and it is one real request with the saved key** — fanart.tv: the v3 music endpoint for a
  widely-covered artist (fanart.tv checks the key before the artist: a bad key is `401 {"error":"invalid API key"}`, an
  unknown artist `200 {}`); AcoustID: a lookup by AcoustID's documented example track id (a bad key is `400` error
  code 4); Google Books: one volume search (a bad key is `400 API_KEY_INVALID`, a key barred from the Books API `403`).
  Routes: `POST /api/music/providers/test/{fanart|acoustid}`, `POST /api/audiobooks/providers/test/googlebooks`, both
  answering `{result, check}`.
- **The dot is the answer:** green = accepted · red = refused (with the provider's own reason) · amber = no answer
  (a 5xx, a 429, no connection — *so the key is untested*) · grey = no key, or not tried yet. A saved key alone is
  never green. The row's line says the same sentence and the time it was tried.
- **The answer belongs to the key it was made with**, remembered by the server in memory. A new, replaced or
  hand-edited key therefore reads as *not tried yet*, and the card **tries it at once on its own** — so pressing Save
  with a new key shows accepted or refused within a second, and after a restart the card tries again when opened.
- **Real calls count too:** a fanart.tv artist lookup, an AcoustID fingerprint lookup and a Google Books suggestion
  record their answer the same way, so a key revoked later turns its dot red without anyone pressing *Test*. A book's
  Google Books card says *Google Books refused the API key — check it in Settings → Connections.* instead of *didn't
  answer*. An answer that is not about the key (a 404, a quota) never changes the dot.
- **Wire:** `MusicProvidersDto` gains `acoustid_check` / `fanart_check`, `AudiobookProvidersDto` `google_books_check`
  (`{ok, answered, message, checked_at}`, null = no key or not tried) — additive, admin-only.

Unchanged: the two routes, and `PUT /api/config` still keeping the stored `[musicbrainz]`, `[music]`,
`[audiobooks]` and the three keys — a page loaded before the card existed must still not reset them.

## Amendment (2026-10-17) — a track with no track number takes its release track from its own ids (DEB-1631)

**What was wrong.** Every per-track mapping finds a file's release track by **disc and position** only
(`MusicScoring.agreement`, which skips a track whose `position` is null). A file with no track number therefore never
gets a release track, whatever its tags say. FR-276-3 step 6 (applying a match) leaves such a track with no
recording, and since DEB-1488 the FR-276-1 catch-up gives it the file's recording tag in state `disagrees`. The
admin then reads *from a different release* with *Match this track…* on every one of them, which is FR-276-5's
mark for a recording that really is on another release. 305 keys a `disagrees` track by itself rather than by its
recording, so such a track does not fill its official song's row by recording and is not folded by FR-305-8 rule 1.

Found by DEB-1562's QA observation and measured on a read-only copy of prod's DB (2026-10-17, ~14:30Z): **1 210
present tracks on 84 matched albums** have no position, are `disagrees`, and carry Jellyfin `MusicBrainzAlbum` equal
to their album's `releaseMbid` plus a `MusicBrainzTrack` (release-track) id. Their files have no `TRACKNUMBER`
tag at all, so this is the file and not our ingest. 82 of the 84 albums were matched by AcoustID, which places an
album by sound and needs no position. Every positioned track whose tags name its album's release maps as before.

**FR-276-5a — A track with no position is placed by its own ids.** When a track has no position, or its position
finds no track on the release, the per-track mapping looks for its release track by id. It is the same mapping in
both places it runs, applying a match (FR-276-3 step 6) and the FR-276-1 catch-up:

1. Its Jellyfin `MusicBrainzTrack` id, if that id is a track on the release.
2. Otherwise its `MusicBrainzRecording` id, if **exactly one** track on the release has that recording.

A track placed this way takes that release track's recording and release-track id. It is `agrees` when the
lengths are within ±3 s (`LENGTH_TOLERANCE_MS`), or, with a length missing on either side, when the titles match
after normalising, exactly as a position hit is judged. Otherwise it is `disagrees`. A track that neither id places
keeps today's behaviour. A `manual` track is never changed.

**What this does not change.** Choosing a release (the pick rule, `bestRelease`, a candidate's *N of M agree*
sentence and Find match…'s counts) still counts position hits only, so no album's match moves. Nothing is written
to a file. Whether jellystructure should write a missing `TRACKNUMBER` from the release track is a separate
question, deliberately left out of this amendment.

**The tracks already marked.** The catch-up takes a track that is `disagrees`, has no position, and carries a
`MusicBrainzTrack` id, as well as an unmapped one. It does this once per album and release (the existing
`stillUnmapped` memo), and a re-read that places nothing leaves the track as it is. On prod that is one release
request per album, about 84, at MusicBrainz's 1/s. The next scan's `match_musicbrainz` summary reports them with
the existing *new tracks mapped on N albums* clause.

**Tests.** `MusicScoring` and `MusicMatchService` unit tests cover these cases:

- A position-less track found by its `MusicBrainzTrack` id, `agrees`.
- The same with the length 5 s off, `disagrees`.
- A track found by its recording id when exactly one release track has it, and not found when two do.
- An id that is not on the release, so no hit.
- A `manual` track untouched.
- A positioned track judged exactly as today.
- A `disagrees` position-less track re-mapped by the catch-up once, and not asked about again on the next run.

**Acceptance (prod, after the deploy, no device).**

1. After the first `match_musicbrainz` run: present tracks with no position, in `disagrees`, whose `MusicBrainzTrack`
   is on their album's release go from 1 210 on 84 albums to 0 (any left over is listed with its reason).
2. No album's `releaseMbid`, `releaseGroupMbid` or `matchedAt` changes, and no `manual` track changes.
3. Every album page (`/api/music/album/{id}/page`), diffed before and after: no album reads 0 songs, and no album's
   official song count goes down. The albums whose counts changed are listed.
4. The admin's Tracks tab on one of those albums shows no *from a different release* mark on a track whose tags
   name the album's release.

## Amendment (2026-12-26) — Find match… re-reads MusicBrainz, takes a no-agreement match after a confirmation, and says when it failed (DEB-10751)

**What was wrong.** The owner reported this on v1.85-24. Someone added track lengths to a release on MusicBrainz after
the album's candidates had been read. MusicBrainz then gave the same five lengths as the files, but Find match… still
said *No track agrees* and 0 of 5, and refused the match. Only a server restart would have changed that. Checked
against `main` `5bef0c573`:

- `MusicBrainzClient.getText` keeps every 200 body in a 600-answer LRU **for the process's life**: the class's own
  doc comment says so, although FR-276-2 says *cached for the run*. *Re-pull → From MusicBrainz* (FR-276-6) and an
  `all`-scope run read the same cache, so neither of them re-reads MusicBrainz either.
- The panel opens with the candidates stored on the album by the last run (`fmOpen`). Both *Use* buttons, and the
  click itself, are gated on that stored `agreeing == 0`, never on the release that is actually selected.
- A `/releases` request that got no answer becomes an empty list (`fmClick`: `rels ?: emptyList()`), with a toast.
  The buttons are then enabled, a click does nothing (`fmReleases?.getOrNull(…) ?: return`), and clicking the same
  candidate again returns early (`if (fmChosen == i) return`), so there is no way to retry.
- *Use* has no busy state. The route waits for the version facts (292), the editions and each artist lookup, at
  one request a second with retries, so a save can take over a minute and can be sent twice.
- In `POST /album/{id}/use`, the `?: …BadGateway` belongs to 284's `jobs?.enqueue(…)` expression, not to
  `applyMatch`. A null from `applyMatch` (MusicBrainz did not answer, nothing written) therefore answers 200 with the
  unchanged album, and the panel says *Matched*.

**FR-276-A1 — A cached answer expires after a day.** Replaces FR-276-2's *Responses are cached for the run*. A
MusicBrainz answer is served from the cache for at most **24 hours** after it was read. After that, the next request
for it goes to MusicBrainz. The 600-answer cap stays. A failure is never cached, as today. Pacing is unchanged.

**FR-276-A2 — Refresh from MusicBrainz.** The chosen candidate's releases block has a ***Refresh from MusicBrainz***
action, on the line *Releases · the best-agreeing one is preselected*. It drops every cached answer about that
release-group and nothing else:
- the group itself;
- every page of its release browse, including the unfiltered fallback page;
- each of its releases read singly, with any `inc`. This includes a release reached from a pasted `/release/…` URL.

It then re-reads the group and its releases. The candidate's fit (the *N of M* line, its sentence and its colour) and
the releases list are redrawn from the new answer, and the best release is preselected again. If that candidate is
among the album's **stored** candidates (*needs you* or *unmatched*), the stored copy is replaced, so the album page's
sentence matches the panel. While the refresh runs, the releases block reads *Re-reading from MusicBrainz…*. When
MusicBrainz does not answer, the block shows FR-276-A5's error row. ***Re-pull → From MusicBrainz*** (FR-276-6)
drops the same answers for the album's own group before it re-reads, so it reads MusicBrainz and not the cache.

**FR-276-A3 — A candidate's count follows its releases.** When a candidate's releases arrive, on choosing it or on a
refresh, its *N of M* line shows the best release's count from that answer, not the count stored at the last run.
A pasted release link and the same group in the list below therefore never show different counts for the same
release once its releases have been read.

**FR-276-A4 — A match where no track agrees can be used after a confirmation.** Replaces FR-276-4's *cannot be used*
and acceptance 3. The candidate is still drawn red with *No track agrees with that candidate*. When *Use this match*
or *Use and lock* is pressed and the **selected release** agrees on 0 tracks, the admin asks *No track agrees with
this release. Use it anyway?* with `window.confirm`, the admin's existing idiom. OK applies the match like any other
(source `manual`; the history note already says *0 of N tracks agree*). Cancel changes nothing. The check is on the
selected release, which is what `/use` applies, not on the candidate's stored count. **Automatic matching does not
change:** the pick rule (build note 2) still never picks a candidate that agrees on nothing, and AcoustID's rule is
unchanged. This amendment touches the panel only.

**FR-276-A5 — A release list that failed says so and can be retried.** When `/releases` or a refresh gets no answer,
the releases block keeps a row that says *MusicBrainz didn't answer, so this candidate's releases aren't known.*,
with ***Try again*** (the same request again). It is not a toast. Clicking the chosen candidate again also retries.
When MusicBrainz answers with no release at all, the row says *MusicBrainz lists no release for this candidate.*
**Both *Use* buttons stay disabled until a release is selected**: the releases have loaded, the list is not empty,
and one release is marked.

**FR-276-A6 — Saving shows progress and is sent once.** After *Use this match* or *Use and lock*, the footer shows
*Saving match…* with the spinner, and until the answer arrives:
- both *Use* buttons and *Refresh from MusicBrainz* are disabled;
- clicks on candidates and releases are ignored;
- a second click sends nothing.

Cancel and ✕ still close the panel. The save carries on at the server, and the page reloads when it answers. If the
save fails (any non-2xx, or no answer), the panel stays open with its selection, and the footer keeps the line
*MusicBrainz didn't answer, so nothing was saved.* The buttons work again.

**FR-276-A7 — A failed save answers 502.** This restores build notes 4 and 11. `POST /album/{id}/use` answers
**404** for an unknown album and **502** with the usual `noAnswer` body when `applyMatch` returns null, which means
MusicBrainz did not answer and nothing was written. 284's tag-write job is queued only after a stored match.

**FR-276-A8 — The reply comes once the match is stored.** The owner chose this on 2026-12-26 (decision `db130bc0`
on DEB-10751). `/use` answers as soon as the album and its tracks are written: the group and the release are read,
which is at most two requests and usually cached. The second half then runs at the server after the reply:
- the version facts (292), the editions, and the album and track artist lookups, in that order;
- one album at a time, in the order the saves came in. A newer save for the same album drops a pass of that album
  that is still queued; a pass that has started finishes, and the newer one runs after it;
- a failure there is logged and leaves what was stored. The next run's `all` scope or a Re-pull fills it in later.

The admin's message after a save says the details follow: *Matched · versions, editions and artists follow in a
minute; the cover, genres and album.nfo come with the next run — or Save & Sync now*. FR-276-A6's *Saving match…*
still shows until the reply. Only the admin's `/use` replies early. The `match_musicbrainz` run step and *Match now*
still apply a match in full before they move on, because nobody waits on their reply. *Test:* against a fake
MusicBrainz whose artist lookup is held until the test releases it, `/use` answers 200 with the album `matched`
while the artist is still unmatched, and once the lookup is released the artist is matched without another request
from the test.

*Amendment 2026-12-27 (DEB-11023, found on DEB-10886).* **Saves of one album are stored in the order they arrived.**
`storeMatch` reads the group before it writes, so a first pick whose group was not cached read slower than a second
pick whose group was, and wrote last: the album ended on the first pick, and `write_tags` put its ids in the files.
Saves of the same album now run one at a time, first come first served, and the last one to arrive is the one the
album ends on. A save waits for the one before it (a different album is not held). *Test:* `/use` for a group whose
read is held, then `/use` for a second group 0.4 s later; once the first read is released the album is on the second
group.

**Wire.** Additive, admin only: `POST /api/music/album/{id}/refresh` with `{"release_group": "…"}` answers
`{candidate: MusicCandidateDto, releases: [MusicReleaseOption]}`, or 502 when MusicBrainz did not answer. It is a new
`commonMain` class in `model/MusicApi.kt`. No field is removed or retyped, and no Ravilo client reads these routes.

**Tests** (`linuxX64Test`, a fake MusicBrainz, and an injected clock on the client):
- An answer read at *t* is served from the cache at *t* + 23 h 59 m and re-read at *t* + 24 h + 1 s.
- Refreshing group A drops A's group answer, its browse pages and its singly-read releases (one of them read through
  a pasted release URL). Group B's answers and an artist's answer are still served without a request.
- `/refresh` returns the rescored candidate and the releases, and replaces the album's stored candidate.
- `/use` against a MusicBrainz that does not answer returns 502, leaves the album and its tracks unchanged, and queues
  no `write_tags` job. `/use` for an unknown album returns 404.
- The ladder still leaves an album whose only candidate agrees on nothing *unmatched* (it is never picked).

**Acceptance** (from the owner's report):
1. After a MusicBrainz edit, *Refresh from MusicBrainz* shows the new data without a server restart.
2. Refreshing one release-group leaves every other cached answer in place.
3. The reported album shows 5/5 and can be matched.
4. A match where no track agrees can be used after confirming, and is never picked automatically.
5. A 502 on the release list shows the error row and *Try again*, and nothing can be submitted.
6. Saving shows *Saving match…*, and a double click sends one request.
7. A failed save never shows *Matched*.

## Amendment (2026-12-28) — a search MusicBrainz sheds is asked again when it says (DEB-11255, found on DEB-11025)

*Replaces FR-276-2's* **A 503 backs off and retries** *with a bounded schedule.* On prod v1.87 every *Find match…*
search on an album with no cached answer came back 502 *MusicBrainz didn't answer* after 30 s, while lookups by id
were fine. Measured from the host, 2026-12-28: `/ws/2/release-group?query=…` answered 503 with `Retry-After: 1–2` and
`X-RateLimit-Who: global` or `search-shed` on about three requests in four, 200 on the rest; `/ws/2/artist/<id>` answered
200. So the request was not blocked by our gate, rate limit or User-Agent: MusicBrainz sheds search load, and our client
waited 2, 4, 8 and 16 s (30 s in all, the last wait after the final try) for an answer that a second try a second later
would have got.

**FR-276-A7 — A refused request is tried again after `Retry-After`.** A 503 or 429 is tried up to **six** times in all.
The wait before the next try is the answer's `Retry-After` (seconds) clamped to 1–8 s, and without the header 1, 2, 4,
8, 8 s. There is no wait after the last try, so a request MusicBrainz refuses six times in a row gives up after at most
about 23 s (the old schedule's 30 s). Each try still goes through the 1-per-second limiter. The reply to the admin is
unchanged (502 *MusicBrainz didn't answer — try again in a moment*) once the tries are used up. *Test:*
`MusicBrainzShedTest` — a loopback MusicBrainz that answers 503 with `Retry-After` four times then 200 gets one
answer after five requests; one that always answers 503 is asked six times and answers null.

**Wire.** None.

## Amendment (2026-12-29) — *Clear match* puts the files' version back, and an album can be marked *Not on MusicBrainz* (DEB-11492)

Owner's decisions on DEB-11492 (Decisions tab, 2026-12-29: `files-back` and `button`, the recommended options), from a
report by an install outside the household.

**What goes wrong.** A private CD was wrongly matched to another choir's CD. After *Clear match* it still showed the
wrong match's year and *Compilation*. The admin corrected the files and `album.nfo` and ran a scan, and nothing changed.
The causes, against `main` `8a883bf5c`:

- `MusicMatchService.clear` forgets the ids but keeps every field the match filled: `primaryType`, `secondaryTypes`,
  `firstReleaseDate`, `mbArtists`, `mbGenres`, `urls` and `discogsReleaseId`. It also **locks** the album (build note 7).
- A locked album keeps its stored year, title, album artists and genres on every scan (`MusicIngest.carry`,
  FR-284-4's *"a lock is the only thing that holds our version"*). So the corrected files can never win.
- The stored year came from the wrong match in the first place: our `album.nfo` wrote MusicBrainz's year, and Jellyfin
  read it back.
- The next `album.nfo` write sends the kept fields back out (`releasetype`, `compilation`, `year`).

FR-276-6's *"the fields the match filled stay until the next run"* and build note 7's lock contradict each other. This
amendment replaces both for an album; *Clear match* on an artist is unchanged.

The second problem: private CDs that will never be on MusicBrainz keep counting as *need a match*.

**FR-276-B1 — *Clear match* puts the files' version back.**

1. **What goes.** Besides the ids, the recordings and the candidates it clears today, *Clear match* clears everything
   the match filled into the album:
   - the type and secondary types (so *Compilation* goes);
   - the first-release date;
   - MusicBrainz's artist credit and genre votes;
   - the URL relationships and the Discogs release id.
2. **The year.** The album's year becomes the earliest year its songs' own tags give, or none.
3. **What stays.** The genres ticked by hand (`genresOverride`) and the cover file. The cover has its own *Clear* on
   the Artwork tab (FR-277-2).
4. **`album.nfo`.** If the file is still the one jellystructure last wrote, *Clear match* rewrites it at once from the
   cleared album. It then carries no MusicBrainz ids, no release type, no compilation flag and the year of point 2. A
   file someone has changed since our last write (the drift detector's case) is left exactly as it is.
5. **The lock stays,** so no run re-matches the album. But **a lock holds an album's fields only while it holds a
   match.** A locked album with no match takes its year, title, album artists and genres from what Jellyfin reports on
   every scan, as an unlocked album does. A locked, matched album holds them as before (FR-284-4).
6. **Audio files are not rewritten.** If phase 284 wrote the wrong match into the files' tags, the admin corrects them
   in the files, and the next scan reads the corrected tags.
7. **The admin's text.** The album menu's line under *Clear match* reads *"Forget this match and everything it filled
   in. The album goes back to what its files and album.nfo say, and isn't matched again automatically."* The toast
   after it reads *"Match cleared · the album shows what its files say"*. The bulk bar's *Clear match* does the same as
   the album page's.

**FR-276-B2 — *Not on MusicBrainz*.**

1. **The button.** An album that is *unmatched* or *needs you* has a *Not on MusicBrainz* button on its page's banner,
   beside *Find match…* or *Choose…*.
2. **What it does.** The album stays unmatched, and is marked *Not on MusicBrainz*:
   - **No run matches it.** It is skipped by every automatic run, every scope and *Match now*, as a locked album is.
   - **No count includes it.** It leaves every *need a match* count the admin shows: the Music page's tile, the
     dashboard and attention list entry, and the triage list. `/api/health`'s music figures are unchanged.
   - **Its banner says so.** The page shows *"Not on MusicBrainz · marked by hand {date}. It isn't matched and
     doesn't count as needing a match."* with *Undo* and *Find match…*.
   - **Its chip says so.** The album's tile and row chip read *not on MusicBrainz* instead of *unmatched*.
3. **Undo** puts the album back exactly as it was before the mark.
4. **A match taken later wins.** Taking a match through *Find match…* removes the mark.
5. **History.** Marking and *Undo* each write one history line.
6. **What is unaffected.** The album's files, `album.nfo`, cover and tags.
7. **A cleared album still needs a match.** An album cleared under FR-276-B1 is unmatched and locked, **not** marked.
   It counts as needing a match in every count of point 2, the triage list included. Today the triage list leaves out
   every locked album; from now on it leaves out only a marked one. Its page shows the *Unmatched* banner with its note
   (*"Cleared by hand — won't be matched automatically"*), *Find match…* and *Not on MusicBrainz*. Today that banner is
   hidden for a locked album.
8. **Not in this amendment:** marking from the bulk bar.
9. **Wire.** The admin's album DTO gains an optional `notOnMusicBrainz` (default false). This is additive. The mark is
   stored in the album's JSON, so there is no migration. `/api/tv` is unchanged.

**Tests** (`linuxX64Test`, `dev.jellystructure.music`):

1. `MusicMatchTest`, *Clear match*:
   - it empties the type, secondary types, first-release date, credit, genre votes, URLs and Discogs id;
   - it keeps `genresOverride`;
   - the year becomes the earliest song year, or null;
   - the lock stays.
2. `MusicIngestTest`:
   - a scan after *Clear match* takes Jellyfin's year, title, artists and genres;
   - a locked, **matched** album still holds them (the existing test keeps passing).
3. `album.nfo`:
   - *Clear match* rewrites our own NFO without `musicbrainzalbumid`, `releasetype` or `compilation`;
   - it leaves a drifted NFO byte for byte.
4. `MusicBrowse`: a cleared album shows no type.
5. *Not on MusicBrainz*, behaviour:
   - the mark takes the album out of the tile count, the dashboard entry and the triage list;
   - the `missing` scope, the `all` scope and *Match now* on a selection all skip it;
   - *Undo* restores the album's previous state;
   - a match through `/use` removes the mark.
6. *Not on MusicBrainz*, a cleared album:
   - it counts in the triage list and in the tile;
   - it shows the *Unmatched* banner.

**Acceptance** (QA after a deploy; `prod-backend` and a browser; no device). QA may induce these reversible states, and
must undo them. Never name an album in the report.

1. **Clear match.** On one unmatched album the QA seat picks, take a wrong match with *Find match…*, then *Clear match*.
   - The type and *Compilation* are gone.
   - The year is the songs' year.
   - `album.nfo` carries no MusicBrainz id.
   - After a scan, the page still shows the files' version.
   - Then take the album's right match back, or leave it unmatched if it had none, and undo the lock if it had none
     before.
2. **Not on MusicBrainz.** On one unmatched album, press *Not on MusicBrainz*.
   - The Music page's *need a match* count drops by one.
   - The album leaves the triage list.
   - Then press *Undo*, and the count is back.

**Build.** One piece, backend and admin. No migration, and only the one additive admin field.

## Amendment (2027-01-01) — an album with no match carries nothing a match filled; the scan drops what is left (DEB-11786)

Reported by the same install outside the household, after the FR-276-B1 build (`602e68d02`). Routed by Tróndur. The
owner offered two fixes, the scan healing the album or *Clear match* staying on it; this takes the first. No owner card.

**What goes wrong.** An album cleared **before** `602e68d02` is unmatched and locked, but still holds everything the old
match filled: the type and *Compilation*, the first-release date, MusicBrainz's credit, the genre votes, the URLs and
the Discogs id. FR-276-B1 point 5 healed its year, title, album artists and genres, and nothing heals the rest. The
causes, against `main` `0825981ac`:

- **The shown artist is the old match's.** DEB-10996's artist view (`MusicArtistIdentity`, `one-person-is-one-artist`
  FR-2) credits an album from its `mbArtists` whenever they are present, whatever its match state. It credits a song
  from the song's `mbArtists` in the same way. So the album page, its tile and the artist pages name the wrong match's
  artist, and an `mb-` artist for that person stays in the library.
- **That is what raises *Check*.** FR-283's folder flag compares the artist folder with the album's artists as that view
  reads them (DEB-11714). The stale credit disagrees with the folder, so the flag stays up. FR-283 does not read
  `mbArtists` itself.
- **Clear match leaves the songs' side behind, even after the fix.** `MusicMatchService.clear` empties each song's
  recording ids, but not what the release said of the song (`mbTitle`, `mbLengthMs`, `mbArtists`). The view above reads
  a song's `mbArtists`, and when Jellyfin names one artist that every song also leads with, it credits the album from
  its songs. So the album would go on naming the old artist even with its own credit gone.
- **The menu cannot reach it.** *Clear match* shows only on a matched album (`MusicAlbum.kt:160`).

**What else fills these fields.** Only a match does. On an album, the type, the date, the credit, the votes and the URLs
are written in one place: the match store, which sets the album `matched` in the same write. A match from the ids in the
files (`matchSource` `tags`) goes through the same write. The Discogs id is read only for a `releaseMbid`. A *needs you*
album keeps its candidates in `candidates`, not in these fields. The *Not on MusicBrainz* mark sets its own two fields
and nothing else. No run un-matches a matched album (the run re-reads it from its own ids). The scan never writes them,
and neither does phase 284's tag write-back. On a song, `mbTitle`, `mbLengthMs` and `mbArtists` are written only from
the matched release; a recording chosen by hand (FR-276-5) sets the recording id alone. **So an album that is not
`matched` and holds any of these fields holds them from an old match,** and dropping them loses nothing.

**FR-276-B3 — an album with no match carries nothing a match filled.**

1. **The rule.** An album whose match state is anything but *matched* (unmatched, *needs you*, or marked *Not on
   MusicBrainz*), locked or not, holds none of FR-276-B1 point 1's fields. Its songs hold no `mbTitle`, `mbLengthMs` or
   `mbArtists`.
2. **The scan applies it.** Every music scan drops any of those fields it finds on such an album and its songs. Point 3
   of FR-276-B1 still holds: `genresOverride` and the cover stay. The year, title, album artists and genres are
   untouched by this point; the scan already takes them from Jellyfin (FR-276-B1 point 5). An album that holds none of
   the fields is not written.
3. ***Clear match* applies it too.** Besides what FR-276-B1 point 1 lists, *Clear match* empties its songs' `mbTitle`,
   `mbLengthMs` and `mbArtists`, the album page's and the bulk bar's alike.
4. **`album.nfo`.** When the scan drops fields from an album, it rewrites our own `album.nfo` exactly as FR-276-B1 point
   4 does: only a file that is still the one jellystructure last wrote, and never a drifted one. This matters on an
   install whose admin did not fix the file by hand: our old file still carries the old match's MusicBrainz id, type,
   compilation flag and credit, and Jellyfin would read them back.
5. **What follows, without its own code.**
   - The album's artists are read from the files again (the artist view's rule for an album without a credit), so the
     page, tiles and artist pages name the files' artist.
   - The *Check* chip goes when the files' artist agrees with the artist folder. A *Check* the files themselves cause
     stays, as it should.
   - The `mb-` artist the old credit made is no longer credited on anything. The next sync marks it missing
     (`one-person-is-one-artist` FR-8.2).
   - *Compilation* and the type leave the page and the Library's *Album type* filter.
6. **A matched album is untouched,** locked or not. A locked, matched album keeps every field (FR-284-4).
7. **No history line.** The scan writes none today, and this adds none: the fields were already meant to be gone.
8. **Not in this amendment:** keeping *Clear match* on an unmatched album (the owner's second option). After points 2 and
   3 there is nothing left for it to clear. The admin of a stuck album runs a scan, or waits for the next one.
9. **Wire.** None. No migration: the fields live in the album's and the songs' JSON.

**Tests** (`linuxX64Test`, `dev.jellystructure.music`). Synthetic titles and artists only.

1. `MusicIngestTest`, the heal:
   - an unmatched, locked album holding `primaryType`, `secondaryTypes=[Compilation]`, a first-release date, an
     `mbArtists` credit to an artist the files do not name, `mbGenres`, `urls` and a Discogs id holds none of them after
     a scan;
   - its songs lose `mbTitle`, `mbLengthMs` and `mbArtists`;
   - `genresOverride` and `coverSource` stay;
   - the same for an unlocked *needs you* album, and for one marked *Not on MusicBrainz* (the mark stays);
   - a locked, **matched** album and an unlocked matched one keep every field, and so do their songs.
2. `MusicArtistIdentityTest` and `MusicFlagsTest`: after that scan, the artist view credits the album to the files'
   artist, and an album in a folder named for that artist raises no folder flag. Before the scan it raised one.
3. `MusicMatchTest`: *Clear match* empties the songs' `mbTitle`, `mbLengthMs` and `mbArtists`.
4. `album.nfo`: a healed album's NFO, still ours, is rewritten without `musicbrainzalbumid`, `releasetype`,
   `compilation` or the old credit. A drifted one is left byte for byte, and so is an album the scan did not heal.

**Acceptance** (QA; a local backend in a container and a browser; no device, no prod write). Never name an album in the
report. No album on prod is known to be stuck this way, and making one means writing the store by hand, so QA does it on
a local backend against a test library:

1. On one album, take a wrong match with *Find match…*. Then, in the store (not with *Clear match*), set the album
   unmatched and locked and leave the match's fields in place, as a pre-fix *Clear match* did.
2. Confirm the page shows the wrong artist and the type, and the tile its *check* chip if the folder names the right
   artist.
3. Run a music scan. The type and *Compilation* are gone. The artist is the files' artist. The *check* chip is gone
   unless the files themselves disagree with the folder.
4. After the deploy, the reporting install confirms its stuck albums on its next scan. QA does not touch prod for this.

**Build.** One small backend piece. No admin change, no migration, no wire change.
