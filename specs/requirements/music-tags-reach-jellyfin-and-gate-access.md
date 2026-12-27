# A music tag reaches Jellyfin, so an account's tag lists decide who hears it

Task: DEB-7166

> Owner, DEB-7166, 2026-12-03 (comment `775d0dbf`): *"Let's update the requirements. So tags from jellystructure are
> applied properly, so jellyfin sees it as well. I don't fully know the difference between Song/Album/Artist tags and so
> on. So please investigate that properly as well before creating this task to be implemented. I just want to be sure
> that I can tag music and then give access via tags for specific users."*
>
> And on the same task, 2026-12-03 (comment `36bb7447`): *"But I only bought the song. I would like to be able to tag a
> song or an album or an artist and it will have effect in jellyfin and ravilo. […] If I tag a song, does that mean in
> ravilo, the album will not be shown? I would like it to be shown. So it's just that the album only contains 1 song
> […]. But if the album is tagged then all songs are available and same one level up, artist is tagged, then all albums
> and songs are available."*

The ask came from a song the owner tagged in the admin. The tag was on the owner's own account's allowed list, and
the song still could not be found in Jellyfin. That is what DEB-3701 built: a music tag lives only in jellystructure's
database (its D2 and FR-10), so in Jellyfin the song has no tag. An account with an allowed list then cannot see it,
and in Ravilo it sees no music at all (`a-tag-filter-holds-on-every-ravilo-surface.md` FR-2).

## Scope

Backend and admin. This spec covers four things:

1. It sends every jellystructure tag on a song, album or artist to Jellyfin (FR-1 to FR-4).
2. It lets an **artist** carry jellystructure tags, beside songs and albums (FR-5).
3. It makes Ravilo decide each song the way Jellyfin does, and show an album or an artist **when the viewer can hear
   at least one of its songs**, holding only those songs (FR-6).
4. It extends the filter-tag disagreement finding to music (FR-7).

- **Amends** `songs-and-albums-carry-jellystructure-tags-and-a-tag-has-a-scope.md` (DEB-3701), D2, D4 and FR-10.
  Its FR-10 asked that the later spec amend the tag-filter FR-2 in the same change, so that is done here too.
- **Amends** `a-tag-filter-holds-on-every-ravilo-surface.md` FR-2. That FR rested on *"in Jellyfin no music or
  audiobook carries a tag"*, which stops being true here for music. Both files carry a dated pointer to this one.
- **The constitution does not change.** Invariant #6 (JS tags always survive) still holds. The record of a music tag
  is still jellystructure's `music_js_tag`, and Jellyfin receives a copy. Nothing here writes `<lockdata>` or locks a
  field (§ NFO Files).
- **Audiobooks are not in this spec.** A book's tag stays in jellystructure, and FR-2 still hides audiobooks from an
  account with an allowed list. A later spec can send book tags to Jellyfin the same way.
- **Clients:** none. Ravilo renders what the server serves. Lists change length and no field is added, removed or
  retyped (FR-8). The label is `jellystructure-admin`.

## Song, album and artist tags in Jellyfin (measured 2026-12-03)

The facts were read from Jellyfin 12.1's source (prod answers `12.1.0`) and then confirmed in a throwaway Jellyfin
12.1.0 container. The container had a stand-in library, `ArtistA/AlbumA`, `ArtistA/AlbumB` and `ArtistB/AlbumC`, laid
out the way Lidarr lays music out. It also had two accounts: one with the allowed list `[paidtag]` and one with the
blocked list `[paidtag]`.

- **Jellyfin turns an artist folder into the artist** (`MusicArtist`), an album folder into the album, and each file
  into a song. So the artist is the album's parent, and the album is the song's parent.
- **A tag reaches down, never up.** Jellyfin checks an item's own tags together with the tags of every folder above
  it, and of the library (`GetInheritedTags`, and the `Parents` join in `BaseItemRepository`). So:

| Tagged | The account with the **allowed** list sees | The account with the **blocked** list loses |
|---|---|---|
| A **song** | that song in Songs and search, and it plays. **Not** its album, and not its artist | that song |
| An **album** | the album, all its songs, and the album page | the album and all its songs |
| An **artist** | the artist, every album and song in their folder, and the artist in Artists and Album artists | everything by that artist |
| Nothing (today) | **no music at all** | nothing |

- **An artist appears in an allowed-list account's Artists list only when the artist itself carries the tag.**
  Tagging every album by an artist is not enough. Jellyfin filters the artist row by the artist's own inherited tags,
  and nothing sits above an artist except the library.
- **A song's tag set through Jellyfin's API survives.** It was still there after a full library scan and after
  *Replace all metadata* on that song, locked or not. Jellyfin reads no NFO for a song and takes no tag from an audio
  file's frames, so nothing in a refresh brings a song's tags back empty.
- **Jellyfin reads `<tag>` from `album.nfo` and `artist.nfo`** (`AlbumNfoProvider` and `ArtistNfoProvider` use the
  shared NFO parser), the same way films get theirs from `movie.nfo`.

**What this means for the owner** (this goes into the admin's help text, FR-5):
- **Tag a song** to share that one song. **Tag an album** to share all its songs, or **tag an artist** to share
  everything in their folder.
- **In Ravilo** (FR-6), the account sees a tagged song inside its album and under its artist. The album then holds
  only the songs the account can hear: one song, if only one is tagged.
- **In Jellyfin's own apps**, a song-only tag shows the song under Songs and in search, and it plays, but its album
  and artist do not appear. Jellyfin cannot show an album without letting the account into all of it: an album's tag
  reaches every song below it, and a song's tag reaches nothing above it. jellystructure cannot change that without
  exposing the album's other songs. Ravilo is where the household listens, so FR-6 is where the owner's album view
  is delivered.
- **To give an account access:** put the tag on that account's allowed list in Jellyfin.
- **To keep the music from everyone else:** an account with an allowed list already cannot see it unless the tag is on
  that list. An account with **no** lists sees everything, so to hide the music from such an account, put the tag on
  its blocked list.

## Requirements

**FR-1 — Every music tag reaches Jellyfin.**
- When a jellystructure tag is on a song, album or artist, Jellyfin's item carries it, whichever of the six writers
  put it there (DEB-3701 FR-5, with the amendment for `LIDARR`).
- When the last writer takes it off, Jellyfin's item loses it.
- This covers every tag on the item, whatever its scope.

**FR-2 — How it gets there.**
- **Albums and artists:** `album.nfo` and `artist.nfo` (FR-277-4) get one `<tag>` per jellystructure tag. Jellyfin is
  then asked to refresh the item, which is the film pattern. The NFO is written unlocked, as every NFO is.
- **Songs:** Jellyfin has no NFO for a song, so the song item's `Tags` are set through Jellyfin's item update
  (`POST /Items/{id}`, a read-modify-write of the item). No field is locked.
- **Only the jellystructure-named tags are jellystructure's to change.** A tag on the Jellyfin item that is not one of
  `js-tags.json`'s names is left alone. Jellyfin's music carries none today.
- **When `album.nfo` or `artist.nfo` is not jellystructure's to overwrite** (FR-277's hash says someone rewrote it, and
  `overwrite_nfo` is off), the tag goes through the item update instead, as for a song. The NFO stays as the person
  left it.

**FR-3 — When it is sent.**
- Straight after a tag is added or removed by any writer. That covers *Apply to all songs in album*, a bulk
  *Tag…* or *Untag…*, a tag's deletion, *Remove from the ‹n› outside its scope*, the carry and the Lidarr pass.
- At the end of every `scan_music`, for each song, album or artist that is new or whose id changed in that scan.
  That way a tag carried to a Lidarr upgrade's new item (DEB-3701 FR-7) reaches the new item in Jellyfin.
- A bulk change sends one update per item and never refreshes the whole library.

**FR-4 — Jellyfin is checked against the record.**
- A pass runs at most hourly and after each `scan_music`. It compares each present album's, artist's and song's
  jellystructure tags with the `Tags` Jellyfin answers for that item, and repairs any difference through FR-2.
- A repair that fails is retried on the next pass. It is never retried in a tight loop.
- A failed send never undoes the tag in jellystructure: the database is the record.

**FR-5 — An artist can carry jellystructure tags.**
- `music_js_tag` accepts `subject_kind = artist`. The key is the artist's Jellyfin id, for an artist that has a folder
  (`MusicArtist.path` not null). A credit-only artist has no folder in Jellyfin's tree, so it takes no tag.
  *Since 2026-12-27* an `mb-` artist (no Jellyfin row at all) takes a tag keyed `mb-{mbid}`, sent as the same tag on
  every album and song credited to them (`one-person-is-one-artist.md` FR-10, DEB-11030).
- **The writers stay a closed list.** The admin's add and remove, a tag's deletion and *Remove from the ‹n› outside its
  scope* reach artists. *Apply to all songs in album*, the carry, and `LIDARR` add only to the kinds they already add to.
- **The carry.** An artist whose id changes (a renamed folder) carries its tags to the artist with the same folder
  path, else the same artist MBID. A rung with two candidates carries nothing, and the tags are listed under DEB-3701
  FR-8.
- **The admin.** The artist page gets the album page's *Jellystructure tags* row (DEB-3701 FR-9). Library → Music's
  Artists list gets the Tag facet. Metadata → Tags counts artists. Only tags whose scope covers Music are offered.
- **The help line** under the tag row, on the song, album and artist alike: *"A tag here reaches Jellyfin. Accounts
  with this tag on their allowed list can play it; accounts with it on their blocked list can't. An album's tag covers
  its songs, an artist's covers everything in their folder."*

**FR-6 — Ravilo decides each song as Jellyfin does, and shows the album and artist around it** (amends
`a-tag-filter-holds-on-every-ravilo-surface.md` FR-2, and reads its FR-1 for music as below).
- **A song is playable** to a device when, after the library grant:
  - none of the song's tags is on the device's blocked list; and
  - the allowed list is empty, or it shares at least one tag with the song's tags.

  A song's tags, for this purpose, are its own, its album's and its folder artist's: the artist whose folder holds the
  album, as in Jellyfin. This is exactly Jellyfin's rule, so every song Ravilo offers is one Jellyfin streams to that
  account.
- **An album or an artist is shown** when it holds at least one playable song, and it then holds **only** those songs:
  - the album page, its track list, its track count and duration, *Play*, *Shuffle* and queueing hold only them;
  - the artist page and its album list, top songs and radio hold only them too;
  - the cover, artist image and backdrop come from jellystructure (`/api/tv/image/music/…`), so they load for a
    partly visible album.

  So a tag reaches down and the view reaches up:
  - a tagged **song** brings its album and artist into view, holding that one song;
  - a tagged **album** brings all its songs and its artist into view, the artist holding that album;
  - a tagged **artist** brings everything in their folder.

  A blocked song leaves its album in view with the rest of its songs. An album whose every song is blocked disappears.
- **Tag-filter FR-1 for music** reads: a song is offered only if Jellyfin would let that account play it, and an album
  or artist is shown only as a container of such songs. It never shows a song name the account cannot play.
- **This replaces** *"a viewer whose allowed list is non-empty sees no music"* and *"a blocked list alone hides none"*.
- **One predicate.** `musicVisible` decides a song from its tags and the device's two lists. Album and artist
  visibility is derived from their playable songs and never decided separately. Every music caller goes through it,
  as FR-2 already required: home, albums, artists, tracks, genres, search, album and artist pages, lyrics, playlist
  entries, play, favourite and sessions.
- **The music caches.** A tag change on a song, album or artist invalidates the music caches, the same way a policy-hash
  change does, so a newly tagged album appears within the existing five-minute window (tag-filter FR-8).
- **What still holds:** audiobooks are unchanged. The access line on Users & devices reads *Music: tagged only*
  for an account with an allowed list (it read *Music: no*).

**FR-7 — The disagreement finding covers music.** Tag-filter FR-7's hourly comparison of *titles here with the tag* and
*titles Jellyfin answers to `GET /Items?Tags=<tag>&Recursive=true`* counts albums, artists and songs too. Its sentence
reads *‹n› titles or songs have…*, and *Save to Jellyfin* runs FR-4's repair for them.

**FR-8 — The wire is unchanged.** No field is added, removed or retyped on `/api/tv`. An allow-listed device sees more
music, and a block-listed device sees less.

## Acceptance

1. **Reaches Jellyfin** (a `linuxX64Test` against a fake Jellyfin):
   - tagging a song sends one item update with the tag;
   - tagging an album writes `<tag>` into `album.nfo` and asks for one refresh;
   - tagging an artist writes `<tag>` into `artist.nfo` and asks for one refresh;
   - removing each one takes it back off;
   - a non-jellystructure tag already on the Jellyfin item is kept.
2. **Not ours to overwrite.** With a rewritten `album.nfo` and `overwrite_nfo` off, the album's tag goes through the
   item update, and the NFO is byte-for-byte unchanged.
3. **Survives an upgrade.** A Lidarr-upgraded song whose tag DEB-3701 FR-7 carried has the tag on its **new** Jellyfin
   item after the scan.
4. **Repair.** The FR-4 pass puts back a tag removed in Jellyfin, and takes off a jellystructure-named tag that the
   record no longer has.
5. **Artist writers.** `MusicJsTagsTest`'s closed list holds with `artist`. A sixth writer is still a failure.
6. **Ravilo** (`linuxX64Test`, on the stand-in library of the measured section above, with `/api/tv` music home,
   albums, artists, tracks, album and artist pages, and search):
   - **Song tagged** (`AlbumA`'s first song): an allowed-list device sees `ArtistA` holding `AlbumA`, and `AlbumA`
     holds that one song, with a track count of 1. `AlbumB`, `ArtistB` and the album's other song are nowhere,
     including search.
   - **Album tagged** (`AlbumB`): the device sees `ArtistA` holding `AlbumB` with all its songs.
   - **Artist tagged** (`ArtistB`): the device sees `ArtistB`, `AlbumC` and all its songs.
   - **Blocked list:** a blocked-list device loses the tagged song and keeps `AlbumA` with its other song. With the
     album tagged, it loses the album.
   - A device with no lists sees everything, exactly as before.
7. **Owner check, after deploy.** The owner's account has the tag on its allowed list.
   - **Ravilo:** the tagged song's album appears, holding that song, and the song plays.
   - **Jellyfin's web client:** the song appears under Songs and in search, and plays.
   - **An account with no lists** and the tag on its blocked list sees the album without that song.

## Build order

One engineer, in order. Each slice is `blocked` by the one before it.

1. **Songs and albums reach Jellyfin:** FR-1 to FR-4, for songs and albums. This alone makes the tagged song
   findable and playable in Jellyfin.
2. **Ravilo follows:** FR-6 and FR-7. The tagged song then shows inside its album in Ravilo.
3. **Artists:** FR-5, FR-2's `artist.nfo` leg, and FR-6's artist term.
