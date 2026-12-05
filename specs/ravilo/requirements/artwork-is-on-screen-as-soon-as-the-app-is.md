# Artwork is on the screen as soon as the app is

Task: DEB-4390

## Goal

The owner, 2026-11-12: *"Very often (atleast on stue tv) when opening ravilo it works fine, but all
artwork is missing and takes long before it's showing anywhere. I'm able to open a collection and click
play on something before even something renders any posters. The streaming works perfectly fine …
Both backend should be fast in responding and the ravilo tv app should already have some of this
cached (if its not taking up too much space)."*

When the TV app opens, the artwork the viewer saw last time is drawn with the first frame. Artwork it
has never seen arrives in about a second. An image that fails to load is tried again rather than left
as an empty tile until the viewer leaves the screen.

## What was measured (2026-11-12)

- **The backend is not the slow part.** About three minutes after a prod restart (index cold), twelve
  random posters from `/api/tv/image/{id}/poster` each took 21–31 ms to the first byte. Forty
  `backdrop?w=640` requests, 20 at a time and including resizes that ran live through ffmpeg, finished
  with a p50 of 0.49 s and a max of 0.88 s. The backend logged no `RaviloArtwork: gate busy` line.
  `RaviloArtworkService`'s own cache holds 19 072 files (1.2 GB of a 2 GB cap).
- **The client's image path has three gaps** that can each turn a short network hiccup at launch into
  a screen of empty tiles. The usual case is a TV waking from standby before its Wi-Fi is back, which
  R210's timeout comment already names.
  1. `RemoteImage` (`ravilo-ui/.../seams/ImageLoader.kt`) builds its request once per URL
     (`remember(resolved)`) and uses the placeholder for `error` as well. A load that fails shows as
     "still loading" and is **never retried** until the tile leaves the composition. Every tile on
     Home, and on a collection grid opened during the same dead window, stays empty. Meanwhile
     HomeStore retries its REST calls and R212 draws the cached feed, so the rest of the app looks
     fine. Media3 opens its own connections, so playback works too. That is the owner's report.
  2. Images and REST share one bare `OkHttpClient()` (`RaviloAppContext.okHttp`, R316). Its default
     dispatcher allows 5 requests per host at once, and image calls have no call timeout. Socket
     reads time out after 10 s. A launch that starts the visible tiles, 4-tile row prefetches, two
     hero slides and their logos, and the Home REST calls behind those 5 slots queues every new
     image behind the slowest request. A socket left dead by standby holds its slot for the whole
     10 s.
  3. After a long standby, the first requests reuse pooled connections that the network has
     already dropped.
- **The disk cache already exists**: 150 MB in `cacheDir/ravilo_image_cache` (R63). At ~45 KB per
  320 px poster it holds several thousand. When posters are missing it is because the request never
  reached it or failed, not because it is too small. `cacheDir` is space the OS may reclaim when
  storage runs low. That keeps Ravilo from ever filling a TV, which is what the owner's "if it's not
  taking up too much space" asks for, so it stays where it is.

Not proven on the device (this seat has no device reach): which of 1–3 fires on the Stue TV, and
whether Android has trimmed that TV's cache. FR-6 measures both before and after.

## Requirements

### FR-1 — A failed artwork load is tried again

When a `RemoteImage` load fails while its tile is on screen, it is retried after 1, 2, 4, 8, 16 and
then every 30 s for as long as the tile stays composed. It is also retried at once when the device's
network becomes available and when the app returns to the foreground. A retry that succeeds
crossfades in exactly like a first load. The tile looks the same while it waits: no broken-image icon
or error text, because a viewer never needs to know. A load cancelled because the tile left the
screen is not a failure and is not retried. This applies to every client that uses `RemoteImage`,
not only Android TV.

- *Amendment 2026-11-27 (DEB-5687, DEB-5837).* "The tile looks the same while it waits" now means: the
  same as a tile that has no artwork at all. A poster, landscape tile or channel card whose load has
  failed draws the title fallback of
  [`one-look-for-waiting-and-for-nothing-here.md`](one-look-for-waiting-and-for-nothing-here.md) FR-6
  while it waits for the retry, never the bare placeholder colour. Still no broken-image icon and no
  error text. The retry schedule above is unchanged, and a retry that succeeds crossfades over the
  fallback.
- *Amendment 2026-12-01 (DEB-6761).* Waking from standby is when the network is least ready, and the
  schedule was at its slowest there. QA on DEB-4398 case (a) saw row 2's posters arrive about 7.9 s after
  the first frame of a resumed Home. That matches three attempts that each failed at once and then waits
  of 1 s, 2 s and 4 s. Four changes, for every tile and for FR-7's pages, which use the same schedule and
  signal:
  1. **The wake window.** For 10 s after the app comes back on screen from 60 s or more away (FR-3's
     threshold), a failed load is retried 1 s after it fails, however many attempts have failed before. A
     failure inside the window does not count towards the schedule. The first failure after the window
     waits 1 s, the next 2 s, and so on.
  2. **A nudge starts the schedule again.** A tile retried by a nudge (network or foreground) that fails
     again waits 1 s, then 2 s, as FR-7.3 already says for a page. It does not move on to the next step of
     a schedule it had already partly used.
  3. **"The network becomes available" includes becoming usable.** On Android, the signal is nudged both
     when the default network appears and when it gains `NET_CAPABILITY_VALIDATED`. A TV often reports
     its Wi-Fi as connected some time before it can carry traffic.
  4. **No retries while the app is off screen.** A failed tile, or a page, whose wait ends while the app
     is off screen waits for the app's return instead of retrying. The return nudges it. FR-R293-2 says a
     backgrounded Ravilo makes no network requests of its own, and this rule had broken that.
- *Amendment 2026-12-05 (DEB-7634).* "A failed load" means a failure the server could recover from, as FR-7.2 already
  says for a page. QA's re-run of case (a) on DEB-6764 passed, but its `RaviloArtwork` lines showed one image answered
  `404` retried about 11 times after every wake, once a second through the wake window and then every 30 s, with the
  attempt counter climbing across standbys. A missing picture does not appear because it is asked for again.
  1. **Only a recoverable failure is retried.** No HTTP answer at all (a socket, DNS or timeout failure, or a decode
     failure), `408`, `429` and any `5xx` keep the schedule above, the wake window and the nudges. A `401`, `403`, `404`
     or any other `4xx` is a verdict. The tile is not retried, and neither a nudge nor a return on screen retries it.
  2. **What the viewer sees does not change.** A verdict tile draws the same title fallback as a tile waiting for a
     retry (the 2026-11-27 amendment). It loads again only when it is composed again: the tile leaves the screen and
     comes back, or its URL changes.
  3. **It is still logged.** A verdict writes its one `RaviloArtwork` `load failed` line, with its status, like any
     other failure (FR-6, 2026-12-01). It writes it once, because it is not retried.
  4. **Not changed.** The schedule, the wake window, FR-7, the wire and the image URLs. Why the server answers 404 for
     an image it put on a tile is a separate question. The log line carries no URL, so this amendment does not answer
     it.

### FR-2 — Artwork has its own lane

Coil's network fetcher on Android uses its own OkHttp client, derived from `RaviloAppContext.okHttp`
with `newBuilder()` so that it shares the connection pool but gets its own `Dispatcher`.
`maxRequestsPerHost` is 8 and `callTimeout` is 15 s. REST calls keep their own client and dispatcher.
A REST call can no longer hold a slot an image is waiting for, and an image can no longer hold one a
REST call is waiting for. R316's FR-R316-1 ("Android fetches over OkHttp") still holds.

### FR-3 — Waking from standby starts on fresh connections

When the Android app returns to the foreground after 60 s or more in the background, it evicts the
shared pool's idle connections (`connectionPool.evictAll()`) before Home refreshes. The first image
and REST requests then open new sockets instead of waiting out dead ones.

### FR-4 — The first screen comes from the cache, without the network

1. Coil's disk cache stays at 150 MB in `cacheDir`. It is not moved to storage the OS cannot reclaim,
   and it is not made larger.
2. A disk-cache hit draws without a network round trip. The image loader is configured so this is
   stated, not assumed: no revalidation of a cached image whose URL is unchanged. R214's `?v=` already
   changes the URL when the bytes change.
3. When Home seeds from the R212 snapshot, the hero's first backdrop and logo and the posters of the
   first two rows are enqueued at once. They are requested at the same sizes the tiles will ask for,
   so that a viewer who opens the app and scrolls straight down sees posters, not placeholders. This
   is the cold-start half of DEB-4290.

- *Amendment 2026-12-01 (DEB-6761).* Two holes, both found on DEB-4398 case (a) run 1. That run was the
  first standby after a fresh sign-in.
  1. **The warm-up also runs when there was no snapshot.** FR-4.3's warm-up ran only when Home seeded
     from a snapshot. A fresh sign-in, a cleared cache or a new profile has no snapshot, so row 2's posters
     were never fetched until the viewer scrolled to them, and the first such scroll came after a
     standby. Now the same list (`homeSeedWarmUrls`) is also enqueued when the first feed of a session
     lands with no snapshot, at the same sizes, once per session.
  2. **The hero holds still while the app is off screen.** The hero's auto-advance and its prefetch of the
     next two slides run only while the app is on screen (`rememberAppOnScreen()`) as well as while the
     hero is in view (DEB-4283). A TV put into standby on Home comes back on the slide it left, whose
     backdrop and logo the cache already holds. It no longer comes back on a slide chosen while nobody
     watched, whose image is fetched on a network that has only just woken. Prefetching the next slides
     while off screen was also a request FR-R293-2 forbids. QA saw the hero with no backdrop and no logo
     for at least 1.7 s.

### FR-5 — The server makes every size the TV asks for

Restores **FR-220-1** ("the pipeline produces what the TV will ask for"). The landscape tiles
(Continue Watching and other 16:9 rows) request `backdrop?w=640`. `RaviloArtworkService.presize`
makes backdrop 1920 but not 640, so each such tile's first request resizes live. `presize` also
writes `backdrop` at 640, under the same keys the request path computes, for both ids a card can
carry.

### FR-6 — Measured on the Stue TV, before and after

A QA run on the Stue TV, with the release build, records the four cases below. The Before half runs
on today's build, before FR-1–FR-4 land. For each case it records:
- the app's cache size from `dumpsys diskstats` before opening;
- the time from first frame to the first poster drawn, and to all posters of the first Home screen
  drawn;
- whether any tile on the first screen is still empty after 10 s.

The four cases:
- **(a)** opening after the TV has been in standby for 10 minutes or more;
- **(b)** opening after a force-stop, cache warm;
- **(c)** opening with the app's cache cleared;
- **(d)** turning Wi-Fi off for 15 s right after launch and back on.

**Pass:**
- (a) and (b): the first screen's posters are all drawn within 1 s of the first frame.
- (c): they are all drawn within 3 s.
- (d): every tile fills within 5 s of the network coming back.
- In no case does a tile stay empty while its screen is open.

- *Amendment 2026-11-30 (DEB-6552).* Case (d) also opens a page during the drop: a collection from Home's
  *Collections* row (a channel page, `Dest.ChannelView`) and a row's *See all* grid (`Dest.SeededBrowse`). Such a page
  has no tiles to retry: its own load fails and it draws *Couldn't reach the server* with Retry. **Pass:** without a
  press, the page replaces that view with its content within 5 s of the network coming back, and its tiles then fill
  as FR-1 says. FR-7 is what makes this happen. QA on DEB-4398 measured about 12.5 s for the channel page. It filled
  only because the events socket's reconnect happened to land after a wait of more than 30 s, which refreshes Home
  and every kept channel store. After a shorter drop it stays on the error until someone presses Retry.
- *Amendment 2026-11-30 (DEB-4395).* The Before half was never run, and will not be. The house devices were off from
  2026-11-14 until after release 1.75 had put FR-1 to FR-5 on the TVs, so "today's build, before FR-1–FR-4 land" no
  longer exists on any of them. Downgrading the owner's own app on the Stue TV to recover it would cost more than the
  comparison is worth. The After run is judged on the absolute bounds under **Pass** above. Those bounds never needed a
  baseline. Which of the three gaps in *What was measured* fired on the Stue TV stays unproven on the device.
- *Amendment 2026-12-01 (DEB-6761).* Case (a) failed in 1 of 3 runs on DEB-4398, and only the first run after a fresh
  sign-in had nothing cached yet. From outside the device QA could not tell a trimmed cache from requests that failed.
  1. **The app says which it was.** On Android, every artwork load that fails writes one logcat line under the tag
     `RaviloArtwork`. The line gives the failure's exception class, the HTTP status if there was one, the attempt
     number, whether the wake window (FR-1, 2026-12-01) was open, and the milliseconds since the app came on screen.
     It never contains the URL. Each return on screen after 60 s or more writes one line with the disk cache's size
     and the memory cache's size, both in bytes. A memory cache at 0 says Android trimmed it during the standby.
     These lines go to logcat only, never to the server.
  2. **Case (a) is re-run three times, each from a fresh sign-in.** For each run: sign out, sign in, and leave Home
     at the top without scrolling. Put the TV in standby for 10 minutes or more, then wake it and open Ravilo. Scroll
     to rows 1 and 2 once the first frame is drawn. Record the `RaviloArtwork` lines with every run. **Pass:** the
     hero's backdrop and logo, and the posters of rows 1 and 2, are drawn within 1 s of the first frame in all three
     runs. A run that misses the bound still counts as evidence if its log lines name the cause.

### FR-7 — A page whose own load failed is tried again (added 2026-11-30, DEB-6552)

The Goal promised that nothing waits on the viewer leaving the screen. FR-1 delivered that for an image, but not for a
page whose whole load failed. That page makes one attempt and then shows `LoadErrorState` until Retry is pressed
(`ChannelStore.load`, `SeededBrowseStore.load`, `MovieDetailStore`, `SeriesDetailStore`). Meanwhile Home retries quietly
on its own (`HomeStore.retryGetHome`).

1. **Which pages.** A film-side page in the navigation stack: on screen, or under another page, the remote or the
   player. Its kept store is showing the error view, with nothing loaded. The pages are the channel page, the seeded
   grid (*See all*, the Movies and Series tabs, a person's page) and the film and series pages. A kept store no longer
   in the stack is left alone and loads as usual when it is opened again. The music pages already have their own rule
   (DEB-4091 FR-4).
2. **Which failures.** Only a failure `classifyLoadFailure` calls `retryable`: no answer, 408, 429 or 5xx. A REAUTH,
   403, 404 or other 4xx is a verdict. It is never retried by itself (R237, R280).
3. **When.** FR-1's schedule and signals, unchanged: after 1, 2, 4, 8 and 16 s, then every 30 s, and at once on
   `ArtworkRetrySignal`. That signal is nudged when the device's network becomes available and when the app returns
   to the foreground. A nudge restarts the schedule from its first step, so a nudge that comes before the network can
   carry a request is followed by retries 1 s and 2 s later. A socket open (`serverOpens`) is a nudge too. The retries
   stop when the page leaves the stack, or when a load succeeds.
4. **What the viewer sees.** While the page waits, the error view stays exactly as it is. Its Retry keeps focus, and a
   quiet attempt never puts the page back to its skeleton. A failed quiet attempt changes nothing on screen. Pressing
   Retry still works as DEB-4091 FR-3 says, and it restarts the schedule. A quiet attempt that succeeds replaces the
   error view with the page, and focus lands where it lands on a first visit's load.
5. **Not changed.** A page that has data keeps it when a refresh fails (R187, R40). The events socket's reconnect
   backoff (R293) is not woken by the network signal. No wire change.

## Non-goals

- A bigger cache, or one the OS cannot reclaim. The owner's space condition is met by leaving the
  cache where it is.
- Any change to the wire, to the image URLs, or to `Cache-Control` (R214's "deliberately unchanged"
  stands).
- The fast-scroll stutter itself (DEB-4290). FR-4.3 removes its cold-start half; the decode cost is
  that task's.

## Source references

- `ravilo-ui/src/commonMain/.../seams/ImageLoader.kt` — `RemoteImage`, `sizedProxyUrl`, the R88
  prefetch helpers.
- `ravilo-ui/src/androidMain/.../RaviloAppContext.kt` — the shared `okHttp` and the Coil
  `ImageLoader` (memory 20 %, disk 150 MB).
- `ravilo-ui/src/androidMain/.../RaviloRootActuals.kt` — the REST client on the same OkHttp, and
  R210's timeout comment.
- `src/linuxX64Main/.../tv/RaviloArtworkService.kt` — `presize`, `resizeServe`, the default widths.
- FR-7: `ravilo-ui/src/commonMain/.../screens/ChannelScreen.kt` (`ChannelStore`), `.../screens/SeededBrowseScreen.kt`
  (`SeededBrowseStore`), `.../screens/DetailStore.kt`, `.../seams/ArtworkRetry.kt` (the schedule and the signal),
  `.../components/LoadError.kt` (`classifyLoadFailure`), and `serverOpens` in `RaviloApp.kt`.
- Related: R63 (image cache), R88 (prefetch), R212 (Home snapshot), R214 (`?v=`), R316 (OkHttp),
  phase 220 (presize, the gate), DEB-4290.
