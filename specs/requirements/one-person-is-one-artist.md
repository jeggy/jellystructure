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
| D2 | Is a guest in the Artists list | **No.** The list holds every artist with an album of their own or a song they are credited first on (about 633 today, against 659 rows now). A guest has a page, is found by search, and is opened from any album or song that names them. Listing all 1,191 would add 558 mostly one-song names, nearly all without a picture |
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
- **QA**: acceptance 1–6 on the phone and the TV against prod, no device-specific state.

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
