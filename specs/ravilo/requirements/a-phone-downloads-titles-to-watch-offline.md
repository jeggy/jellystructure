# A phone downloads titles to watch offline

Task: DEB-3995

## Goal

The owner wants to watch on the Android phone in flight mode, *"clearly see what's available for
offline and a nice way to clean it up again, so we can be in control of how much space the app is
using"*, and download in *"top notch quality"*. This spec lets a viewer download a film or an episode to
the phone, choosing the quality with its size shown first, play it with no connection, and manage the
space it takes from one Downloads page.

It is **Android phone only**. The TV, Tizen, the Chromecast receiver, the web and the desktops get no
download surface. The layout family decides it: a TV-family Android device never shows a download control.

## Owner decisions (2026-11-09, DEB-3995 card `cebb935b`)

1. **Quality: the viewer chooses each time.** *"So download would say how much space it is and you can
   choose to download a bit lower quality if wanted."* The original file is always offered, with smaller
   copies beneath it, and each choice shows its size (FR-3).
2. **Who may download: everyone,** unless the operator switches a user off with the server's existing
   per-user *allow media downloading* setting (FR-2).
3. **Tidying is by hand:** swipe to delete, Delete watched, Delete all. Nothing deletes itself (FR-10).
4. **Sign-out keeps the downloads,** hidden from other profiles, until they are deleted (FR-12).

## Constitution reading (Tróndur, DEB-3997, 2026-11-08)

Ravilo invariant 4 reads *"no client-invented rows, no derived catalog state."* A phone's own downloads,
and the saved metadata that labels them, are **device state, not catalog state**, the same reading R212
took for its home snapshot. There is no constitution edit. The reading holds only within the bounds that
FR-13 to FR-15 carry as requirements:
- saved copies are verbatim and give way to the server;
- the phone invents no rows;
- offline progress is a queued write;
- the data is keyed per viewer;
- the download settings fall under the constitution's per-user config clause *"The device keeps only a
  cache + truly device-local prefs"*.

Invariant 1 holds: the original's bytes come straight from Jellyfin and a smaller copy from our own
encoder, as for a play. Invariant 12 holds: no viewer string names Jellyfin.

## Current state (verified in code, 2026-11-08)

- **There is no download feature.** There is no `DownloadManager`, `DownloadService` or persistent media
  store. The only `SimpleCache`s are two evictable 64 MB caches in `cacheDir`
  (`NextPrefetchAndroid.kt:44`, `WarmedSegmentsAndroid.kt:37`). Media3 1.8.0's `media3-exoplayer`
  already ships `DownloadManager`, `DownloadService` and `HlsDownloader`, so no new dependency is needed.
- **The original file is already a URL.** A direct play's ticket URL is Jellyfin's
  `/Videos/{id}/stream?Static=true&MediaSourceId=…` with a token in the query
  (`PlaybackService.kt:2583-2590`). It is the whole file and honours `Range`. Tickets live 4 h
  (`PlaybackService.kt:47`).
- **The encoder can produce smaller copies.** It serves a whole-file VOD HLS playlist in 2 s segments
  (`TvRoutes.kt:1545-1590`) on a 4-rung ladder (`EncoderPlan.kt`: HEVC tops 2160p 20 / 1080p 8 /
  720p 4 Mbps; H.264 1080p 12 / 720p 6 Mbps). The stream belongs to a play, and the play's stop ends it
  (`PlaybackService.kt:587`).
- **Subtitles:** text tracks are sidecar WebVTT the app fetches itself (`AppFedSubtitles.kt`). Image
  subtitles are read from the MKV on a direct play and burned in on a transcode.
- **Progress is fire-and-forget.** The heartbeat failures are dropped. The stop is retried 3 times and
  `/tv/mark` once (`PlayerStore.kt:709-719,1250`). There is no outbox.
- **Offline launch:** the first screen comes from local tokens, so nobody is signed out
  (`RaviloApp.kt:775-787`). Home shows R212's snapshot or, after 10 tries, "Couldn't reach the server"
  (`HomeScreen.kt:906-935`).
- **Bottom bar:** the phone's five slots are full (Home · Library · Search · Discover · Profile;
  `RaviloBottomNav.kt:59-71`). Profile's Account card (`ProfileScreen.kt:239-267`) is where Settings and
  Support already sit.
- **User policy:** `JellyfinPolicy` (`auth/Models.kt:62`) does not read `EnableContentDownloading` today.
- **Manifest:** there is no `FOREGROUND_SERVICE_DATA_SYNC`. targetSdk is 36, minSdk 24.

## Requirements

### Who and what

**FR-1 · Phone only, video only.** A Download control appears on the phone layout only, for a film and
for an episode. It does not appear for live TV, trailers, music, audiobooks or a series as a whole (a
season has its own action, FR-5).

**FR-2 · The operator's per-user switch decides.** `JellyfinPolicy` reads `EnableContentDownloading`,
defaulting to `true` when absent. The config the phone receives for its signed-in viewer gains
`@SerialName("downloads") downloads: Boolean = false`. A server with FR-4's routes sends the viewer's
policy value. An older server never sends the field, so the control stays hidden. The download routes
answer `403` for a viewer who is switched off. On that 403 the phone hides the control and shows
`download.not_allowed` ("Downloading isn't switched on for your account."). Downloads already on the phone
keep playing.

### Choosing and starting

**FR-3 · The choice shows its size before anything starts.** Tapping Download opens a sheet. It lists:
- **Original**: the file itself, with its exact size;
- the smaller copies FR-4 offers, each with its resolution and an estimated size marked "about";
- the phone's free space.

The last quality picked for a title of the same kind is preselected, so Download, then confirm, is two
taps. A choice larger than the free space minus 1 GB is disabled, with `download.no_room` ("Not enough
space — free {size} or delete a download"). A choice the phone cannot decode (FR-4) is not listed.

**FR-4 · The server says what can be downloaded.** Two additive routes, both under the device token:
- **`GET /api/tv/download/options?item_id=&media_source_id=`** answers the choices: `quality`
  (`original` | `high` | `medium` | `small`), `height`, `bytes`, and `exact` (true only for `original`).
  - `original` is listed unless the phone's declared decoders (`ClientCapabilities`) cannot play the
    file's video.
  - `high`, `medium` and `small` are our encoder's 1080p, 720p and 480p rungs for this phone's codec
    family. Each is listed only when it is clearly smaller than the original.
  - An estimate is (video + audio bitrate) × runtime.
- **`POST /api/tv/download/start {item_id, media_source_id, quality}`** answers a download ticket:
  - `kind`: `file` for the original, or `hls` for a copy;
  - the URL;
  - `bytes`;
  - every text subtitle track as a VTT URL, with its language and label;
  - the artwork URLs the phone shows offline (poster, backdrop, and an episode's still);
  - `item`: the same detail payload the server sends for that title's page, verbatim.

A ticket's URL may expire. A paused download asks `start` again for a fresh one and resumes where it
stopped, with no second ticket counting as a play.

**FR-5 · A season downloads as its episodes.** A season's page offers **Download season**. It opens the
same sheet, with the season's total size per quality. It queues each episode not already on the phone, in
episode order, at the chosen quality.

**FR-6 · A smaller copy never slows anyone watching.** A `hls` download is a *download stream*, not a
play:
- it does not appear in *Playing now*;
- it writes no QoE or session rows;
- the server runs at most **one** download stream at a time, across every viewer;
- the server does not start one, and stops one already running, when a play needs the encoder, the GPU
  or the source disk.

A stopped or waiting download shows `download.waiting_server` ("Waiting for the server") and resumes on
its own. An original download reads the file the same way a direct play does, so it needs no rule here.

### On the phone

**FR-7 · Downloads run in the background, one at a time, on Wi-Fi by default.**
- **Engine:** Media3's `DownloadService`, as a `dataSync` foreground service with a progress
  notification. `POST_NOTIFICATIONS` is asked for at the first download.
- **Queue:** downloads run one at a time, in the order they were asked for. Each can be paused, resumed
  and cancelled from the Downloads page.
- **Wi-Fi only:** on by default. With the setting on and no unmetered network, the queue waits with
  `download.waiting_wifi` ("Waiting for Wi-Fi").
- **Long downloads:** Android's daily time limit for `dataSync` services pauses a download, and it
  resumes at the next start.
- **Storage:** the files live under `filesDir`, never `cacheDir`, so the system never evicts them.
- **Saved with each title:** its subtitles, its artwork and the ticket's `item` payload, beside the
  media.

**FR-8 · Every place a title appears says whether it is on the phone.**
- **Download control:** on the film and episode pages, the control has five states: *Download* ·
  *Queued* · *n %* · *Downloaded* · *Failed — Retry*. Tapping a *Downloaded* control offers Play and
  Delete.
- **Cards and episode rows:** a title fully on the phone carries the downloaded mark. The mark says
  only what is on this disk and adds nothing to the catalog.
- **Profile:** the Account card gains **Downloads**, showing the total it takes, and it opens the
  Downloads page.

There is no Downloads row on Home or in any feed (FR-14).

**FR-9 · The Downloads page.**
- **Storage bar:** three parts, Ravilo's downloads · other apps · free, each labelled in GB.
- **Content:** films first, then series. Each series is grouped with its seasons and episodes, and every
  title and series total shows its size.
- **Each entry shows:** its quality (`Original`, `1080p`, `720p`, `480p`), and progress when watched.
- **While a download runs:** the entry shows its progress and pause/cancel.
- **Empty:** the page says how to download, in `download.empty`.
- **Offline:** a quiet `download.offline` line ("You're offline — these play without a connection")
  sits at the top.

**FR-10 · Deleting is by hand, and quick.** Nothing deletes itself:
- swipe an entry to delete it, or long-press to select several;
- **Delete watched** removes every download marked watched;
- **Delete all** removes everything for this profile, behind a confirm that says how much space comes
  back.

A series' header deletes the whole series. Every delete frees the space at once, and the storage bar
updates.

**FR-11 · Offline, the app opens to what it can play.**
- **Unreachable launch with downloads:** when the server cannot be reached at launch and the viewer has
  downloads, the app opens on the Downloads page with FR-9's offline line, not on Home's unreachable
  state.
- **Without downloads:** today's behaviour, unchanged.
- **From Home:** Home's unreachable state gains a **Watch your downloads** action whenever the viewer
  has any.
- **While offline:** a tab that needs the server shows its usual unreachable state.
- **Reconnecting:** when the server comes back, the app does not move the viewer. Home and the other
  tabs refresh as they do today.

**FR-12 · Downloads belong to a viewer, and outlast a sign-out.**
- **Per viewer:** saved media, metadata and outbox entries are keyed by user id. Another profile on the
  phone never sees them: not on the page, not as marks, not in the total.
- **Sign-out:** signing out keeps them. Signing back in as the same user brings them back.
- **Other profiles' space:** so the space stays under control, the Downloads page storage bar shows a
  line *Other profiles on this phone · {size}* with **Delete**. That deletes them without showing their
  titles.
- **Rejected session:** a `401` on the first contact after an offline spell sends that profile to
  sign-in, as today, and its downloads are kept exactly as at sign-out. Until the phone reconnects, a
  revoked session keeps playing what it already holds. That is a known, accepted consequence.

### Playing offline and the server's truth

**FR-13 · Saved copies are verbatim, and the server wins.**
- **Verbatim:** each saved `item` is the exact payload the server sent. It is never merged, edited or
  inferred from.
- **Server wins:** once the server answers, every screen shows the server's data. The only exception is
  the Downloads page's own list of what is on the disk.
- **Refresh on reconnect:** each download's `item` is refreshed from the server. A title the server no
  longer offers this viewer (404 or 403) keeps playing until deleted. Its entry is marked
  `download.gone` ("No longer in the library").

**FR-14 · The phone invents no rows.** Downloads is its own page. A "Downloaded" row on Home or in a
channel feed would be a server-composed row and a separate ask. It is not built here.

**FR-15 · Offline progress is a queued write, not local truth.**
- **Outbox:** a play from a download records progress and its finish (the same watched rule as online:
  past 90 % or past the credits marker, `PlayerStore.kt:716`) in a persistent per-user outbox.
- **Sending:** when the server is reachable again, the outbox sends through the existing
  `/api/tv/playback/progress` and `/api/tv/mark` routes, oldest first. Ravilo never writes Jellyfin
  user-data itself.
- **Conflicts:** if the server already holds a later play of that title from another device, the
  server's value stands and the queued one is dropped.
- **Offline resume:** a resume position recorded offline shows only on the downloaded copy while
  offline. Online, the screen shows the server's value.

**FR-16 · An offline play is the same player.** A download plays in the normal phone player:
- **Original:** every audio track and every subtitle track the original carries, plus the saved text
  subtitles.
- **Copy:** the audio Ravilo would have picked to play it, plus the saved text subtitles.
- **Remembered choices:** remembered audio and subtitle choices apply.
- **Next episode:** the next-episode offer appears only when the next episode is also on the phone.
- **Absent online features:** anything that needs the server (casting, *Play on*, restream, Play next
  from the server) is absent while offline, never broken.

**FR-17 · The download settings stay on the phone.** **Wi-Fi only** sits in Settings under a
**Downloads** heading. It is the setting the constitution calls *"truly device-local"*: it depends on
this phone's network, not on the viewer. It is not synced, and it is not part of the viewer's server
config. The last-picked quality (FR-3) is device-local for the same reason.

### Strings

New keys, in every Ravilo language:
- `download.action`, `download.queued`, `download.downloaded`, `download.failed_retry`;
- `download.sheet_title`, `download.original`, `download.about_size`, `download.free_space`,
  `download.no_room`, `download.not_allowed`;
- `download.waiting_wifi`, `download.waiting_server`;
- `download.page_title`, `download.empty`, `download.offline`, `download.gone`;
- `download.delete`, `download.delete_watched`, `download.delete_all`, `download.delete_all_confirm`,
  `download.other_profiles`;
- `download.season`, `download.watch_downloads`, `settings.downloads`, `settings.wifi_only`.

None names Jellyfin.

## Design round first

The download control's states, the quality sheet, the Downloads page (empty, downloading, full,
offline, selecting), the storage bar, the delete confirms, the Profile row, the downloaded mark on a card
and an episode row, and Home's unreachable state with *Watch your downloads* are drawn in a phone design
round before the client is built. That round settles their geometry. The behaviour above is fixed now.

## Wire

Additive only:
- two routes (FR-4);
- one optional config field (FR-2);
- one optional policy field read from Jellyfin.

An old app never calls the routes and ignores the field. An old server hides the control. No field is
changed or removed.

## Non-goals

- Automatic tidying (Netflix-style *delete watched, fetch the next*): the owner chose by hand.
- Downloads on any surface other than the Android phone.
- Saving to an SD card or a folder other apps can open. Downloads live in Ravilo's own storage only.
- Music and audiobook downloads.
- An expiry date on downloads.
- Offline search or browsing beyond the Downloads page.

## Acceptance

1. On the phone, a film's Download opens the sheet with Original at its exact size and at least one
   smaller copy marked "about". The free space is shown, and a choice too big for the phone is disabled.
2. A film downloaded at Original and an episode downloaded at 720p both play in flight mode, with the
   film's every audio track and both titles' subtitles. The app launched in flight mode opens on the
   Downloads page.
3. Watching the episode to the end offline, then reconnecting, marks it watched on the server. Another
   device shows it watched.
4. While a 720p download stream runs, starting a play on the TV stops the download stream, which shows
   "Waiting for the server". The TV's play shows no added start delay, and the download later finishes
   on its own.
5. The storage bar shows Ravilo's total. Delete watched and Delete all free that space at once, which
   the bar and Android's own storage settings both show.
6. Signing out and back in as the same viewer keeps the downloads. A second profile on the phone sees
   none of them and can delete them only as *Other profiles on this phone*.
7. A viewer switched off by the operator sees no Download control, and the routes answer `403`.
8. A TV, the web and the desktop show no download control.

## Amendment 2026-11-09: the design round is adopted

The round `design/incoming/2026-11-09-phone-downloads/` (commit `78228352`) settles the geometry that
"Design round first" above left open. Its `Phone Downloads - Directions.html` is the reference the
Compose port is built from: exact sizes, colours and the three-language string table. The owner picked
from the pictures on card `7c8bec51`. The changes are below, and every FR not named here stands as
written.

**FR-8, amended: the control sits beside Play** (owner: *beside Play*). On the film and episode pages
the action row is **Play · Download · My List**:
- My List becomes a 44 dp icon-only button. Its label stays as the accessibility description.
- **Play must not move.** The round showed that a control which resizes with its state squeezes Play to
  about 82 dp in Danish. So the Download control has **one fixed width per language**, taken from the
  widest of its short labels, and Play takes the rest of the row. Neither changes width while a download
  runs.
- The short labels are *Download*, *Queued*, *n %* (the progress fills the control), *Downloaded*
  (green, as drawn), and, for a failure, a warning glyph with `download.retry` ("Retry"). Tapping *Retry*
  restarts the download. The reason it failed shows in a short message, never inside the control.
- The *Downloaded* control's Play / Delete choice is as drawn in `b-film-downloaded-menu`.

**FR-8, amended: the mark** (owner: *"White chip bottom left. But only shown when it has been downloaded
and for non downloaded things it should show nothing on the poster, like now"*).
- The mark is a **white chip** (`#f3f4fb`, `#0a0c13` arrow-into-a-line glyph 12 × 12, stroke 2.4):
  - on a poster: **20 × 20 dp, radius 7, inset 7 dp from the bottom-left corner**;
  - on a 16:9 episode thumb: **18 × 18 dp, radius 6, inset 5 dp**.
- It appears **only on a title that is fully on this phone**. A title that is not downloaded, or is still
  queued, downloading or failed, shows **nothing new on its card**: posters look exactly as today.
- The mark clears the Continue progress bar by 4 dp and leaves the quality badge (top-right) and the
  watched tick (bottom-right) untouched. An episode that is both downloaded and watched shows both.

**FR-10, amended: every swipe confirms** (owner: *a confirm on every swipe*). A swipe or a single
*Delete* opens a confirm naming the title and what it frees: `download.delete_one_confirm` ("Delete
{title}? This frees {size}."), with Delete and Cancel. Cancel puts the entry back exactly as it was.
Multi-select's *Delete · {size}*, a series header's delete, Delete watched and Delete all confirm the
same way, each naming its size. Delete watched and Delete all live in the page's ⋮ menu, each showing
the space it frees (*Delete watched · 7.5 GB*), beside **Select**.

**FR-9, amended: a Downloading block at the top** (owner: *a Downloading block at the top of the
page*).
- **The block:** above Films sits a **Downloading** block (`download.downloading`). It holds every entry
  that is running, queued, waiting for Wi-Fi, waiting for the server, paused or failed, in queue order.
  Each entry shows its progress or its waiting line, and pause/resume and cancel. The block disappears
  when it is empty.
- **The lists below:** Films and Series list only titles that are fully on the phone. An entry moves
  from the block into its list when it finishes.
- **The storage bar:** one bar with an inline legend (Ravilo · Other apps · Free). Its *Ravilo* segment
  is everything Ravilo holds on the phone, **including other profiles'**, because that is the space the
  app uses. FR-12's *Other profiles on this phone · {size}* row sits directly beneath it. The title bar,
  Profile's Downloads row and Delete all name **this profile's** total.

**FR-5, as drawn.** A season sheet's rows show the season's total per quality. Its button names what
pressing it downloads, counting only episodes not yet on the phone. The `download.season_have` line
between them says how many are already there.

**Strings, amended.**
- `download.sheet_title` reads "Choose a quality".
- `download.empty` is the round's invitation, naming the flight-mode case.
- `settings.wifi_only` gains the sub-line `settings.wifi_only_sub`.
- The round adds, in its table: `download.empty_title`, `download.delete_all_title`,
  `download.space_title`, `download.seg_ravilo`, `download.seg_other`, `download.seg_free`,
  `download.select`, `download.n_selected`, `download.sheet_button`, `download.season_have`,
  `download.loading`, `download.pause`, `download.resume`.
- This amendment adds `download.retry`, `download.delete_one_confirm` and `download.downloading`, to be
  translated alongside the others.
- None names Jellyfin.

**Acceptance, added.**
- **9.** In Danish and Faroese, Play keeps the same width through all five download states.
- **10.** A poster for a title that is not downloaded looks exactly as it does today.
- **11.** A swipe on an entry asks before deleting, and Cancel restores it.
- **12.** A running download shows at the top of the Downloads page.

## Amendment 2026-11-09: slice 1's wire shapes (DEB-4061)

Slice 1 builds FR-2 and FR-4's `original`. FR-4 left the JSON shapes open; these are what the server sends, in
`:shared` `DownloadModels.kt`. Nothing here changes what FR-2 or FR-4 promise.

- **`GET /api/tv/download/options?item_id=&media_source_id=`** answers `{"options":[{quality, height, bytes, exact}]}`.
  - Slice 1 lists `original` only, with Jellyfin's exact `Size`. A file whose size Jellyfin does not give is not offered.
  - The phone's decoders come from an optional `capabilities` query parameter (the JSON of `ClientCapabilities`). Absent, the
    server uses what the device declared at its last play. A phone that has declared no video decoders is not refused.
- **`POST /api/tv/download/start`** takes `{item_id, media_source_id?, quality, capabilities?}` and answers a `DownloadTicket`:
  `kind` (`file`), `quality`, `url`, `bytes`, `expires_at`, `media_source_id`, `subtitles[]` (`index`, `language`, `label`,
  `forced`, `is_default`, `url`), `artwork` (`poster_url`, `backdrop_url`, `still_url`), `item_kind`, `series_id` and `item`.
  - `item` is the page route's own body, kept as raw JSON. For a film (`item_kind: "movie"`) it is `GET /api/tv/movie/{id}`'s;
    for an episode (`"episode"`) it is `GET /api/tv/series/{series_id}`'s, the page that lists the episode.
  - Every `start` carries a per-ticket value in the URL's query, so a second call for the same item is a different URL.
- **Status codes:** `403` for a viewer the operator switched off (FR-2); `404` for a title that is not there, not visible to
  this device, or a series; `400` for a version, quality or codec the server does not offer; `503` when Jellyfin cannot be asked.
- **The switch is read live** from the viewer's Jellyfin account and kept for a minute, so a change reaches the routes within
  a minute and the phone's config on its next fetch.

## Amendment 2026-11-09: slice 2's smaller copies and the download stream (DEB-4062)

Slice 2 builds FR-4's `high` / `medium` / `small` and FR-6. FR-4 and FR-6 left the wire open; nothing here changes what
they promise.

- **Options.** `GET /api/tv/download/options` also lists `high` (1080p), `medium` (720p) and `small` (480p): our encoder's rung of
  that picture box for the phone's codec family (the HEVC or H.264 rule a play uses), at the video bitrate that rung gets (capped
  by the file's own and by the phone's declared decode ceiling).
  - A copy is listed only when the encoder can serve this file (the encoder is on, ffmpeg and a GPU are there, the codec is one the
    GPU decodes) **and** the file is at least that tall (a 720p file offers no `high`) **and** its estimate is under 80 % of the
    original's size (the ladder's "clearly lower" rule). A file whose size Jellyfin does not give offers no copy.
  - `bytes` is (video + audio bitrate) × runtime, `exact: false`; `height` is the rung's. Options never wait on, or hide because of,
    what is playing now.
- **Start.** `POST /api/tv/download/start` with `quality` `high|medium|small` answers `kind: "hls"`, `url` the server-relative
  `/api/tv/stream/dl-<id>/master.m3u8` (public; the id is the capability, as a play's), `bytes` the estimate, and the same
  `subtitles`, `artwork`, `item` as slice 1. The master lists the one rung and the one audio the phone's play would pick (the
  remembered `audio_language` / `audio_variant` the request may carry, else the file's default). The request gains the optional
  `from_segment` (the 2 s segment the phone reached; absent = 0) so a resumed download's first job starts there, not at 0:00.
- **The download stream (FR-6).** Its id starts `dl-`. It is an encoder stream with no play behind it: it is in no play session's
  list, so no play's stop ends it, and it has no tracker entry, no QoE row, no encoder summary and no server-fault note.
  - **One at a time, server-wide.** A `start` from the device that holds it replaces it (a resume, or the next in the phone's
    queue). A `start` from another device answers `503`.
  - **Yields to every play.** A play's start (a film or an episode, direct or encoded) ends the download stream before it plans
    anything, and the process is killed at once, with nothing awaited, so the play's start does not wait for it. While a play is
    live (or within the tracker's 120 s grace after it) a `start` answers `503` and no download job runs.
  - **Waiting.** A `503` with `Retry-After: 5` and `X-Download-State: waiting` is the whole "Waiting for the server" answer: `start`
    when it cannot begin, and every playlist, init and segment request of a `dl-` stream that is not running (preempted, reaped,
    the server restarted). It is never a `404` and never a `410`. The phone shows `download.waiting_server` and asks `start` again
    with `from_segment`.
  - **Reaped.** A download stream with no segment fetched for 10 minutes ends and its files are removed.
- **Not built here.** Subtitles in the HLS (they are VTT files, as slice 1), a copy of an image-subtitle track, and any phone code.

## Amendment 2026-11-10: slice 4's page, deletes and mark (DEB-4071)

Slice 4 builds FR-8's mark and Profile row, FR-9, FR-10 and FR-12's other-profiles line. Nothing above changes what it promises; the
points below settle what the round's pictures and the code left open.

- **The mark and the picture badge.** The round drew the quality badge top-right. The shipped tile draws it **bottom-start**
  (R325, FR-R325-3), the corner the mark owns. So on a title that is both downloaded and badged, the badge **stands on the mark**,
  4 dp clear of it, and a title that is not downloaded keeps the badge exactly where it was. On an episode card the mark stands on
  the *UP NEXT* or *NEW* ribbon when one owns that corner. It never covers the watched tick (bottom-end).
- **Where the mark shows.** On every poster tile and episode card of an Android phone whose config says `downloads`: Home, channels,
  Library, Search, My List, a title's related row and a season's episodes. A *series* card never carries it: a series is not a
  download, an episode is. Nowhere on a TV, the web or the desktops.
- **Watched on the page.** The page's *Watched* and *Delete watched* follow what the server last said, read from the pages the viewer
  opens (a film's page, a series' page); the phone writes nothing. A download whose title the viewer has not opened since it was
  saved shows no *Watched* until slice 5's reconnect refresh (FR-13) sets it. `download.gone` is likewise set by that refresh and is
  only drawn here.
- **Totals.** The title bar, Profile's *Downloads · {size}* and *Delete all* name what **this profile's** downloads hold on the disk
  (a running download's part included, as the round's 27.2 GB against 26.9 GB shows). The storage bar's *Ravilo* part adds the other
  profiles' bytes. What is neither Ravilo's nor free is *Other apps*.
- **Order.** Films are listed by title; a series by title, its seasons ascending, its episodes by number. The *Downloading* block is in
  the order the downloads were asked for.
- **Headings.** *Films* and *Series* read the shipped `nav.movies` and `nav.series` (Movies, Series; Film, Serier; Filmar, Seriur):
  the shipped copy is the source of truth over the round's `row.films`. A series line reads `detail.season`, `detail.episode` and
  `detail.episodes`. No new string.
- **Confirms.** A single delete and a series header read `download.delete_one_confirm`. Multi-select reads `download.n_selected` with
  `download.delete_all_confirm`; *Delete watched* reads its own label with the same sentence; *Delete all* reads
  `download.delete_all_title`; *Other profiles* reads `download.other_profiles` with the sentence. Cancel changes nothing, the
  selection included. A running download's *cancel* is not a delete of a title on the phone and does not confirm.
- **Offline.** The page draws `download.offline` when it is told it is offline. Telling it so, and opening on it, is FR-11 and slice 5's.
- **Artwork.** The page shows the server's poster while online and a title's colour and initials otherwise; the saved artwork reads
  offline in slice 5 (FR-13, FR-16).

## Amendment 2026-11-10: slice 5's offline launch, play, outbox and refresh (DEB-4072)

Slice 5 builds FR-11, FR-12's 401, FR-13's refresh, FR-15 and FR-16. Nothing above changes what it promises; the points below settle what the
FRs left open.

- **"Unreachable" and the launch (FR-11).** The server is unreachable when a call gets no answer at all, or a gateway answer (502 to 504). Any
  other status is an answer, so the server is there. The launch's first config read decides, **once per launch**, and only while the viewer is
  still on the launch Home: a viewer who already moved on stays, and a server that comes back later moves nobody. Home draws first (its snapshot
  or loading shell) and the page replaces it when the read fails; the app does not wait for the read before drawing. Offline, the Downloads page and
  its play do not wait on the config's `downloads` flag, because that flag needs the server.
- **Reconnect (FR-12, FR-13, FR-15).** Offline, the app asks the server every 8 s whether it is back; once per launch it also runs the same steps at
  start. The steps, in this order: **send the outbox**, then **refresh every download**. A 401 on either sends the profile to sign-in with its
  downloads and outbox kept; the server going away again part-way goes back to asking and loses nothing.
- **The conflict rule (FR-15).** The wire has no per-play timestamp, so "the server already holds a later play" is read from the play state it
  already sends: the resume position and the watched flag (`/api/tv/playstate`). Each download keeps the pair the server last gave (read when the
  download starts and at every refresh), and the outbox copies it from the title's **first** entry. At sending time, if the server's pair differs
  from that one, the title was played elsewhere meanwhile and **all its queued entries are dropped**. A title the server holds no user data for reads
  as never played, not as gone. The read is strict: a failed chunk stops the drain instead of being skipped, because a missing answer would otherwise
  read as "never played".
- **What the outbox sends (FR-15).** A title keeps one progress entry (the latest position replaces the earlier) and, if it finished, one watched
  entry after it. Titles go oldest first. The position is sent through `/api/tv/playback/progress` as **paused**, so a position handed over after the
  fact never shows as *Playing now*; the finish is `/api/tv/mark`. A 403 or 404 on a title drops its entries; any other failure stops the drain.
  A position of 0 is never queued.
- **Offline resume (FR-15).** A play from a download starts at the position recorded offline, else at the server's last word. It is shown nowhere
  else, and is gone once the outbox has been sent.
- **The play (FR-16).** Opening a downloaded entry on the Downloads page plays it from local storage, online or off. Nothing reaches the server
  from that play: no start, heartbeat, stop, QoE row, restream or prefetch. The player reads the download's own cache with no network behind it.
  The cast button is absent. The next-episode offer is the next number in the same season, and only when that episode is on the phone; it is not
  offered across a season or over a gap, because offline the phone cannot know that an episode was a season's last.
- **The refresh (FR-13).** Each download's page route body (a film's `GET /api/tv/movie/{id}`, an episode's `GET /api/tv/series/{id}`) is read again
  and saved verbatim. A 404 or 403 marks the entry `download.gone`, and a title that answers again clears the mark. The server's watched flag and
  resume position replace what the phone held, so *Delete watched* follows the server.
- **Artwork.** While the server is unreachable the Downloads page draws a title's saved poster (and an episode's saved still); online it draws the
  server's.
- **Strings.** None added: `download.offline`, `download.watch_downloads` and `download.gone` already shipped with slice 4.

**Not provable in CI, so QA:** playing a downloaded original with every audio track, and a copy, in flight mode; the launch in flight mode opening on
the Downloads page; reconnecting after an offline watch marking the title watched on another device. These need the Pixel (spec Acceptance 2 and 3).

## Amendment 2026-11-10: Wi-Fi only is off by default, and what the first Pixel passes settled (DEB-3995)

The owner, on DEB-4140 (2026-11-10): *"Wi-Fi Only" should be off by default*. The Pixel passes on slices 3 and 4 (DEB-4140, DEB-4153) also
found places where the FRs and the round left a rule open. This amendment changes FR-7 and FR-17's default, and FR-4's listing rule; the rest
settles what was open. Every FR not named here stands as written.

**FR-7 and FR-17, amended: Wi-Fi only is off by default** (owner). FR-7's heading and its *"on by default"* no longer hold.
- With the switch off, a download runs on any connection the phone has, Wi-Fi or mobile data. With it on, FR-7 is as written: the queue
  waits with `download.waiting_wifi`.
- The switch, its place in Settings and its sub-line are unchanged. It is off until the viewer turns it on. No release carried the old
  default, so nothing is migrated.
- **No connection at all.** With the switch off and no network (flight mode), a waiting entry does not say *Waiting for Wi-Fi*: mobile data
  would start it too. It reads the new `download.waiting_network`: "Waiting for a connection" · "Venter på forbindelse" · "Bíðar eftir
  sambandi". The Download control on a title's page shows *Queued*, as it does for the other waits.

**FR-7, clarified: a wait does not hold the queue.** The queue stays one at a time, oldest first, and two downloads never run at once.
- A smaller copy the server answers *waiting* for (FR-6) keeps its place in the list and its `download.waiting_server` line, whether it
  had started or not. It does **not** hold what is behind it: the phone starts the oldest queued download that can start now. An Original
  needs no download stream, so it always can.
- While a copy waits, the phone asks the server for the **oldest** waiting copy only, every `Retry-After`, and only when nothing is
  running. A second copy behind it is not asked for: the server makes one at a time and would answer the same.
- **Paused holds.** An entry the viewer paused stays paused until the viewer resumes it, whatever it was doing: running, queued or
  waiting. No retry, launch or restart of the phone starts it again. A paused entry does not hold the queue either.
- Waiting for Wi-Fi or for a connection is the phone's own state and holds every download alike.

**FR-8, clarified: the order and the widths of the action row.** The round drew three controls on a film's page, and the page has more.
- On a phone whose config says `downloads`, the row starts **Play · Download · My List**, in that order, and those three fit the screen's
  width together, at 360 dp and wider, in all three languages. Download keeps its one width per language, My List its 44 dp, and
  **Play takes exactly what is left**: there is no minimum that pushes My List off the screen.
- Play's width follows the screen and the language only. It is the same for *Play* and *Resume*, and through every download state. Where
  *Resume · n min left* does not fit that width on one line, Play reads `action.resume` alone; it never wraps and never cuts a word.
- *Mark watched*, *Trailer* and Surprise me's *Another* come after My List, in that order, in the same row, reached by scrolling it
  sideways as today.
- A phone without `downloads`, and every other device, keeps the row it has.

**FR-4, amended: the copies listed.**
- **Each copy is clearly smaller than the choice above it.** Going down from the original, a copy is listed only when its estimate is
  under 80 % of the last choice listed. A file with a low bitrate, whose three rungs would all be made at the file's own bitrate, offers
  the tallest of them and not three copies of one size.
- **A copy is named by its rung:** 1080p, 720p, 480p, whatever the picture's own height. A wide film's 1080p copy is 1920 × 1036 and
  still reads 1080p, in the sheet and on the Downloads page. The options' `height` for a copy is the rung's box (1080, 720, 480), and
  the phone names a copy from `quality`, so a download saved before this change reads right as well. The original keeps the file's height.

**FR-10, restated where the build differs.** No amendment: these are what FR-10 and acceptance 11 already say.
- The red Delete tile shows **only** while a swipe has uncovered it. A row at rest shows none of it, in the lists and in select mode,
  and a tap on a row at rest plays the title.
- *"Every delete frees the space at once, and the storage bar updates"* covers all three parts of the bar: after a delete, Free grows
  and Other apps does not, without leaving the page.

**Strings.** One added: `download.waiting_network`, in every Ravilo language, as above. It does not name Jellyfin.

**Acceptance, added.**
- **13.** A fresh install shows Wi-Fi only **off**, and a download starts on mobile data. With it turned on and no Wi-Fi, the entry reads
  *Waiting for Wi-Fi*; with it off in flight mode, *Waiting for a connection*.
- **14.** With someone playing on another device, a smaller copy reads *Waiting for the server* and an Original queued after it starts
  and finishes. The copy starts once the play has ended, and the two never run together.
- **15.** A waiting copy that is paused still reads *Paused* five minutes later and after the app is closed and opened.
- **16.** In English at 412 dp, Play, Download and My List are all on screen without scrolling, in that order, for an unstarted film
  and for one with a resume point.
- **17.** A wide film's sheet reads 1080p, 720p and 480p. A small, low-bitrate film's sheet lists no two copies of the same size.
- **18.** No row of the Downloads page shows the Delete tile at rest. After a delete the bar's Free figure has grown by about the size
  freed before the page is left.

## Amendment 2026-11-10: a download has the same priority as a play, and a real wait says why (DEB-4256)

The owner, on DEB-799 (2026-11-10), with a smaller copy reading *Waiting for the server* while one of the two encoder cards stood idle:
*"a client wanting to download something should have the same priority as someone playing something. So it should not wait for nothing like
this"*. And of the line itself: *"This should atleast provide some information on what it's waiting for whenever this takes longer than
10seconds. Just showing no progress is real bad. We want to know what's going on"*.

This amendment replaces FR-6's rule, and with it the 2026-11-09 amendment's *One at a time, server-wide* and *Yields to every play*. It
replaces acceptance 4 and 14 and one sentence of the amendment above. Every FR not named here stands as written.

**FR-6, amended: a download has the same priority as a play** (owner). FR-6's heading, its third and fourth points and its *"A stopped or
waiting download…"* sentence no longer hold.
- **Admitted as a play is.** A download stream gets its place in the encoder from the budget a play's job gets it from (Phase 313,
  FR-313-8): a card whose load and whose session count take one more rung. A prewarm is stopped for it, as for a play. It is counted as
  a job that encodes without a pause, which is what it is.
- **A play neither holds it nor ends it.** Whether anyone is playing is not asked: not a film, an episode or music, not a paused play, not
  one that has just ended. A play's start and a play's restream end no download stream.
- **The card plays use last.** A download stream tries the cards in the reverse of a play's order, so the card plays prefer keeps its room
  for plays as long as the other has any.
- **One per phone.** A phone has one download stream at a time, as its queue is one at a time (FR-7). A `start` from a phone that has one
  replaces it: a resume, or the next in its queue. There is no server-wide limit and none per viewer. The budget is the only limit phones
  share, and the operator decides who downloads at all (FR-2).
- **Still not a play.** FR-6's first two points stand: it is not in *Playing now* and it writes no QoE or session rows. It has no tracker
  entry, so background work that waits for plays to end does not wait for a download.

**FR-6, added: a download makes no play worse.**
- A play that is running keeps its card, its rungs and its speed. The budget's shares are what a card carries while every job on it stays
  faster than real time, and a download stream is counted at its full share, so the cards stay ahead of every playhead while downloads run.
- A download stream nobody reads (paused, cancelled, the phone gone) gives its share back within a minute. It is reaped after 10 minutes,
  as before.
- **When every card is full**, a new play is treated exactly as it is when plays alone fill them: fewer rungs first, and with no room for
  one rung, Jellyfin's transcoder (FR-313-8). A running download is not ended to make room: that is what the same priority means. A new
  download has no second way to be made, so it is the one that waits.

**The only waits, and the wire.** `POST /api/tv/download/start` answers the waiting `503` of the 2026-11-09 amendment (`Retry-After: 5`,
`X-Download-State: waiting`) in two cases only, and its JSON body now says which. The fields are added beside `error`. Nothing is removed
or retyped.
- `"reason": "encoder_full"`: no card can take one more rung now. With it `"streams"`: how many streams the encoder is making at this
  moment, for plays and for other phones' downloads together, as a bare number.
- `"reason": "unavailable"`: this copy cannot be made right now. The encoder is switched off, no card answers, the encoder has refused the
  file, the file is not on the server's disk, or Jellyfin cannot be asked. These answered a bare `503`; they gain the two headers, so
  every `503` of `start` reads the same way. An original's `start` that cannot ask Jellyfin answers it too.
- **No names.** Nothing in the answer names a viewer, a title, a device, a file or a path. `streams` is a count; `error` is a sentence
  about the server, never about what someone is watching.
- A `dl-` stream that is not running (reaped, the server restarted) answers its playlist, init and segment requests as before, with no
  reason. The phone's next `start` carries one if it has to wait. Nothing is *preempted* any more.
- An installed phone ignores the new fields and reads *Waiting for the server*, as today. It starts sooner, because the server waits less.

**FR-7 and FR-9, amended: a waiting copy says why.**
- The line of a copy that waits for the server reads the reason its own latest `start` answer gave, in place of `download.waiting_server`,
  from the first answer that carries one. The phone asks every 5 s, so that is well inside the owner's 10 seconds.
- The line follows every answer. The number changes when the count does, the line changes when the reason does, and the download starts
  with no tap when the server says yes.
- An answer with no reason, or one this phone does not know (an older server, a newer one), keeps `download.waiting_server` for the first
  10 seconds of the wait and reads `download.wait_busy` from then on.
- **Where.** The entry's row in the Downloads page's *Downloading* block, and the short line under the action row on the title's page
  (FR-8, amended: never inside the control, which keeps reading *Queued*). The line wraps to the lines it needs, on whole words, and is
  never cut or ellipsised; the row grows with it.
- **The queue.** `encoder_full` is true for every copy alike, so the phone keeps asking for the oldest waiting copy only. The amendment
  above gives *"the server makes one at a time and would answer the same"* as the reason; the reason is now this one. `unavailable` is about
  one copy, so on its next turn the phone asks for the next waiting copy and comes round again: one title's file does not hold the copies
  behind it.
- A queued download on a phone that cannot reach the server at all is not this wait. The page's `download.offline` line already says so.

**FR-7, added: a waiting copy offers the original.** An original needs no encoder, so it can start while a copy waits.
- A copy that waits for the server offers `download.get_original` when `GET /api/tv/download/options` lists `original` for this phone and
  it fits by FR-3's rule, with what the copy already holds on the phone counted as free. The phone asks `options` when the wait begins.
- **Where.** On the Downloads page, a text action under the entry's waiting line. On the title's page, the first line of the sheet the
  *Queued* control already opens, above Pause and Cancel. Both are type and a sheet line the app already has, so no design round draws them.
- **One tap, no confirm.** The entry becomes the original and keeps its place in the queue. What the copy had saved is freed at once and
  the storage bar follows. It starts as any queued original does.
- The quality preselected in the next sheet (FR-3) does not change: this was not a pick in the sheet.
- **Not offered** when the original is not listed for this phone (FR-4) or does not fit, on an entry that is itself an original, on a
  paused entry, and while the phone waits for Wi-Fi or for a connection, where an original would wait as well.
- Pause and Cancel stay as FR-7 has them.

**Strings.** Five added, in every Ravilo language. `{n}` is `streams`; `download.wait_full_one` is its form for one, and an answer with
no count reads `download.wait_busy`. None names Jellyfin, a person, a title or a device.

| Key | en | da | fo |
|---|---|---|---|
| `download.wait_full_one` | The server is busy with one other title — this starts on its own when that is done | Serveren er travl med én anden titel — starter automatisk, når den er færdig | Ambætarin hevur eitt annað heiti at gera — byrjar sjálvvirkandi, tá ið tað er liðugt |
| `download.wait_full` | The server is busy with {n} other titles — this starts on its own when one is done | Serveren er travl med {n} andre titler — starter automatisk, når en af dem er færdig | Ambætarin hevur {n} onnur heiti at gera — byrjar sjálvvirkandi, tá ið eitt teirra er liðugt |
| `download.wait_busy` | The server is busy — this starts on its own as soon as it can | Serveren er travl — starter automatisk, så snart den kan | Ambætarin hevur mikið at gera — byrjar sjálvvirkandi, so skjótt sum gjørligt |
| `download.wait_unavailable` | The server can't get this ready right now — it keeps trying | Serveren kan ikke gøre den klar lige nu — den prøver igen | Ambætarin fær ikki gjørt hetta klárt nú — roynir aftur |
| `download.get_original` | Download the original instead · {size} | Hent originalen i stedet · {size} | Tak Original niður í staðin · {size} |

**Acceptance, replaced.**
- **4.** While a 720p download stream runs, starting a film on the TV does not stop it: the download's percentage keeps rising through
  the play's start and after. The TV's play starts no later than on a server with no download running, and shows no stall while the
  download runs.
- **14.** With plays live on other devices, music among them, and a card with room, a smaller copy starts within seconds of being asked
  for and never reads *Waiting for the server*. Two phones' copies run at the same time.

**Acceptance, added.**
- **19.** With no card able to take one more rung, `start` answers `503` with `reason: encoder_full` and `streams`, and within 10 s the
  phone's row reads *The server is busy with {n} other titles…*. The number follows the server's. When a stream ends, the copy starts
  without a tap.
- **20.** With the encoder switched off after a copy was queued, the row reads *The server can't get this ready right now…*, and a second
  title's copy queued behind it is asked for in turn. Switching the encoder on starts both, one after the other.
- **21.** A waiting copy whose original fits offers *Download the original instead · {size}* on its row and in the *Queued* control's
  sheet. One tap: the row reads Original, it starts, and the storage bar has the copy's part back. A copy whose original is larger than
  the free space minus 1 GB offers nothing, and neither does a paused one.
- **22.** A phone installed before this change, against a server with it: a copy starts while a play is live elsewhere, and where it does
  wait the row reads *Waiting for the server* and starts on its own.
- **23.** In Danish and in Faroese at 360 dp, each of the four waiting lines shows whole on the Downloads page and under the title's
  action row, wrapped on whole words. The Download control keeps its width and reads its *Queued* label.
- **24.** No `503` body of `start`, under either reason, contains a viewer's name, a title, a device's name, a filename or a path.

**Not provable in CI, so QA:** acceptance 4 and 14 need the cards, a TV and a second player. **Proven in CI, not on a live server:**
acceptance 19 and 20 need every card full, or the encoder off, and on a server with viewers either one sends their next plays to Jellyfin's
transcoder. The route's test fills the cards and the phone's controller test reads the answers; a pass on a live server is for an hour
with nobody watching.

## Amendment 2026-11-17: a series folds to one row, and an episode row shows its still (DEB-4891)

The owner, on DEB-4891: *"The downloads page is missing still images and for series it would be nice with a collapse, so it's easy to
navigate what is available offline instead of scrolling through a bunch of episodes."* Two things, and only the second is an amendment.

**FR-9, restored, not amended: an episode row shows its still.** The slice 5 amendment above already says it: *"online it draws the
server's"*. The build draws the server's poster for a film and a series header, and draws an episode's saved still offline, but online an
episode row draws no picture at all, only the colour and the number. That is the bug. Every episode row on the page, in the *Series* list
and in the *Downloading* block, draws:
- **online,** the episode's own `still_url` from the series page the phone saved beside the download (FR-7's `item` payload, the
  `GET /api/tv/series/{id}` body, refreshed on reconnect by FR-13). Downloads saved before this change have that page already, so they
  get their still with no new download;
- **offline,** the saved `still` file, as today;
- **with neither,** the colour and the episode number, as today.

The number stays on top of the picture, as it does today. No wire change: the route already sends the still in the page and in the ticket's
`artwork`.

**FR-9, amended: a series folds to one row** (owner: *"a collapse"*).
- **Folded by default.** Each series in the *Series* list opens as its header only: the poster, the title, the season line with the episode
  count, and the series' size, exactly as the header is drawn today. No season heading and no episode row shows under it.
- **One tap unfolds it.** A tap anywhere on the header, except the delete control, unfolds the series into today's card: its season
  headings, then its episodes in order. Another tap folds it again. Unfolding one series leaves the others as they are.
- **The chevron.** The header shows the shipped `ChevronGlyph`, pointing down when folded and up when unfolded, 20 dp, in the secondary text
  colour. It sits between the text and the delete control, which keeps its place and its 44 dp target. Nothing else on the card moves.
- **How long a series stays open.** For as long as the app runs, by series. Playing an episode and coming Back, or leaving the page and
  coming back to it, finds the same series open. Starting the app again finds every series folded. Nothing is saved to disk.
- **Selecting (FR-10).** A tap on the header keeps doing what it does today in select mode: it selects or clears every episode of the series,
  folded or not. In select mode the chevron is its own 44 dp target and only folds or unfolds. Long-press on an episode starts selecting, as
  today, which needs the series open.
- **Deleting (FR-10).** The header's delete and its confirm do not change. A series that loses its last episode leaves the list, as today. An
  episode that finishes downloading joins its series' total without unfolding it.
- **Unchanged.** The *Films* list, the *Downloading* block (a queue, so it stays one row per download), the storage bar, the order of
  everything (the slice 4 amendment) and the offline page. Seasons do not fold on their own inside an open series: a series is the unit the
  owner asked for, and a second level costs a tap on every visit.
- **Screen readers.** The header carries Compose's expand and collapse semantics and its state, so TalkBack reads it as collapsed or
  expanded in the phone's own language. No visible string is added.
- **No design round.** The folded state is the header already drawn in `78228352`, with one shipped glyph added. If the owner wants the
  folded row to look different from the header, that is a round, asked for on DEB-4891.

**Acceptance, added.**
- **25.** Online, with two episodes of one series downloaded, each episode row shows that episode's still with its number on top. The same
  episodes in flight mode show the saved stills. An episode the server has no still for shows the colour and the number.
- **26.** With two series downloaded, one of them with several episodes over two seasons, the page opens with each series as one row: the
  poster, the title, its season line with the episode count, and the size, and no episode below it. A tap shows its seasons and episodes. A second tap
  hides them. The other series does not move.
- **27.** Unfold a series, play one of its episodes, and press Back: the series is still open. Close the app completely and open it again:
  every series is folded.
- **28.** In select mode, a tap on a folded series' header selects all its episodes, and *Delete · {size}* names the series' size. A tap on
  its chevron unfolds it and changes no selection.
- **29.** TalkBack on a folded header reads the series and that it is collapsed, and offers to expand it.

**Proven in CI:** 25 to 28 in `DownloadsScreenTest` (`:ravilo-ui:desktopTest`), with a fake saved page and saved files. **QA on the
Pixel:** 25 online and in flight mode, 27, and 29.

## Amendment 2026-11-22: a season the admin has named is headed by that name (DEB-5321)

[An admin names a season](an-admin-names-a-season.md) (FR-8) changes the *Headings* rule of the 2026-11-10 slice 4
amendment, for one case. When the admin has named a season, a series line that names that season shows the admin's
name. So does that season's header. The name is taken from `Season.custom_name` when the episode is queued, and is kept
on the record, because Downloads works offline. A season with no admin name, and every record written before this
amendment, still reads `detail.season` + the number. No new string.

## Amendment 2026-11-24: one episode downloads from the series page's rail (DEB-3995)

FR-1 and FR-8 promise a Download control "for a film and for an episode". The phone has no episode page, though, and the first round did
not draw a control on an episode, so the only way to download one episode was *Download season*. Rannvá's round `186b256c`
(`design/incoming/2026-11-10-phone-episode-download/`, the directions document is the build's reference) drew it on the shipped rail. The
owner picked from its pictures on card `7bcb6576` (2026-11-10):
- the control goes **under the card**, at the end of the Watched toggle's line;
- *Download season* and *Shuffle* move to **their own row**;
- a tap on a download that is under way opens **a sheet with Pause and Cancel**.

This amendment changes FR-8 for an episode, FR-5 for a file that holds two episodes, and the phone's Episodes header. It clarifies FR-7's
*Paused*. Every FR not named here stands as written. It applies only on a phone whose config says `downloads` and to a viewer FR-2 allows.
Every other device, and that phone otherwise, keeps today's rail and header.

**FR-8, amended: an episode's control sits under its card** (owner).
- **The line under the card** becomes 320 × 44 dp, 6 dp below the card as today. The Watched toggle sits at its start and keeps its
  look. The download control sits at its end, flush with the card's right edge.
- **The card does not change.** Its picture, its text and its tap that plays all stay as they are. Nothing new is drawn on the
  picture: the downloaded mark of the 2026-11-09 amendment is still the only thing there. The card's body gets a **min-height of
  106 dp**, so a card with a one-line synopsis does not lift its line above its neighbours'.
- **The control** is 58 × 44 dp, radius 12, with a 1 px border and a 17 dp glyph at stroke 2.1. It is **icon-only**, so it has one width
  in every language, and the film page's width-per-language rule does not apply to it.

| Phase | The control shows | Colours |
|---|---|---|
| None | the arrow-into-a-line glyph | `--ink` on `rgba(255,255,255,.07)`, border `rgba(255,255,255,.16)` |
| Queued, waiting for Wi-Fi, a connection or the server | the clock glyph, one picture for every wait | `--ink-soft` on the resting fill |
| Running | *42 %*, 13 px Sora 600, tracking −.01em, over a fill the control's own width | fill `rgba(123,110,240,.38)`, number `--ink` |
| Paused | the same number, its fill drained | fill `rgba(255,255,255,.20)`, number `--ink` |
| Downloaded | the arrow-into-a-line, filled: the downloaded mark at control size | `#0a0c13` on solid `#f3f4fb`, no border |
| Failed | the warning triangle | `#f0c07a` on `rgba(245,181,66,.12)`, border `rgba(245,181,66,.55)` |

- **A tap** on *None* opens FR-3's quality sheet for that one episode. On *Downloaded* it offers Play and Delete, as on the film page, and
  Delete opens the delete confirm. On *Failed* it retries. On any other phase it opens the sheet below.
- **What a delete names.** `download.delete_one_confirm`'s `{title}` is the series and the code, *Nordvest · S01E03*, never the episode's
  own title, which alone does not say what is going. The running sheet's title is the same.
- **Screen readers.** The control's description is `download.episode_a11y` ("Download {code}") while there is nothing on the phone. In
  every other phase it is the code, then the word the film page's control shows for that phase: *Queued*, *n %*, *Downloaded* or *Retry*.

**FR-8, added: a download that is not at rest says where it is, on its card.**
- While an episode is queued, waiting for Wi-Fi, a connection or the server, paused or failed, the card's second line reads the
  word for it in place of what the line holds today. That is the air date, or on a newest-first series' card the line under its main
  label. The words are `download.queued`, `download.waiting_wifi`, `download.waiting_network`, `download.waiting_server`,
  `download.paused` and `download.failed`. It adds no line, draws nothing on the picture and takes no height.
- The line is 13 px, one line, ellipsised: `--ink-soft` for a wait or a pause, `#f0c07a` for a failure.
- A card at rest keeps today's line. At rest means nothing asked for, running (its control shows the number) or downloaded.
- **The server's reason is in the sheet, not on the card.** DEB-4256's reasons (`download.wait_full`, `download.wait_busy`,
  `download.wait_unavailable`) take two or three lines at the card's 292 dp in Danish and Faroese, and the card has one. So a card waiting
  for the server reads `download.waiting_server`. The reason, under the same rule DEB-4256 gives the title's page, is the first line of
  the sheet a tap on its control opens, wrapped on whole words and never cut. DEB-4256's own two places, the Downloads page row and the
  line under a film's action row, do not change.

**FR-8, added: a download under way can be paused or cancelled where it was started** (owner).
- A tap on a queued, waiting, running or paused episode control opens the sheet the film page's control already opens (DEB-4256). In
  order, it holds:
  - the server's reason, when the episode waits for the server;
  - `download.get_original`, when DEB-4256 offers it;
  - **Pause**, or **Resume** for a paused one;
  - **Cancel download**, `download.cancel_dl`, destructive.
- Cancel download removes the entry and frees what it had saved at once, as Cancel on the Downloads page does. There is no confirm, as
  there is none today.
- **The film page's sheet takes the same string** in place of `action.cancel`. In a confirm, *Cancel* means "do not do it". Here it means
  "stop and throw away what is saved", and one word cannot mean both. The Downloads page's round Cancel button keeps its label.

**FR-5 and FR-8, amended: a file that holds two episodes is one download.** The rail draws consecutive episodes that share a file as one
card (`MultiEpisodeCard`). That card gets **one** control, and so does its line, which keeps the group's Watched toggle at its start.
- It downloads the file once, recorded under the group's first episode. Every episode of the group reads that one phase, carries the mark
  and plays from it offline.
- *Download season* queues such a file once as well, not once per episode, and the season sheet's totals count it once.
- `MultiEpisodeCard` takes `downloaded`, as `EpisodeCard` does.

**FR-7, clarified: a paused download says *Paused*.** Acceptance 15 already requires it, and no string said it. A paused entry's status
line reads the new `download.paused` wherever a status line is drawn: the card above, the line under a film's action row, and the
Downloads page row. The film page's control itself is unchanged.

**The phone's Episodes header, amended** (owner).
- Today the header puts *Episodes*, the watched count, *Download season* and *Shuffle* on one row, about 438 dp of content. At 412 dp
  that cuts off *Episodes* in English and Faroese, and at 360 dp in all three languages.
- On the phone the header becomes two rows:
  - the title row, *Episodes · 2 / 8 watched*, as today;
  - below it, a **44 dp chip row** at the page's gutter: *Download season*, then *Shuffle*, 8 dp apart, each chip 36 dp tall as today.
- The row holds the chips the page has. A phone without `downloads`, or a viewer not allowed, gets *Shuffle* alone. A newest-first
  series, which has no Shuffle (DEB-2938), gets *Download season* alone. With neither chip there is no row.
- The TV and the desktops keep their header. Shuffle is a pill there.
- A season already fully on the phone keeps its *Download season* chip. FR-5's `download.season_have` already says so in its sheet. The
  round's `download.season_all` is not adopted.

**Strings.** Three added, in every Ravilo language. None names Jellyfin or a status code.

| Key | en | da | fo |
|---|---|---|---|
| `download.paused` | Paused | På pause | Á steðgi |
| `download.cancel_dl` | Cancel download | Afbryd hentningen | Strika niðurtakið |
| `download.episode_a11y` | Download {code} | Hent {code} | Tak {code} niður |

`download.waiting_network` comes from the first 2026-11-10 amendment, not from this round.

**Wire.** None. The episode's control uses FR-4's routes with the episode's id.

**Acceptance, added.**
- **30.** On the phone at 412 dp in English, every episode card on a season's rail has the control at the end of its line and Watched at
  the start, all eight lines on one baseline. A tap on a card's picture or text plays. A tap on the control opens the quality sheet with
  that episode's sizes. After confirming, the control fills with its percentage, and the Downloads page lists that one episode.
- **31.** With episodes queued, waiting for Wi-Fi, waiting for a connection, waiting for the server, paused and failed, each card's second
  line reads its word, and the cards at rest keep their air date. In Danish and Faroese at 360 dp every control has the same width, and
  no card grows.
- **32.** A tap on a running control opens a sheet with Pause and Cancel download. After Pause, the card reads *Paused* and the control
  keeps its number. After Cancel download, the control reads Download again, and the storage bar has the space back. A copy waiting for
  the server shows the server's reason first in that sheet.
- **33.** A tap on a downloaded episode's control offers Play and Delete. Delete asks *Delete Nordvest · S01E03? This frees 650 MB.*,
  naming the series, the code and the size.
- **34.** A card holding two episodes in one file has one control. Downloading it, or *Download season*, saves the file once: the Downloads
  page shows the file's size once, and both episodes carry the mark.
- **35.** On the phone's series page in English and Faroese, at 412 dp and at 360 dp, *Episodes* and its count show whole. *Download
  season* and *Shuffle* sit on the row below.
- **36.** A viewer whose download switch is off, a phone whose config has no `downloads`, and the TV, desktop and web clients see no
  control, today's line under each card and today's header.
- **37.** TalkBack on an untouched episode's control reads *Download S01E05*.

**Proven in CI:** 30, 31 and 34 to 36 in `SeriesEpisodesTest` (`:ravilo-ui:desktopTest`), with a fake downloads controller in each phase;
33's confirm text; the queue-once rule of 34 in `DownloadsControllerTest`. **QA on the Pixel:** 30, 31 and 32 with real downloads, 33, 35
at both widths, and 37.

## Amendment 2026-12-07: a series line counts its seasons in the plural (DEB-7881)

QA saw *2 season · 3 episodes* on the Downloads page on DEB-5949 (2026-12-01, lab phone). The 2026-11-10 amendment
(DEB-4071, *Headings*) told the series line to read `detail.season`, and that key is the singular label *Season*.
`DownloadsScreen.kt:572` puts the count in front of it, so the line reads *2 season*, *2 sæson* and *2 sesong*. The
episode half already picks `detail.episode` or `detail.episodes` by count.

**FR-9, the series line, amended.** When a series line counts its seasons, it reads `fd.season_one` for one season and
`fd.seasons` (`{n}`) for more than one. Both are lower-cased, as the line is today: *1 season*, *2 seasons*; *2
sæsoner*; *2 sesongir*. These are the keys DEB-5836 FR-5 added for Android TV's focus detail, and they ship in en, da
and fo. **No new string.**

- A series with one season the admin named keeps the 2026-11-22 amendment's name (DEB-5321). One unnamed season with a
  number keeps `detail.season` as its label (*Season 1*), because that is a label and not a count.
- The episode half is unchanged.
- **Wire:** none.

**Acceptance, added.**
- **38.** A downloaded series with episodes from two seasons reads *2 seasons · 3 episodes* in English, *2 sæsoner · 3
  episoder* in Danish and *2 sesongir · 3 partar* in Faroese. One season still reads its label, as before.

**Proven in CI:** 38, in `DownloadsScreenTest` (`:ravilo-ui:desktopTest`), which already builds a two-season series.

## Amendment 2026-12-22: the title page in tabs moves the film's control and the season's (DEB-10102)

The owner picked the phone's title page in tabs on 2026-12-22, beside today's phone page. The page is
[`a-title-page-on-the-tv-has-tabs-under-a-lean-hero.md`](a-title-page-on-the-tv-has-tabs-under-a-lean-hero.md), FR-18
to FR-20, and FR-19 there has the detail. Every FR not named here stands as written, and where it applies is unchanged:
a phone whose config says `downloads`, and a viewer FR-2 allows.

- **FR-8, the film page, amended.** The 2026-11-09 amendment's *Play · Download · My List* row and its width-per-language
  rule are replaced:
  - The row becomes FR-18's primary line (round 4, B, decision `5fcbecb2`): *Play*, then *My List*, *Download* and
    *More* as 52 dp icon buttons with no word. Play takes the width they leave.
  - The control is the line's second icon button, in the same five states: *Download*, *Queued*, *n %* (a filling
    ring), *Downloaded*, and *Retry*. It shows the glyph only, and the state's word is its spoken name.
  - *Downloaded* is the green arrow, not a tick, because the tick means *In My List* on the same line.
  - The percent, and the reason for a wait or a failure, are in the status line under the primary line, now 13 sp.
  - `download.not_allowed` stays where it is for a viewer FR-2 turns away.
- **FR-5, *Download season*, amended.** The 2026-11-24 amendment's own row for *Download season* and *Shuffle* goes:
  - *Download season* is a 44 dp round icon button with a 48 dp hit area, with a tray glyph, at the right end of the
    *Episodes* tab's season line, before Shuffle.
  - A screen reader names it by `download.season`.
  - What it does is unchanged.
- **FR-8, an episode, amended.** The 2026-11-24 amendment's line under a card is **320 × 48 dp**, not 44, so the
  control's hit area meets the 48 dp floor. The control, its phases and the mark are unchanged.

## Amendment 2026-12-22: a viewer who is switched off at launch is told so (DEB-10206)

QA on the title page in tabs (DEB-10200, leg 16) found that FR-2's line, `download.not_allowed`, appears only in a session
that started while the switch was on: the phone learns *no* from a `403`, and a viewer who is already switched off at
launch has `downloads: false` in the config, which an older server sends too. The title-page spec's acceptance 16 says
the film shows the line for such a viewer, so the config has to tell the two apart. Every FR not named here stands as
written.

- **FR-2, amended.** The config gains one optional field, `downloads_off: Boolean = false`, server-resolved per viewer
  like `downloads` and omitted at its default. It is `true` only when the server has the download routes **and** knows the
  operator switched this viewer's *allow media downloading* off. An unreadable policy sends neither field set (the control
  stays hidden and nothing is said), and an older server never sends it.
- **The line.** On an Android phone, the film page shows `download.not_allowed` under the primary line when the config says
  `downloads_off`, as well as after a `403`. It shows no *Download* button. The series page is unchanged: no *Download
  season*, no control under a card. `downloads` keeps its meaning, so an installed app that does not know
  `downloads_off` behaves as today.

**Acceptance, added.**
- **39.** `downloads_off` decodes to `false` from a config without it and round-trips as `true`; the server sets it only
  when the policy read is `false`.
- **40.** A phone with no download controller for the signed-in viewer but the config's `downloads_off` shows the film
  page's `download.not_allowed` line under the primary line and no Download button.

**Proven in CI:** 39 in `DownloadServiceTest` (`:linuxX64Test`); 40 in `PhoneTitlePageTest` (`:ravilo-ui:desktopTest`).
**QA on the Pixel:** DEB-10200 leg 16 with a viewer whose switch is off before the app starts.
