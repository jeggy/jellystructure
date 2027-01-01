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
