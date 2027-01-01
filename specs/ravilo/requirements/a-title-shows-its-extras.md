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
- Where an extra's name comes from (decision `cee9a97c`) was answered in prose. The decision was withdrawn as answered:

> Owner, DEB-11501, 2026-12-29: *"Lets always try to follow jellyfin structure. But lets build tools to help out. So in
> Jellystructure, we can detect things that look like extras and then we provide ways to rename/restructure, so it's
> all correct etc"*

  That is FR-5 (the name is the file name, as Jellyfin has it) and FR-11 to FR-13 (find what looks like an extra, and an
  operator press that puts it where Jellyfin looks).

## Scope

- **Backend:**
  - read each title's extras from Jellyfin and keep them on the title's row (FR-1, FR-2);
  - let an extra play through the existing routes when its title is visible (FR-3);
  - keep extras out of everything that lists or counts titles (FR-4);
  - send them to the apps (FR-6).
- **Admin:**
  - the title page lists a title's extras (FR-9);
  - **Arrange extras**: files that look like extras but sit where Jellyfin does not look are found (FR-11), shown with
    a proposed layout (FR-12), and moved into it by one operator press (FR-13).
- **Ravilo:**
  - an Extras tab on the title page in the Compose apps (TV, phone, desktop and web) and on Samsung (FR-7);
  - music mode, on the phone and desktop (FR-8);
  - the player when it plays an extra (FR-10).
- **Jellyfin's layout is the only layout.** FR-1 to FR-10 read what Jellyfin made of the files and never move, rename
  or write beside one. The one thing that moves files is FR-13's **Apply**, an operator press, which puts files into
  Jellyfin's own layout and nothing of ours.
- **Builds on:**
  - the TV title page's tabs ([`a-title-page-on-the-tv-has-tabs-under-a-lean-hero.md`](a-title-page-on-the-tv-has-tabs-under-a-lean-hero.md), FR-5/FR-23: a tab with nothing in it is not drawn);
  - home videos ([`a-home-video-is-indexed-as-jellyfin-has-it.md`](../../requirements/a-home-video-is-indexed-as-jellyfin-has-it.md), DEB-9243). Reading Jellyfin's extras is a read: its FR-4 ("jellystructure writes nothing else for a home video") and its no-TMDB rule hold unchanged;
  - music mode ([R321](phase-R321-a-listening-mode-on-the-phone.md), FR-R321-11: a concert in the artist's *Videos* row is video-mode content);
  - tolerant decoding of the wire ([R318](phase-R318-a-row-kind-the-app-does-not-know-never-breaks-home.md));
  - **the mover** of [phase 316](../../requirements/phase-316-a-loose-film-keeps-its-artwork-to-itself.md)
    (`LooseFilmsService`), with every rule it carries: FR-316-4 (rename never copy, qBittorrent, Radarr with
    `moveFiles=false`, user data carried, verify), FR-316-6 (provenance), FR-316-7's lesson (bind by path, never the
    first item Jellyfin returns), FR-316-8 (a sweep never costs a row being moved) and FR-316-9/10 (the record kept).
    FR-13 reuses it and builds no second mover.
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
- **Amendment, 2026-12-31 (DEB-11755, from QA DEB-11540): "every scan of the title" is not every Library run.** The
  scheduled scan's freshness filter leaves a title that is not due for a recheck out of the run (months, for an older
  title), so its `scanItem` never ran and its extras stayed `null`: on prod two days after the deploy, 837 of 1033
  titles were unread and the three titles Jellyfin reports with special features showed no card.
  - **Every Library run reads the unread titles.** After the scan step, whatever the freshness filter did, each stored
    title whose `extras` is `null` (never read) and that Jellyfin still lists is read as FR-1 says and written to its
    row, at most 300 a run, the longest-unscanned first. A read that fails leaves it `null` for the next run (FR-2's
    failed-read rule); `[]` is Jellyfin's answer and is not read again here.
  - A run for one library reads only that library's titles. The run logs how many it read and how many are left.
  - Reading writes the extras and nothing else: it does not advance the title's freshness clock, and a title the
    filter did put in the run was already read by `scanItem`.
  - A title already read keeps its tier: an extra added or removed on disk after the first read appears at that
    title's next scan, a single-item rescan or realtime ingest, as before.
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

Settled by the owner, 2026-12-29: *"Lets always try to follow jellyfin structure."*
- An extra's name is **Jellyfin's `Name` for the item**. Jellyfin takes it from the file name, or from an NFO the
  operator put beside the file.
- jellystructure writes no NFO and no name for an extra.
- It shows the name as it is, with no tidying and no invented title.
- The kind label (FR-7) says what sort of extra it is.
- **To rename an extra, its file is renamed.** FR-12/FR-13 is the tool for that.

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
- *Amended 2026-12-29 (FR-8's pick A needs the count before the concert is opened):* `MusicVideoCard`, the card of
  the artist's *Videos* row, gains `extra_count: Int = 0`: the number of extras FR-2 holds for that title, counted
  under FR-3's gate as `extras` would list them for the same device. It is additive: an app that predates it ignores
  it, and an older backend's card decodes as `0`, which is today's behaviour (the concert plays on tap). The wire
  baseline gains the field. The list itself stays on `MovieDetail.extras`, which the small page reads.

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

*Amended 2026-12-29 (round `design/incoming/2026-12-29-title-extras/`, `REPORT.md`, commit `2d5ac463b`):*
- **Tab order:**
  - a film, music video or home video: **Details · Extras · Cast & Crew · More Like This**;
  - a series: **Episodes · Details · Extras · Cast & Crew · More Like This**.

  With no extras the tab is not drawn and the row closes up.
- **The card is the round's** (`REPORT.md` § *What the card is*):
  - the picture at 16:9, or a plain `surfaceVariant` card with the kind's icon;
  - an inset 3 dp progress bar, which stays visible inside the focus line;
  - the house's watched ✓;
  - the name at two lines at most, then *Kind · n min*.
  - **On the TV:** a focused card grows 1.10 and takes the 3 dp `focusRing` line, and its label keeps its colour,
    turning SemiBold (FR-13 of the focus spec, over FR-7). Tabs and buttons fill.
  - **On the phone:** a list row 102 dp tall with a 152 × 86 thumbnail.
  - **On desktop and web:** a grid with cards at least 240 px wide, and the round's hover look.
- **TV layout: the grid** (owner, decision `13b03d69`, 2026-12-29): four across, 396 × 223 cards 48 px apart, running
  downwards like Cast & Crew and More Like This (`tv-grid-*`). Down from the tab enters the first card. A fifth extra
  starts a second row. The row layout (`tv-row-*`) is not built.
- **On the TV, a section heading travels with its row.** When focus enters a section, the window scrolls so that the
  section's heading is at its top, even past the end of the content. This refines DEB-10671's "scroll only as far as
  the focused row needs" for this tab, which would otherwise bring a card in without its heading.
- **A series' headings:**
  - its own extras sit under the **series' name**, then *Season N* for each season;
  - a series with only its own extras draws no heading at all.
- **The hero's *Trailer* button is unchanged.** It plays TMDB's link (owner, decision `7d335ae8`). A local trailer
  file is a card on the Extras tab and nowhere else.
- **Words.** New keys, so that the tab never shares album music's `ed.extras`:
  - `xt.tab`: en *Extras*, da *Ekstramateriale*, fo *Eykatilfar*;
  - `xt.kind.*` for the nine kinds;
  - `xt.card_a11y`, `xt.card_a11y_started` and `xt.more_for`, as in `REPORT.md` § *Words*.

  The da and fo texts are drafts. The fo drafts and the missing shipped da of `detail.details` (*Detaljer*) want a
  native reader before release.

### FR-8 — Music mode: a concert's extras

- In music mode (phone and desktop), **a concert with no extras plays straight from the artist's *Videos* row, as
  today** (FR-R321-11).
- **Where a concert's extras appear is chosen by the owner from the design round's pictures.** The candidates are:
  - the concert opens a small page with *Play* and its extras;
  - each extra sits beside its concert in the *Videos* row;
  - a *More* sheet on the concert's card.

  The pick is written here as a dated amendment before the Ravilo build starts.

*Amended 2026-12-29:* the round drew all three to the same finish (`music-a-*`, `music-b-*` and `music-c-*` in
`design/incoming/2026-12-29-title-extras/png/`). The pick is owner decision `c28a3b7d`. The round recommends **A**:
the concert's card gains **+ n extras ›** under it, and a tap opens a small page with the picture, *Play* and the extras
list. A concert with no extras still plays on tap.

*Amended 2026-12-29 (owner, decision `c28a3b7d`): **A, a small page**, as drawn in `music-a-phone-*` and
`music-a-desk-*`.*
- **The row.** The artist's *Videos* row keeps one card per concert. A concert with at least one extra adds one line
  under its card: **+ n extras ›** (*+ 1 extra ›* for one). The count is the card's `extra_count` (FR-6).
- **A tap on that concert's card, or on its line, opens the small page.** The › says so, and the card does not play.
  A concert with no extras plays on tap, as today.
- **The small page** is the phone's pushed page (`music-a-phone-02-small-page`), and on the computer a page in music
  mode's content area (`music-a-desk-02-small-page`). It holds the concert's
  picture, its name, *Play* (from the concert's resume point), and the extras: on the phone as FR-7's list rows, on
  the computer as FR-7's grid. Back returns to the artist page with the concert's card where it was.
- An extra on the page plays as FR-10 says. When it ends, or the viewer backs out, the app returns to the small page
  with that extra's row or card focused.
- B and C are not built.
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
- It is read-only. It uses the existing card and table classes in `wf.css`, with no new CSS.
- A title with no extras and no FR-11 finding shows no card. With a finding, the card carries FR-12's line and its
  **Arrange…** door.

### FR-10 — The player with an extra

- An extra plays like a film: the same player, tracks, subtitles, our encoder and cast. Its resume point and played
  state are Jellyfin's, under the extra's own id.
- **Its title's state is never touched.** Watching an extra marks nothing played on the film or series and moves
  nothing in *Continue* (FR-4).
- The player shows the extra's name, with the title's name as the context line.
- No skip-intro or credits segments. No *Up next*. No *Something to watch when it ends*.
- When it ends, or the viewer backs out, the app returns to the title page with the Extras tab and that card focused.

*Amended 2027-01-01 (DEB-11899, found by QA DEB-11860 on prod, v1.89):* **an extra's card never reads *Watched* because it is being played or has just been stopped.**
- **Measured:** Jellyfin marks an extra *played* the moment its play starts (an extra does not keep a resume point of its own from progress reports) and only our stop write (phase 310) turns that into the resume point, about a second after the stop. The title page read on the way back landed in that second, so the card showed the tick and no bar, and the bar appeared only when the title was opened again. `GET /api/tv/series/{id}` while the extra played said `{"progress": null, "played": true}`.
- **The server holds what it is about to write.** While an extra plays, and from its stop until the stop's user-data write has landed, the extra's `progress` and `played` on `MovieDetail.extras` / `SeriesDetail.extras` (FR-6) are what the viewer had before the play, then what the stop writes (the place it stopped at, or *played* when it finished), never Jellyfin's start mark. `ExtraHolds` does this, as `StartOverHolds` does for a cleared *Start over* episode (R343, FR-R343-13): set at the start, moved at the stop, released when the stop's write has landed or after ten minutes without an update, so a lost stop cannot pin a state.
- **Nothing on the wire changes and no client changes.** Every client paints the card from FR-6's fields.

*Amended 2027-01-01 (DEB-11962, found by QA DEB-11903 on prod, `v1.89-44-g2090a30b2`, Ravilo Web):* **the card shows its bar on the way back, not only on the next visit.**
- **Measured:** the title page sends its detail read on Back *before* it sends the stop (read sent 11:30:54.348, stop sent 11:30:54.615; the same order in a second run), and paints that answer with no second read. The hold (above) answered the state the viewer had before the play: no bar, no tick. The card stayed bare for at least 4 s in two of three runs; the server's own `GET /api/tv/series/{id}` answered `progress 0.25` from the first read after the stop.
- **The hold follows the play.** A progress report of the extra's play moves the hold of an *unwatched* extra to the reported place, by the stop's own rule (no place below 5 % of the length). A read that reaches the server before the stop therefore shows the bar at the last reported place (at most one report interval, about 10 s, behind); the stop then moves the hold to its exact place as above. An extra the viewer had already watched keeps its tick throughout. No report before the stop leaves the hold as the amendment above has it.
- **Server only, as above.** No client reads the detail twice, and no wire field changes.

### FR-11 — Finding what looks like an extra

The Library run finds **video files that look like extras but are not where Jellyfin looks**. It covers film,
music-video, home-video and series libraries. Finding is read-only: it lists, and nothing moves.

- **A candidate** is a video file that Jellyfin has **not** resolved as an extra, version or stacked part, and that:
  - **in a film, music-video or home-video library,** shares a folder (or a subfolder of it) with another video, and
    shows at least one signal below;
  - **in a series library,** sits under a series folder and is neither an episode nor an extra.
- **Signals**, each recorded on the finding so the overview can say why the file was picked:
  1. **An extras word in its name**, in any case: *trailer, teaser, featurette, making of, behind the scenes, bts,
     deleted, interview, bonus, extra, special feature, gag reel, blooper*. The list is one constant. Adding a word
     adds no other code.
  2. **A disc-rip title name** with no real name: MakeMKV's `title_t00`, `A1_t00` and `B3_t00` style, or DVD
     `VTS_01_1`.
  3. **A folder Jellyfin does not read as extras:**
     - *bonus*, *bonus material*, *special features*, *extra material*, *extras* with no title file beside it;
     - an extras folder one level too deep or too shallow.
  4. **Much shorter than the longest video in the same folder** (under half its runtime). This counts only together
     with signal 2. On its own it says nothing, since a folder of home videos holds short clips by nature.
- **What is never a candidate:**
  - a file Jellyfin already lists as an extra (FR-1);
  - a version (`<folder> - <label>`, phase-314);
  - a stacked part (`-part1`, `-cd1`, `-disc1`, …);
  - an episode;
  - a sample;
  - a file the operator dismissed (FR-12). A dismissal is remembered by path and file size, and it returns if the
    file changes.
- **The finding groups candidates under the title they most likely belong to:**
  - the title whose row shares the folder;
  - else the longest video in the folder, as the proposed main title, marked *proposed*;
  - in a folder holding several titles (a music-video artist folder with several concerts loose), the title whose
    name the candidate shares, else none ("which title is this?" — the operator picks).
- **The count shows as a warning row on the Dashboard**, in phase 285's grammar at the yellow level: *"5 videos look
  like extras that Jellyfin can't see · 3 titles"*. It opens the FR-12 overview. With nothing found, there is no row.
  *Amended 2026-12-29 (admin round `design/incoming/2026-12-29-arrange-extras/`):*
  - **The count is the candidate files, refused rows included**, less the files FR-11 proposes as a main title, and
    less dismissed files.
  - **The titles count** is the findings with at least one counted file.

*Amended 2026-12-31 (DEB-11529, the build of FR-11 and FR-13):* five details the build settled.
- **The extras word list also holds *soundcheck*** (kind *Extra*), since acceptance 7's artist folder holds a `Soundcheck.mkv` and no other word would pick it. It is the one constant.
- **A series candidate with no other signal carries `not_an_episode`**, so every finding says why it was picked.
- **Dismissals are kept in a file beside the config** (`extras-dismissed.json`, path → size), not in a table: a table is a schema migration, and the finder needs none.
- **Where the finder runs:** at the end of every Library run, and on `POST /api/extras-arrange/scan`. Its last answer is kept beside the config too, so the Dashboard row survives a restart.
- **Series extras go under the series folder** (`<series>/<kind folder>/`), never a season's.

*Amended 2027-01-01 (DEB-11846, found by QA DEB-11762 on prod):* **signal 2 names a file, not a title.** A disc-rip-named file that is the only video in its own subfolder, when that subfolder has a real name (not a disc-rip name, not a Jellyfin or non-Jellyfin extras folder), is that title's video: the folder carries the name, and the file is not a candidate on signal 2. It was offered as an extra of a sibling concert in a music-video artist folder, with *Apply* enabled. Signals 1 and 3 still pick such a file. Several videos in the folder, or a folder named like a disc rip, leave signal 2 as it was. Tested in `ExtrasFinderTest`.

### FR-12 — The proposal: where each file would go

The overview lists each finding's title, and under it each candidate file. A candidate's row shows:
- the file's current path relative to the library, its runtime and size, and the signals that picked it (FR-11);
- **what it becomes**, chosen per file:
  - an **extra of this title** (the default);
  - **the main title** (the first row is pre-set to the proposed main title when FR-11 had to propose one);
  - **leave it** (dismiss, FR-11).
- **for an extra, its kind**, which is a folder Jellyfin reads:
  - *Extra* (`extras/`, the default), *Behind the scenes*, *Featurette*, *Deleted scene*, *Interview*;
  - *Scene*, *Short*, *Clip*, *Trailer*.

  The default comes from the name's extras word (*trailer* → *Trailer*, *making of*/*behind the scenes*/*bts* →
  *Behind the scenes*, and so on).
- **for an extra, its name**, an editable field:
  - The default is the file name with the disc-rip token and the extension removed.
  - When nothing is left (`title_t01`), the field is **empty and required**, with the hint *"Name it as viewers should
    see it"*. A row with an empty name cannot be applied.
  - The name must be a valid file name. `/`, `\` and a leading `.` are refused, and the field says so.
- **the resulting path**, recomputed as the row changes: `<title folder>/<kind folder>/<name>.<ext>`.
  - **The main title gets a folder of its own when it has none.** In a folder that holds other titles' videos, the
    title and its extras move to `<folder>/<title name>/`. Jellyfin needs that (FR-1), and the overview says so in one
    line.
- **Refusals, shown on the row with the reason and never applied:**
  - the target exists;
  - the target is on another filesystem, since a move must be a rename (FR-13);
  - the file is the file Radarr or Sonarr has for a film or episode;
  - someone is playing it;
  - a job holds it (`MediaFileLock`).

Each title has its own **Apply** for its ticked rows. Nothing moves without it.

*Amended 2026-12-29 (admin round `design/incoming/2026-12-29-arrange-extras/`, `REPORT.md`, commit `9c0d69c64`):*
- **There is no tick.** A title's **Apply** carries out every row's choice, and *Leave it* records the dismissal. To do
  nothing with a title for now, the operator does not press its Apply. The round drew a tick and *Leave it* side by
  side, and the two read as the same thing.
- ***Becomes*** is one segmented control (`.seg`): *An extra · The main title · Leave it*.
  - With *Leave it* chosen, the kind and name fields go away, and one line says *"Stays where it is. It isn't proposed
    again unless the file changes."*
  - The kind is a native `<select class="input">`.
- **Apply is a real `<button disabled>`** (wf.css `.btn:disabled`) while an extra's name is empty. The reason sits
  beside it in full ink (*"Name both videos to apply"*, `aria-describedby`).
  - An empty required name has the **warn** edge.
  - A refused name has the shipped red `.rec-bad` and `.rec-err`.
- **States use `.badge`**, not `.pill`. The shipped `LooseFilmsUi` emits `.pill`, which no served CSS styles, so its
  state pills render unstyled. Since this overview reuses that shell, the build moves `LooseFilmsUi` to `.badge` too.
- **Layout** is owner decision `334abeb8`. The round recommends **a card per title** inside the shipped modal,
  widened to 1120 px, with the round's `.xa-*` classes promoted under `.xa`. The admin title page's Extras card
(FR-9) shows the same finding for its title (*"2 videos beside this film look like extras · Arrange…"*), opening the
overview at that title.

*Amended 2026-12-29 (owner, decision `334abeb8`): **one table**, the round's direction B, not the recommended card
per title.* The round drew B once, at 1440, for comparison (`REPORT.md` § *Directions*), and named four things B
leaves without a place. They are settled before the overview is built, by a short pass of the same round, and written
here:
- where a row's refusal and its reason go;
- where the *folder of its own* line for a main title goes;
- where each title's **Apply** and its disabled reason sit, since B puts Apply on a header row away from its rows;
- what the table becomes at 412 px, where B does not hold.

*Becomes* stays one `.seg` per row if the pass can keep it, and a `<select class="input">` otherwise. Everything else in
this FR and in FR-11 and FR-13 stands. The finder, the Dashboard count and Apply do not depend on the layout.

*Amended 2026-12-30 (from B's drawn frame, `arrange-extras-table-proposal.png`):* two of the four are already in that
frame, and the other two go to a short pass (DEB-11751).
- **Settled from the frame:**
  - **Apply and its reason.** Each title's **Apply** sits right-aligned on its own header row, with the disabled
    reason beside it (*"Name both videos to apply"*). The header row also carries the title, its year and its folder.
  - **A refused row** has no controls. Its *Goes to* cell shows a **Won't move** `.badge bad` and the reason
    (*"Radarr has this as the film's file"*).
  - **The columns** are *File · Becomes · Kind · Name · Goes to*. *Goes to* is the live path, with the dashed `name`
    slot while a required name is empty. *Becomes* is a `<select class="input">` (*An extra · The main title · Leave
    it*).
  - **B's tick column is not built.** The no-tick rule above stands.
- **Settled by the pass (DEB-11751, commit `ceb6be6e1`, `frames-onetable.html`, `REPORT.md` § *Pass: one table*):**
  - **The *folder of its own* line** is a full-width sub-row (`tr.xa-own`) directly under the title's header row, on
    the header's fill, in `--ink`, with no rule between them: *"Gets a folder of its own: Jellyfin only finds extras
    beside a video that has one."* The main title's own row follows it.
  - **The main title's row:**
    - when the main title is already Jellyfin's title (it has a row), it shows plain *The main title*, with no select,
      and *Goes to* its new path;
    - a main title that FR-11 only proposed keeps the *Becomes* select.
  - **At 412 px** (the admin's 640 px tier), each file row is a block: file, meta and signals first, then *Becomes*,
    *Kind*, *Name* and *Goes to*, one line each with its column label (`data-label`). An empty cell takes no line, so a
    *Leave it* row shows only *Becomes* and *Goes to*. The header row stacks, with Apply full width under it.
    - Everything is scoped under `.xa .xa-tbl`.
    - `check-mobile-css.sh` fences `.xa .xa-tbl tr.xa-fr td:not(.xa-fc)::before` (the label) and
      `.xa .xa-tbl tr.xa-fr td:not(.xa-fc):empty { display: none }`.
- **Amendment, 2027-01-01 (DEB-11925, from QA DEB-11921): the block layout starts at 1024 px, not 640 px.** On prod the
  table's three fixed columns (160 + 178 + 262 px) left the *File* column 0 px wide from 641 to about 950 px and 94 px at
  1024 px, so the header drew over *Becomes* and a path wrapped one letter per line. What is true now:
  - The block layout above applies at **1024 px and below**; the card's padding step stays at 640 px.
  - Above 1024 px the table is the one table, with *Becomes*, *Kind* and *Name* at 140, 168 and 240 px and *Goes to* at
    24 %, so *File* is at least 150 px wide at every width and reads a path in one to three lines.
- **Amendment, 2027-01-01 (DEB-12014, from QA DEB-11950): the block layout runs to 1049 px, the one table starts at 1050 px.**
  The 1024 px breakpoint left *File* 175 px wide at 1025 px, where a path read on four lines for 38 of 51 rows on prod data;
  the amendment above promised one to three. Measured max path lines by viewport width: 1025 px = 4, 1050 px = 3 (*File*
  194 px), 1075 to 1125 px = 3, 1150 px and up = 2. What is true now:
  - The block layout applies at **1049 px and below**; the one table, with its 140 / 168 / 240 px columns and *Goes to* at
    24 %, starts at **1050 px**, the narrowest width measured to read a path in at most three lines.
  - The columns do not change, so *Name* keeps its width and the select and input text is not clipped.
- *Amended 2026-12-31 (Bárður, the pass's two open points):* two of the card layout's lines stay, as sub-rows in the
  folder line's style, both under the title's header row.
  - ***These belong to*** with a `<select class="input">` of the titles in that folder. It appears only when the folder
    holds more than one title's video, which is FR-11's "which title is this?" case.
  - ***Another title, not touched:*** one line per other title's video in the folder, so the operator sees what a
    folder-of-its-own move leaves where it is.

  No new pictures are needed. They reuse `tr.xa-own`'s look.

*Amended 2026-12-31 (DEB-11750, the build of the overview):* what the build settled.
- **The overview shows the server's state and keeps only what the operator typed.** *Becomes*, *Kind* and *Name* are sent to `POST /api/extras-arrange/proposal` when a field changes; the resulting path, each refusal, the *folder of its own* path and the reason Apply is off all come back from that answer. The page works out none of them.
- **Three additive fields carry what the table needs** (a client that does not know them ignores them): `others` on a finding (the other titles' videos in a folder the main title leaves, which the *Another title, not touched* lines name), `history_id` on a finding (the `moved_into_extras` entry *Check again* and *Undo* act on) and `main_target` on a proposal (where the main title goes).
- **Apply is one press, with no confirm.** Undo is the way back, and the intro says nothing changes until a title's Apply. A refused press (the view is stale, or a move is running) redraws the title from a fresh proposal.
- **The overview opens on the last finding** and offers *Look again* (`POST /scan`). It follows a scan or an Apply by polling `GET /api/extras-arrange` and draws each push. A title that was moved, partly done or stopped shows its result under its header: *Moved*, *Partly done* or *Stopped*, the steps, and *Check again* (partial) and *Undo*.
- **The title's History tab** lists a `moved_into_extras` entry as *Moved into extras* with *Check again* and *Undo*, until an undo of it is recorded.
- **FR-9's door:** the Extras card carries *"N videos beside this film look like extras · Arrange…"* for a title with a finding, and the card is drawn for it even with no extras listed. *Arrange…* opens the overview at that title.
- **Styling:** the round's block is in `wf.css` under `.xa .xa-tbl`, with fences in `check-mobile-css.sh`. `LooseFilmsUi` now emits `.badge` where it emitted `.pill`.

### FR-13 — Apply puts the files where Jellyfin looks, through the phase-316 mover

For each title, in order, stopping that title at the first failure and saying why. A title is never half-moved.
1. **Preconditions,** re-checked at the press: FR-12's refusals, and the overview's view is not stale (the files are
   still where it read them).
2. **Rename, never copy:**
   - each file goes to its resulting path with `rename()` on the same filesystem, never copy+delete and never over an
     existing file;
   - its own sidecars go with it under the new name: `<basename>.*.srt`/`.ass`, `<basename>.nfo`,
     `<basename>-*` artwork and `<basename>.trickplay/`;
   - a `rename` keeps the inode, so every hard link elsewhere stays valid and every torrent keeps seeding (FR-316-4
     step 2). A torrent whose own content path is the moved file is pointed at the new path as in FR-316-4 step 3.
3. **A main title that moves into a folder of its own is a phase-316 move**, carried out by that mover:
   - Radarr with `moveFiles=false`;
   - user data read before and written back after;
   - rows keyed by the old Jellyfin id moved to the new one, bound by path (FR-316-7's lesson);
   - provenance (FR-316-6) and the record (FR-316-9).
4. **A file that becomes an extra loses its own Jellyfin item** and gains an extra's id:
   - its user data is read before the move and written to the extra's new id after the scan, when Jellyfin has none
     there;
   - a jellystructure row it had (a home video, or a film matched by mistake) is removed by the next scan as any
     vanished file's row is;
   - no sweep deletes a row of a title being moved (FR-316-8).
5. **Jellyfin:** one library scan of the affected folders, the way the mover asks for it. Never a per-item metadata
   refresh (jellystructure owns item metadata).
6. **Verify:**
   - after the scan, FR-1's read of the title lists every moved file as an extra of the chosen kind with the chosen
     name, and the main title plays;
   - a file Jellyfin has not picked up yet leaves the title `partial` (*"Jellyfin hasn't found it in its new place
     yet"*), never guessed.
   - *Amended 2026-12-29:* a `partial` title has **Check again**, which re-runs this step alone (no move, no scan). The
     next Library run re-runs it too.
7. **The record.** One history entry on the title, `moved_into_extras`, lists every file's old and new path, with a
   `before_snapshot` as in FR-316-9. The history trim never deletes it (FR-316-10).
   - The title's History offers **Undo**: it renames each file back while every new path is unchanged and every old
     path is free, then repeats steps 4 to 6 the other way.
*Amended 2026-12-31 (DEB-11529):*
- **A file that is a torrent's own content path in the library is refused** (*"A torrent seeds this file in the library itself"*), not repointed. Apply renames the file, and qBittorrent's client has no file rename; pointing a torrent at a folder only works when the name stays. A hard-linked seeder, which is how cross-seed keeps one, is untouched as in FR-316-4 step 3.
- **A refused row is left where it is and not dismissed;** the title's other rows are applied. A title with no row left to move is not applied.
- **A main title that needs a folder of its own moves first, through `LooseFilmsService.moveIntoOwnFolder`** (the phase-316 plan and mover, with the film's own images and NFO and no other title's video). If the extras then fail to rename, the title is `partial`: its main title is in its folder, the extras are where they were, and Apply can be pressed again.
- **The routes** are under `/api/extras-arrange`: `GET` (last finding), `POST /scan`, `POST /proposal` and `POST /apply` (a title's key, the title picked when it names none, each row's `becomes`/`kind`/`name`), `POST /dismiss`, `POST /check` and `POST /undo` (a `moved_into_extras` history id).

8. **Nothing outside the library is told** except Jellyfin, qBittorrent and Radarr/Sonarr as above. A library folder
   that another service also shows (a synced or shared folder) catches up through that service's own scan.
   jellystructure runs no other service's command.

## Acceptance

1. **Scan** (`ExtrasScanTest`, `linuxX64Test`). A stand-in Jellyfin returns two special features and one local trailer
   for a film, and series-level plus season-1 extras for a series. After a scan:
   - the rows hold exactly those extras, with kind, runtime, local path and season;
   - a rescan after one is removed drops it;
   - a failed read keeps the stored list.
   - (`ExtrasBackfillTest`, DEB-11755) a title the scan never read gets its extras from a Library run, one already read
     is left alone, a failed read stays unread for the next run, the cap and the library scope hold, and the freshness
     clock does not move.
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
7. **Finding** (`ExtrasFinderTest`, on a fixture tree). It finds, each with its signals:
   - a film folder with `title_t00` (97 min), `title_t01` (80 min) and `title_t02` (11 min);
   - a `Making of.mkv` beside a film;
   - a `Bonus/` folder;
   - an artist folder with two concerts loose and one `Soundcheck.mkv`.

   It finds none of these:
   - a correct `extras/` folder;
   - a `<folder> - 4K.mkv` version;
   - a `-part1`/`-part2` pair;
   - a home-video folder of ten short clips with real names;
   - a dismissed file.

   A dismissed file whose size changes is found again.
8. **Proposal.** For the disc-rip folder, the main title is pre-set to the 97-minute file, and both others are *Extra*
   with an empty required name. *Making of* defaults to *Behind the scenes*. The concert with its soundcheck gets a
   folder of its own. A target that exists, another filesystem and Radarr's own file each refuse the row with their
   reason.
9. **Apply** (`ExtrasApplyTest`, fakes for Jellyfin, qBittorrent and Radarr).
   - Every move is a `rename`, sidecars and trickplay included. Nothing is copied or overwritten.
   - A main title's own-folder move goes through the phase-316 mover's steps.
   - User data reaches the extra's new id.
   - A failure stops that title and leaves it whole.
   - The `moved_into_extras` record lists every path.
   - Undo restores every path.
   - A fresh finding afterwards lists nothing for that title, and FR-1's read lists the moved files as its extras.
