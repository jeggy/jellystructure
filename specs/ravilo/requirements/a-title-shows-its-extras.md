# A title shows its extras: the bonus videos that came with a film, a concert, a home video or a series

Task: DEB-11501

> Owner, DEB-11501, 2026-12-29: *"For some DVDs, it includes multiple videos as its side videos. Example ‹a concert
> film on TMDB› … but it also includes 2 other videos as part of that. And these two are part of it and should be
> considered the same tmdb entry. Let's figure out how to best add support for this structure in jellystructure/ravilo"*

> Owner, later the same night: *"From now on in this task, we only focus on adding support for this extras structure
> and how to do that nicely in Jellystructure and ravilo film and music mode"*. He arranges the files into the right
> folders himself.

Owner's decisions, 2026-12-29, from the Decisions tab:
- **Home videos get extras too**, still never matched to TMDB (decision `bf834917`).
- **A local trailer file is just another extra.** The *Trailer* button keeps playing TMDB's link (decision `7d335ae8`).
- **An extra never shows in *Continue*** (decision `f8883d4a`).
- **Series are in this piece**, not a later one (decision `8d658242`).
- Where an extra's name comes from is decision `cee9a97c`. FR-5 follows its answer.

## Scope

- **Backend:**
  - read each title's extras from Jellyfin and keep them on the title's row (FR-1, FR-2);
  - let an extra play through the existing routes when its title is visible (FR-3);
  - keep extras out of everything that lists or counts titles (FR-4);
  - send them to the apps (FR-6).
- **Admin:** the title page lists a title's extras (FR-9).
- **Ravilo:**
  - an Extras tab on the title page in the Compose apps (TV, phone, desktop and web) and on Samsung (FR-7);
  - music mode, on the phone and desktop (FR-8);
  - the player when it plays an extra (FR-10).
- **No folder layout is written by jellystructure.** The operator puts the files where Jellyfin looks (FR-1), and
  jellystructure only reads what Jellyfin made of them. Nothing here moves, renames or writes beside an extra.
- **Builds on:**
  - the TV title page's tabs ([`a-title-page-on-the-tv-has-tabs-under-a-lean-hero.md`](a-title-page-on-the-tv-has-tabs-under-a-lean-hero.md), FR-5/FR-23: a tab with nothing in it is not drawn);
  - home videos ([`a-home-video-is-indexed-as-jellyfin-has-it.md`](../../requirements/a-home-video-is-indexed-as-jellyfin-has-it.md), DEB-9243). Reading Jellyfin's extras is a read: its FR-4 ("jellystructure writes nothing else for a home video") and its no-TMDB rule hold unchanged;
  - music mode ([R321](phase-R321-a-listening-mode-on-the-phone.md), FR-R321-11: a concert in the artist's *Videos* row is video-mode content);
  - tolerant decoding of the wire ([R318](phase-R318-a-row-kind-the-app-does-not-know-never-breaks-home.md)).
- **Not touched:**
  - R163's trailer: the *Trailer* button still plays TMDB's link. A local trailer file is an extra like any other (owner);
  - phase-314's versions: an extra is its own Jellyfin item, never a version or a media source of its title;
  - stacked parts (`…-part1`/`-disc2`, which Jellyfin joins into one item). That is not this piece.
- **Constitution:** no change.

## What is true today (read from the code and prod's Jellyfin, 2026-12-29)

- **Jellyfin already resolves local extras**, and prod already holds some: 16 featurettes on two films, and 14 extras on
  one series. No viewer can see any of them.
- **jellystructure never reads an extra.** Nothing calls `SpecialFeatures` or `LocalTrailers`, or reads `ExtraType`
  or `OwnerId`.
- **Every playback route refuses an extra's id.**
  - `PlaybackService.requireVisible` resolves an id to one of our rows, a film or a series' episode, and refuses
    anything else on purpose (fail closed).
  - The image route and `localFileOf` (our own encoder) key off the row too.
- **The tabs are decided in the client.**
  - `TitleTab { EPISODES, RELATED, CAST, DETAILS }` and `titleTabs(…)` in `ravilo-ui` give the order Episodes ·
    Details · Cast · Related. A tab with no content is not drawn.
  - Samsung has its own copy (`ravilo-screen` `DetailTab`/`detailTabs`).
  - Music videos and home videos open the film title page from Browse and Home. Home videos go on the wire as `MOVIE`.
- **Music mode** exists on the phone and desktop only. A concert appears there only in the artist page's *Videos* row,
  and a tap goes straight to the player, with no page in between.
- **Watch state.** Jellyfin keeps an extra's played and resume data under the extra's own id. *Continue* keeps only ids
  that are our rows (`planContinue`), so an extra already never reaches it.
- **Where Jellyfin looks** (Jellyfin `NamingOptions.VideoExtraRules`, `BaseItem.SearchesContainingFolderForExtras`):
  - **Folders** beside the main file:
    - `extras`, `featurettes`, `behind the scenes`, `deleted scenes` and `interviews`;
    - `scenes`, `shorts`, `clips`, `other` and `trailers`.
  - **File-name suffixes:**
    - `-featurette`, `-behindthescenes`, `-deleted`/`-deletedscene` and `-interview`;
    - `-scene`, `-short`, `-clip`, `-extra`/`-other` and `-trailer`.
  - **The main file must have a folder of its own.** A video sharing its folder with other videos ("mixed folder") is
    not searched for extras.
  - **Episodes** get no extras. **Series and seasons** do.

## Requirements

### FR-1 — Which titles have extras, and where they come from

- A **film, music video, home video or series** can have extras.
- They are exactly what Jellyfin resolved for that item:
  - `GET /Items/{id}/SpecialFeatures`, which covers *extras, featurettes, behind the scenes, deleted scenes,
    interviews, scenes, shorts, clips* and *other*;
  - plus `GET /Items/{id}/LocalTrailers`, which covers local trailer files.
- **A series also carries each season's extras**, read from each season's Jellyfin id (`/Shows/{id}/Seasons`).
- **Never extras:**
  - theme videos (`backdrops/`) and theme songs;
  - samples (`ExtraType = Sample`);
  - anything that is not a video.
- The documented layout above is the operator's guide. jellystructure applies no folder or name rule of its own and
  never second-guesses Jellyfin's grouping.

### FR-2 — The extras live on their title's row

- A title's row gains `extras`, one entry per extra:
  - Jellyfin id;
  - name;
  - kind (Jellyfin's `ExtraType`, with a local trailer as `Trailer`);
  - runtime;
  - local path, mapped through the library mapping the way a film's path is;
  - for a series, the season number. It is `null` for an extra that belongs to the whole series.
- **Every scan of the title replaces the list with what Jellyfin has now.** That covers the full scan, the sweep, the
  single-item rescan and realtime ingest. An extra removed on disk is gone after the next scan of its title.
- A failed read keeps the stored list and logs one line. It never empties it.
- **Rollback:** the field is additive JSON with a default. `MediaStore` decodes with `ignoreUnknownKeys`, so an older
  binary ignores it and keeps the row.

### FR-3 — An extra plays wherever its title may be seen

- **An extra is visible to a device exactly when its title's row is visible** (`visibleTo`: the library grant and the
  tag policy). An extra carries no tags of its own.
- The id lookup behind `requireVisible` also resolves an extra's id to its title. So every route that already plays a
  title plays an extra, and refuses it under the same rule:
  - start, prepare, prewarm and restream;
  - mark and played;
  - the scrub preview and embedded subtitles;
  - cast and remote play;
  - the image route.
- `localFileOf` resolves an extra to its path, so our own encoder plays an extra as it plays a film.
- **An id that is neither a title, an episode nor a known extra is still refused.** The gate stays fail-closed.

### FR-4 — An extra is never a title

An extra never appears, and never counts, in:
- Browse, Search or My List;
- Home rows, *Newly added*, collections and custom rows;
- *Recommended*, *Surprise me* or *More like this*;
- **Continue** or *Next up* (owner). Its resume point shows only on its own card (FR-7);
- the Dashboard or library counts;
- the no-match webhook, attention filters or the Triage dock;
- anything sent to an AI model.

jellystructure never matches an extra to TMDB. It fetches no artwork for it, writes no NFO beside it (FR-5 aside), sends
it to no Bazarr or arr, and runs no segment detection, prewarm or subtitle work on it.

### FR-5 — An extra's name

**Pending decision `cee9a97c`. Recommended answer, which this FR assumes until the owner answers:**
- An extra's name is **Jellyfin's `Name` for the item**. Jellyfin takes it from the file name, or from an NFO the
  operator put beside the file. To rename an extra, rename its file.
- jellystructure writes nothing.
- It shows the name as it is, with no tidying and no invented title.
- The kind label (FR-7) says what sort of extra it is.

If the owner picks *editable in the admin*, this FR gains an amendment before the build: a name field on the admin's
Extras card (FR-9), written as a tags-free `<file>.nfo` beside the extra by the atomic NFO write (Key Invariant 3).

**Order:** in a list, extras sort by name in natural order, so `2 …` comes before `10 …`. An operator orders them by
naming the files. A series lists its own extras first, then each season's, by season number. Specials (season 0) go
last, as on the Episodes tab.

### FR-6 — On the wire

- `MovieDetail` and `SeriesDetail` each gain `extras: List<TvExtra> = emptyList()`. An app that predates it ignores the
  field and is unchanged. The wire baseline gains the field.
- `TvExtra` has:
  - `id`: the extra's Jellyfin id. Every playback route takes it (FR-3).
  - `title`: FR-5.
  - `kind`: a **string**, never an enum, so a kind added later cannot fail an app's decode. The values are `trailer`,
    `featurette`, `behind_the_scenes`, `deleted_scene`, `interview`, `scene`, `short`, `clip` and `extra` (Jellyfin's
    `Unknown`). An app shows any value it does not know as *Extra*.
  - `runtime_ms`.
  - `image_url`: Jellyfin's own `Primary` image of the extra, served through the Ravilo image route under FR-3's gate,
    or `null`. jellystructure makes no image for it.
  - `season`: series only, `null` for the whole series.
  - `progress` (0.0–1.0) and `played`: the requesting viewer's own Jellyfin user data for that extra, read in one batched
    call when the detail is built.
- Home videos stay `MOVIE` on the wire (DEB-9243 FR-3), extras included.

### FR-7 — Film mode: the Extras tab

- **On the title page of a film, a music video, a home video and a series**, on the TV, desktop, web, phone and
  Samsung, an **Extras** tab is drawn when the title has at least one extra. It is not drawn otherwise, which is the
  existing tab rule.
  - It is one more `TitleTab` value in `ravilo-ui` and one more `DetailTab` in `ravilo-screen`.
  - **Lean, to be confirmed by the design round:** after *Details* (Episodes · Details · Extras · Cast · Related).
- **Each extra is a card:**
  - its picture at 16:9, or a plain card with the kind's icon when there is none;
  - its name and its kind label (*Trailer*, *Featurette*, *Behind the scenes*, *Deleted scene*, *Interview*, *Scene*,
    *Short*, *Clip*, *Extra*);
  - its runtime;
  - a progress bar when started, and the played mark when watched.
- A series' season extras sit under one heading per season, named as the season is named on the Episodes tab.
- OK or a tap plays the extra in the normal player, from its resume point (FR-10).
- The layout, the card and the TV focus path come from the design round on this task. TV focus follows the house rules:
  one focus look, and Down never skips a row.

### FR-8 — Music mode: a concert's extras

- In music mode (phone and desktop), **a concert with no extras plays straight from the artist's *Videos* row, as
  today** (FR-R321-11).
- **Where a concert's extras appear is chosen by the owner from the design round's pictures.** The candidates are:
  - the concert opens a small page with *Play* and its extras;
  - each extra sits beside its concert in the *Videos* row;
  - a *More* sheet on the concert's card.

  The pick is written here as a dated amendment before the Ravilo build starts.
- Whatever the placement, an extra plays in the film player, which stops the music (FR-R322-12), as a concert does.
  An extra never enters the music queue.

### FR-9 — Admin: the Extras card

- The admin title page of a film, music video, home video or series shows an **Extras** card on its Overview tab, next
  to the Trailer card, when the title has extras. It lists, per extra:
  - name;
  - kind;
  - runtime;
  - season, for a series;
  - the file's path relative to the title's folder.
- It is read-only, unless FR-5 is amended. It uses the existing card and table classes in `wf.css`, with no new CSS.
- A title with no extras shows no card.

### FR-10 — The player with an extra

- An extra plays like a film: the same player, tracks, subtitles, our encoder and cast. Its resume point and played
  state are Jellyfin's, under the extra's own id.
- **Its title's state is never touched.** Watching an extra marks nothing played on the film or series and moves
  nothing in *Continue* (FR-4).
- The player shows the extra's name, with the title's name as the context line.
- No skip-intro or credits segments. No *Up next*. No *Something to watch when it ends*.
- When it ends, or the viewer backs out, the app returns to the title page with the Extras tab and that card focused.

## Acceptance

1. **Scan** (`ExtrasScanTest`, `linuxX64Test`). A stand-in Jellyfin returns two special features and one local trailer
   for a film, and series-level plus season-1 extras for a series. After a scan:
   - the rows hold exactly those extras, with kind, runtime, local path and season;
   - a rescan after one is removed drops it;
   - a failed read keeps the stored list.
2. **Gate** (`ExtrasAccessTest`). An extra's id passes `requireVisible` on a device that sees its title. It is refused
   when the title carries a blocked tag, or lacks an allowed tag the device needs, and when the id is unknown.
3. **Never a title.** Browse, Search, Home rows, *Continue*, *Recommended* and the counts are unchanged by a title
   gaining extras. The existing suites pass, plus one assertion per surface that an extra's id is absent.
4. **Wire.** `MovieDetail.extras`/`SeriesDetail.extras` carry the FR-6 fields. A payload without them decodes to empty
   in the apps, an unknown `kind` shows as *Extra*, and the wire-baseline test is updated for the new field only.
5. **Tabs** (`ravilo-ui` common tests, `ravilo-screen` tests). `titleTabs` draws Extras only with extras, in the order
   the round settles. The same holds on Samsung.
6. **On a device (QA queue).** On prod after the deploy, one of the films that already carry featurettes shows an
   Extras tab on a TV, a phone and the lab Samsung. One featurette plays, resumes from where it stopped, and does not
   appear in *Continue*. A restricted viewer who cannot see the film cannot start the featurette by its id. In music
   mode, a concert with extras behaves as the amended FR-8 says.
