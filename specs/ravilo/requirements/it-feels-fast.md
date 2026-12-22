# Ravilo feels fast

Task: DEB-5839

> Owner, on DEB-5687: *"Let's try to find UI/UX improvements we could make to Ravilo. We want to make the app beautiful
> in our edge cases, but remember that QoE and performence is most important. We are also now getting more and more
> users."* He picked this piece, polish group E, on the card "Ravilo polish: what to build" on 2026-11-26.

## Scope

Client-only, in `:ravilo-ui` common code plus two platform `actual`s and Android's start-up profile. **No wire change, no
server change, no schema, no new string.** Old installed apps are untouched because nothing they read changes.

**Clients in:** Android TV, the Android phone, Ravilo Web, desktop (Mac and Linux). They share every screen named here.
**Clients out:** Samsung (`ravilo-screen`, its own screens; its gaps are DEB-5685's) and Chromecast (no title pages, no
Home). FR-6 is Android only.

**Touches:** R350 (amended in its own file, 2026-11-27: FR-1 lifts its "Back from a cast face" non-goal). FR-3 and FR-5
restore R212 (FR-RV-R212-1, a snapshot is per user). FR-6 restores R213's 2026-10-23 amendment (FR-RV-R213-4). FR-2 extends
R139 and R361 (the row you came from), which are unchanged. FR-4 keeps R100 (the backdrop is warmed on open) and R109 (the
hero is item 0).

**Neighbour:** [One look for waiting](one-look-for-waiting-and-for-nothing-here.md) (DEB-5837, polish group C) owns the
skeletons. Its FR-1 makes the shimmer draw without recomposing, which the investigation also listed under "feels fast",
so this spec does not repeat it. Its FR-3 gives the title page a skeleton in the page's shape. FR-4 here fills the top of
that skeleton from the tile and draws no skeleton of its own.

## Why

The investigation (DEB-5687, evidence §4 and §5) read these from the code on 2026-11-26. They were re-checked on
2026-11-27 against `921645877`:

- **Back to a film page lands at the top.** `MovieDetailScreen` keeps its `LazyListState` in the composable
  (`MovieDetailScreen.kt:184`), and only the top of the stack is composed. Coming back rebuilds the page and focuses
  Play (`:208-213`). The series page remembers only a return from the player (R350 FR-2, `SeriesDetailScreen.kt:912`,
  `:571-573`). Back from a cast face or a related title lands on Play there too (R350's non-goal).
- **Home's other rows snap back to their first tile.** Each row's scroll is `rememberLazyListState()` inside the row
  (`ContentRow.kt:196`). Only the row you came from is restored (R139).
- **With several profiles, Home can open on another profile's rows.** The seed is the cold-start profile's snapshot
  (`RaviloApp.kt:546`). Every Home store is handed it (`:2597`), whoever is signed in. The write-through then saves the
  shown feed under the new profile's id (`:2619-2636`), so the wrong rows can outlive the session.
- **A title page opens as a skeleton although the tile held its title and art.** `Dest.MovieDetail` and
  `Dest.SeriesDetail` carry only the id (`RaviloApp.kt:323-324`, `:1090-1091`), and a first load is
  `DetailLoadingShell` (`MovieDetailScreen.kt:136`, `SeriesDetailScreen.kt:157`).
- **Home's saved copy is encoded and written on the main thread** on every Home change
  (`RaviloApp.kt:2619-2636`, `HomeSnapshotCacheAndroid.kt:19-28`, `DesktopStores.kt:34-40`).
- **Android's start-up profile covers only server setup.** `ravilo-android/src/main/baseline-prof.txt` was last
  committed on 2026-09-02 and names no Home, row, tile, detail or player class. `scripts/check-baseline-profile.sh`,
  which R213 FR-RV-R213-4 requires, does not exist. The research report measured 63.9 % janky frames cold against
  0.2 % compiled.

**QoE and performance first.** Nothing here adds work to the playback start path or to TV focus motion. No FR fetches or
prewarms a detail on focus, decodes an image, or adds an animation. FR-5 takes work off the main thread, and FR-6 takes
JIT work out of a cold start.

## Requirements

### FR-1 — Back to a title page lands where you left it
- The film page and the series page each keep a return target in their store, which outlives the page.
- Opening a cast face, a related title or a genre chip records which control it was and the page's scroll (first
  visible item and its offset, the existing `ListScroll`). On the film page, Play, Resume and Start over record it too.
- Coming Back to the page puts it at that scroll and focuses that control (TV), or shows it at that scroll (phone,
  web, desktop pointer). It uses R350's scroll-then-focus sequence (`requestFocusRetrying`), never a bare
  `requestFocus`. R72's reframe does not run for that one focus.
- The target is read once. A later arrival focuses Play, as today. If the page no longer holds that control (the cast
  or related list changed), focus goes to Play at the top.
- The series page's existing targets (Play, Shuffle, an episode card) are unchanged.

### FR-2 — Home's rows keep their place on Back
- `HomeStore` keeps each row's horizontal scroll (first visible item and its offset), keyed by `Row.id`, while the store
  lives.
- Coming back to Home, every row opens at its kept scroll. The row you came from still restores to the tile you opened
  (R139/R361). That rule wins for that row.
- A row whose items changed opens at the kept item's key if the row still holds it, else at its start. It never opens at
  a stale index past its end.
- TV: no focus moves except the R139 restore. This is a scroll position on composition, not an animation.

### FR-3 — Home opens on this profile's own rows
- The Home store is seeded only from the snapshot of the profile that opens Home: `HomeSnapshotCache.load(userId)` for
  that profile's own id. That is the same synchronous read the cold start does today.
- A profile with no fresh snapshot of its own starts at `Loading`, as a first sign-in does (R212).
- The write-through saves a feed only under the profile whose fetch or snapshot it came from. A seed never crosses
  profiles.
- The kept Home store is keyed by the profile's user id, not its display name. Two profiles with the same name do not
  share one store.

### FR-4 — A title page opens on the tile's own title and art
- `Dest.MovieDetail` and `Dest.SeriesDetail` gain an optional `card: MediaCard? = null`. This is a client value, not a
  wire field. `openDetail` passes the tile's card. Other openers (deep links, Surprise me, Search) may pass none.
- On a first load with a card, the page draws the loaded page's own hero at its loaded size. It shows the card's
  backdrop (already warmed by R100), its title as text, and its year. Where the buttons, synopsis and rails will be, it
  shows DEB-5837's detail skeleton blocks.
- It draws no Play or Resume button, no progress, no watched mark and no badge from the card. The detail answer owns
  those (constitution: no derived catalog state). The card is shown verbatim and replaced the moment the detail lands,
  as R212's snapshot is.
- When the detail lands, the hero does not move or resize. Only the blocks below it fill in. A title logo may replace
  the title text in the same box. *(Amended 2026-12-01, DEB-6773: what stays still, and the rows the first frame
  reserves. Amended again 2026-12-01, DEB-6826: the genre row and the next-airing line follow the card. See the
  amendments at the end.)*
- A failed load shows today's error surface. With no card, the page draws the detail skeleton alone, as today.
- On a TV, focus lands on Play once it exists, exactly as today. Nothing in the header is focusable.

### FR-5 — Home's saved copy is written off the main thread
- Android and desktop encode and write the snapshot on a background dispatcher. A newer save replaces a pending one
  (latest wins), and the write-then-rename stays atomic.
- Ravilo Web keeps its synchronous `localStorage` write. It has no second thread.
- The cold-start read stays synchronous (an asynchronous snapshot read is a non-starter: Home would draw a frame without
  it).

### FR-6 — Android's start-up profile covers Home, a row, a title page and the player
This restores R213's 2026-10-23 amendment. It is not a new promise.
- The profile is regenerated on a TV, signed in, through R213's journey. The journey reaches Home, scrolls a row, opens a
  title page and starts a play.
- `scripts/check-baseline-profile.sh` is added. It fails when the committed `baseline-prof.txt` names no class from
  `HomeScreen`, `ContentRow`, `Tile` or a detail screen. It goes green in the commit that lands the regenerated file.
- This needs a device. It waits behind DEB-4608 and is run by a QA seat. The engineer commits the file.
- *(Amended 2026-12-21, DEB-9825: the journey also opens a series page and Search, the guard requires them, and the
  file moves. See the amendment at the end.)*

## Design

No round is needed. FR-4 reuses the loaded page's hero and DEB-5837's skeleton blocks. Every other FR changes where a
page opens, or what work happens off the main thread, and draws nothing new. If the owner wants the FR-4 header to look
different from the loaded hero, that belongs to DEB-5837's skeleton work, not this spec's.

## What this does not do yet

- Collection, browse and Search pages keep their own scroll rules (R295, R361). FR-2 covers Home only.
- Play's wait screen stays black with dots. Artwork on it is a design change (R290).
- No measurement of app start, Home time-to-content or jank. That is the measurement work in DEB-5687's "Ready for more
  viewers".
- Samsung's own detail and Home are not changed.
- Stores of visited pages are still never evicted (evidence §5.12).

## Acceptance

1. Film page: scroll to the cast, open a face, press Back. The page is at the same scroll, with focus on that face (TV)
   or the face on screen (phone). Repeat with a related title and a genre chip. A second arrival lands on Play.
2. Series page: the same three, plus R350's Play, Shuffle and episode-card returns unchanged.
3. Home on a TV: scroll rows 2 and 4 right, open a tile in row 3, press Back. Row 3 has focus on that tile. Rows 2 and 4
   are where they were.
4. Two profiles A and B, A last used. Cold start, pick B. Home never shows A's rows, and B's snapshot file never holds
   A's feed.
5. Open a title from a Home tile on a slow link. The first frame shows its backdrop and title. Nothing in the hero moves
   when the detail lands. No Play button shows until it does. *(Amended 2026-12-01, DEB-6773: see the amendment at the
   end.)*
6. The snapshot write runs off the main thread on Android and desktop. Two quick saves leave the later one on disk.
7. A release Android TV build cold-starts with the regenerated profile, and `check-baseline-profile.sh` is green.

## Build order

One engineer, in this order. Each slice is about 200 changed lines or fewer.

1. **FR-3, the profile's own seed.** `RaviloApp.kt` (seed and write-through at `Dest.Home`, store key),
   `HomeStore.kt` if the seed's owner is carried. Test: `HomeSeedForProfileTest`
   (`JAVA_HOME=~/.jdks/jbr-21.0.11 ./gradlew :ravilo-ui:desktopTest --tests '*HomeSeedForProfileTest*' --console=plain`).
   **Junior-ready.**
2. **FR-5, the write off the main thread.** `HomeSnapshotCacheAndroid.kt`, `DesktopStores.kt`, the save call in
   `RaviloApp.kt`. Test: extend `HomeSnapshotCacheTest` (desktop: later save wins, write not on the caller's thread),
   `./gradlew :ravilo-ui:desktopTest --tests '*HomeSnapshotCache*'`. **Junior-ready.**
3. **FR-1a, the film page's return target.** `MovieDetailScreen.kt`, `DetailStore.kt`, a `DetailReturnTarget` next to
   `SeriesReturnTarget` in `SeriesEpisodes.kt`. Test: `MovieDetailFocusTest` (Robolectric, after `SeriesDetailFocusTest`),
   `./gradlew :ravilo-ui:testDebugUnitTest --tests '*MovieDetailFocusTest*'`. Not junior-ready: TV focus timing.
4. **FR-1b, the series page's cast, related and genre returns.** `SeriesDetailScreen.kt`, `SeriesEpisodes.kt`. Test:
   new walks in `SeriesDetailFocusTest`, same task. Not junior-ready.
5. **FR-2, the rows' kept scroll.** `HomeStore.kt`, `ContentRow.kt` (an initial scroll and a scroll callback),
   `HomeScreen.kt`. Test: `HomeRowScrollKeptTest` (desktop, compose UI test: scroll two rows, leave, return),
   `./gradlew :ravilo-ui:desktopTest --tests '*HomeRowScrollKept*'`. Not junior-ready: it touches the R139/R361 restore.
6. **FR-4a, the card on the destination.** `RaviloApp.kt` (`Dest`, `openDetail`), `DetailStore.kt` (a first-load state
   that carries the card). Test: `DetailOpensWithCardTest` (desktop, store level), `./gradlew :ravilo-ui:desktopTest
   --tests '*DetailOpensWithCard*'`. **Junior-ready.**
7. **FR-4b, the header drawn from the card.** After DEB-5837's detail-skeleton slice lands. `MovieDetailScreen.kt`,
   `SeriesDetailScreen.kt`, `Shimmer.kt` (blocks below the hero). Test: `DetailCardHeaderTest` (desktop, compose UI:
   title and backdrop on frame one, hero bounds equal before and after load, no Play node until loaded), same task
   pattern. Not junior-ready: layout parity on four form factors.
8. **FR-6, the regenerated profile and its guard.** `ravilo-android/src/main/baseline-prof.txt`, new
   `scripts/check-baseline-profile.sh`, `:ravilo-android-benchmark` journey if it stops short. Proof: the QA seat's
   generation run on a TV, then `scripts/check-baseline-profile.sh`. Needs a device; waits behind DEB-4608.

## Amendment 2026-12-01 (DEB-6773) — FR-4: the first frame reserves the loaded text rows, and what "does not move" means

QA on DEB-6044 (lab TV, 2026-12-01) measured the title and year rising by about 160 to 200 px when the detail landed.
The backdrop stayed put. The loaded hero's text column is bottom-aligned: title, meta, genres, audio and subtitle line,
synopsis, then the actions. The first frame (`DetailLoadingShell`) drew only the title, the year and two action blocks.
It drew no blocks where the genres and synopsis go, although FR-4's second bullet asks for them. Most of the jump is
therefore that gap, and closing it is a restore. This amendment adds a precise promise. The loaded text block's height
depends on the title, so "nothing in the hero moves" cannot hold for every title without changing the loaded layout.
That layout change was rejected: it would re-flow every title page on every client for a settle that happens once.

FR-4's fourth bullet now reads:

- The backdrop and the hero's box never move or resize when the detail lands.
- Between the title and the action blocks, the first frame draws the loaded page's text rows as skeleton blocks. Each
  block has its loaded height and gap, and the set depends on the page being opened (its `Dest` says which):
  - **Film page:** the meta line at the height it has with a rating chip, with the card's year in it. Then a genre chip
    row, the audio and subtitle line, and three synopsis lines (R135's collapsed three on this page) with the 3 dp and 11 sp "more" line under them that the loaded page draws when the text is cut.
  - **Series page:** the same meta line, a genre chip row, the audio and subtitle line, and the watched-count line. Then
    two synopsis lines (this page's collapsed two) with the same "more" line under them and the resume kicker's reserved line.
- If the loaded text block has that shape, the title and year do not move when the detail lands. If it differs, the
  title and year move once, by the difference only. The difference can come from missing genres, missing languages, a
  synopsis shorter than its collapsed lines or none, a meta line that wraps on a phone, or a title logo taller than the
  text. Because the column is bottom-aligned, a shorter block moves them down.
- The two action blocks are 44 dp tall, the height of the loaded buttons (they were 60 dp, 16 dp too tall). Each text block takes
  its height from the loaded row's own component, composed invisibly with placeholder content, so a font or chip change in
  the loaded row moves the block with it.
- The loaded page's layout is unchanged. Nothing anchors the title, and nothing in the loaded page re-flows.
- A title logo still replaces the title text in its box (R130). Nothing else in FR-4 changes: no Play, progress,
  watched mark or badge from the card.

Acceptance 5 now reads: open a film from a Home tile on a slow link. Its loaded page has genres, languages and a
synopsis of at least three lines. The first frame shows the film's backdrop, title and year, with skeleton blocks where
the genres, languages and synopsis go. When the detail lands, the backdrop, title and year stay within 2 px of where
they were. No Play button shows until the detail lands. Repeat with a series. A title with no synopsis may settle down
by the missing rows' height.

Build: `Shimmer.kt` (`DetailLoadingShell` takes which page it stands in for), plus its two callers in
`MovieDetailScreen.kt` and `SeriesDetailScreen.kt`. The proof is in `DetailCardHeaderTest`. For a film and for a series
whose detail has the full shape, it compares the title's and the year's `boundsInRoot` on the card's first frame with
the loaded page's, and they must agree within 2 px. Run it with `JAVA_HOME=~/.jdks/jbr-21.0.11 ./gradlew
:ravilo-ui:desktopTest --tests '*DetailCardHeader*' --console=plain`. The on-device re-check is DEB-6044's test, run
again.

## Amendment 2026-12-01 (DEB-6826) — FR-4: the genre row and the next-airing line follow the card

QA on DEB-6776 (lab TV, lab phone, Ravilo Web at 1600×900) ran the first amendment's build. The TV held for a film and
for a series. Three shapes the first amendment did not choose moved:

- **A series with R149's *Next episode* line** rose by that line, 45 px on the TV. QA read it as the resume kicker. The
  kicker's line is already reserved. The next-airing line under it (`detail.nextAiring`, a 6 dp gap and a 13 sp line)
  is not.
- **A title with no genres** settled down by about 120 px on the TV, 59 on the phone and 83 on web. Such titles are common
  in this library.
- **On web, a synopsis that fits in fewer than its collapsed lines**, with no "more", settled down 17 to 23 px. At
  1600 px the column is wide enough that this is frequent.

Two other web and phone results are not shape choices. The −31 px web film had a title logo, which the first amendment
already allows. The phone's −3 to −5 px on every full-shape title breaks the first amendment's promise. Fixing it is a
restore and needs no text here.

The tile's card already tells the first frame the first two shapes, with no wire change:

- `MediaCard.upcomingEpisode` is set by the same server condition (`hasUpcomingEpisode`) that sets the series detail's
  `nextAiring`, on every card the server builds (Home, Browse, a detail's related row).
- `MediaCard.genre` is the first entry of the same genre list the detail's genre row draws. It is null exactly when the
  loaded page has no genre row.

FR-4's row set now depends on the card as well as the page:

- **The genre chip row** and its 10 dp gap are reserved only when the card has a genre. With no genre, the first frame
  draws no genre block, as the loaded page draws no row.
- **On the series page**, when the card has an upcoming episode, the first frame reserves the next-airing line under the
  resume kicker's line. That is its 6 dp gap and one line of the loaded row, sized from the loaded row composed invisibly
  like every other block. It shows no text from the card, because the episode code and date are the detail's to draw.
- **The action blocks** take the loaded action row's height on that client from the loaded button, composed invisibly
  the way the text blocks are. The first amendment's 44 dp is that height at font scale 1 on a TV, not a constant.
- **The synopsis is unchanged.** On every client and window width, the first frame still reserves the page's collapsed
  lines and the "more" line. That is the tallest the collapsed synopsis can be, so a shorter synopsis only ever moves
  the title and year down, once. A per-client or per-width count would turn that into an upward settle for every long
  synopsis. The card carries no synopsis length, and adding one would be a wire change and a heavier Home feed for one
  settle.
- A stale card can still differ from its detail, for example a Home snapshot from before an episode aired or a genre was
  added. Then the title and year settle once by that row's height, as the first amendment allows. The other allowed
  differences are unchanged, with one addition: a newest-first series draws no watched-count line and draws its pills.

Acceptance 5 adds: repeat it on the phone and on Ravilo Web, and on each client with a series that has a *Next episode*
line and with a title that has no genres. The backdrop, title and year stay within 2 px.

Build: `Shimmer.kt` (`DetailLoadingShell` reads `card.genre` and `card.upcomingEpisode`; its action blocks are sized from
the loaded button). The proof is `DetailCardHeaderTest`. Its film and series full-shape cases run at three sizes: TV
1280×720 dp; phone 412×915 dp with `LocalCompact` and `LocalHandset` true; web 1600×900 with the desktop layout family.
It adds a series whose card and detail both carry an upcoming episode, and a film whose card has no genre and whose
detail has no genres. All must hold within 2 px. Same Gradle task as above. The on-device re-check is DEB-6776's plan,
run again.

## Amendment 2026-12-21 (DEB-9825) — FR-6: the profile covers the series page and Search, and there is one profile file

The TV audit on DEB-9818 (rows P3 and P4) read the committed profile. It names `MovieDetailScreen` on 108 lines and
`SeriesDetailScreen`, `EpisodeCard`, `SeasonPicker` and `SearchScreen` on none. The journey opened the first title page
a Home row gave it, which on the capture run was a film, and the guard accepted a film **or** a series. So the first
open of a series page and of Search after an install still ran interpreted, which is what FR-6 was written to end.

FR-6 now reads:

- **The journey.** After Home, the rows and the first title page (unchanged), it opens one page of each kind from its
  own tab: a film from Movies and a series from Series. On the series page it goes to the season pills, changes season
  where the series has more than one, and runs focus along the episode rail. It plays a title of each kind. Then it
  opens Search from the top bar, makes the field editable, types one letter and runs focus along the results.
  - The run fails, and writes no profile, if either page, the episode rail, a play or the typed query is missing.
  - A season change needs a series with more than one season among the Series tab's first four tiles. Where the library
    has none, the run passes without it and says so in its log. The library is not ours to assert.
  - The query is one letter. Nothing that names a title is committed.
- **The bar's tags.** The top bar's tabs and its Search circle carry test tags (`app-bar-tab-<n>`, `app-bar-search`) on
  the node that takes focus, so the journey steers the bar by what reports focus and not by counting presses. A viewer
  sees no change.
- **The guard.** `scripts/check-baseline-profile.sh` fails unless the profile names a class from **each** of
  `HomeScreen`, `ContentRow`, `Tile`, `MovieDetailScreen`, `SeriesDetailScreen`, `EpisodeCard`, `SeasonPicker`,
  `SearchScreen` and `PlayerScreen`. As in the original FR-6, the stricter list goes green in the commit that lands the
  regenerated file; until then the guard keeps the original list.
- **One file, where the generator writes it.** The committed profile is
  `ravilo-android/src/main/generated/baselineProfiles/baseline-prof.txt` (the plugin's `mergeIntoMain` output), not
  `ravilo-android/src/main/baseline-prof.txt`. A regeneration then lands on the guarded file and `git diff` shows it;
  nobody copies a file by hand. This replaces the path in R213's FR-RV-R213-4 and in build order 8 above.
  - The guard also fails on a profile anywhere else under `ravilo-android/src`. The plugin's old output folder
    (`src/release/generated/`) was git-ignored, and a file left there from 2026-09-02 was merged into every release
    build made from that checkout: 65,446 merged rules against 50,770 from a clean checkout. It was never committed, so
    it was never in a CI or a shipped build. The folder is no longer ignored.
- **A start-up profile.** A second, short run launches to a drawn Home and stops. Its rules are the start-up profile
  (`startup-prof.txt`, beside the baseline profile), which R8 uses to lay the release DEX out with the classes a cold
  start loads first. It is committed only if the release build and `scripts/check-player-dex.sh` pass with it; if they
  do not, the file is left out and the baseline profile lands alone.

**What this does not promise.** No frame number. Acceptance 7 stands as written; the measurement on DEB-9825's QA row
(deadline misses on the first series open after a fresh install, compiled `speed-profile`, old profile against new) is
the evidence for this amendment and is reported on that row, not here.

**Acceptance** adds: `scripts/check-baseline-profile.sh` is green with the stricter list on the regenerated file, and
`AppBarTagsTest` holds the bar's tags on the focused node.

**Build:** `BaselineProfileGenerator.kt` (the journey, and the `startup` test), `AppBar.kt` (the tags),
`ravilo-android/build.gradle.kts` (`mergeIntoMain`), `scripts/check-baseline-profile.sh`, `.gitignore`,
`ravilo-android-benchmark/README.md`. The generation run needs an `Emulated TV` (API 33 or later) and is a QA seat's, as
before; the engineer commits the two files it attaches.

## Amendment 2026-12-22 (DEB-10091) — FR-6: a generation run with no series of two seasons fails, and says so

The first generation run under the DEB-9825 journey (DEB-9906, `lab-tv-2`, demo backend) passed both tests and wrote a
profile with no `SeasonPicker` line: the lab library holds one series, of one season, so the page drew no season pill
row and the walk never composed the picker. The amendment above let a run without a season change pass and log it; the
guard it also adds then refuses the file, 39 minutes after the cause was known.

- **The run fails at the Series tab**, names the library, and writes no profile, if none of the first four series draws a
  second season pill. This replaces the DEB-9825 bullet "Where the library has none, the run passes without it and says
  so in its log". A series with no episode is still passed over; none of them having an episode is still its own
  failure.
- **The library is still not ours to assert** in the sense that nothing is seeded or committed: the run is pointed at a
  backend that has a series of two or more seasons, which is a choice of server at generation time.

**Build:** `BaselineProfileGenerator.kt` (`openSeries`), `ravilo-android-benchmark/README.md`. The Kotlin is not unit
testable: the generator is an instrumentation test that needs a TV; its proof is a run, which is the retest on DEB-9906.

## Amendment 2026-12-22 (DEB-9825) — FR-6: the guard lands with `SeasonPicker` as a warning

The first regenerated profile (DEB-9906, `lab-tv-2`, demo backend, `6f1aee2c5`) names `MovieDetailScreen` on 149 lines,
`SeriesDetailScreen` on 211, `EpisodeCard` on 25 and `SearchScreen` on 178, against 108, 0, 0 and 0 before. It names
`SeasonPicker` on none, because the lab library holds one series of one season (DEB-10091). Refusing the file would
leave the committed profile at the old one, which names the series page and Search on nothing, to wait for a library
nobody here seeds.

- **The guard** fails unless the profile names a class from each of `HomeScreen`, `ContentRow`, `Tile`,
  `MovieDetailScreen`, `SeriesDetailScreen`, `EpisodeCard`, `SearchScreen` and `PlayerScreen`. `SeasonPicker` is
  **reported, not required**: the script says `warn` when the profile does not name it. This narrows the 2026-12-21
  amendment's list by one class. It goes back to required in the commit that lands a profile generated against a
  library with a series of two seasons, which DEB-10091's generator change already insists on.
- **The start-up profile** (`startup-prof.txt`, 34,360 rules) is committed with the baseline profile, since the release
  build and `scripts/check-player-dex.sh` pass with it.
- **Measurement.** DEB-9906's Part B, three samples each on the emulator, `speed-profile` both sides: the first series
  open missed 48 of 67 frames on the old profile (median) and 46 of 66 on the new; Search 79 of 130 and 89 of 136. The
  builds are inside each other's spread. The emulator is not a frame-timing instrument and the new profile has no
  `SeasonPicker`, so this is reported as data and not as a gain. The Stue TV is the device that can say.
