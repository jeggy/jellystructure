# A multi-disc album shows where each disc starts

Task: DEB-7950

> Owner, 2026-12-07 (DEB-7950): *"Let's visually show the difference between CD 1 and 2 when an album has multiple
> cds"*

## Scope

This spec changes the Ravilo album page (R321 FR-R321-7, R373 FR-R373-2). The page lives in `ravilo-ui`
(`MusicAlbumScreen`), so the change reaches the phone and the desktop (Mac, Linux) together. Android TV has no music
browsing, and Tizen and Chromecast are receivers, so none of the three draws an album page. The admin's album page
already puts a *Disc n* row above each disc (`MusicAlbum.kt`). It is not touched here.

**What a viewer sees today.** An album's tracks are one unbroken list. On an album that R373 did not match, each row
shows the file's own track number, so a two-disc album reads *1 … 12, 1 … 10* and nothing marks the restart. On a
matched album the official songs are numbered *1 … 22* straight across both discs. On 2026-12-07, prod held 120
multi-disc albums out of 1,061: 101 with two discs, 11 with three, and the rest with four to eleven.

**What the app already has.** Every `MusicTrackItem` on the wire carries `disc` (the file's `ParentIndexNumber`, null
when the tags say nothing). The server already sorts an album's files by disc, then position. So this is a change to
the client alone. **No wire change, no server change.**

**No design round.** The header reuses R373's drawn *Extras · {edition}* divider (`EditionDivider`): the same label
type, the same hairline, the same spacing, with *Disc 2* as the label. The owner approved that divider as the album
page's way of grouping (R373, *"grouped by separators"*). This matches what Apple Music, Spotify, Plexamp and Jellyfin's
own web client draw: a *Disc n* header above each disc, with the numbers starting again under it.

**Out of scope.** These are left for later:
- Disc titles from MusicBrainz, such as *Disc 3 · Demos*. `MbMedium` does not read the medium's title today, so this
  would need a server change and a wire field.
- Disc headers in the queue and in Now playing.
- Any change to the play order.

## Requirements

**FR-1 — A header above each disc.** When an album's list holds tracks from more than one disc, a header row stands
above each disc's first track, *Disc 1* included. The header reads **Disc {n}** and is drawn exactly like R373's
`EditionDivider`. A track with no disc counts as disc 1. An album whose tracks are all on one disc looks as it does
today, with no header.

**FR-2 — Which list gets headers.**
- On an unmatched album, the headers group `tracks`.
- On a matched album, they group the official songs (R373 point 4). The extras keep their single *Extras · {edition}*
  divider and get no disc headers, because that divider already says what they are. The B-sides fold is unchanged.
- A header is drawn wherever a row's disc differs from the row above it. The rows are never re-sorted to make the
  groups tidier. The order shown is the order played.

**FR-3 — Numbers start again on each disc.**
- On an unmatched album, the number stays the track's own `position` (else its place in the list), as it is today.
  Under a header, that already starts from 1.
- On a matched album, an official song's number is its place within its disc's run (*1 … 12* under *Disc 1*, *1 … 10*
  under *Disc 2*), not its place in the whole official list.
- On a one-disc album, nothing changes.

**FR-4 — Stripes start again on each disc.** The alternating row tint restarts under each header, so every disc's
first row looks the same.

**FR-5 — Playing is unchanged.** *Play album*, *Shuffle*, the ▾ menu and a tap on a row queue exactly what they queue
today. A header is not a row you can play. On the desktop, keyboard focus skips it.

**FR-6 — The album's own facts are unchanged.** The album header at the top of the page still reads *{n} songs ·
{length}*, counted over the whole album. The disc headers carry no count.

## Strings

One new key: `music.disc` — en *Disc {n}* · da *Disk {n}* · fo *Fløga {n}*. The da and fo values are drafts. The fo
value is the lexicon's `fløga` and still needs a check by a native speaker. The `note` says that `{n}` is the disc's
number as tagged in the file.

## Acceptance

- A two-disc unmatched album shows *Disc 1*, its tracks numbered 1…, then *Disc 2*, its tracks numbered 1…, in the
  same order as today.
- A two-disc matched album shows *Disc 1* and *Disc 2* over the official songs, each numbered from 1. *Extras ·
  {edition}* and its unnumbered extras follow below.
- A one-disc album, and an album whose tracks carry no disc tag at all, look exactly as they do today.
- Tapping any row plays the same queue from the same place as today.

## Tests

The tests run in `ravilo-ui` and need no device.
- A pure function in `AlbumEditions.kt`, for example `discRuns(tracks): List<DiscRun>`, which returns each run's disc
  and its tracks in order (null counts as 1, and a single run means no headers). It is covered in `commonTest`
  (`AlbumPlayOrderTest` or a new `AlbumDiscsTest`):
  - one disc gives no header;
  - discs 1 then 2 give two runs, and the matched numbering starts again;
  - a null disc beside disc 1 gives one run;
  - discs 1, 2, 1 give three runs, in the same order;
  - the queue that `albumPlayFor` and `queueForTap` build is identical with and without discs.
- A `desktopTest` that renders `MusicAlbumScreen` with a two-disc detail. It asserts that the text *Disc 1* and *Disc 2*
  exists, and that row numbers 1 appear under each, for an unmatched and a matched album. The setup follows
  `MusicDetailFailedTest`.
