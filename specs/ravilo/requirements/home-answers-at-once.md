# Home answers at once

Task: DEB-11796

> Owner, on DEB-11796 (2027-01-01 01:49Z), with a screenshot of the Mac app's Home as grey skeleton tiles: *"This loaded
> very slow. I don't like it this slow.."*

## Scope

Backend (`HomeFeedService`) and the Compose clients' Home snapshot (`:ravilo-ui`). **No wire change, no schema, no new
string, no design.** `home_changed` is R248's existing push, and every installed client already reloads Home quietly
when it arrives. An old app that never reads it still gets an answer at once, just one build behind.

**Clients in:** FR-1 to FR-3 are server-side and reach every client, Samsung and Chromecast included. FR-4 reaches
every client that saves a Home: Android TV, the Android phone, Ravilo Web, desktop (Mac and Linux), and Samsung
(`ScreenHomeSnapshot`, DEB-5697), which shares the size and age rules through `HomeSnapshotRules.kt` and skips an
oversize save the same silent way (`ScreenHomeSnapshot.kt:33`). Chromecast has no Home.

**Amends, each in its own file, dated 2027-01-01:**
- [Home looks new every day](home-looks-new-every-day.md): the DEB-10433 cold-viewer wait goes from 12 s to 3 s (FR-3).
- [R212](phase-R212-client-home-feed-cache.md): a too-big snapshot is saved trimmed, not skipped (FR-4).

**Restores, no amendment:** FR-164-4's `-threads 2` on the segment heuristic ffmpeg. Today it sits after `-i`, so the
HEVC decoder ignores it (see *Build order*, slice 5).

## Why

Measured from prod's own log and `docker stats`, 2026-12-29 to 2027-01-01 (DEB-11796, DEB-11799, Claude Top's table on
DEB-11796):

- **The screenshot:** the Mac's `GET /api/tv/home` took **11.1 s** at 01:49:21Z and 10.5 s on the retry. The desktop
  client gives up after 10 s (`RaviloRootActuals.kt:64-68`) and retries up to three times with no saved Home to show
  (`HomeStore.kt:38-43`), so the viewer sees one skeleton for up to ~33 s.
- **Host overload made it worse, but it wasn't the cause.** A leaking `flaresolverr` pushed host load to 217 on 32 cores.
  DEB-11799 fixed and capped it, and load fell to ~30. Home answers that miss the server cache were still **6.9–9.4 s**
  afterwards, and **~5.4 s** typical all week before the leak. A cache hit answers in under 1 s.
- **Why a miss is common.** `getHomeFeed` (`HomeFeedService.kt:228-258`) builds synchronously whenever its cached feed
  is stale. That happens after 5 minutes (`FEED_TTL_MS`), and on any library version, collection, Continue Watching
  stamp, recommendations version or day change. With scans and analysis running, that is most first opens.
  `getChannelFeed` (`:418`) has the same shape: a collection page took 5.2–5.4 s in the same log.
- **Nobody can say where the ~5 s goes.** `buildHomeFeed` makes no Jellyfin call: it reads the in-memory library and two
  SQLite reads. The admin's dashboard build logs its stage timings (`DashboardRoutes.kt:137`, `built in … ms: …`), but
  Home logs only the total, through the slow-request line.
- **The cold-viewer wait outlasts the client.** DEB-10433 makes a viewer's first Home after a restart wait up to 12 s
  (`COLD_WARM_WAIT_MS`). The client has already given up and retried at 10 s.
- **The Mac's saved Home wasn't used.** R212 should have opened the Mac on its last Home at once. It drew skeletons, so
  `HomeSnapshotCache.load` returned nothing. Every path to that is silent on desktop (`DesktopStores.kt:31-58`):
  - A snapshot over 2 MB is skipped without a log, though R212's *Storage guardrails* promise one.
  - Skipping leaves the *older* file in place, so after 7 days it is treated as absent (FR-RV-R212-4) on every cold
    start.
  - A decode failure returns `null` as well.

  R212 estimated "well under 500 KB". Since then the feed has gained R314's focus facts, DEB-9691's rotating heroes and
  DEB-11097's timeline. Which path it was on the owner's Mac is still unknown; FR-4's log will say.

**QoE first.** Nothing here adds work to a playback start or to TV focus motion. FR-1 moves a build off the request
path, and it never runs more than one rebuild per viewer at a time.

## Requirements

### FR-1 — A stale Home is answered at once and rebuilt behind the answer
- When a viewer's cached feed exists but is stale **only** for one of these reasons, `GET /tv/home` answers with that
  cached feed at once:
  - its age (`FEED_TTL_MS`);
  - the library version (`feedVersion`);
  - the collections version;
  - the Continue Watching or recommendations stamp;
  - the day (`HomeDay`);
  - the play-state map having appeared since it was built.

  The server then starts a rebuild for that viewer in the background. The answer still gets today's play-state
  overlay, genre labels and focus-fact trim, which run after the cache as they do now (`:256-257`).
- At most one rebuild runs per viewer. Reads that arrive meanwhile get the same cached feed and start nothing.
- When the rebuild lands in the cache, the server sends that viewer `home_changed` (R248, `notifyHomeChanged`). If the
  rebuilt feed equals the one that was served, it sends nothing.
- A failed rebuild leaves the cached feed standing and sends nothing. The next read starts a new rebuild, at most once
  every 30 s per viewer.
- **These still build before answering, as today:**
  - A viewer with no cached feed (first read since a restart, or after an explicit drop).
  - A change to the viewer's access (`allowedHash`) or to the config (`cfgHash`). Access is a safety property, not a
    freshness one (`:1102`), so a feed built under other access is never served.
  - Every path that drops the viewer's feed on purpose today: a stop (`invalidatePlaystate`, R248 FR-R248-2), `PUT
    /tv/played`, `POST /tv/mark`, a hidden title. Those drops are what make "a re-pull sees the post-stop answer" true,
    and this FR keeps them.
- A collection's page (`GET /tv/channel/{id}`, `channelContent`) follows the same rule, one rebuild per viewer and
  collection, with the same `home_changed` when it lands.

### FR-2 — A Home build says where its time went
- Every Home build and collection-page build over **1 s** logs one line at `info`, in the dashboard build's shape:
  `home built in <ms> ms: <stage> <ms> ms, … — <rows> rows, <cards> cards, <bytes> bytes`. Collection pages use
  `channel built in …`.
- It has one stage per step `buildHomeFeed` takes, including `liveItems`, the config and recommendations reads, each row
  kind's build, the heroes pick, and `applyPlaystate`. `bytes` is the encoded answer's length.
- The line names no title and no user. Stage names are code names, so the log stays publishable in a finding.
- A build under 1 s logs nothing. The stages are timed with the same monotonic clock the slow-request line uses.

### FR-3 — A cold viewer waits at most 3 s
- DEB-10433's wait (`COLD_WARM_WAIT_MS`) becomes **3 s**. The refreshes it starts keep running past the wait, as today.
- When a warm-up that outlasted the wait lands, the server sends that viewer `home_changed`, so the Home built without
  the maps is replaced at once, not after the next `FEED_TTL_MS`.
- The 30 s "don't wait again" window is unchanged.

### FR-4 — The saved Home is never silently missing
- **A too-big Home is saved trimmed.** When the encoded snapshot exceeds `SNAPSHOT_MAX_BYTES`, the save trims it and
  saves the result:
  1. Keep the heroes and the rows, in order, each cut to its first **20** cards.
  2. If it is still over, drop rows from the end until it fits.

  It never leaves an older snapshot in place. The trimmed copy is only the first frame: the quiet refresh replaces it
  with the whole feed, as R212 replaces any snapshot.
- **Every refusal is logged**, once per cold start on `load` and once per save. The reason is one of `absent`,
  `stale <age>`, `undecodable`, `trimmed <from>→<to> bytes` or `oversize even trimmed`, plus the encoded size. This
  restores R212's "logs", which no actual does. The log names no title.
- The trim is one pure function in `shared` (`HomeSnapshotRules.kt`), so every client trims the same way. Android,
  desktop and Samsung call it in their save. Ravilo Web calls it before its `localStorage` write, since a write over the
  browser's quota fails today and is swallowed.

## Design

No round. Nothing new is drawn: FR-1 and FR-3 change when an answer arrives, and FR-4 changes what is saved.

## What this does not do

- It doesn't make the build itself fast. FR-2 measures it. If the build still takes seconds once FR-1 has taken it off
  the request path, that is a follow-up with FR-2's numbers, not a guess now.
- No change to the 10 s client timeout or its retries. With FR-1, a stale viewer never waits on a build.
- No server-side pre-building of every viewer's Home ahead of a read. That costs CPU for viewers who don't open the app,
  and FR-1 gets the same first frame for free.
- Samsung's own Home screen is unchanged; only its snapshot save gains FR-4's trim and log.

## Acceptance

1. **Stale answer, then a push.** On a backend with a viewer's cached feed older than `FEED_TTL_MS`, `GET /tv/home`
   answers in under **300 ms** with that feed. Within the rebuild's time one `home_changed` arrives, and the next read
   returns the rebuilt feed, also in under 300 ms.
2. **Access is never stale.** Change the viewer's allowed libraries or tags. The next read builds before answering, and
   nothing from the old access is in it.
3. **A stop is still exact.** Stop a play, then reload Home on the `home_changed`. The Continue row has the new position,
   as R248 promises.
4. **One rebuild per viewer.** Ten reads inside one rebuild start one rebuild, and produce one push.
5. **Cold viewer.** First read after a restart with Jellyfin slow: the answer comes in at most ~3 s. When the maps land,
   a `home_changed` follows and the next read has the Continue row.
6. **The build log.** Any build over 1 s writes one `home built in` line whose stages add up to within 10 % of the total.
7. **Saved Home.** On desktop, a feed that encodes to over 2 MB leaves a snapshot under 2 MB with every row's first 20
   cards. A cold start opens on it with no skeleton, and the log says `trimmed`.
8. **Prod, after deploy.** Over 24 h, no more than 1 in 100 `GET /api/tv/home` answers is over 1 s, against hundreds a
   day today.

## Build order

One engineer, in this order. The slices are independent enough to land separately. Each is about 200 changed lines or
fewer.

1. **FR-2, the build log.** `HomeFeedService.kt` (`buildHomeFeed`, `channelContent`), a small stage timer beside the
   dashboard's. Test: `HomeBuildTimingTest` (the line appears over a forced 1 s stage, not under it, and carries no
   title). `JAVA_HOME=~/.jdks/jbr-21.0.11 ./gradlew linuxX64Test --tests '*HomeBuildTiming*' --console=plain`. First,
   because it tells whether FR-1 is enough.
2. **FR-1, answer stale, rebuild behind.** `HomeFeedService.kt` (`getHomeFeed`, `getChannelFeed`, a per-viewer rebuild
   map like `warming`), `TvEventBus.notifyHomeChanged`. Test: `HomeFeedStaleWhileRebuildTest` (stale reasons answer at
   once, access and config don't, one rebuild for ten reads, one push, equal feed sends none, explicit drops still build
   first). Same task with `--tests '*HomeFeedStaleWhileRebuild*'`. Not junior-ready: concurrency and R248's stop
   contract.
3. **FR-3, the 3 s wait and its push.** `HomeFeedService.kt` (`COLD_WARM_WAIT_MS`, `warmColdViewer`). Test: extend
   `HomeFeedColdViewerTest`. **Junior-ready.**
4. **FR-4, the trimmed snapshot and its log.** A pure `trimToFit` in `shared/.../tv/HomeSnapshotRules.kt`, called from
   `DesktopStores.kt`, `HomeSnapshotCacheAndroid.kt`, `HomeSnapshotCacheWasm.kt` and
   `ravilo-screen/.../ScreenHomeSnapshot.kt`. Test: a new `HomeSnapshotTrimTest` in `shared` (over-cap feed cut to
   20 cards a row, then rows from the end, never skipped), `./gradlew :shared:desktopTest --tests '*HomeSnapshotTrim*'`,
   and extend `HomeSnapshotCacheTest` for the desktop save, `./gradlew :ravilo-ui:desktopTest --tests
   '*HomeSnapshotCache*'`. **Junior-ready.**
5. **Restore FR-164-4, the decoder's thread cap.** `FfmpegRunner.kt:502-503` (`detectCreditsStart`, the only
   `-threads 2` in the backend): `-threads 2` moves before `-i`, and `-filter_threads 1` is added, so the decoder and the
   filter graph are both bounded. The command string is factored into a pure function so it can be tested. Test: a new
   `CreditsHeuristicCommandTest` (the thread options precede `-i`), `linuxX64Test --tests '*CreditsHeuristicCommand*'`.
   No FR here; the commit cites FR-164-4. **Junior-ready.**

## Amendment 2027-01-02 (DEB-11796) — a viewer's own action rebuilds behind the answer too, and the build gets a budget

**Measured on prod over the first 24 h with FR-1 and FR-2** (2027-01-01 09:59Z to 01-02 10:05Z, three containers,
`v1.89-44` → `v1.89-68` → `v1.90-0`). Acceptance 8 failed:
- **363 Home answers took over 1 s:** 173 at 3–6 s, 152 at 6–9 s and 38 at 9 s or more.
- **The log showed 431 builds over 1 s.** 363 of them ran while a viewer waited. Builds took a median of **5.9 s** (max
  24 s), and custom rows took **4.9 s** (max 21.8 s). The collection rail took ~1 s inside Home and a median of 2.4 s on
  a collection page.
- **Why FR-1 didn't catch them:**
  - **278 of the 363 (77 %) started within 30 s of a stop (136) or a mark/played (142).** Those are the explicit drops
    FR-1 left building first. The push after a drop makes every device of that viewer reload at once: 180 of the slow
    answers started in the same second as another, each running its own 5 s build, which slowed the others down.
  - Most of the other 82 are first reads after a restart (three in the window). There is nothing cached then.

FR-1's exception for explicit drops is narrowed (FR-5). Builds on the request path are shared (FR-6). The build gets a
budget (FR-7).

### FR-5 — A stop, a mark or a hide rebuilds behind the answer

This amends FR-1's third bullet list. Access and config changes still build first.
- A stop (`invalidatePlaystate`), `PUT /tv/played`, `POST /tv/mark` and a hide no longer remove the viewer's feed,
  rail or collection pages. As today, they first patch the play-state map and rebuild the Continue Watching list. Then
  they start FR-1's background rebuild for that viewer's Home, rail and every collection page the viewer has cached.
- Until the rebuild lands, reads get the feed they had, with today's play-state overlay (`applyPlaystate`). So a title
  just marked or stopped already shows its new progress or watched mark on its card. Only its place in the rows (it
  joins or leaves Continue Watching, or a `played` row) waits for the rebuild.
- `home_changed` is sent **once the rebuilt feed is in the cache**, not after the drop. R248 FR-R248-2's "sent after the
  invalidation and refresh complete" still holds, and the re-pull it causes is answered from the cache at once with the
  post-stop feed.
- A rebuild started before the action is superseded: it does not store over the newer one (DEB-11828's drop
  generation, now a rebuild generation).
- `PUT /tv/played` and `POST /tv/mark` still respond only after the map is patched. They no longer wait for, or drop,
  the feed. A client that reloads Home on their response gets the previous rows with the new marks, then the push. See
  the amendment of the same date in [Home looks new every day](home-looks-new-every-day.md).
- If the rebuild fails, the old feed stays and `home_changed` is still sent (R248 FR-R248-5: the client shows whatever
  the server honestly has).

### FR-6 — One build per viewer, on the request path too

- Reads that need a build before answering share one build per viewer's Home, and one per collection page, with FR-1's
  background rebuild. This covers a viewer with nothing cached, and an access or config change. A second read arriving
  mid-build waits for the same build, and no parallel build starts.
- FR-2's line is written once per build, not once per read.

### FR-7 — A build costs under half a second

- **Budget.** On prod, a viewer's Home build and a collection-page build take **under 500 ms at p95**, and under 1 s
  at p99, measured from FR-2's lines over 24 h. Today the median is 5.9 s.
- **Find the cost first.** FR-2's line gains one stage per row that took over 100 ms: `row <row id> <ms> ms`, plus
  `split <n>` for a split template and `pool <n>` for a pool pick. The row id is the config's id, never its title. The
  collection rail gets the same, per collection. The first prod numbers from this decide where the work goes, and are
  posted on DEB-11796 before the optimisation is chosen.
- **Fix what the numbers show, without changing any row.** Every row keeps its titles and order, and every pool keeps
  its picks (`RowRotation.poolPick`, same seed, same day). The tests that fix those stay green unchanged. What is read
  once per item and never changes during a build is read once per build. Examples, still to be confirmed by the
  numbers:
  - `configStore.current.metadata.ageRatingCascade` inside the per-item filter (`buildFilterRows`);
  - a query's resolution or a franchise count that is computed again for every row.

  A result that depends only on the library version and the config may be cached across builds and viewers. It must be
  keyed by both, and never holds anything per viewer.
- **No row, pool or condition is removed or capped to meet the budget.** If the budget can't be met without changing
  what a viewer sees, that goes to the owner as a question, with the numbers.

### Acceptance, added

9. **A stop answers at once.** Stop a play. The next `GET /tv/home` answers in under 300 ms with the pre-stop rows and
   the new progress on the card. One `home_changed` follows, and the re-pull returns the post-stop Continue row in under
   300 ms.
10. **Fan-out.** Three devices of one viewer reload on the same push. One build runs, and all three answer from the
    cache.
11. **Budget.** After deploy, over 24 h of FR-2 lines on prod: p95 under 500 ms and p99 under 1 s, for Home and for
    collection pages. Acceptance 8 (no more than 1 Home in 100 over 1 s) is read over the same 24 h.
12. **Rows unchanged.** For a fixed library, config, viewer and day, the served rows and their order are identical
    before and after FR-7's changes. This is a test on the built feed, not on its parts.

### Build order, added

6. **FR-5 and FR-6, rebuild behind an action and share the build.** `HomeFeedService.kt` (`invalidatePlaystate`,
   `dropFeedCaches` → a rebuild, `getHomeFeed`/`getChannelFeed` single-flight), the mark and played routes in
   `TvRoutes.kt`. Test: extend `HomeFeedStaleWhileRebuildTest` (Acceptance 9 and 10) and
   `HomeFeedServiceStopKeepsContinueRowTest`. `JAVA_HOME=~/.jdks/jbr-21.0.11 ./gradlew linuxX64Test --tests
   '*HomeFeedStaleWhileRebuild*' --tests '*StopKeepsContinueRow*' --console=plain`. Not junior-ready: R248's stop
   contract.
7. **FR-7a, per-row stages in the build line.** `HomeBuildTimer`, `buildFilterRows`/`splitRows`/the pool pick,
   `buildChannels`. Test: extend `HomeBuildTimingTest` (a row over 100 ms is named by id, and no title appears). Same
   task with `--tests '*HomeBuildTiming*'`. **Junior-ready.** Deployed before 7b, so 7b works from prod numbers.
8. **FR-7b, the optimisation the numbers point at.** Written up on DEB-11796 from 7a's prod lines first. Test:
   `HomeFeedRowsUnchangedTest` (Acceptance 12, a golden feed for a fixed fixture) plus a build-time assertion on the
   fixture. Not junior-ready.

