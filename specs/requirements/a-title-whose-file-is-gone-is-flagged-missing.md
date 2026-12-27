# A title whose file is gone is flagged missing, even while Jellyfin still lists it

Task: DEB-11060

> Owner, 2026-12-27 (DEB-11060), on a music video whose folder had been removed from disk: *"Shouldn't this be
> marked as not in jellyfin anymore and provide an option to remove it from jellystructure?"*

## Scope

Backend scan reconciliation, one additive field on the stored title, and the wording of the admin's existing
*No longer in Jellyfin* banner, confirm and Library filter. No new route, no migration (the title is stored as
JSON), no new CSS and no design round. No Ravilo client change: a flagged title already leaves `liveItems()`,
so the clients stop showing a title nothing can play, through the path they use today.

It widens Phase 95's *no longer in Jellyfin* rule (pruned in `d3b24ab82`; read it from `d3b24ab82^`, carried
forward in Phase 175 §5 and in `a-failed-jellyfin-read-never-hides-the-library.md`). That rule flags a title only
when Jellyfin stops listing it. This spec also flags it when **its own file is gone from disk**, whatever Jellyfin
says. Everything Phase 95 promises still holds: the scanner never deletes, the flag hides the title from Ravilo
and puts it in Triage, and removal is the admin's click.

## Why

On 2026-12-25 a music video's folder was removed from disk a few hours after it was added. Jellyfin still lists
it two days later: each of its library scans fails to drop the item (an SQLite `FOREIGN KEY constraint failed` on
*refreshing owned items*, logged on every scan since). jellystructure trusts Jellyfin's list, so the title was
never flagged. The admin's page showed it as a normal title, and Ravilo kept offering a music video that cannot
play.

There were three such titles, all from the one folder. The estate fixed Jellyfin's failure the same day
(DEB-11064: a foreign-key failure on the rip's alternate versions aborted that folder's scan), and the next full
scan flags the three under Phase 95's rule as it stands. The product gap remains: jellystructure reads every
title's path on every scan and could tell by itself, without waiting for Jellyfin.

**Correction, 2026-12-27 (DEB-11064):** this section first said *nine* titles, counting six home videos as gone.
They are on disk. That count came from a read on the host, where the home-video library's folder is an empty
mount point; the backend's container bind-mounts a different folder there (DEB-9426). The six were never gone,
and FR-1's note on where the check runs exists because of that mistake.

## Requirements

### FR-1 — A full scan flags a title whose file is gone

On a full scan whose Jellyfin read succeeded (the same place and the same condition as Phase 95's flag step), for
every stored title with a Jellyfin id:

- **file gone** means its stored `path` does not exist on disk. For a film, a music video and a home video that is
  the file. For a series it is the series folder; a series whose folder is there but some episode files are not
  is out of scope.
- A title with a blank `path` is never file-gone.
- The check runs in the backend process, reading the same filesystem view the scanner reads files through (on prod,
  the container's mounts). Nothing reads it from the host, a sidecar or a script: on the prod host, at least one
  library folder is an empty mount point, and a host read would flag every title in it.
- A title is **flagged** when Jellyfin does not list it (as today) **or** it is file-gone. The flag is the existing
  `missingFromSource`, with `missingSince` set when the flag is first set and kept while it stays set.
- A flagged title is **unflagged** only when Jellyfin lists it **and** its file is on disk. Today's rule unflags
  whenever Jellyfin lists it, which would unflag a file-gone title on the next scan.

Per-library scans keep skipping the flag step altogether, as today.

### FR-2 — An unmounted library flags nothing by its files

A missing drive must never read as a removed library. That includes a bind mount that did not come up, which leaves
an empty directory where the library was (the prod host's home-video folder looks exactly like that). Before the
file check, each configured library's root folder
(its `localPath`) is read once. When the root does not exist or holds no entries:

- none of that library's titles is flagged as file-gone, and none flagged as file-gone is unflagged by this scan;
- Activity gets one **warn** line in category `scan`: *"Scan: library {library name}'s folder could not be read, so
  no title in it was checked for a missing file."*

The DEB-5709 floor (that spec's FR-3) counts file-gone titles among its **gone**. A scan that would flag more
than half the held titles by either reason flags none, holds back as that spec says, and *Flag them missing* flags
them by the same two reasons.

### FR-3 — The title says why it is flagged

The stored title gains `missingReason: String?`, an additive field with default `null`:

- `null` — Jellyfin does not list it. Every title flagged before this spec reads as this.
- `"file"` — Jellyfin lists it, but its file is gone.

The scan sets it with the flag, moves it when the reason changes (a file-gone title that Jellyfin then stops
listing becomes `null`), and clears it with the flag. It is sent on the admin's media item as an additive field.
No Ravilo client reads it.

### FR-4 — The banner, the confirm and the filter say the truth

On the admin's title page, a title with `missingReason == "file"` shows the existing *missing* banner with the same
markup, classes and button, and this wording:

- badge *⚠ File gone from disk*;
- heading *Its file is no longer on disk.*;
- text *"Missing since {ago}. Jellyfin still lists it, but nothing can play it, so it's hidden from Ravilo. If the
  file was removed on purpose, you can remove it from Jellystructure too. It'll only come back if its file is back
  on a future scan."*;
- button **Remove from Jellystructure**, as today.

Its confirm reads *"Remove "{title}" from Jellystructure? This can't be undone here — it will only come back if
its file is back on a future scan."* A title with `missingReason == null` keeps today's wording in both places.

The Library filter `missing_from_source` keeps its key and is relabelled *Gone from Jellyfin or disk*.

### FR-5 — Remove works, and the title stays removed while its file is gone

`DELETE` of a flagged title works for both reasons, unchanged (`MediaStore.deleteItem` already accepts any flagged
title). After removal, a scan does not store the title again while Jellyfin lists it and its file is gone: the scan
already skips such an item as `file-not-found`. When the file is back, the next scan stores it as a new title, as
Phase 95 says for a title Jellyfin lists again.

## Proof

All `linuxX64Test`, against a temporary folder as the library root:

- **FR-1:** a store with a film, a music video, a home video and a series, all listed by the Jellyfin read. Delete
  the music video's file and the series' folder: a full scan flags exactly those two, with `missingReason == "file"`
  and `missingSince` set. Put the file back: the next scan unflags the music video and clears its reason. A title
  Jellyfin no longer lists is flagged with `missingReason == null`, as today. A file-gone title that Jellyfin lists
  stays flagged across two scans, its `missingSince` unchanged. A per-library scan flags nothing.
- **FR-2:** remove the library root (and, separately, empty it): no title is flagged as file-gone, a file-gone title
  already flagged stays flagged, and the warn line is written once. With 4 titles held and 3 file-gone, the scan
  holds back.
- **FR-3:** a stored title written before this field decodes with `missingReason == null`.
- **FR-5:** `deleteItem` returns `true` for a file-gone title; a following full scan whose read still lists it
  stores nothing for it.
- **FR-4:** the wasm build is compiled by CI. Prod holds no file-gone title any more (the three above are flagged
  as *not listed*), so the wording is read on a local or lab backend with one title's file moved out of its library
  folder. Never on prod, and never by moving a prod file. Never use the home-video library's titles as file-gone
  examples: they are on disk.

## Out of scope

- An episode whose file is gone in a series whose folder is still there.
- Removing anything from Jellyfin. jellystructure never deletes through Jellyfin (`DELETE /Items/{id}` deletes the
  file itself), and Jellyfin's own failure to drop an item is the estate's to fix.
- The scan's skip report naming a removed title as `file-not-found` on each scan while Jellyfin still lists it.
  That line is accurate, and it stops once Jellyfin drops the item.
