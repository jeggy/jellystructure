# Choose which versions play before Play all

Task: DEB-8577

> Owner, 2026-12-14 (DEB-8577), with a screenshot of an artist page on the Mac with the *Play all ▾* menu open
> (*Oldest first*, *Most played*): *"I would like a 3 dotted small icon on each of the options here, and when those
> are pressed a popup is shown before playing all "Oldest first" or "Most played" etc. And in this popup, you can
> filter the music. So a list of all our current badges will be shown (only ones that are actually available in this
> artist/album etc, and a checkbox beside it (remember what was chosen last time for this artist/album/etc, but when
> first time, then the default should be checked.). This way it should be easy to play all songs from an artist from
> their first album to their last album, but filtering live songs, remixes, interlude/silent songs."*

## Scope

Ravilo's artist page and album page on the phone and the desktop (Mac, Linux). The TV, the web and the receiver have
no artist or album page for music (R380 FR-R380-9; the web has no music mode). This is the filter that R344 and the
song-versions brief (§E) deferred to *"later, own phase"*: *"the filter before Shuffle on an artist (Without live and
remixes)"*, first asked for by the owner on 2026-10-01. The *badges* are the version chips of R344 / 292: *Live, Demo,
Remix, Instrumental, Cover, Acoustic, Edit, Alternate, Session, Interlude* (Interlude covers intros, outros, skits and
silent tracks, DEB-8140).

The client already receives every song's `versions` in every answer it would filter: the artist's `topTracks`, the
selection route's answer, and the album's tracklist. So this work is **client only, with no wire change**.

## What is there today

- **Artist page** (`an-artist-plays-in-release-order.md` FR-1, FR-2). *▶ Play all | ▾*: the main half plays newest
  release first through `GET /tv/music/selection?scope=artist&sort=newest`. The ▾ holds *Oldest first* (the same route,
  `sort=oldest`) and *Most played* (the page's `topTracks`, locally). The *Shuffle* pill beside it shuffles `topTracks`
  locally. Nothing is remembered (D5 there).
- **Album page** (R373, `AlbumEditions.kt` `albumPlayRows`). *Play album | ▾*: the rows are *Play album* and *Shuffle*,
  and, when the album has extras or B-sides, a separator and *Play album + extras* and *Shuffle + extras*. Every row
  plays locally. Nothing is remembered (the DEB-2254 amendment retired the old pick).
- **Version chips** (R344 FR-R344-1 – FR-R344-5). `versions` is the song's type keys as shown, in 292's order. A
  Session whose Live the owner removed is sent as `session` alone. 292 FR-292-4 gives filters a second reading:
  *"What a filter matches treats Session as Live."*
- **A device-local store** (`MusicDeviceStore`, `get`/`put`) keeps the listening mode, *Even volume* and the queue.
  It is cleared at sign-out (`forgetListening`).

## Decisions

| # | Question | Answer |
|---|---|---|
| D1 | Which pages get the ⋯ (PO call) | The **artist page and the album page**: the two pages the owner names (*"this artist/album"*) and the two that have a ▾ of orders. Browse's and Listen's *Play all ▾* (R388) and the playlist page are not in this piece (*Out of scope*) |
| D2 | Does a plain tap on a row, or on the main half, use the remembered choice (PO call) | **No.** A plain tap plays everything, as today. The memory only pre-ticks the popup. This is the owner's wording (*"a popup is shown before playing"*), and a hidden standing filter would make songs go missing with no sign on screen |
| D3 | Where the choice is remembered (PO call) | **On this device**, per artist and per album, beside the listening mode and the queue. One choice per page, shared by all of that page's rows |
| D4 | The artist page's main half has no row, so no ⋯ (PO call) | The ▾ gains ***Newest first*** at the top, so every order has a ⋯. The main half still plays newest first on a tap |
| D5 | The artist's *Shuffle* (PO call) | The ▾ gains ***Shuffle*** at the bottom, after a separator, with its own ⋯. That is the owner's 2026-10-01 case (*"shuffle all songs, excluding Remixes and Live"*). The *Shuffle* pill stays and is unchanged |
| D6 | The look of the ⋯ and the popup | **Rannvá's design round** (DEB-8580, `design/incoming/2026-12-14-choose-versions-before-play/`), reviewed by the owner on its pictures. The behaviour below does not depend on it |
| D7 | The round's open points (PO calls, 2026-12-14) | The count line shows in the *no version* state too (*11 of 11 songs*). No Faroese frames: Danish is the longer language for every string here. The album ▾ running under the phone's bottom bar is fixed in this work (FR-1). The desktop focus ring is the app's own (focus-rings spec), not the tick's accent |
| D8 | Songs with no version (owner, 2026-12-14, on the round's pictures) | *"Show clearly that some songs have no version (basically all normal songs) and these should also be possible to check/uncheck."* They get a ***No version*** row of their own, ticked by default like every type (FR-3, FR-4). This replaces the earlier PO call that such songs always play |
| D9 | A song with a ticked and an unticked type (PO call, 2026-12-14, raised by the redraw DEB-8595) | **Left out: an unticked type wins.** The owner's case is leaving things out (*"filtering live songs, remixes, interlude"*), and a *Live + Acoustic* song must stay out when *Live* is unticked. The other reading (a song plays when any one of its types is ticked) would let it through. The cost: with only *Live* ticked, a *Live + Acoustic* song and a *Session* song stay out until their other type is ticked too |

## Requirements

**FR-1 — A ⋯ on each row.** On the artist page and the album page, every play row in the *▾* menu carries a small ⋯
button at its trailing end.

- A tap on the row itself plays as it does today (D2).
- A tap on the ⋯ closes the menu and opens the popup for that row's order (FR-3).
- The artist page's ▾ rows, in order: *Newest first* (`browse.sort.newest`), *Oldest first*, *Most played*, a
  separator, *Shuffle* (`music.shuffle`) (D4, D5). *Newest first* plays what the main half plays.
- The album page's rows are unchanged: *Play album*, *Shuffle* and, when shown, *Play album + extras* and *Shuffle +
  extras*. Each gets a ⋯.
- On the phone the ⋯'s touch target is at least 48 × 48 dp, and it never shrinks the row's own target below 48 dp tall.
- Its accessible name is `music.filter.open`, read with the row's label (*"Choose songs, Oldest first"*).
- On the desktop the ⋯ is its own focus stop after its row. Return on it opens the popup.
- On the phone the whole ▾ menu stays above the bottom bar and inside the window. Today the album page's menu with
  extras runs under the bottom bar on a 412 × 915 phone (DEB-8580, `s05-album-menu`), so its last row,
  *Shuffle + extras*, and that row's ⋯ cannot be reached. When the menu does not fit below the control, it opens
  above it, and when it fits neither way, it scrolls.

**FR-2 — Which songs a row plays.** Each row's song set is exactly what a plain tap on it plays today:

| Page | Row | Songs |
|---|---|---|
| Artist | Newest first, Oldest first | the selection route's answer, `scope=artist`, `sort=newest`/`oldest` |
| Artist | Most played | `topTracks`, in its order |
| Artist | Shuffle | `topTracks`, shuffled as the *Shuffle* pill does |
| Album | each row | what `albumPlayFor` gives that row today |

The filter (FR-4) runs on that set, after the server's fold and order. It never re-orders it and never adds a song.

**FR-3 — The popup.** On the phone it is a bottom sheet. On the desktop it is the music mode's sheet as a dialog or a
popover (`HandsetSheet`). It holds, top to bottom:

1. **A heading:** the row's label (*Oldest first*, *Shuffle + extras*), and under it the artist's or the album's name.
2. **A *No version* row** (`ver.none`), first, when at least one song in the set has no type this app knows: the
   normal songs, usually most of the set (D8). It has the same count and checkbox as a type row. Its label is not a
   version chip, because it is not a version: the round draws how it reads apart from the chips.
3. **One row per type that at least one song in the set has.** Types are listed in 292's order. Each row shows the
   type's chip as the song rows draw it (R344 FR-R344-2), the number of songs in the set that have it
   (`music.songs_n` / `music.songs_one`), and a checkbox at the trailing end. A tap anywhere on the row toggles it.
   *Ticked* means "these songs play".
   - A type the set has no song of is not listed.
   - A key this app does not know is not listed and never filters.
4. **A count line:** `music.filter.count`, for example *"38 of 52 songs"*, updated as the ticks change.
5. **The primary button:** the row's verb. *Play* (`music.play`) for every play row, and *Shuffle* (`music.shuffle`)
   for a shuffle row.

Dismissing the popup (outside tap, Back, Escape) plays nothing and remembers nothing.

States:

- **Loading.** For a row whose set comes from the selection route, the popup opens at once and shows a busy
  indicator in place of the type rows while the request runs. On the phone it is the music mode's three-dot pulse. The
  desktop has none today, and the round draws the same pulse there. The button is disabled until the answer arrives. The
  request is the one the row makes today: one in flight, and the same failure toast. On a failure the popup closes.
- **No version at all.** When no song in the set has a type, the popup holds the *No version* row alone, ticked
  (*11 songs*), and the count line (*11 of 11 songs*) (D7, D8). Unticking it leaves nothing, as below.
- **Nothing left.** When the ticks leave no song, the count line reads `music.filter.empty` and the button is disabled.

**FR-4 — The filter.** A song plays unless one of its types is unticked.

- A song with no type this app knows plays when *No version* is ticked, and is left out when it is unticked (D8). A
  song whose only keys are unknown to this app counts as *No version*.
- With only *Live* ticked, the set plays only its live songs. That is the reverse of the owner's first case, and it
  comes free with D8.
- *Live* unticked also leaves out every song whose `versions` holds `session`. That is 292's filter reading (FR-292-4),
  and the count on the *Live* row counts those songs too. *Session* unticked leaves out only songs with `session`.
- A song with two types (*Live + Acoustic*) is left out when either one is unticked. **An unticked type always wins
  over a ticked one** (D9). That is the admin's facet rule too (292 FR-292-11: *"Hide wins over Only"*).
- A type row's count is how many songs in the set **have** that type, not how many will play. The count line is what
  plays. With overlapping types the two can differ: with only *Live* ticked, *Live* says *9 songs* and the count line
  says *6 of 52*, because three of the nine also carry an unticked type.

**FR-5 — Remembering (D3).** Pressing the popup's button stores the **unticked** types for that page on this device.
They live in **one** `MusicDeviceStore` key, `play_filter`: a JSON object from `artist:<artistId>` or
`album:<albumId>` to the list of unticked keys, for example `{"artist:42":["live","remix"]}`. `MusicDeviceStore` cannot
list its keys, so one key is what lets a sign-out forget them all. That choice is shared by every row of the page.

- *No version* is stored as `none` among the unticked keys.
- The next popup for the same page starts from it. A type that was not unticked, including one the page did not have
  last time, starts ticked.
- The first popup for a page has every type ticked (the owner's *"the default should be checked"*).
- Ticking everything again and pressing the button stores an empty set.
- Sign-out clears the `play_filter` key with the rest of `forgetListening`. A value that does not parse reads as
  nothing stored.
- A plain tap on a row or on the main half never reads the stored choice (D2).

**FR-6 — Playing.** The button plays the filtered set from its first song exactly as the row does today: same
`MusicContext`, the queue **replaced** (R322 FR-R322-8), shuffle off for a play row, and shuffle on for a shuffle row,
with the same start rule as that row has today. Track gain applies as it does today.

**FR-7 — The desktop keyboard.** Inside the popup, Tab moves between the type rows and the button, and **Return**
toggles the focused row or presses the button. Space keeps R337 FR-R337-10's meaning: it plays or pauses whatever is
playing, and never toggles a row. Escape closes the popup.

## Wire

None. `versions` is already on every song item the sets come from (R344 FR-R344-1). An app built from this spec
against a server older than R344 gets empty `versions`, so every popup holds only the *No version* row and, left ticked, plays everything.

## Strings

New keys, in `i18n/en.json`, `da.json` and `fo.json` (da and fo are drafts, and the shipped table wins):

| key | en | da | fo |
|---|---|---|---|
| `music.filter.open` | `Choose songs` | `Vælg sange` | `Vel løg` |
| `music.filter.count` | `{n} of {m} songs` | `{n} af {m} sange` | `{n} av {m} løgum` |
| `ver.none` | `No version` | `Ingen version` | `Eingin útgáva` |
| `music.filter.empty` | `Nothing left to play` | `Intet tilbage at afspille` | `Einki eftir at spæla` |

Reused as they are: `browse.sort.newest`, `browse.sort.oldest`, `music.sort_played`, `music.shuffle`, `music.play`,
`music.songs_n`, `music.songs_one`, the `ver.*` chip names and the album page's `ed.*` row labels.

## Acceptance

1. **Client logic (`:ravilo-ui:desktopTest` or common tests).**
   - The rows for a set: *No version* first when the set has a song with no known type, then only the types present, in
     292's order, with their counts. `session` counts under *Live*
     too. An unknown key gives no row.
   - The filter: no-type songs play only while *No version* is ticked, and a song whose keys are all unknown counts as
     one; `["live","acoustic"]` is out when either is unticked; `["session"]` is out
     when *Live* is unticked; the order of the set is kept.
   - Remembering (against an in-memory store, not the device's): the first open is all ticked; a stored `{none}` pre-unticks *No version*; a stored `{live, remix}` pre-unticks those two and leaves a newly
     present `interlude` ticked; dismissing stores nothing; sign-out clears the key.
   - The count line and the disabled button when nothing is left.
2. **On a device (QA).** On the phone at 412 dp and on the Mac, signed in as a viewer:
   - An artist with live and remix songs. ▾ shows *Newest first, Oldest first, Most played, Shuffle*, each with a ⋯. A
     plain tap on *Oldest first* plays as before, live songs included.
   - ⋯ on *Oldest first*, untick *Live* and *Remix*, press *Play*. The queue runs oldest release first, keeps each
     release's track order, and holds no song with a *Live*, *Session* or *Remix* chip.
   - Reopen the popup on *Most played*. *Live* and *Remix* start unticked.
   - Untick *No version* and every type but *Live*, press *Play*. Only songs whose every chip is *Live* play. A *Live +
     Acoustic* song and a *Session* song stay out until *Acoustic* or *Session* is ticked too (D9).
   - An album page's ⋯ on *Play album* lists only that album's types, and its memory is separate from the artist's.
   - On a 412 × 915 phone, an album with extras: every row of the ▾, *Shuffle + extras* included, and its ⋯ can be
     tapped, with nothing under the bottom bar.
   - Danish holds. TalkBack and VoiceOver read the ⋯'s name with its row.

## Build

1. **Design round** (Rannvá). The ⋯ on the menu rows and the popup's states, on the phone and the desktop. The owner
   reviews the pictures on the round's task (D6).
2. **Client: the artist page** (FR-1 – FR-7, Strings). `MusicDetailScreens.kt` (`ArtistPlayAll`), `PlayAll.kt`,
   `MusicDeviceStore.kt` (`forgetListening`), a new `PlayFilter.kt` for FR-4 and FR-5, `i18n/*.json`. Blocked by 1.
3. **Client: the album page** (FR-1 – FR-6 on `AlbumActions` / `albumPlayRows`). Blocked by 2.

## Out of scope

- Browse's and Listen's *Play all ▾* (R388), and the playlist page. They have no single artist or album to remember a
  choice for. If wanted, they are a follow-up that reuses FR-3 and FR-4.
- A plain tap, or the *Shuffle* pill, using the remembered choice (D2).
- The choice following the viewer to another device (D3).
- Filtering by anything other than the version types and *No version*.
- Changing a song's version from Ravilo (R344's non-goal stands).


## Amendment 2026-12-17 — the album rows' names (DEB-8904)

R373's amendment of 2026-12-17 makes an album's *Play album* and *Shuffle* play the extras by default. The album's
extras group is now *Play album – without extras* · *Shuffle – without extras*, which play the official songs only.
Where FR-1, FR-3 and the device leg name *Play album + extras* or *Shuffle + extras*, read *Play album – without
extras* and *Shuffle – without extras*: the same rows in the same places. FR-2 is unchanged in wording. Each row's song
set is still what a plain tap on that row plays, so the set behind *Play album* now holds the extras and the B-sides.
