# Albums and songs that Lidarr imported get the jellystructure tag `lidarr`

Task: DEB-7162

> Owner, DEB-7154, 2026-12-02: *"Can we do some automation, so that anything imported by lidarr is getting a lidarr tag
> onto it. I have created the "lidarr" tag in jellystructure"*

## Scope

Backend only; the admin shows the tag as it shows any music tag (DEB-3701 FR-9). No client, no `/api/tv` change, no
Jellyfin call.

- **Builds on** `songs-and-albums-carry-jellystructure-tags-and-a-tag-has-a-scope.md` (DEB-3701): the `music_js_tag`
  table, its closed list of writers (FR-5) and the carry to a new id (FR-7). That file's FR-5 is amended the same day
  (its *Amendment 2026-12-03*): the list gains a sixth writer, `LIDARR`.
- **Builds on** Phase 284's read-only `LidarrClient` and the `[lidarr]` block (`url`, `api_key`).
- **The tag is the owner's.** `lidarr` is defined in `js-tags.json` (scopes `MUSIC_VIDEO`, `music`, `audiobooks`).
  This build never creates, renames or edits a tag definition. A site where it is not defined, or where its scope
  leaves Music out, is skipped.
- **Not in this build:** audiobooks and music videos (their scope is ticked on the tag, but Lidarr holds neither);
  removing `lidarr` from anything; telling Lidarr anything. Lidarr stays read-only for jellystructure.

## Decisions

| # | Question | Answer | Because |
|---|---|---|---|
| D1 | What is *imported by Lidarr*? | **Lidarr holds a track file at that path** (`/api/v1/trackfile`), the owner's own definition (DEB-7162). `unmapped` files do not count: Lidarr found them, it did not import them | An album Lidarr merely knows (monitored, no file) is not an import. A hand-placed album, a *Convert*'s `.m4a` beside the original, and an ingest are not Lidarr's files |
| D2 | Timer or webhook? | **A timer, every 30 minutes**, plus one pass at start-up | A webhook would be a write to Lidarr's settings, and Lidarr is read-only here. Jellyfin has no music webhook into jellystructure either, so the pass also scans music itself when Lidarr holds a file the library has not seen yet (FR-6) |
| D3 | What remembers a removal? | **A ledger table**, keyed by something that survives a Lidarr upgrade (FR-4) | A tag row that is gone cannot say it was removed |

## Requirements

**FR-1 — Who is Lidarr's.** One pass reads, from Lidarr, every artist that holds files (`/api/v1/artist`,
`statistics.trackFileCount > 0`) and each one's track files (`/api/v1/trackfile?artistId=`). A track file's path is
Jellyfin's and Lidarr's path (one container view); it is mapped to jellystructure's with the music library's
`jellyfin_path` → `local_path` swap that the scanner uses. A path under no music library is ignored.
- A **present song** is Lidarr's when its stored path equals one of those paths.
- A **present album** is Lidarr's when at least one of its present songs is. An album of ten songs, two of them put there by
  hand, is Lidarr's, and so are its eight Lidarr songs. A song of that album that is not in Lidarr is not tagged.

**FR-2 — The writer.** `MusicJsTagWriter.LIDARR` is the only writer of this tag. It **only ever adds**: it cannot
remove, strip or rewrite. A subject that already carries `lidarr` (by hand, by the carry) keeps its `set_at`; no other
tag is read or touched. The store refuses `LIDARR` for every other mutator, and every other writer for this one.

**FR-3 — Lidarr unreachable.** A pass that cannot read Lidarr (not connected, a connection failure, a non-200 on any
of the calls, a body that does not parse) stops there: nothing is added, nothing is removed, one INFO line says why.
There is no path in this build that removes a tag, so a failed read can clear nothing.

**FR-4 — A removal is remembered.** The ledger `music_lidarr_tagged(subject_key, tag, tagged_at)` records every subject
the pass has seen carrying the tag, or has given it. The pass adds the tag only to a subject whose key is **not** in the
ledger, so a tag the owner took off by hand does not come back. The key is not the Jellyfin id (which a Lidarr upgrade
changes): a song's key is `track:` + its path without the extension (the MP3 → FLAC upgrade keeps the base name), an
album's is `album:` + its folder. The ledger is written only by the `LIDARR` writer's mutator, in the same transaction as
the tag row, and is emptied for a tag when that tag is deleted on the tags page (so a re-created tag starts again).
- **Backfill is the first pass.** Everything Lidarr holds that the library knows and that has no ledger row gets the tag.
- **After an upgrade** the new song id gets the tag from DEB-3701's carry (FR-7) when the old one had it, and from nowhere
  when the owner had removed it: the new song's key is in the ledger, so this pass adds nothing.

**FR-5 — Nothing for Jellyfin.** The pass calls no Jellyfin endpoint that changes anything, requests no refresh, writes
no file and no `album.nfo`. Music tags still never reach a viewer (DEB-3701 FR-10).

**FR-6 — When it runs.** At start-up (after two minutes) and every 30 minutes. When Lidarr holds files whose paths no
present song has (an import Jellyfin and our last scan have not seen), the pass first runs the music scan once, and
at most twice for the same path, so a file Jellyfin never lists does not keep the scan running every half hour. It does not
scan while a pipeline run is in progress. It logs one line: how many albums and songs were tagged, how many files Lidarr
holds and how many of them the library does not know.

## Acceptance

`linuxX64Test`.

1. **Lidarr's, not the hand-placed.** A snapshot with one album whose songs Lidarr holds, one album nobody holds and one album of
   which Lidarr holds one song: the first album and its songs, and the third album and that one song, get the tag; the second
   gets nothing.
2. **Add-only.** A song that has `lidarr` keeps its `set_at`; another tag on the subject is untouched; `LIDARR` cannot
   remove, strip or add through any other mutator, and no other writer reaches the ledger mutator.
3. **A removal is remembered.** Tag, the owner removes it, a second pass: the tag is not back. The same after the song's
   Jellyfin id changed with its base name kept (MP3 → FLAC). A tag deleted and defined again is added again.
4. **Lidarr down.** A client that fails, answers non-200 or answers garbage: nothing added, nothing removed, the existing
   tags are as they were.
5. **The closed list.** `MusicJsTagsTest`'s grep over the sources lists the sixth writer and its one call site.
6. **Paths.** A Lidarr path under a library's `jellyfin_path` maps to its `local_path`; one under no music library is ignored.

## Build order and QA

One slice. Deploy needs a `[lidarr]` block on prod (`enabled`, `url`, `api_key`: Settings → Download tools, or the file);
without it the pass skips and says so. QA: the backfill's counts from the log, 3 Lidarr albums tagged and 1 hand-placed
album untagged on the admin's album page, and a new import tagged within the half hour. No device is needed.

## Amendment 2026-12-10 (DEB-8074) — a file Lidarr only found on disk is not a Lidarr import

> Owner, DEB-8074, 2026-12-08: *"For some reason all songs on this album had a lidarr tag on them. This CD was not coming
> from Lidarr, it came from me ripping the actual CD and then importing it over to jellyfin/jellystructure … we want to
> make sure this won't happen again."*

**What went wrong.** D1 assumed that a hand-placed album is never one of Lidarr's track files. That is false. When Lidarr
scans an artist's folder, it adopts every file it can match to an album it knows as a track file of its own (it is not
left `unmapped`). It scans on its own artist refresh, and also when it is told to: after `write_tags` writes an album,
jellystructure sends Lidarr `RescanFolders` for that album's folder (`rescan_after_write`, on by default). A ripped CD
placed in an artist folder that Lidarr manages therefore turns up in `/api/v1/trackfile`, and FR-1 tags it. Lidarr keeps
the difference in its history: a download import writes a `trackFileImported` event, and a disk-scan adoption writes
nothing (`EntityHistoryService.Handle(TrackImportedEvent)` returns early unless `NewDownload`).

**FR-1 is amended. A track file is Lidarr's import only when Lidarr's history says Lidarr imported it.** Holding the file is
no longer enough. For each artist that holds files, the pass reads `/api/v1/trackfile?artistId=` as before, and also
that artist's `trackFileImported` history (`eventType` 3: `/api/v1/history/artist?artistId=&eventType=3`, or the paged
`/api/v1/history?eventType=3` if the first route is not there). A track file counts when a `trackFileImported` event
names it: the event's `data.fileId` equals the track file's `id` (a file Lidarr renamed later keeps its id), or the
event's `data.importedPath` equals the track file's `path`. Read the `data` keys without regard to case, because Lidarr
stores them PascalCase. Every other track file is a file Lidarr found, the same as `unmapped`, and gets no tag.
- An import through Lidarr's own *Manual Import* is Lidarr's: Lidarr writes the event, because the owner told Lidarr to
  import it.
- An upgrade is a new download and a new event. Its new file counts.
- The rest of FR-1 stands: the path swap, an album is Lidarr's when one of its present songs is, and a song Lidarr did
  not import is not tagged even when its album is.

**FR-3 is unchanged, and it covers the new read too.** A history call that throws, answers non-200 or does not parse
ends the pass with nothing added.

**FR-6's log line** now also counts the files Lidarr holds but did not import: *… Lidarr holds ‹n› files, ‹m› found on
disk, not imported, ‹u› not in the library yet*. The scan-on-unknown rule applies only to imported files. A disk-found
file never triggers a scan.

**Not in this amendment.** The pass still never removes the tag (FR-2). A hand-ripped album that was tagged before this
build keeps its tag until it is removed by hand. The ledger then stops it from coming back. Taking it off those albums
automatically would need a removal writer, which is a separate ask. `rescan_after_write` is unchanged as well. Lidarr
adopting an album it did not download is outside this tag.

**Acceptance, added.**
7. **Found on disk is not imported.** Lidarr holds three track files. A history event names the first by `fileId`, and
   another event names the second by `importedPath`. No event names the third. The first two songs and their albums get
   the tag. The third song, and its album if no other song in that album is tagged, get nothing.
8. **History unreadable.** A history call that fails, answers non-200 or answers garbage: nothing is added (FR-3).
9. **Renamed after import.** An event whose `importedPath` is an old path but whose `fileId` is the track file's id:
   the song is tagged.

## Amendment 2026-12-27 (DEB-11055) — the owner can take `lidarr` off everything Lidarr did not import, in one action

> Owner, DEB-11055, 2026-12-27, on a ripped album's page: *"why are songs like these getting the lidarr tag? I don't want
> the lidarr tag here. This is music that did not come through lidarr"*

**What is true on prod.** That album and its songs were tagged on 2026-12-04, before the 2026-12-10 amendment above was
built (`d92c40ac0`). The pass has tagged nothing wrong since: its log reads *0 albums and 0 songs tagged · Lidarr holds
13990 files, 1107 found on disk, not imported*. The wrong tags are the backfill of 2026-12-03 and 12-04, which that
amendment left in place on purpose (*"keeps its tag until it is removed by hand"*). On 2026-12-27, 66 albums and 1,044 songs
carry both `lidarr` and one of the owner's `rip-…` tags, every one of them set on or before 12-09. Taking them off song by
song is not a reasonable ask.

**Why it is a hand action, not a sweep.** Constitution invariant #6 says a jellystructure tag survives every path, and FR-2
keeps `LIDARR` add-only. The only removals of a music tag are the owner's: the admin's remove, a tag's deletion, and DEB-3701
FR-4's *Remove from the ‹n› outside its scope*. This is one more of those, so nothing removes a tag without the owner's click.

**FR-7 — Remove from what Lidarr did not import.**
- **Where.** On the tags page, the modal of the tag the pass writes (`lidarr`) carries one more action, beside FR-4's:
  **Remove from the ‹n› Lidarr did not import**. It is shown only for that tag, and only when ‹n› > 0. It uses the same
  control and the same `window.confirm` as FR-4's action, so it needs no design round. The confirm names the count:
  *Remove "lidarr" from ‹a› albums and ‹s› songs that Lidarr did not import? This is a removal by hand.*
- **Which subjects.** The backend reads Lidarr exactly as one pass of FR-1 (as amended 2026-12-10) does: the artists, their
  track files and their `trackFileImported` history, with the same path swap. From that it knows the set of **imported
  paths**. Then:
  - a **song** that carries the tag is counted when its path is not an imported path. That includes a song whose file Lidarr
    only found on disk and a song Lidarr does not hold at all;
  - an **album** that carries the tag is counted when none of its present songs has an imported path.
  - An artist is never counted (the pass does not tag artists).
- **Lidarr unreadable.** If any read fails (as FR-3 lists), the count is not shown and the action says *Lidarr could not be
  read, so nothing was removed*. Nothing is removed on a partial read. The same holds when the history read returns no
  `trackFileImported` event at all while Lidarr holds files, because that is a history read that went wrong, not a library
  that Lidarr never imported.
- **The removal.** The counted subjects lose `lidarr` and only `lidarr`. Every other tag on them stays. The removal reaches
  Jellyfin as any hand removal does (`music-tags-reach-jellyfin-and-gate-access.md`). It is recomputed when the button is
  pressed, so it never acts on a stale count.
- **The ledger.** The removed subjects' keys are taken **out** of `music_lidarr_tagged`, unlike a removal through the admin's
  remove (FR-4), which keeps them. These tags were the pass's mistake, not the owner's choice. With the key gone, the next
  pass sees that Lidarr did not import the file and adds nothing. If Lidarr later really imports that file (an upgrade it
  downloads), the pass tags it, as it would any new import.
- **The writer.** A seventh writer, `MusicJsTagWriter.LIDARR_NOT_IMPORTED`, is a remover only. It is the one writer, apart from
  `LIDARR` and `TAG_DELETE`, that touches the ledger, and it only ever deletes ledger rows for the subjects it removed the tag
  from in the same transaction. DEB-3701 FR-5 is amended the same day.
- **Log.** One INFO line: *Lidarr tag: removed by hand from ‹a› albums and ‹s› songs that Lidarr did not import*.

**Unchanged.** FR-1 to FR-6 as amended. The pass still never removes anything. `rescan_after_write` is unchanged.

**Acceptance, added.**
10. **Not imported, removed.** Lidarr holds three files. History names the first. The second is found on disk only, and the
    third song's file is not in Lidarr at all. All three songs and their albums carry `lidarr`, and the second carries a
    `rip-x` tag too. The action removes `lidarr` from the second and third songs and from any album with no imported song.
    The first song and its album keep it, and `rip-x` stays. The ledger keys of the removed subjects are gone, and the
    first's is still there.
11. **No return, but a real import still counts.** A pass after the action adds nothing. Then history gains an import event
    for the second file, and the next pass tags that song and its album.
12. **Lidarr unreadable.** A client that fails, answers non-200, answers garbage, or answers an empty history while it holds
    files: no count, nothing removed, the ledger unchanged.
13. **Only this tag.** The action is not offered on any other tag's modal, and its route refuses any other tag name.
14. **The closed list.** `MusicJsTagsTest`'s grep lists seven writers. `LIDARR_NOT_IMPORTED` is in `REMOVERS`, not in `ADDERS`,
    and has one call site.

**Build.** One slice, backend and admin: a `GET` count route and a `POST` removal route beside FR-4's
(`/api/tags/{name}/outside-scope`, `/api/tags/{name}/remove-outside-scope`), the modal's action in `Metadata.kt`, and the
store mutator. Admin-only, so the installed clients' wire does not move. No migration. QA (no device needed): on prod, the
modal's count is close to 66 albums and about 1,040–1,110 songs, and after the click the album from DEB-11055 shows no
`lidarr` while an album Lidarr downloaded keeps it.
