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
