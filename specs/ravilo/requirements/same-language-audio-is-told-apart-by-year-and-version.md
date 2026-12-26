# Two audio tracks in one language are told apart by year and version

Task: DEB-10754

> The owner's ask, decided on [DEB-10739](/DEB/issues/DEB-10739#document-plan) on 2026-12-26: options **A + B + D**
> of that plan. A is a version label from a short fixed list plus a year. B is a short free text as A's *Other…*
> choice. D is suggestions read from the track title, plus one list of every file that needs labels. In the owner's
> words: *"I want to show it clearly within ravilo that it's danish audio from different years."* **The year is the main
> thing on the row.**

## Scope

A film can carry two dubs in one language: the dub from its release and a later one, or a theatrical mix and a
remaster. Today Ravilo's picker opens that language to **Dansk · 1/2** and **Dansk · 2/2**
(`player.variant_ordinal_suffix`, R195's 2026-08-10 live fix). Only *Surround 5.1* or *Stereo* sits beside each, so
nothing says which dub is which. The file's track titles often do say it, but R195 §B and R180 FR-RV-ASP1-2 keep raw
title text off the picker, and that stays true.

- **Touches both trees.** jellystructure gets a stored label per audio track, set in the Tracks editor, with suggestions
  and a list of files to label (`src/`). The playback ticket gets one optional field (`shared/`). Ravilo's picker draws
  it (`ravilo-ui`, so phone, Android TV, web, desktop and Tizen at once), and so do the remote and receiver surfaces
  that draw the same groups (`ravilo-screen`, `ravilo-receiver-core`, One Remote).
- **Extends, does not amend:** R195 §B's version row. A label replaces the ordinal suffix only where that suffix shows
  today (FR-7). A language with one track, or a cluster with one member, looks exactly as it does now.
- **Extends, does not amend:** R195 §5.4 and R291 FR-R291-1. The remembered-variant signature gains two optional fields
  (FR-9). Signatures stored today keep resolving as they do now.
- **Extends:** R195's amendment of 2026-12-26 (DEB-10753, FR-R195-A1): two tracks with different labels are never
  duplicates (FR-10). **Built after DEB-10753**, which rewrites the same `groupVersions` cluster code.
- **Keeps:** R180 FR-RV-ASP1-2 / R195 §B: Ravilo never prints a track's raw title. It prints only the curated
  label, the year, and the owner's own free text (FR-1).
- **Wire:** additive only. One optional object on `AudioTrack`, `CastTrack` and `ScreenTrack`. An older client ignores
  it. A newer client talking to an older server never gets it, and draws today's ordinal.
- **One migration** (a new table). No file is rewritten to store a label, so this never runs into the seeding guard
  or a remux.
- **No design round.** The row reuses the version row's existing name text and badge chips (`PickerBadgeRow` /
  `CalmChip`) and adds no component. The mocks below are the drawing. The admin list reuses existing table, badge and
  button classes. A new class, if one is needed, is added to `design/app/app.css`.
- **Out:** the subtitle picker (subtitle versions are told apart by kind and region, not by year). Labels on video
  versions (phase 314c names those). Writing the label into the file. Showing a label on a track that is not ambiguous.

## Words

- **Ambiguous cluster.** Inside one language, `groupVersions` clusters tracks by (kind, region). A cluster with two or
  more members after the DEB-10753 collapse is ambiguous. It is exactly the set of rows that show
  `{name} · {n}/{total}` today (`clusterSize > 1`, not the whole-group `isUnnamed` case).
- **Edition.** The label the owner gives one audio track: a **kind** from the fixed list, an optional **year**, and,
  for kind `other`, a short **text**. The wire and code name is `edition`. "Version" already means one picker row in
  this code (`PickerVersion`), and "label" is the raw title field on `AudioTrack`.

## Requirements

### FR-1 — An edition is a kind, a year, and for *Other* a short text

| kind | en | da | fo |
|---|---|---|---|
| `original` | Original dub | Original tale | Upprunalig talsetan |
| `new` | New dub | Ny tale | Nýggj talsetan |
| `theatrical` | Theatrical | Biografversion | Biografútgáva |
| `tv` | TV version | TV-version | Sjónvarpsútgáva |
| `home_video` | Video version | Videoversion | Videoútgáva |
| `restored` | Restored | Restaureret | Endurbøtt |
| `remastered` | Remastered | Remastret | Remastrað |
| `other` | *the owner's text* | *the owner's text* | *the owner's text* |

- The list is fixed in code. A kind the client does not know (added by a later server) draws as if it had no kind:
  the year still shows, and nothing else does.
- **Year**: an integer from 1900 to next year, inclusive. Optional on every kind.
- **Text**: only with `other`, required there. Trimmed, one line, no control characters, **at most 30 characters**
  (Unicode code points). It is shown as typed, in every UI language. That is the price of *Other*, and the editor
  says so under the field.
- An edition may have a year and no kind (kind null). That is the owner's most likely label (*"Danish from 1962"*), and
  it is valid.
- The words are i18n keys `audio.edition.<kind>` in `i18n/en.json`, `da.json` and `fo.json`, through the R279 table
  like every picker word. The table above is the first wording. A translator may refine it without changing a key.

### FR-2 — Stored in jellystructure's database, tied to the track by a fingerprint

A new table, one row per labelled audio track:

| column | meaning |
|---|---|
| `media_id` | the jellystructure media item (`/api/media/{id}`), one file |
| `stream_index` | the track's container stream index (`Track.streamIndex`) |
| `language`, `codec`, `channels` | the track's **fingerprint**, taken from the file as scanned when the edition is saved |
| `kind`, `year`, `text` | the edition (FR-1) |
| `stale` | 1 when the fingerprint stopped matching (FR-3) |
| `updated_at` | epoch seconds |

Primary key (`media_id`, `stream_index`).

- **Channels:** the scan's `Track` carries no channel count today. The scan adds `channels: Int?` to AUDIO tracks
  from ffprobe's `streams[].channels`, in the same probe that fills the list. It is null until the file is next
  examined. Saving an edition on a track whose `channels` is still null probes the file first, so a stored fingerprint
  always has all three fields.
- `language` is compared with `LanguageResolver.sameLanguage` (so `fre` and `fra` match), and `codec` with the same
  normalisation as `sameAudioCodec` in `AudioRenditions.kt` (`dca` = `dts`, `ec-3` = `eac3`, …).
- Editions are never written into the file, and never sent to Jellyfin.

**Amendment 2026-12-26 (DEB-10765, slice 1 of the build).** Three details the first sentence of FR-2 and FR-10 left open, settled
while building the store:

- **An episode file has its own labels.** A series is one `media_id` and holds many files, so the primary key is
  (`media_id`, `episode`, `stream_index`), `episode` being the episode file's name and `''` for a film. Nothing else about the
  table changes.
- **Untagged matches untagged.** Two tracks with no language tag carry the same language in a fingerprint; a tag against no tag
  is a mismatch. A scan that has no channel count for a track yet (not examined since the field existed) cannot disprove a
  fingerprint, so language and codec decide until the file is next examined.
- **FR-10 compares the text too.** Two `other` editions with different texts and the same year are different editions, so
  their tracks are never collapsed; the free text still never enters a signature.

**Amendment 2026-12-26 (DEB-10766, slice 2 of the build).** Details FR-5, FR-6 and FR-8 left open, settled while building the admin:

- **Routes.** The editor reads a file's cells with `GET /api/media/{id}/tracks/editions[?episode=<file name>]`; `PUT /tracks/edition`
  answers with the same body (`tracks[]` by `stream_index`: `edition`, `stale`, `suggestion`, `needs_version`). The PUT's body takes an
  optional `episode` (an episode file's name; absent for a film), because a series holds one label set per file (FR-2's amendment).
  `GET /api/media/health/audio-editions?summary=1` answers the count only, for the Library's *Audio to label (n)* chip. A refused value
  is a 400 with `{"error": <reason>}`; a video stream or a missing track is a 404.
- **"Ambiguous" is the picker's own test, whole.** A track needs a version when its cluster has two or more members **and** the language
  is not the picker's *Unnamed* group (more than one version, every one plain, region-less and without any title text). Twin untitled
  tracks therefore carry no *Needs a version* badge and are not on the list: Ravilo draws them as *Version 1 / Version 2* (FR-7), so a
  label would not show there. The Version cell is still offered on them in the editor.
- **Accept suggestions** saves the cells marked *Suggested*, one request each. A label that went stale is **not** accepted in bulk: it
  keeps its own **Confirm**, because the file under it changed.
- **FR-8, rule 3** reads the years and kinds of the cluster as the picker clusters it (`groupVersions`, after the FR-10 collapse); a member
  that already has an edition counts with the edition's year and kind.

### FR-3 — A replaced file never puts a label on the wrong track

- Every time the server reads an edition (ticket, editor, list), it checks the fingerprint against the file's current
  scanned track at `stream_index`. A track that is missing, or whose language, codec or channel count differs, makes
  the edition **stale**. The `stale` column is set, and the edition is never served to a client again.
- A stale edition is **not served** and **not deleted** at once. The editor shows the old value as a suggestion
  marked *"was on this track before the file changed"* (FR-5), and the title appears in the list (FR-6). Saving or
  clearing the track's edition removes the stale row.
- **The Tracks editor's own rewrites carry editions with them.** When an applied change reorders tracks or changes a
  track's language (`/tracks/reorder`, `/tracks/bulk-reorder`, `/tracks/language`, `DELETE /tracks/{specifier}`), the
  server moves each edition to the track's new `stream_index` and rewrites its fingerprint, in the same request that
  reports the change done. A track the change deleted loses its edition. If the server cannot tell where a track went,
  the edition goes stale. It is never moved by guesswork.
- A Radarr or Sonarr upgrade replaces the file. The next scan or read finds the mismatch and marks the edition stale.
  No arr hook is needed.

### FR-4 — The ticket carries the edition, only through a confident track match

`shared/.../tv/Models.kt` `AudioTrack` gains:

```kotlin
/** DEB-10754 (FR-4) — the owner's label for this track; null when none, when stale, or when the file and Jellyfin's
 *  track list could not be matched. Older clients ignore it. */
val edition: AudioEdition? = null,

@Serializable
data class AudioEdition(val kind: String? = null, val year: Int? = null, val text: String? = null)
```

- The ticket's audio list is Jellyfin's (`ticketAudioTracks`), and an edition is keyed to the file's stream. The
  server joins the two with R382's `fileAudioOrder`, the rule the encoder already trusts to put a Jellyfin track on a
  file stream. **No confident match means no edition on any track of that ticket.** The picker then draws today's
  ordinal, which is wrong only in being less helpful.
- An external (sidecar) track and a copy jellystructure added (`copy_of`, phase 314b) carry no edition of their own.
  A copy row is folded onto its source in the picker, and the source's edition is what shows.
- Every path that builds a ticket's audio list fills it: the remembered-choice resolver's `buildAudioTracks`, the
  ticket itself, and the single-audio session's list (R284).
- `CastTrack` (`CastMessages.kt`) and `ScreenTrack` (`Models.kt`) gain the same optional `edition` field, filled
  wherever they are built from a ticket track or a picker version (`ReceiverCore.kt`, `RemoteVideoCommands.kt`,
  `ScreenSender.kt`).

### FR-5 — The Tracks editor gets a Version cell on audio rows

`src/wasmJsMain/.../ui/TrackEditor.kt`, audio tab only.

- Each audio row gets a **Version** cell: a dropdown (*—*, the seven kinds, *Other…*), a 4-digit **Year** field, and,
  when *Other…* is picked, a text field capped at 30 characters with a live count.
- **An edition saves on its own.** It rewrites no file and does not join the pending-changes list or *Apply*. A new
  route, `PUT /api/media/{id}/tracks/edition` with `{ "stream_index", "kind", "year", "text" }` (all three null
  clears it), validates FR-1 and returns the track list with editions. The cell re-renders from that response
  (server-pushed state only). A rejected value shows the server's reason under the cell and keeps the stored value.
- **A suggestion pre-fills, never saves.** The track payload carries the server's suggestion (FR-8) next to the
  stored edition. An unlabelled track with a suggestion shows it pre-filled in a muted style with a *Suggested* badge
  and a **Confirm** button. Confirm saves it unchanged. Editing any field saves the edited value. A stale edition
  (FR-3) shows the same way, with the badge *Was on this track*.
- The cell is offered on every audio track. It is not limited to ambiguous ones, so the owner can label ahead of a
  second dub arriving. A row in an ambiguous cluster with no edition carries a small *Needs a version* badge.
- The file's raw track title stays visible in the editor, as it is today. The editor is the one place it belongs.

### FR-6 — One list of every file that needs labels

A page, **Audio versions**, at `#/audio-versions`, linked from the Library's facet list as *Audio to label (n)*.
`GET /api/media/health/audio-editions` serves it.

- **Lists** every film file and episode file whose audio has at least one ambiguous cluster (computed with `:shared`
  `groupVersions` over the file's scanned audio tracks, so it is the same test the picker uses) where any member has
  no edition or a stale one. A file whose clusters are fully labelled drops off the list.
- **Each entry** shows the title (and the episode code), then one line per track of its ambiguous clusters: language,
  channel word, the raw title (admin only), the stored edition or the suggestion, and the same Version cell as FR-5,
  so a track is labelled in place. Per file, **Accept suggestions** saves every suggestion shown for it. Per file,
  **Open tracks →** links to `#/media/{id}?tab=tracks`.
- **Order:** stale entries first, then entries with a suggestion for every track (the quick wins), then the rest, each
  by title. A text filter on the title keeps the page usable at a few hundred files.
- Read-only for anyone who cannot edit tracks today. The same permission as the Tracks editor.

### FR-7 — The picker row: language and year first, the version beside it

In `ravilo-ui`'s `PickerVersionRow` (`PlayerScreen.kt`) and `CalmVersionRow` (`PlayerCalmTracksPanel.kt`), for a
version **in an ambiguous cluster** (`!group.isUnnamed && clusterSize > 1`, the same test as today's ordinal):

| the track's edition | row name (SemiBold, today's name style) | first badge chip |
|---|---|---|
| year and kind | `Dansk · 1962` | `Original tale` |
| year, no kind | `Dansk · 1962` | — |
| kind, no year | `Dansk · Original tale` | — |
| `other` with text (and maybe a year) | `Dansk · 1962` (or `Dansk · {text}` with no year) | `{text}` when there is a year |
| none | `Dansk · 2/2` (today) | — |

- The name uses one new template, `player.variant_detail_suffix` = `"{name} · {detail}"` (all three languages),
  where `{detail}` is the year when there is one, else the kind's word or the text. **The year is part of the name and
  never a chip**, so "Dansk · 1962" and "Dansk · 1998" read apart at a glance from across the room.
- The edition chip comes **before** the existing badges (*Surround 5.1*, *Stereo*, region, *Now showing*), in the
  same chip style. On the Calm panel the chips already wrap under the name (DEB-10390), so a long *Other* text
  never pushes the name off the row. The name keeps `maxLines = 1`.
- **Never two identical rows.** If two members of a cluster would draw the same name and the same edition chip (the
  owner gave both the same label), both fall back to today's `{name} · {n}/{total}`, with the edition chip kept. The
  2026-08-10 invariant (no two rows read the same) holds.
- A labelled member and an unlabelled member in one cluster: the labelled one draws its edition and the unlabelled one
  draws today's ordinal. The list stays in stream order.
- **Level 1 is unchanged.** The language row still reads *Dansk · 2 versions ›*.
- The sentence line under the row (`versionSentence`) is unchanged.
- **Not in an ambiguous cluster: nothing changes.** A one-track language, or a commentary beside one plain track,
  draws exactly as today, even when the track has an edition.

TV (Calm panel, level 2, one language open):

```
‹  🇩🇰 Dansk   2 versions
┌──────────────────────────────────────────────┐
│ ✓  Dansk · 1962   [Original tale] [Stereo]   │   ← focused, playing
│    [Vises nu]                                │
│    Den fulde version af alt det talte.       │
├──────────────────────────────────────────────┤
│    Dansk · 1998   [Ny tale] [Surround 5.1]   │
│    Den fulde version af alt det talte.       │
└──────────────────────────────────────────────┘
```

Phone (bottom sheet, level 2):

```
🇩🇰  Dansk                         2 versions
──────────────────────────────────────────────
(●)  Dansk · 1962
     Original tale · Stereo · Vises nu
     Den fulde version af alt det talte.
( )  Dansk · 1998
     Ny tale · Surround 5.1
     Den fulde version af alt det talte.
```

### FR-8 — Suggestions read the file's own track title (admin only)

Computed on the server, in one pure function over a file's audio tracks (title, language, scanned order), so it can
be tested without a file. Its result only ever pre-fills FR-5 and FR-6. It is never served to Ravilo and never stored
until the owner confirms it.

1. **Year.** The first 4-digit number from 1900 to next year in the title, optionally after `~`, `ca.`, `c.` or
   `from`/`fra`/`frá`. A number is skipped when a resolution, a bitrate or a sample rate (`1920x`, `x1920`,
   `1920 kbps`, `kb/s`, `Hz`, `kHz`, `p`, `i`) sits right next to it.
2. **Kind**, by the first rule that matches (case-insensitive, `\b`-bounded):
   1. `re-?dub`, `new dub`, `re-?record(ed|ing)?`, `ny (tale|dubbing)`, `nyindspil\w*`, `nýggj talsetan` → `new`
   2. `original` → `original`
   3. `theatrical`, `cinema`, `biograf\w*` → `theatrical`
   4. `tv[- ]?version`, `broadcast`, `tv[- ]?mix` → `tv`
   5. `restor\w*`, `restaur\w*` → `restored`
   6. `remaster\w*` → `remastered`

   `VHS`, `DVD`, `Blu-ray`, `LaserDisc` suggest nothing by themselves. They name where a track was taken from, not
   which dub it is (one dub's title can list all of them).
3. **Order within a cluster.** When every member of an ambiguous cluster has a year and a member matched no kind rule,
   that member gets `original` if its year is the cluster's earliest, and `new` otherwise.
4. Nothing matched: no suggestion. A suggestion is never invented from the codec or the channel count.

### FR-9 — Remembering *the 1962 dub*, not *the 2nd Danish track*

`:shared` `variantSignature` gains the edition, so the picker, the server's `resolveAudioChoice` and `TrackChoice.kt`
keep signing with one function:

- **No edition:** `kind|region|ordinal`, exactly as today. Nearly every track keeps the signature it has now.
- **With an edition:** `kind|region|ordinal|<editionKind>|<year>`, either of the two new fields empty when absent.
  `other` signs as `other`, and **the free text never enters a signature** (it could hold `:` or `,`, which the wasm
  prefs parser splits on).
- `VersionInput` gains `edition: AudioEdition? = null`, so every existing caller compiles unchanged.
- `resolveAudioChoice` (and the client's resolver, which shares it) tries, in order:
  1. the exact signature;
  2. a version with the same kind, region, edition kind and year;
  3. a version with the same kind, region and edition kind (non-null and not `other`), so a viewer who picked the
     *Original tale* in one classic gets the original dub in the next labelled one;
  4. a version with the same kind, region and ordinal (today's match, and the only one a 3-field signature reaches);
  5. the language's first PLAIN version, then its first version (today).
- A newer client's 5-field signature sent to an older server matches nothing there, and that server falls back to the
  first PLAIN version. That is today's behaviour for a reordered file. No error, nothing to migrate.

### FR-10 — Different labels are never duplicates

In `groupVersions`, two members of a cluster whose editions differ (either one has an edition and the other has none,
or the kind or year differs) are **never** collapsed by FR-R195-A1's residual-title rule, whatever their titles say.
The owner has said they differ. The collapse only applies where neither track is labelled or both carry the same
edition.

### FR-11 — The remote and receiver surfaces show the same words

- **One Remote** (`OneRemoteScreen.kt`, the phone's sheet while casting or remote-controlling): its groups are built
  with `buildLanguageGroups` from `CastTrack`s. They pass `edition` through, so its version rows follow FR-7.
- **The TV-drawn picker** (`ravilo-screen` `ScreenPicker.kt`, R264, which the Chromecast receiver and Ravilo Samsung
  draw when the remote asks): a version row in an ambiguous cluster labels itself with FR-7's name and chip words
  instead of `trackDetail(...)`. With no edition it is unchanged.
- The Chromecast receiver's own UI (`cast-receiver/`, `ravilo-castv2`) draws no audio picker. It only forwards
  tracks, via `ReceiverCore.kt` (FR-4).

## Tests

- **`:shared` `TrackVariantsTest`** (`linuxX64Test`, `jvmTest` where the module has it):
  - signature with and without an edition (`plain||0` unchanged; `plain||1|original|1962`; `other` with text signs
    `|other|`);
  - every step of FR-9's resolver order, plus a 3-field remembered signature against a labelled file;
  - FR-10: two tracks with identical residual titles and different editions stay two versions; same edition still
    collapses.
- **Server, `linuxX64Test`:**
  - `AudioEditionSuggestTest`: FR-8 over invented titles: a re-recording year, "original theatrical … from 1962", a
    resolution and a bitrate that look like years, VHS-only titles, a cluster where only years are known (earliest →
    `original`).
  - `AudioEditionStoreTest`: fingerprint match and `fre`/`fra`; channel or codec change → stale; stale is never
    served; a reorder moves editions to the new `stream_index`; a deleted track drops its edition.
  - `TicketAudioEditionTest`: `ticketAudioTracks` + `fileAudioOrder` join puts the edition on the right track; a
    count or codec mismatch puts none on any track; a `copy_of` track carries none.
  - Route test for `PUT /tracks/edition`: FR-1 validation (31-character text, year 1899, text without `other`).
- **`:ravilo-ui` `desktopTest`** (`PlayerScreenLanguageIdentityTest` or a new `PickerEditionRowTest`): FR-7's table
  row by row in en and da; the identical-label fallback; a non-ambiguous labelled track unchanged; an unknown kind
  draws its year only.
- **`ravilo-screen` `jsTest`:** `ScreenPicker` uses the edition words over `trackDetail`.
- **Wire:** decoding a ticket JSON without `edition` still works (old server), and an `AudioEdition` with an unknown
  `kind` decodes.
- **QA (device, on the queue after the build):** a file with two labelled same-language tracks on Android TV (Calm
  panel) and the phone. The two rows read apart, a pick is remembered across a restart, and a file whose labels went
  stale shows today's ordinal.

## Decisions taken in this spec (not owner questions)

- **Year in the name, kind as a chip.** The owner said the year is the main thing. A name holds one detail without
  wrapping on the Calm panel. A chip is where every other descriptor already sits.
- **A stale edition is kept as a suggestion, not deleted.** The owner asked for "drop and flag". This drops it from
  playback at once and flags the title. Keeping the old value as a pre-fill saves retyping when the replacement file
  carries the same dubs. It is still never served.
- **The kind list** is the owner's six plus *Video version* (a release made for VHS/DVD can carry its own dub). *Other*
  stays the escape hatch.
