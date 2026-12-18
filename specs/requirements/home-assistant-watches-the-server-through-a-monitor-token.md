# Home Assistant watches the server through a monitor token

Task: DEB-8533

> Owner, 2026-12-14 (DEB-8526): *"the current user api stays. But we will add a monitor system api for
> jellystructure and then afterwards we will add a jellystructure home assistant integration that then can provide
> us jellystructure information in a nice manner without overflowing everything and maybe be jellystructure pushing
> events, instead of home assistant pulling."*
>
> Owner, 2026-12-14 (DEB-8533): *"For all non jellystructure/ravilo clients we can just provide a number, but for
> proper jellystructure clients, we can provide all information, like progress and what they are watching and which
> user etc."*
>
> Owner decisions on DEB-8533's card, 2026-12-14: push over a **WebSocket** from jellystructure (not MQTT);
> **`QA-` accounts are left out**; the integration lives **in this repo** under `home-assistant/`; the spec and the
> constitution amendment (§Authentication 8) are approved.

## Why

Home Assistant reads Jellyfin today through a third-party integration that polls as one user. It creates about a
hundred entities, and one of them rewrites ~10 KB of attributes about once a second while anything plays. On the
household's HA that was most of all live frontend traffic and most of the recorder database. HA really needs one
number: how many plays are running, which an automation uses to throttle seeding while people watch.

jellystructure already knows more than that, and knows it by push. It needs a credential that is no one's account and
can see the whole server read-only, plus an HA integration that turns it into a handful of small, stable entities.

## What exists, and stays as it is

- **Phase 111 API keys** (`jsk_`, `ApiKeyStore`): bound to one Jellyfin user, fenced to `/api/remote/**`. Phase 111
  said widening the surface would be *"a deliberate decision, not a default"*; this spec is that decision, and it
  takes a new credential instead of widening `jsk_`.
- **Phase 236 `/api/remote/events`**: per-user `device_status` stream. Unchanged.
- **The support seat token** (DEB-1508, constitution §Authentication 7): the pattern this token copies: hashed,
  revocable in one click, judged before every other branch, an allowlist, 403 outside it.
- **Phase 304 Playing now** (`SessionPublisher.adminList`, cookie only): the source of Ravilo plays here.
- **`/api/health`** (open, counts only, phase 238) and **`/api/scan/status`**: the sources of the summary.

## Part 1: the monitor API

### The credential

- **FR-1 Monitor token.** An admin creates a monitor token on Settings ▸ API keys, under its own heading *Monitor
  tokens*, with a name. The plaintext `jsm_` + 32 random bytes (base32) is shown **once**; only `sha256Hex` is stored,
  in a new table `monitor_token` (`id`, `name`, `token_hash`, `created_at`, `created_by`, `last_used_at`,
  `revoked_at`, `revoked_by`) in the next migration. Several may be live at once. The list shows name, created, last
  used and *Revoke*.
- **FR-2 Revoke.** Revoking takes effect on the next request and closes that token's open monitor sockets within 1 s
  with close code 4401. The row stays, marked revoked.
- **FR-3 Fence.** `AuthPlugin` judges every request on `/api/**` and `/ws` carrying `Authorization: Bearer jsm_…` as
  a monitor call, **before every other branch**, the open paths and `/api/health` included (as the seat token's
  FR-3). Unknown or revoked → 401 `monitor_token_invalid`. Any path outside FR-4 → 403 `not_for_monitor`: `/ws`,
  `/api/tv/**`, `/api/remote/**`, every admin route and `/api/health/full` included. A monitor call never falls
  through to the cookie branch; the monitor routes accept nothing but a `jsm_` bearer. **The token rides the
  header only, never a query string**, on the socket too (FR-R293-7: the proxy logs URLs). A monitor token is never
  set as a cookie and is never an admin session.
- **FR-4 Allowlist, read-only.** Exactly `GET /api/monitor/summary`, `GET /api/monitor/sessions` and the WebSocket
  upgrade `GET /api/monitor/events`. Any other method on these paths → 405. The token changes nothing and makes no
  Jellyfin call on its own behalf.
- **FR-5 Rate limit.** At most 60 HTTP requests a minute per token (429 with `Retry-After`) and at most 4 open sockets
  per token (the 5th → 429 before the upgrade), on the existing limiter.
- **FR-6 Audit.** Creating and revoking a token is written to the Activity log under `security`. `last_used_at` is
  written at most once a minute.

### Two kinds of play

- **FR-7 Ravilo plays in full, other clients as a number.**
  1. **Ravilo plays**: every live R368 `playback_session` (`SessionPublisher.adminList`, the source of Playing now)
     **plus** Live TV through `LiveViewing`. Each is a session with every FR-9 field.
  2. **Other Jellyfin clients**: the number of Jellyfin sessions carrying a `NowPlayingItem`, paused included, read
     with the machine token (§Authentication 6), **excluding every session whose `DeviceId` is a Ravilo device's**
     (already counted in 1). Only `other_playing` and `other_transcoding` (sessions with `TranscodingInfo`) leave the
     server. Never a user, device, title or position for these.

  `playing` = (1) + (2), paused included.
- **FR-8 Watching Jellyfin by push** (kind 2 only). The backend holds **one** Jellyfin WebSocket on the machine token
  as device `jellystructure-monitor` and sends `SessionsStart` with interval `0,2000`; from each `Sessions` message it
  keeps only FR-7 (2)'s two counts. While that socket is down it reads `/Sessions?ActiveWithinSeconds=600` every 10 s
  until it is back. The socket is separate from `JellyfinSessionBridge` and outside its cap of 16. It runs only while a
  monitor socket is open or a monitor GET was served in the last 5 minutes: an unmonitored server does no extra work.
- **FR-9 A Ravilo session** (mapped from `AdminSessionRow`):

  | field | value | from |
  |---|---|---|
  | `id` | stable per play | `id`, or the Live TV play id |
  | `user` | display name | `ownerName` |
  | `device` | device name | `targetName` |
  | `device_kind` | `tv` · `phone` · `web` · `desktop` · `cast` · `speaker` | `targetKind` |
  | `kind` | `movie` · `episode` · `music` · `audiobook` · `live_tv` · `other` | `kind` |
  | `title` | one line: the film, `Series · S2E5 · Episode`, `Artist · Track`, the channel | `title` + `subtitle` |
  | `state` | `playing` · `paused` · `buffering` | `state` |
  | `progress_pct` | 0–100 in **steps of 5**; null for Live TV | `positionMs` / `durationMs`, rounded down |
  | `transcoding` | bool | a jellystructure encoder job serves this play |
  | `started_at` | ISO time | `createdAt` |

  Exact `position_ms` and `duration_ms` appear **only** in `GET /api/monitor/sessions`, never in a pushed frame.
- **FR-10 QA accounts.** `QA-` users are left out of everything the monitor returns or counts, both kinds, as in
  Playing now (FR-304-10).
- **FR-11 Clients.** `clients` = distinct devices with a Jellyfin session active in the last 10 minutes or an open
  `/api/tv/events` socket, QA excluded. A number, never a list.

### The routes

- **FR-12 `GET /api/monitor/summary`.**
  ```json
  { "rev": 1842,
    "server": { "status": "ok", "version": "…", "jellyfin_version": "…", "jellyfin_reachable": true },
    "playing": 3, "ravilo_playing": 2, "ravilo_paused": 1, "other_playing": 1,
    "transcoding": 1, "other_transcoding": 0, "clients": 7,
    "scan": { "running": false, "step": null, "next_run": "2026-12-15T03:00:00Z" } }
  ```
  `ravilo_paused` is the paused part of `ravilo_playing`. `transcoding` counts both kinds. `server.status` is `ok` ·
  `degraded` · `down`, from `/api/health`'s own checks (`degraded` = a gate is shedding load or Jellyfin is
  unreachable), never from `/api/health/full`. `rev` rises by one on every change to the summary or the session list.
- **FR-13 `GET /api/monitor/sessions`.** `{ "rev", "sessions": [FR-9 + position_ms, duration_ms], "other_playing" }`,
  newest first. Ravilo plays only; other clients are the count.
- **FR-14 `GET /api/monitor/events` (WebSocket).**
  - **On connect** the first frame is `{"type":"snapshot","rev","summary":{FR-12},"sessions":[FR-9]}`: a client that
    reconnects has the whole state without another call.
  - Then, each with `rev`: `session_started {session}`; `session_changed {id, changes}` when an FR-9 field changes
    (`progress_pct` crossing a 5 % step, `state`, `title`, `transcoding`); `session_ended {id}`; `summary {FR-12}`
    when any summary field changes (this is the only way other clients' plays show).
  - **Coalescing:** the changes of one 1-second window go out as one `{"type":"batch","rev","events":[…]}` frame, or
    as the single event when there is one. A position move inside one 5 % step sends **nothing**.
  - Ping every 30 s (the existing Ktor setting). A client 3 frames behind is sent a fresh `snapshot` instead of the
    backlog.
  - Close codes: 4401 revoked, 4429 too many sockets, 1012 server restarting.
- **FR-15 Wire.** `@Serializable` DTOs in `src/commonMain/kotlin/dev/jellystructure/model/Monitor.kt`, snake_case.
  Changes are additive once shipped; the Python client ignores unknown keys.
- **FR-16 Documentation.** `specs/plan.md`'s API routes section gains the `/api/monitor/**` contract (as FR-236-12 did
  for `/api/remote/**`): issuing a token, the three routes, the frames, a `curl` and `websocat` example. The *Monitor
  tokens* card on Settings links to it.

## Part 2: the Home Assistant integration `jellystructure`

- **FR-17 Where.** `home-assistant/custom_components/jellystructure/` in this repo, so the wire and its only client
  change in one commit. Installed by copying the folder into HA's `custom_components/`. No HACS in v1.
- **FR-18 Tests.** `pytest` with a pinned `pytest-homeassistant-custom-component`, run in Docker
  (`home-assistant/Dockerfile.test`) and as a CI job, against a fake jellystructure socket (an aiohttp test server).
- **FR-19 Config flow.** Asks for the server URL and a monitor token, nothing else; validates with
  `GET /api/monitor/summary` (401 → *token not valid*, unreachable → *cannot connect*). Unique id = the URL. No YAML.
  Reauth starts on a 401 or a 4401 close.
- **FR-20 Push, `iot_class: local_push`.** One `aiohttp` WebSocket to `/api/monitor/events`, `Authorization: Bearer`
  header. Every connect applies the `snapshot` as the whole truth. It never polls. Reconnect backs off 1, 2, 5, 10,
  30, 60 s with jitter, capped at 60 s, reset after a minute connected. While disconnected every entity but
  `connected` is `unavailable`, until the next snapshot. An HA restart and a jellystructure restart (1012) both end
  in a fresh snapshot.
- **FR-21 Seven entities, on one device "jellystructure"** (model = server version):

  | Entity | State | Class |
  |---|---|---|
  | `sensor.jellystructure_active_sessions` | `summary.playing` | `state_class: measurement`; attributes `ravilo`, `other`, `paused` (ints) |
  | `sensor.jellystructure_transcodes` | `summary.transcoding` | `measurement` |
  | `sensor.jellystructure_clients` | `summary.clients` | `measurement` |
  | `sensor.jellystructure_now_playing` | the newest Ravilo play's title, else `idle` (cut to 255) | none; attributes `user`, `device`, `progress_pct`, all in `_unrecorded_attributes` |
  | `binary_sensor.jellystructure_library_scan` | on while a scan runs | `running`; attribute `step` |
  | `binary_sensor.jellystructure_problem` | on when `server.status` ≠ `ok` | `problem` |
  | `binary_sensor.jellystructure_connected` | the socket is up | `connectivity`, `entity_category: diagnostic` |

  No entity carries a list, an exact position, or an attribute over 1 KB.
- **FR-22 Detail on demand.** Action `jellystructure.get_sessions` (`SupportsResponse.ONLY`) calls
  `GET /api/monitor/sessions` and returns the Ravilo plays, exact positions included, plus `other_playing`. Nothing is
  stored.
- **FR-23 Bus events.** For Ravilo plays: `jellystructure_session_started` and `jellystructure_session_ended` with
  `{user, device, kind, title}`. Pause, resume and progress are not fired; other clients fire nothing.
- **FR-24 No per-user or per-device entities** in v1. When an automation needs one, it is a later opt-in.
- **FR-25 No frontend resource**: no Lovelace resource, card or static path.
- **FR-26 Diagnostics.** `diagnostics.py` returns the last snapshot with users and titles redacted, the reconnect
  count and the last close code.

## Acceptance

1. With a fake Jellyfin `Sessions` payload, `playing` equals the count of sessions with a `NowPlayingItem`, paused
   included and idle ones not, plus Live TV; a Ravilo device's Jellyfin session is counted once. (FR-7)
2. No byte of the monitor's output names a non-Ravilo session's user, device or title. (FR-7)
3. A `QA-` user's play changes nothing the monitor returns. (FR-10)
4. A `jsm_` token gets 403 on `/ws`, `/api/tv/events`, `/api/remote/devices`, `/api/health/full` and an admin route;
   401 once revoked; it is refused in a query string and as a cookie. A cookie, a device token and a `jsk_` key get
   401 on `/api/monitor/**`. (FR-3, FR-4)
5. Revoking closes an open monitor socket with 4401 within 1 s. (FR-2)
6. The first frame on connect is a `snapshot`. A position move inside a 5 % step sends nothing; crossing it sends one
   `session_changed`; a pause sends one; three changes within one second arrive as one `batch`. (FR-14)
7. The 61st request in a minute gets 429; the 5th socket gets 429. (FR-5)
8. HA: the config flow handles OK, 401 and unreachable; a snapshot builds all seven entities; a disconnect makes them
   `unavailable` and the next snapshot restores them; 4401 starts reauth; `get_sessions` returns positions; no
   attribute serialises above 1 KB. (FR-19–FR-22)

## Out of scope

Any change to `/api/remote/**`, `jsk_` keys or `/api/tv/**`; control of any kind through the monitor token; MQTT;
per-user entities; a dashboard card; HACS; remote-versus-LAN counts. The switch-over of the household's HA from the
old integration is an estate task (DEB-8526), not a build task.

## Amendment 2026-12-18 (DEB-9176): every Ravilo play, with its user

> Owner, 2026-12-18 (DEB-8526): *"Lets improve it a bunch. We want to have proper overview of each active session and
> it can be many and have information about which user as well"*
>
> Owner decisions on DEB-9176's card, 2026-12-18: **one sensor with a list** (not an entity per device or per user);
> plays in other Jellyfin apps **stay a number** (FR-7 unchanged); **`now_playing` is retired**; this amendment is
> adopted.

**Why.** FR-21's `now_playing` showed only the newest Ravilo play, so with two at once its state followed whichever
began last. On 2026-12-18 it went *an episode → another episode → a film (26 s) → the episode again* in six minutes,
and nothing showed that two screens were playing. The socket already sends every play with its user (FR-9, FR-14);
the integration kept only one.

**The API is unchanged.** FR-9's fields and FR-14's frames carry everything below, and the server already lists plays
newest first. This amendment is integration-only: no backend change, no new wire field, no new event.

- **FR-27 One sensor lists every Ravilo play.** `sensor.jellystructure_sessions` ("Sessions"), on the jellystructure
  device.
  - **State:** the number of Ravilo plays, paused included, an int with `state_class: measurement`. It equals
    `active_sessions`' `ravilo` attribute, and is `0` when nothing plays.
  - **Attribute `sessions`:** one object per play, **newest first** by `started_at` (FR-13's order), so a row never
    moves because another row changed. Each object has exactly FR-9's `user`, `device`, `device_kind`, `kind`, `title`,
    `state`, `progress_pct`, `transcoding` and `started_at`, and nothing else: no `id`, `position_ms` or `duration_ms`.
    `user` and `device` are cut at 64 characters; `title` stays as sent (at most 200, the backend's `TITLE_MAX`).
  - **At most 20 rows.** Attribute `more` is how many plays were left out, `0` when none were.
  - `sessions` and `more` are in `_unrecorded_attributes`.
- **FR-28 It writes only at FR-14's change points.** The integration writes the sensor at most once per frame it
  receives (a `batch` is one write), and only when the list it would show differs from the last one written; a
  `summary`-only frame writes nothing here. The server already sends nothing for a move inside one 5 % step.
  - **Rate.** A play costs one write per 5 % step plus one per `state`, `title` or `transcoding` change: about one
    every 66 s for a 22-minute episode, one every 4½ min for a 90-minute film, and one every 9 s for a 3-minute song
    (the busiest).
  - **Size per open app.** Each write sends the whole `sessions` attribute to every open app: about 220 B a row,
    20 rows ≈ 9 KB at worst. Three plays come to about 0.7 KB a write and about 2 KB a minute, roughly 300 times less
    than the replaced integration's ~10 KB a second.
  - **Recorder.** One `states` row per write; its recorded attribute set is constant and stored once.
- **FR-29 `now_playing` is retired.** The entity is no longer created. On setup the integration removes the registry
  entry whose unique id is `{entry_id}_now_playing`, so it does not linger as *no longer provided*. FR-21's table
  keeps seven rows: `sessions` takes `now_playing`'s place.
- **FR-30 An overview from stock cards.** `home-assistant/dashboard/jellystructure.yaml` is one card to paste into a
  dashboard, made only of stock cards. It is configuration, not a frontend resource: FR-25 holds.
  - A `grid` of four `tile` cards: `active_sessions`, `transcodes`, `library_scan`, `problem`.
  - Under it one `markdown` card titled **Playing now**. Per row of `sessions`, two lines: **`user`** · `device`; then
    a state mark (▶ playing, ⏸ paused, ⏳ buffering), `title` · `progress_pct` % (`live` when it is null), and
    ` · transcoding` when true.
  - Then *…and `more` more* when `more` > 0, and *+ N on other Jellyfin apps* when `active_sessions`' `other` > 0.
    With nothing playing the card reads *Nothing is playing.*
  - `home-assistant/README.md` shows how to paste it and gives two automation templates:
    *is X watching*:
    `{{ state_attr('sensor.jellystructure_sessions','sessions') | selectattr('user','eq','X') | list | count > 0 }}`;
    *what is on Stue TV*:
    `{{ state_attr('sensor.jellystructure_sessions','sessions') | selectattr('device','eq','Stue TV') | map(attribute='title') | first | default('nothing') }}`.
- **FR-21, amended.** *"No entity carries a list, an exact position, or an attribute over 1 KB"* now reads: no entity
  carries an exact position; the only list is FR-27's `sessions`, unrecorded and at most 20 rows; every other attribute
  stays ≤ 1 KB.
- **FR-24 stands.** Still no per-user or per-device entities: an automation asks FR-27's list or listens for FR-23's
  events. **FR-7 stands:** other Jellyfin clients are `active_sessions`' `other`, a number.
- *Out of scope*'s "a dashboard card" means a custom card: FR-30's stock-card YAML is in scope.
- The integration's version becomes **1.1.0**.

### Acceptance, added

9. A snapshot with three plays (one paused, one Live TV, one transcoding) makes `sessions` `3` with three rows,
   newest first, each with exactly the nine FR-9 keys. (FR-27)
10. Twenty-five plays give 20 rows and `more` = 5; with every title at 200 characters and every user and device at 64,
    the serialised attribute stays ≤ 10 KB. (FR-27)
11. A progress `session_changed` causes exactly one `state_changed` for `sessions`; a `batch` of three changes causes
    one; a `summary`-only frame causes none. (FR-28)
12. `sessions` and `more` are in `_unrecorded_attributes`. (FR-27)
13. Setting up 1.1.0 over a 1.0.0 entry with a `now_playing` registry entry leaves no
    `sensor.jellystructure_now_playing`, and leaves `active_sessions`' unique id, state and attributes unchanged. (FR-29)
14. FR-30's markdown template, rendered by HA's template engine against stand-in states for 0 plays, 1 play, and
    3 plays + 1 other, gives the lines FR-30 names, Live TV's `live` included. (FR-30)

Stand-in data in tests and examples is invented (users `Parent`, `Child`; devices `Stue TV`, `Phone`; titles
`Example Show · S1E2`, `Example Film`). No library title goes into the repo.

## Amendment 2026-12-18 (DEB-9220): 1.1.1 — a deprecated lookup, and named tiles

Found installing 1.1.0 in the household's Home Assistant (2026.12.2), which logs that `device_registry.async_get_device`
"will stop working in Home Assistant 2027.8.0".

- **FR-31 No deprecated registry lookup.** Keeping the device's `model` at the server version (FR-21) finds the device
  with `device_registry.async_entries_for_config_entry(registry, entry.entry_id)`, not `async_get_device`: an
  identifier is no longer unique across config entries. Setup and a version change log no `homeassistant.helpers.frame`
  warning for `jellystructure`.
- **FR-30, amended: named tiles.** Each of the four tiles carries a `name:`, because a tile otherwise shows the
  device-prefixed friendly name and a phone cuts it to "jellystructure Acti…": **Active sessions**, **Transcodes**,
  **Library scan**, **Server problem**.
- The integration's version becomes **1.1.1**.

### Acceptance, added

15. With `DeviceRegistry.async_get_device` made to raise, a server version change still updates the device's
    `model`, and the log carries no `async_get_device` or `homeassistant.helpers.frame` line. (FR-31)
16. The dashboard's four tiles carry the names above, in order. (FR-30)

## Amendment 2026-12-18 (DEB-9226): a picture for each play

> Owner, 2026-12-18 (DEB-8526), about the Jellyfin tab's *Now playing* list: *"maybe shown with images as well"*.
>
> Owner decisions on DEB-9226's card, 2026-12-18: films and series show the **poster**; a play with no picture shows
> **its kind's icon**; the amendment is adopted. On how the phone gets the picture, rejecting a link to jellystructure's
> open image paths: *"please do something proper and secure. Maybe require the api token, so you can just request the
> image from jellystructure via it's media item id and image type (poster etc) and then we get it"*.

**Why.** The server knows each play's picture (`AdminSessionRow.artwork`, the one Playing now draws), but FR-9 leaves it
out, so the integration and its card have nothing to show.

**How the phone gets it.** Two fenced hops, and no jellystructure URL ever reaches the phone:

1. The integration asks jellystructure for the picture by **type and id**, with the monitor token in the header
   (FR-33). That route serves only the pictures of what plays now, so the token cannot page through the library.
2. HA serves it to the card from its own authenticated view (FR-35), through a path that HA signs for one hour
   (FR-36). HA's own auth checks the signature, so an `<img>` needs nothing else, and the picture loads wherever the
   HA app loads, on the LAN or off it.

The monitor token stays in the integration and in a header (FR-3 holds). The open `/api/tv/image/**` paths are neither
used nor changed.

- **FR-32 `image` on the wire.** `MonitorSession` and `MonitorSessionDetail` gain `image`: `{"type", "id", "v"}`, or
  null. It is additive (FR-15): a 1.1.x integration ignores it, and a 1.2.0 integration on an older server shows the
  icons.

  | `kind` | `type` | `id` |
  |---|---|---|
  | `movie` | `poster` | the film's media item id |
  | `episode` | `poster` | the **series'** media item id. Not the episode still, whose path carries the file's name |
  | `music` | `album` | the album id |
  | `audiobook` | `audiobook` | the book id |
  | `live_tv` | `channel` | the channel id |
  | `other` | null | |

  - `v` is the picture's version: the value the apps' `?v=` carries, or null when there is none. A changed picture is
    a new `(type, id, v)`.
  - `image` is null when there is no such picture: an album with no cover, a channel with no logo, a poster not on
    disk, or a play stored before its Cast card existed (DEB-8622 FR-5's `posterUrl` names the film and series poster).
  - **FR-7 and FR-10 stand.** Other Jellyfin clients are two numbers and have no field for a picture. `QA-` plays are
    left out entirely, so their pictures are not served either (FR-33).
- **FR-33 `GET /api/monitor/image/{type}/{id}`.** FR-4's allowlist gains this fourth route: `jsm_` bearer header only,
  any other method 405. FR-3 is unchanged, so the token is never accepted in a query string or a cookie, and a cookie,
  a device token or a `jsk_` key gets 401.
  - **It serves only what plays now.** The route answers only for a `(type, id)` that is the `image` of a session the
    monitor shows, or showed within the last 5 minutes (a fetch in flight as a play ends). Anything else gets 404
    `not_playing`, which is also the answer for an id that does not exist, so the answer does not reveal what the
    library holds.
  - **Thumbnail size:**
    - A poster at the route default of 320 px wide, which the pipeline has already pre-sized.
    - An album or book cover at 320 px wide.
    - A channel logo as stored.

    The bytes come through the artwork service's existing cache, so posters cost no new resize. The content type is
    the picture's own: JPEG, or PNG for a logo.
  - **Caching:** `Cache-Control: private, max-age=86400` and an `ETag`; `If-None-Match` gets 304.
  - **Its own budget:** 120 requests a minute per token, separate from FR-5's 60, so a screen of pictures never
    starves `summary`. Over the budget gets 429 with `Retry-After`.
- **FR-34 It changes with the play.** FR-14's change points gain `image`: `session_changed`'s `changes` carries it when
  it differs. In practice it moves together with `title` (the next episode, the next track), in the same frame, so it
  adds no frames.
- **FR-35 HA serves the picture behind its own auth.** The integration registers one HA API view,
  `GET /api/jellystructure/image/{entry_id}/{key}`, with `requires_auth = True`.
  - **The key is opaque:** the first 16 hex characters of the SHA-256 of `entry_id`, `type`, `id` and `v`. No item id
    appears in an HA URL.
  - **It answers only for a row in `sessions`.** It serves a `key` only while that row is in the sensor's `sessions`;
    otherwise it returns 404.
  - **Fetching:** on a cache miss the view fetches FR-33 with the monitor token in the header. Concurrent requests for
    one key share a single fetch. If jellystructure answers 404, the view answers 404. On a 429 or no answer, it
    answers 503.
  - **Memory cache only:**
    - at most 40 pictures;
    - a picture over 512 KB is refused (404);
    - a picture is dropped 10 minutes after its row leaves `sessions`.

    Nothing is written to disk or the recorder, and nothing is fetched for a row until a browser asks for it.
  - **Caching:** the response carries `Cache-Control: private, max-age=3600`.
- **FR-36 Each row carries a signed path.** Each FR-27 row gains a tenth key, `image`: the HA-relative path
  `/api/jellystructure/image/{entry_id}/{key}?authSig=…`, or null when FR-32's `image` is null.
  - **Signing:** the path is signed with HA's own `homeassistant.components.http.auth.async_sign_path`
    (`use_content_user=True`), valid for **one hour**. HA's auth middleware checks it.
  - **Re-signing:** when the earliest signature in the list has under 10 minutes left, the integration re-signs every
    row in one write. That is at most one extra write every 50 minutes while something plays, and none when idle. An
    HA restart re-signs too, because HA's signing secret does not survive a restart.
  - **If a URL leaks:** a logged URL works for at most an hour, and only while its play is in the list. It yields one
    thumbnail. It never carries the monitor token.
  - **Size:** about 350 B more per row, inside the unrecorded `sessions` attribute. Acceptance 10's bound becomes 18 KB
    for 20 rows. Three plays add about 1 KB per write. Otherwise writes are unchanged (FR-28): a picture changes only
    with a field that already writes.
  - **FR-25, amended:** still no Lovelace resource, card or static path. This one authenticated API view is the
    integration's only HTTP surface.
- **FR-37 The card shows it.** In FR-30's *Playing now*, each row becomes a two-cell table row:
  - **Left cell:** the picture, 48 px wide, its height following the picture (a poster is about 72 px tall, a cover or
    a logo less).
  - **Right cell:** FR-30's two lines, unchanged.
  - **No picture:** with `image` null the left cell holds the kind's icon (`<ha-icon>`):

    | `kind` | icon |
    |---|---|
    | `movie` | `mdi:movie` |
    | `episode` | `mdi:television-classic` |
    | `music` | `mdi:music` |
    | `audiobook` | `mdi:book-open-variant` |
    | `live_tv` | `mdi:television` |
    | `other` | `mdi:play-circle` |
- The integration's version becomes **1.2.0**.

### Acceptance, added

17. A film, an episode, a track, a book and a Live TV play in the stand-in store give `image` as in FR-32's table,
    the episode's carrying the series' id. An album with no cover and a channel with no logo give null. No `image`
    carries a file name. (FR-32)
18. With the `jsm_` header:
    - a current play's picture answers 200 with its content type and `Cache-Control: private`, and `If-None-Match`
      answers 304;
    - an existing item that is not playing answers 404;
    - a play that ended 4 minutes ago answers 200, and one that ended 6 minutes ago answers 404;
    - a `QA-` play's picture answers 404;
    - `POST` answers 405;
    - the 121st image request in a minute answers 429, while `summary` still answers 200.

    With no header, a cookie or a `jsk_` key the route answers 401, and the token in a query string is refused as
    FR-3 says. (FR-33)
19. The next episode starting on the same play sends one `session_changed` carrying both `title` and `image`; a move
    inside one 5 % step still sends nothing. (FR-34)
20. HA, against the fake jellystructure:
    - A snapshot with three plays gives rows with exactly ten keys, each `image` a signed `/api/jellystructure/image/…`
      path or null.
    - The view answers 200 with the fake server's bytes for that path. Three requests for one key cause one upstream
      fetch, and that fetch carries the token in the header and nowhere else.
    - The path without `authSig`, or with an expired one, answers 401. A key not in `sessions` answers 404.
    - 20 rows at FR-27's maxima serialise to ≤ 18 KB.

    (FR-35, FR-36)
21. With the clock moved on 50 minutes, one `state_changed` re-signs every row; with nothing playing, moving the clock
    writes nothing. (FR-36)
22. FR-37's template, rendered by HA's template engine against stand-in states, gives an `<img>` with the row's `image`
    for a play that has one and the kind's `<ha-icon>` for one that doesn't, with FR-30's lines unchanged. (FR-37)
23. On a throwaway HA, a phone-width and a desktop-width screenshot of the card show the pictures for two plays and the
    icon for one without. (FR-37)

Stand-in data stays invented, as in DEB-9176's amendment, and a stand-in picture is a generated plain image, never one
from the library.
