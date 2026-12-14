# A song shows how often you played it

Task: DEB-8514

> Owner, 2026-12-14 (DEB-8514): *"Let's show counts for songs in the ravilo client. Make sure to prepare designs first,
> so we are sure it will look good somehow. And we want to be able to sort artists/albums/songs by these numbers as
> well."*

## Scope

Ravilo's music mode on the phone and the desktop (Mac, Linux), and an additive field on three music answers in the
backend. The TV, the web and the receiver are out: the TV has no music browse and the web has no music mode. The TV's
Now playing draws its own rows and is unchanged. The design round is DEB-8515 (`design/incoming/2026-12-14-music-play-counts/`,
`fdd1a8243`). The owner picked its option A on 2026-12-14 (decision `bad83588`). This spec adds to the song row of R321
FR-R321-7 / R373 FR-R373-6 and to the album and artist cards. It also fixes two defects in R321 FR-R321-6's sort.

## What is there today

- Browse ▸ Artists / Albums / Songs has a sort pill: *Recently added · A–Z · Year · Most played*
  (`MusicBrowseScreen.kt` `SORTS`). On the phone it sits in the top row's page slot. On the desktop it sits right of
  the page title, with *Play all* after it. *Most played* is served by `MusicTvService.browse(sort = "played")`.
  - A song's plays are summed over its copies (`UserMusic.songPlays`, R373).
  - An album's plays are its own tracks' raw counts (`tracksByAlbum`). A song played from another copy adds nothing.
  - An artist's plays are the sum over `songsBy`.
- Under *Most played*, ties are ordered as follows. Songs: A–Z. Albums and artists: **no tie-break**. A stable sort over
  a hash map's values leaves the zero-play majority in an arbitrary order.
- The Artists sheet offers *Year*. `sortedArtists` has no year order and silently answers *Recently added*.
- The artist page's *Songs* is ordered by plays (an-artist-plays-in-release-order FR-6).
- The count itself is never sent and never shown. It is the viewer's own Jellyfin `UserData.PlayCount`. Jellyfin counts
  a play when it starts. One start is one play (279 FR-279-13).

## Decisions

| # | Question | Answer |
|---|---|---|
| D1 | Whose plays (Bárður, 2026-12-14; a privacy call, recorded on DEB-8514) | **The viewer's own.** It is the number *Most played* already sorts by. A count summed across viewers would show one person's listening to everyone else on a server that has users beyond the household. |
| D2 | Where the count shows (owner, 2026-12-14, decision `bad83588`) | **Option A: on every song row in every list**, and on album and artist cards while their list is sorted by *Most played*. |
| D3 | How the figure looks (DEB-8515's measurements) | The word, not a glyph: `214 plays`. It is set in the meta-line colour (`--ink-soft`; `--ink-dim` measured under AA in 6 of 8 skin/surface pairs). On the phone it sits in the row's meta line. On the desktop it sits in its own right-aligned column. |
| D4 | A row with no meta line (Bárður, 2026-12-14) | **The count becomes the row's meta line.** DEB-8515 drew option A on the album tracklist with the count at the row's right. There it cut *Slow Weather* to 46 px at 360 dp. An album tracklist already mixes one-line rows and two-line *feat.* rows inside the same 54 dp row, so a second line costs no height and no title width. This is the one place the build departs from the round's pictures. Rannvá re-renders those frames before the client slice lands (see *Build*). |
| D5 | The desktop column with no header (Bárður, 2026-12-14) | **Each cell carries the word.** Ravilo's desktop track lists have no header row, and DEB-8515 showed a bare `214` beside `3:41` reading as another length. |

## Requirements

**FR-1 — A song's count.** A song's play count is the viewer's `PlayCount` summed over every copy of the song this
viewer may open (`UserMusic.songPlays`). The same song shows the same number on every list, whichever copy the list
holds.

**FR-2 — An album's and an artist's count.**
- An album's count is the sum of FR-1's counts over the album's own tracks. The numbers on an album's tracklist
  therefore add up to the number on its card.
- An artist's count is the sum of FR-1's counts over the artist's songs, folded (one per song).
- *Most played* sorts by exactly these numbers: one function serves both the count and the sort.

**FR-3 — Ties under *Most played*.** Equal counts fall in A–Z order. Albums and artists use their sort name, as the
*A–Z* sort does. Songs already sort by title. This does not change the artist page's *Songs* ties, which stay
newest-release-first (an-artist-plays-in-release-order FR-6).

**FR-4 — The song row on the phone.** Every `TrackRow` with a count of 1 or more shows it in the row's meta line, after
what the line says today, separated by ` · `. This covers Browse ▸ Songs in every sort, an album's tracklist, an
artist's *Songs*, a playlist, *Recently played*, search results and the queue.
- The meta line is a row. Today's text (*Artist — Album*, *feat. …*) ellipsizes first. The count is never cut.
- A row whose meta line is empty today shows the count alone as its meta line (D4). The title column never loses width
  to the count.
- A row with no count (0, or `null` from an old server) looks exactly as it does today.

**FR-5 — The song row on the desktop.** The count sits in its own column, right-aligned, immediately before the lyrics
mark and the length. The cell carries the word (`214 plays`, D5).
- The column has one width across a list, so the figures line up down it. The width is that of the current language's
  `music.plays_n` at `9,999`, measured, not a constant per language.
- An empty cell (0 or `null`) keeps the column's width.
- The title column gives way.

**FR-6 — Cards while sorted by *Most played*.** While Browse ▸ Albums or ▸ Artists is sorted by *Most played*:
- An album card's second line reads `Lena Vík · 226 plays`: the artists as today, then the count.
- An artist card's line reads `226 plays` in place of the album count.
- A card with 0 plays shows today's line (the artists, or the album count). It never shows `0 plays` or an empty line.

In every other sort, and on every other page (an artist's albums, *More by …*, home rows), cards look exactly as today.
A card line that carries a count is drawn in the meta-line colour (`textSecondary`) on the desktop too, not the
desktop's `textDim`: the whole line lifts, never the number alone.

**FR-7 — The number.** The figure is the whole number with the app language's grouping, never abbreviated: `1,204` in
English, `1.204` in Danish and Faroese. The separator comes from the app's language (Ravilo's own language choice),
not the platform locale: the JVM and Chromium have no Faroese grouping and fall back to English. `1` takes the
singular string.

**FR-8 — The Artists sort sheet.** The Artists sheet offers *Recently added · A–Z · Most played*. *Year* stays on
Albums and Songs. A saved Artists sort of `year` (a kept store, a snapshot) reads as *Recently added*, which is what
the server answered for it anyway.

**FR-9 — Freshness.** A count is as fresh as the list that carries it. A list reloads its counts whenever it reloads
today: the viewer's numbers are cached 30 s and dropped on a play (279). No push, and no local increment when a song
finishes. A count that is one play behind until the next reload is accepted.

## Wire

Additive, per the wire rule. An old app ignores the new fields. A new app against an old server gets `null` and draws
today's rows.

- `MusicTrackItem.playCount` — `@SerialName("play_count") val playCount: Int? = null`. FR-1's count. Filled in every
  answer that builds a track item for a signed-in viewer: browse, selection, album, artist `topTracks`, playlist,
  search, track, copies, last played, home rows.
- `MusicAlbumCard.playCount` and `MusicArtistCard.playCount` — the same field and type, FR-2's counts. Filled in
  `GET /tv/music/browse` answers for albums and artists in **every** sort. The viewer's numbers are one cached call, and
  the client decides when to show them (FR-6). `null` elsewhere.
- `browse` loads the viewer's numbers for every `what` and every sort. Today it loads them only for `played` and for
  tracks.

## Strings

New keys, in `i18n/en.json`, `da.json` and `fo.json`:

| key | en | da | fo |
|---|---|---|---|
| `music.plays_n` | `{n} plays` | `{n} afspilninger` | `spælt {n} ferðir` |
| `music.plays_one` | `1 play` | `1 afspilning` | `spælt 1 ferð` |

The Faroese leads with the verb. DEB-8515's draft `{n} spæl` reads as the *Spæl* button ("Play!").

## Acceptance

1. **Backend (`linuxX64Test`).** One viewer, three songs on two albums, one song with two copies on different albums.
   - A song's `play_count` is the sum over its copies, and is the same on Browse ▸ Songs and on both albums' pages.
   - An album card's `play_count` equals the sum of its tracklist's `play_count`s.
   - An artist's equals the sum over their folded songs.
   - Browse ▸ Albums and ▸ Artists sorted `played` put equal counts in A–Z order. That includes several zero-play items
     inserted in reverse order.
   - A viewer with no plays gets `play_count` 0, never `null`. A JSON decode of today's answers without the field still
     works (the old-server case).
2. **Client (`:ravilo-ui:desktopTest` / common tests).**
   - The meta-line text for a row with a credit, for a row with no credit (the count alone), and for 0 and `null` (no
     count, line unchanged).
   - The grouping for `1204` in en/da/fo, and the singular at 1.
   - The Artists sheet has no *Year*, and a saved `year` reads as *Recently added*.
   - Card lines under `played` and under `added`.
3. **On a device (QA).** On the phone, at a narrow width (360 dp) and at 412 dp, and on the Mac:
   - Browse ▸ Songs, Albums and Artists sorted *Most played* match DEB-8515's B/A frames, which are the same in both
     options for these states.
   - The album page matches the re-rendered D4 frames.
   - No song title is shorter than it is in the same list on today's build.
   - Danish holds.
   - Playing a song and reopening the list shows its count one higher.

## Build

1. **Backend: the counts on the wire** (FR-1, FR-2, FR-3, Wire). `shared/…/tv/Music.kt`,
   `src/linuxX64Main/…/music/MusicTvService.kt` (`trackItem`, `albumCard`, `artistCard`, `browse`, `sortedAlbums`,
   `sortedArtists`), a test beside `MusicArtistReleaseOrderTest`.
2. **Design: re-render the D4/D5 frames** (Rannvá, in parallel with 1). The album tracklist at 412 and 360 dp, and the
   desktop album page, under D4 and D5. These pictures are what slice 3 is reviewed against.
3. **Client: the figure** (FR-4 – FR-8, Strings). `MusicCommon.kt` (`TrackRow`, `AlbumCardView`, `ArtistCardView`),
   `MusicBrowseScreen.kt` (the sort sheet; cards learn the list's sort), `i18n/*.json`. Blocked by 1 and 2.

## Out of scope

- A count across viewers (D1), and any count of our own beside Jellyfin's.
- The TV's Now playing, the web and the receiver.
- `--ink-dim` failing AA on the desktop's striped rows (track number, length) in all four skins. DEB-8515 measured it;
  it is a shipped condition and separate work.
- Sorting an album's tracklist, a playlist or an artist's albums by plays.
