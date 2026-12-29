# One person is one artist, and a shared album names each of them

Task: DEB-10996

> Owner, DEB-10996, 2026-12-27: *"Why is {artist} showed so many times. I would like him to only exist once and then
> he is doing albums feat others etc. this way in ravilo one person/artist is shown as one person/artist, but the
> albums where there are multiple artists, it will be clearly shown and the other artist is also clickable and then one
> can see other stuff that artist has"*

## Scope

The backend's music scan (phase 275) and the views built on it: Ravilo's Artists list, artist page, album page and
song sheet on every client, and the admin's Artists tab. It changes **who an artist is**. Phase 275 FR-275-1/FR-275-2
made every artist Jellyfin reports one artist, and Jellyfin makes one artist out of every distinct credit *text*; this
spec makes one artist out of every **person or act MusicBrainz names**. It supersedes phase 276's *"artists are matched
through their albums' album-artist credits"* where the two disagree (a credit text is no longer matched as a whole).

No wire change: an album and a song already carry `artists: List<MusicArtistRef>`, and every client already draws an
album's artists as separate links (R321). An installed app gets one artist per person, and the shared album under each
of them, from the backend alone. Only the song sheet and the player's artist line change on the clients (FR-7).

## Why it happens (prod, read-only copy, 2026-12-27)

- Jellyfin makes an artist of each distinct `ARTIST` / `ALBUMARTIST` text. It splits only on `;`, `/` and `|`. A file
  tagged *Artist A & Artist B* or *Artist A, Artist B* gives a third artist beside A and B.
- The artist the owner named is **six** artist rows: their own name; a duo credit with a second singer; a credit that
  also names a family member; the same with the pianist added; and two credits that put the instruments first
  (*vocals, guitar: {name}*). Four of the six carry that person's MusicBrainz id, because the artist matcher paired
  each joined text with its first name. The row with the plain name carries none.
- Library-wide: **659** live artist rows, **49** of them a text joining two or more names (26 with `&`, 26 with a
  comma, 5 with *and*, 2 with a colon, 1 with `;`, 1 with *feat.*). At least 11 of the 49 are **one act** whose own
  name holds `&`, *and* or a comma, so splitting the text is wrong.
- The backend already holds MusicBrainz's artist credit, with an id per artist and the join phrase, on **13,904 of
  14,683** songs (`MusicTrack.mbArtists`) and **1,036 of 1,063** albums (`MusicAlbum.mbArtists`), from the matcher
  (`MusicMatchService.kt`). Read through those credits, **45 of the 49** joined rows disappear. The other 4 are credits
  on songs MusicBrainz has not matched; one of them is an ensemble whose name holds a comma.
- Through those credits the library names **1,191** distinct artists: **633** credited on an album or first on a
  song, and **558** who only ever appear after the first name on someone else's song (a guest).

## Decisions

Taken by the investigator on DEB-10996, 2026-12-27. Each is about how the owner's result is reached, not what it is;
the owner overrules any of them with a comment on the task.

| # | Question | Answer |
|---|---|---|
| D1 | Who says which people a credit names | **MusicBrainz's artist credit, by id.** A credit text is never split by the backend: the library holds acts whose names contain `&`, *and* and commas. A song or album with no MusicBrainz credit keeps Jellyfin's credit as today. A consequence: a person a file's tag names but MusicBrainz's credit does not (a family member named in a folder, a session player) is not an artist of that album |
| D2 | Is a guest in the Artists list | **No.** The list holds every artist with an album of their own or a song they are credited first on (about 633 on 2026-12-27 counting only MusicBrainz-credited artists, against 659 rows then; the rule, not the number, is the requirement: prod listed 698 on 2026-12-28, after more matching and with the artists of songs MusicBrainz has not matched). A guest has a page, is found by search, and is opened from any album or song that names them. Listing all 1,191 would add 558 mostly one-song names, nearly all without a picture |
| D3 | Whose album is a shared album | **Every artist MusicBrainz names on the album's credit.** A duo album is an album of their own on both artists' pages, under the type it has (Album, EP …). A guest on one of its songs gets it under *Appears on*, as today |
| D4 | An old link to a joined artist | **It opens the first person it now names.** The ids of the rows a scan stops showing stay answerable, so a saved link, a reload and a back stack keep working (*a reload or a link opens the page it names*) |
| D5 | How the clients join names | **As today** (` & ` between an album's artists, `, ` between a song's, *feat.* for a guest by R321 FR-R321-7). MusicBrainz's own join phrase is not sent; no wire field is added |

## Requirements

**FR-1 — One artist per MusicBrainz artist.** When the backend builds its music view, every MusicBrainz artist id
that appears in an album's or a song's `mbArtists` is **one** artist. Its id is chosen in this order, and the same
library gives the same id on every scan:

1. a Jellyfin artist row whose name **equals** the MusicBrainz artist's name (case, accents and a leading *The*
   ignored) and that carries no **other** MusicBrainz id (two people can share a name): the row carrying that
   MusicBrainz id first, then a folder-backed row, then the lowest id;
2. otherwise a new artist with the id `mb-{mbid}`, a folderless artist exactly as phase 277 FR-277-1/FR-277-1a treat
   one, named by MusicBrainz, its `mbid` set and its match state *matched*.

The chosen artist takes the MusicBrainz id. Its picture, backdrop, logo, biography and NFO follow the rules of phase
277 for its row; a row it replaces gives it nothing (a folder picture of a duo is not a picture of either person).

**FR-2 — Credits read through MusicBrainz.** An album with a non-empty `mbArtists` has, as its artists, the FR-1
artists of that credit in its order. A song with a non-empty `mbArtists` has those as its artists. An album or song
without one keeps the credit the scan stores today, including the phase 275 amendment of 2026-12-10 (an album with no
artist takes the one every song credits first, which now reads each song's credit through this FR). A match-locked
album reads its held match's credit: the hold keeps which release it is, not the text of its artist.

**FR-3 — A replaced row is retired, not deleted.** A Jellyfin artist row that, after FR-2, is credited on no album and
no song is **retired**: it is not in any list, page or search, and no NFO or Jellyfin sync is written for it. Its
stored row, its folder and every file in that folder are kept as they are. A later scan that credits it again brings
it back. FR-1/FR-2/FR-3 are derived when the view is built; the stored Jellyfin credits are not rewritten, so the
change is undone by turning it off.

**FR-4 — An old id opens the person.** `GET /api/tv/music/artist/{id}` (and the admin's artist page) for a retired
id answers the page of the **first** artist that id's songs and albums are now credited to, with that artist's own id
in the body. An id that was never an artist still answers 404.

**FR-5 — The Artists list.** The Artists list, its sorts, its count and R388's *Play all* over it hold every artist
with at least one album of their own or one song they are credited **first** on. An artist page, search and every
`MusicArtistRef` reach every artist, a guest included. The admin's Artists tab lists every artist that is not retired,
guests included, since it is where the owner fixes a credit.

**FR-6 — A tag on a retired row keeps gating the same music.** An artist-scoped jellystructure tag (*a music tag
reaches Jellyfin*, DEB-7166) on a row FR-3 retires is applied, as the same tag, to each album and song that row was
credited on, so exactly the same songs stay gated. Prod has one artist tag and it is on no joined row; the rule
exists so a later tag cannot widen or vanish.

**FR-7 — Every named artist can be opened from a song.** On every Ravilo client:

1. The song sheet (`MusicCommon.kt`, the *Go to artist* row): a song with one artist keeps *Go to artist*. A song
   with two or more has one row per artist, in credit order, reading *Go to {name}* (`music.go_artist_named`: en *Go
   to {artist}*, da *Gå til {artist}*, fo *Far til {artist}*), each opening that artist's page.
2. The player's artist line (`OneRemoteMusic.kt`, `remote-artist`): with two or more artists, each name is its own
   tap target, joined by `, `, and the line still ellipsizes at its end. A name cut off by the ellipsis is reached
   through the sheet.

The album page's header already draws each album artist as its own link and is unchanged. *More from* keeps naming the
album's first artist.

## Acceptance

1. On prod after the change, searching the name the owner gave finds **one** artist. Their page shows their own
   albums, the duo album among them, and *Appears on* for albums others lead.
2. The duo album's header reads *{name} & {second singer}* and each name opens its own page. The second singer's page
   shows the duo album as their own.
3. No artist in the Artists list has a name that is two artists joined, apart from credits on songs MusicBrainz has
   not matched (4 on 2026-12-27).
4. An artist whose own name holds `&`, *and* or a comma is one artist, as before.
5. An old link to the duo credit opens the first singer's page.
6. A song with a guest offers *Go to {name}* for both people in its sheet, and both open.

## Proof

- **Backend** (`linuxX64Test`): a `MusicArtistIdentityTest` with one case per rule: a joined text with a matching
  single-name row; a joined text with no such row (the `mb-` artist); an act whose name holds `&` and is one MusicBrainz
  artist; a song with no MusicBrainz credit keeping Jellyfin's; a match-locked album; the same ids on a second scan; a
  retired id answering the first artist (FR-4); the Artists list leaving a guest out and search finding them (FR-5); an
  artist tag on a retired row landing on its albums and songs (FR-6). The phase 275 amendment's `MusicIngestTest`
  cases stay green.
- **Clients** (`:ravilo-ui:desktopTest`): the sheet with one and with two artists; the player line with two tap
  targets.
- **QA**: acceptance 1–6 on the phone against prod, no device-specific state. Not on the TV: Ravilo on a TV has no music mode (`RaviloApp.kt`, `!isTvPlatform`; corrected 2026-12-28, DEB-11013).

## Build

Two pieces, in this order: **A** FR-1 to FR-6 (backend, `MusicTvService.kt`'s `View`, the snapshot it is built from,
the artist route, the admin's artist list), then **B** FR-7 (clients). B works against today's data too, since songs
with a guest already carry two artists, so it may be built beside A.

### Build note — piece A (DEB-10999, 2026-12-27)

FR-1 to FR-6 are `MusicArtistIdentity` (`MusicArtistIdentity.kt`), derived from a `MusicStore.Snapshot` and cached on it as `snapshot.identity`;
its `snapshot` is the library with credits read through MusicBrainz, and it is what `MusicTvService.View`, the admin's Artists tab
(`/api/music/browse`) and the admin artist page read. The scan, the stored rows, the NFO writers and the matcher still read the raw snapshot.

- *Name equality* (FR-1) is MusicBrainz's **credit** name as the matcher stored it (`MusicMbCredit.name`), folded for case, accents and a leading *The*.
  A row that carries the MusicBrainz id wins it first; a row is the person for **one** id only (a second person of the same name gets `mb-{mbid}`).
- *The 275 amendment's album-artist fallback* (FR-2): the scan leaves no mark on an album whose artist it took from its songs, so an album with no
  MusicBrainz credit whose stored artist is empty, or is the single credit every song also leads with, takes the artist every song's **resolved** credit
  leads with. An album tagged with a joined text that no song leads with keeps it (Jellyfin's credit, as FR-2 says).
- *Retired* (FR-3) is a row that had a stored credit on a live album or song and has none after FR-2. A row nothing ever credited is not retired.
  The artist NFO step and the tag sync to Jellyfin skip a retired id; its artwork fetch is not changed.
- *The first artist of a retired id* (FR-4) is the artist most of its albums and songs now lead with, the album/song order of the library on a tie.
- *An `mb-` artist* has no picture, backdrop or biography until a Jellyfin row of that name exists (it is folderless, phase 277 FR-277-1/1a); the image routes
  answer 404 for it. Tagging one in the admin answers 404 too — the tag routes read stored rows.

### Build note — piece C (DEB-11044, 2026-12-27)

FR-8 and FR-9 are `MusicStore.syncMusicBrainzArtists` (stored rows, run at the end of `scan_music` and at the start of `fetch_music_artwork`),
`MusicArtistIdentity` (rung 1 reads Jellyfin rows only; a stored `mb-` row the view makes keeps its fields, one it does not make is left out) and
`MusicMediaService.artistFolder` (`{data}/music-artists/mb-{mbid}/`, created when the first picture is written).

- *The scan* skips `mb-` ids when it marks gone artists missing; the sync after it does that for them. `music.artists` in `/api/health` and the scan's
  sentence still count Jellyfin's rows only, so the counts do not move. `path` stays null, which is why `artist_images_missing` and the *no picture*
  triage leave an `mb-` artist out without a new rule.
- *The links.* An `mb-` row is made from a credit, so no artist match has read MusicBrainz's page of the person. `fetch_music_artwork` reads it once
  (`urls`, type, aliases) when the row has no links and no biography run yet, and again on the `all` scope; a MusicBrainz that does not answer leaves the
  biography to the next run. Commons, Discogs and Wikipedia read those links as for any matched artist.
- *Backdrop and logo* only for an artist with an album of their own or a song they are credited first on, read through the identity snapshot.
- *A selection* (the Library's *Fetch covers*) takes the `mb-` artists of the chosen albums' MusicBrainz credit as well.
- *The admin's Artwork tab* shows its no-folder line only for an artist with neither a folder nor an `mb-` id.

## Amendment (2026-12-27) — a MusicBrainz-only artist gets a picture, a biography and a tag (DEB-11030)

**What is missing.** Piece A's build note: an `mb-` artist (FR-1 rung 2, a person MusicBrainz names who has no Jellyfin
row of their own name; nearly all of them guests, the rest the second name on a duo album) has no stored row. So it
has no picture, backdrop or biography, its image routes answer 404 and its page shows the letter avatar, and the admin's
tag routes answer 404 for it. Two shipped rules are why, and this amendment changes both **for `mb-` artists only**:
phase 277 FR-277-1a (*an artist with no folder has no artwork, "nowhere to put a picture"*) and *music tags reach
Jellyfin* FR-5 (*a credit-only artist takes no tag*). Every other artist, a folderless Jellyfin row included, is
unchanged.

**FR-8 — An `mb-` artist is stored, and has a place for its pictures.**

1. **Its row.** At the end of each `scan_music` and at the start of each `fetch_music_artwork`, the backend stores a `music_artist` row for
   every `mb-` artist the view names that has none: id `mb-{mbid}`, MusicBrainz's name, its `mbid`, match state
   *matched*, `path` null. The table is unchanged (no migration): the row is an ordinary row whose id starts `mb-`.
2. **The scan leaves it alone.** The scan never marks an `mb-` row missing because Jellyfin does not report it, and
   FR-1 rung 1 never takes one (it picks among **Jellyfin** rows only). When the view makes `mb-{mbid}`, it reads that
   row's stored fields (picture states, biography, `updatedAt`). A row the view no longer makes (its credits are gone,
   or a Jellyfin row of that name now takes the MusicBrainz id) is not an artist anywhere and is marked missing as any
   gone artist is.
3. **Its pictures live in jellystructure's data folder**, beside the database: `{data}/music-artists/mb-{mbid}/`, with
   the file names phase 277 uses in an artist folder (`folder.jpg`, `backdrop.jpg`, `logo.png`). Jellyfin does not know
   the artist, so nothing is lost by Jellyfin never reading them. The folder goes when the row is deleted.

**FR-9 — `fetch_music_artwork` and the biography reach an `mb-` artist.** The run step treats an `mb-` artist as a
matched artist whose folder is FR-8.3's:

1. **Picture:** the FR-277-1b chain, by MusicBrainz id (fanart.tv `artistthumb` → Wikimedia Commons → Discogs), with
   locks, the `missing`/`all` scopes, `KnownFailures` and the existing pacing as for any artist.
2. **Backdrop and logo** (fanart.tv only) only for an `mb-` artist in the Artists list (FR-5: an album of their own or a
   song credited first). A guest gets a picture and a biography, not a backdrop, which keeps the first pass and the data
   folder small.
3. **Biography:** FR-277-6 as for any matched artist, stored on the row. No `artist.nfo` is written (no folder); a
   Commons licence line is kept on the row and shown on the Artwork tab as for any artist.
4. **No Jellyfin refresh** is sent for an `mb-` artist.
5. **Not counted as work:** an `mb-` artist with no picture is not in `music.artist_images_missing` and is not a *no
   picture* triage item. Several hundred guests without a picture are not a to-do list.
6. **The admin's Artwork tab** for an `mb-` artist shows *in use*, *Upload* and *Use* as for a folder artist, writing
   to FR-8.3's folder. Its no-folder line is not shown.
7. **Every reader follows:** the TV image route (`/api/tv/image/music/{artist|background}/{id}`), the admin's
   `/api/music/image/artist/{id}/{kind}`, and every `imageUrl`/`pictureUrl` built from the row's states. No wire field
   changes: an `mb-` artist's picture URL goes from null to a URL, as for any artist that gains one.

**FR-10 — An `mb-` artist can carry a tag, and it covers everything credited to them.**

1. `music_js_tag` accepts `subject_kind = artist` keyed `mb-{mbid}`. The admin's tag row, the Tag facet, a tag's
   deletion and *Remove from the ‹n› outside its scope* reach it as any artist (music tags FR-5's closed list of writers
   is unchanged).
2. **What it covers.** Every album whose credit names the artist (all its songs) and every song whose credit names
   them, at any position: the duo album, and each song they are a guest on. This is the folderless reading of FR-5's
   *"an artist's covers everything in their folder"*.
3. **How it reaches Jellyfin.** Jellyfin has no item for the artist, so the tag is sent as **the same tag on each album
   and song of 2**, through music tags FR-2 (`album.nfo`, else the item update; a song by the item update). The record
   stays one row on the artist: those album and song tags are derived, never stored, so removing the artist's tag
   removes them unless the album or song carries the tag itself, and a credit change moves them. Music tags FR-3 (when
   it is sent) and FR-4 (the hourly check) compare Jellyfin against each item's **effective** tags: its own, plus those
   carried here and by FR-6.
4. **Ravilo decides the same way.** For music tags FR-6, a song's tags are its own, its album's, its folder artist's,
   and those of every `mb-` artist its credit or its album's credit names. This is FR-6's derivation in the view
   (`snapshot.jsTags`), extended to `mb-` artists.
5. **When the artist stops being `mb-`** (a Jellyfin row of that name takes the MusicBrainz id), its tags carry by
   MusicBrainz id, as music tags FR-5's carry already says.
6. **The admin's help line** under an `mb-` artist's tag row reads: *"This artist has no folder in Jellyfin, so a tag
   here is put on every album and song credited to them."* Admin only, English only. The album and song pages' tag rows
   show their own tags as today.

**Not in this amendment:** a folderless **Jellyfin** row (phase 277 FR-277-1a). It keeps Jellyfin's own picture and
takes no tag; giving it either is the separate decision FR-277-1a's amendment already names.

**Tests** (`linuxX64Test`, `dev.jellystructure.music`):

1. FR-8: after a scan, each `mb-` artist of the view has a stored row; a second scan leaves it present and keeps the
   same id; a Jellyfin row of the same name without a MusicBrainz id still wins rung 1 over the stored `mb-` row; a
   row whose credits are gone is marked missing.
2. FR-9: `fetchArtwork` with a fanart.tv key downloads a thumb for an `mb-` artist into
   `{data}/music-artists/mb-{mbid}/folder.jpg` and sets its image state; a guest gets no backdrop download; a listed
   `mb-` artist does; `artist_images_missing` leaves an `mb-` artist out; the TV image route answers the file.
3. FR-10: a tag on an `mb-` artist shows on the effective tags of the duo album, its songs and a guest song, and on
   none other; removing it removes them; an album that carries the tag itself keeps it; `musicVisible` lets an
   allowed-list device play exactly those songs; the tag-check pass sends the album and song updates and nothing for
   the artist.

**Acceptance** (QA after a deploy and the first `scan_music` and `fetch_music_artwork` past it; `prod-backend` plus a
browser and one Ravilo client, no specific device). Never name an artist in the report.

1. The duo album's second singer (acceptance 2 above) shows a picture in Ravilo where it showed a letter, and a
   biography where MusicBrainz links one.
2. A guest found through search shows a picture when one of the three sources has one; their page has no backdrop.
3. Report how many `mb-` artists got a picture, the size of `{data}/music-artists/`, and that
   `music.artist_images_missing` did not rise.
4. In the admin, tagging an `mb-` artist answers 200, and the tag appears on the duo album and the guest song in
   Jellyfin. Removing it takes it off both.

**Build.** Two pieces, in this order: **C** FR-8 and FR-9 (stored row, data folder, artwork and biography), then **D**
FR-10 (tags), which needs C's stored row. Neither changes the wire, the schema or the match (`MusicMatchService`).

## Amendment (2026-12-29) — an artist is called by its own MusicBrainz name, never by the credit printed on one release (DEB-11492)

**What goes wrong.** Reported from an install outside the household, on v1.88-10, after matching about 115 ripped
CDs. On one early release, MusicBrainz's credit for a band prints its members' names (*{member A}, {member B} &
{member C}, {member D}*) under the band's own artist id. The band is then shown under that text, on its artist page
and in the admin. A search for the band's name finds neither the band nor its albums. Every one of its albums
carries the *check* chip (phase 283 FR-283-1), because the folder's artist no longer agrees. The band's
`artist.nfo`, its folders and its file tags all carry its own name.

**Why.** Three places read MusicBrainz's *credited-as* name (`artist-credit[].name`) where FR-1 and FR-8 say *the
MusicBrainz artist's name* (`artist-credit[].artist.name`):

1. The matcher stores one name per credit, `MusicMbCredit.name`. It takes the printed name and falls back to the
   artist's own name only when the printed one is blank (`MusicScoring.credits`).
2. FR-1 rung 1 compares Jellyfin rows against the **first** printed name the view meets for each id. Piece A's build
   note says so (*"MusicBrainz's credit name as the matcher stored it"*); that note contradicted FR-1 and this
   amendment supersedes it. The band's own folder row has the right name, yet it is not found, even when it carries
   that MusicBrainz id, and FR-3 retires it.
3. Rung 2 names the `mb-` artist with that same first printed name. FR-8.1 stores the name once and never rewrites it.

**FR-11 — An artist's name is MusicBrainz's name for the artist.**

1. **Both names are kept.** Each stored MusicBrainz credit keeps the printed name **and** the artist's own MusicBrainz
   name. A credit stored before this amendment has only the printed name. It reads as today until its album is
   matched again or refreshed from its own ids (FR-276-3's `all` scope).
2. **Rung 1 reads the id first.** A Jellyfin artist row that carries the MusicBrainz id is that person, whatever its
   name. A row without the id is the person when its name equals, folded as FR-1 folds, any of:
   - the artist's own MusicBrainz name;
   - one of its MusicBrainz aliases;
   - any name a stored credit prints for that id.

   The tie order is FR-1's: the row carrying the id, then a folder-backed row, then the lowest id. A row is still the
   person for one id only. The printed names are in the list so that an artist whose MusicBrainz name is written in
   another script keeps its folder row, its picture and its tags.
3. **Rung 2 and FR-8 use MusicBrainz's name.** A new `mb-` artist takes the artist's own MusicBrainz name. A stored
   `mb-` row whose name differs takes that name at the next FR-8 sync. It keeps everything else FR-8.2 keeps: its
   pictures, biography, tags and `updatedAt`. If no stored credit has the artist's own name yet, the row takes the
   printed name most of its credits share; on a tie, the first in library order.
4. **An old id keeps opening the person.** A Jellyfin row that was retired only because of this defect comes back. The
   `mb-` row it replaced becomes FR-8.2's *row the view no longer makes*. As FR-4 does for a retired row, its id still
   answers on `GET /api/tv/music/artist/{id}` and on the admin's artist page, and opens the artist that now holds the
   MusicBrainz id. An installed app's saved link or back stack keeps working.
5. **Nothing else changes.** Which people an album or song credits (FR-2), the clients' join (D5), the stored ids and
   the wire stay as they are. The album and song `artists` keep their shape; only a name can change.

**Tests** (`linuxX64Test`, `dev.jellystructure.music`):

1. `MusicArtistIdentityTest`: an id whose credit on one album prints a members' text, and whose MusicBrainz name
   equals a folder row's name. The folder row is the artist on every album, under the folder's name, and is not
   retired. No `mb-` row is made.
2. The same with the folder row carrying the MusicBrainz id and a name in another script than MusicBrainz's. The row
   wins.
3. An id credited under two different printed names on two albums is one artist, named by MusicBrainz, whichever
   album comes first in library order.
4. A stored `mb-` row with a printed name is renamed at the next sync. Its picture states, biography and tags are kept.
5. A credit stored without the artist's own name behaves as before this amendment.
6. `MusicBrowse`: a search for the MusicBrainz name finds the artist and its albums.
7. `MusicFlagsTest`: the band's albums, in its own folder, raise no `folder_disagrees`.
8. `GET /api/tv/music/artist/mb-{mbid}` for the replaced `mb-` row answers the artist that now holds the id.

**Acceptance** (QA after a deploy and the first `scan_music` and match run past it; `prod-backend` and a browser,
read-only; no device). Never name an artist in the report.

1. Report how many live artists changed name, and that no artist name in the admin's Artists tab is a printed credit
   joining two or more names whose MusicBrainz artist has a name of its own.
2. Report that the *check* count on the Music page did not rise.
3. For one artist that changed name, an old `mb-` id from before the deploy opens that artist.

**Build.** One piece (backend). No schema migration: the credit is stored inside the album and song rows, and a
missing artist name reads as before (FR-11.1). No wire change.
