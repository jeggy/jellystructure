# Phase R370 — One *Play on…* list: start on any place, join or start new

## Scope

Written 2026-10-03 (design-authored) and dev-reviewed 2026-10-04 (see the end: the backend can't load a Cast device,
so only the Android and desktop apps start on one, and the app's own discovery is half the list; books never cast).
Phase 3 of R368's six. Depends on R368 and R369. Designs: `Playback Sessions - Directions.html` §B3 (one *Play on…*
list) and §B6 (join-or-new moments). Amended 2026-10-12 (DEB-781, FR-R370-7/8), 2026-11-16 (DEB-4765,
FR-R370-9/10), 2026-12-07 (DEB-7879, FR-R370-11), 2026-12-08 (DEB-7917, FR-R370-12), 2026-12-19
(DEB-9339, FR-R370-13) and 2026-12-23 (DEB-10345, FR-R370-14).

## Requirements

**FR-R370-1 — One list of places, from the server.** `GET /api/tv/targets` → `[Target { id, kind, name, icon,
capabilities { video, audio, display }, busy: SessionRef?, reachable }]`. It merges Ravilo devices with an events
socket open and Cast receivers (each scanning app reports what it finds, and so does the backend; report §4.4).
**Single places only** (owner, 2026-10-03): no group, *whole house* or *everywhere* entry — a speaker group the
household made in the speakers' own app is left out too. More rooms are added after starting (R371). The server removes duplicates. Every *Play on…* sheet and popover shows this list. Today's phone-only
discovery list becomes a fallback for when the server can't be reached.

**FR-R370-2 — Four tiers, in this order** (canvas §B3):

1. **This device** (*This phone* / *This Mac* / *This computer*).
2. **Playing now**: places with a session, each showing what it plays.
3. **Free places**: TVs and displays first, then speakers, by name.
4. **Unreachable**: last seen within 24 h, dimmed, with *Not reachable*. They can't be picked.

The list depends on the kind: film and episode list only `video` places, music and books list all of them. A place that
can't play this kind is absent, not greyed. The iPhone keeps R324's footnote and its own rules.

**FR-R370-3 — Starting on a place.** `POST /api/tv/sessions { target_id, items, index, start_ms, options }` creates
the session (FR-R368-1) and tells the target to load it. An app target gets a `session_load` event; a cast target is
loaded by the backend through its channel. If the backend can't load a receiver itself, the sending app loads it and
attaches. The session starts as `starting`, and the app opens the remote straight away.

**FR-R370-4 — A place that is busy always asks (owner, 2026-10-04)** (canvas §B6). Choosing a place that already
has a session opens an inline choice on that row, **every time** (never remembered, no *Remember* switch):

- **Play {title} here instead.** The current session there ends at its position (a paused film keeps its resume point
  as today), and a new one starts.
- **Cancel.**

There is **no *Add to what's playing*** — adding to a queue stays in the song menu (*Play next*, R322). The same
always-ask applies when the viewer presses Play on something of the same kind already playing for them elsewhere
(music while their music plays on Stue; an episode of a series playing on a TV): *Play there instead* or *Play here*
(the other keeps playing). On someone else's session, *Play here instead* is offered only when 304's switch is on, and
reads *Stop {person}'s {title} and play here?*. A place busy outside Ravilo keeps R324's *Stop Spotify and play here?*.

**FR-R370-5 — Starting a second session is just starting one.** Picking a free place while something plays elsewhere
creates a **new** session. The other one keeps playing, and the bar now shows +1 (FR-R368-8). There's no "you already
have one" warning.

**FR-R370-6 — Strings** × en · da · fo (drafts):

| Key | en | da | fo |
|---|---|---|---|
| `target.playing_now` | Playing now | Spiller nu | Spælir nú |
| `target.free` | Free | Ledige | Leys |
| `target.unreachable` | Not reachable | Kan ikke nås | Fæst ikki samband við |
| `target.replace` | Play {title} here instead | Afspil {title} her i stedet | Spæl {title} her í staðin |

## Acceptance

1. With nothing playing, Eyð's Pixel *Play on…* lists This phone · Stue · Gæsteværelse · Kontor · Soveværelse TV, and
   nothing that plays on several places at once. *(Tests: `PlaybackTargetsTest`, `PlayOnListTest`, `PlayOnSheetTest`.)*
2. *Cannery Lights* plays on Stue, and she picks Stue for another album. The row asks *Play … here instead / Cancel*
   — no *Add*. She does it again a minute later and is asked again. *(Tests: `BusyChoiceTest`, `PlayOnSheetTest`. Exception, owner decision 2: no question while this app holds that session's Cast link.)*
3. She starts *Sommeren ’92* on Soveværelse TV from the MacBook. Stue keeps playing, and the capsule shows **+1**. *(Test: `PlaybackStartIntegrationTest`.)*
4. Kontor is switched off. It shows *Not reachable* at the bottom and can't be picked. *(Tests: `PlaybackTargetsTest`, `PlayOnListTest`, `PlayOnSheetTest`.)*

## Taken as leans

- Four tiers in this order. Unreachable places listed for 24 h.

## Decided by the owner (2026-10-03)

- **No cast-everywhere button.** *Play on…* lists single places only; you pick one, then add another (R371).
- **2026-10-04: a busy place always asks, never offers *Add*** (FR-R370-4).

## Tests

Written against the reviewed design and the owner's decisions: the family lives under `/api/tv/playback/…`; the server
never assumes it is on the speakers' network, so a speaker is launched by **relay** (`cast_relay_load` to a connected
Android or desktop app that reports seeing it); no question while this app holds the busy session's Cast link;
*Not reachable* lists only TVs, displays and speakers seen in 24 h; books never list a Cast place.

Paths as in R369: **B** backend `linuxX64Test` (`…/dev/jellystructure/tv/`), **S** `:shared` `commonTest`, **U**
`ravilo-ui` `commonTest`, **R** `ravilo-ui` `androidUnitTest` (Robolectric), **D** `ravilo-ui` `desktopTest`.

**1. Pure decisions**

- `PlaybackTargetsTest` (**B**, new) — on `buildTargets(devices, sockets, castReach, sessions, viewer, nowMs)` in a new
  `tv/PlaybackTargets.kt` (FR-R370-1/-2, review items 6, 7, 12; owner decisions 1 and 3):
  - `` `a Ravilo app is a place only while it holds its socket` ``.
  - `` `an app holding its socket only for music is not a video place` ``.
  - `` `plays= decides what an app plays and the web app is not a music place` ``.
  - `` `a cast receiver plays video and audio and a cast-audio one plays audio` `` (from `platform`).
  - `` `a Cast device seen by a relay app on the same public address is a free place` `` (`isNearby`, R368 owner
    decision 2).
  - `` `a Cast device no online relay app sees is Not reachable with its reason` ``.
  - `` `Not reachable is screens and Cast devices seen in the last 24 h and never a Ravilo app` ``.
  - `` `a place seen 25 h ago is not listed` ``.
  - `` `busy carries the session and is keyed on cast_device_id` `` (review item 3).
  - `` `no group, whole-house or everywhere place is ever built` `` — acceptance 1.
- `RelayChoiceTest` (**B**, new) — on `chooseRelayApp(candidates, castDeviceId, callerAddress, nowMs)` (owner decision 1):
  - `` `only an Android or desktop app that reports the device is a candidate` ``.
  - `` `an app on another public address is never chosen` ``.
  - `` `the app in the foreground wins, then the most recently active` ``.
  - `` `a web, iPhone or TV app is never a relay` ``.
  - `` `no candidate means no relay` ``.
- `CastReachTest` (**B**, new) — the *who can reach what* register fed by the apps' `cast_devices_seen` socket message:
  - `` `a report replaces that app's list` ``.
  - `` `a closed socket drops what that app could reach` ``.
  - `` `two apps reporting one device are both candidates` ``.
- `PlayOnListTest` (**U**, `seams/`, new) — on `playOnTiers(serverTargets, localRoutes, kind, thisDevice)` and
  `mergeTargets` (FR-R370-2, review items 2, 4, 5, 6):
  - `` `four tiers in order: this device, playing now, free, not reachable` ``.
  - `` `free lists TVs and displays first, then speakers, each by name` ``.
  - `` `a film or episode lists only video places and the rest are absent, not greyed` ``.
  - `` `a book lists only Ravilo apps that declare book and never a Cast place` `` (owner decision 4).
  - `` `a server row and a local route with one cast_device_id are one row` ``.
  - `` `a TV app and a Cast route with the same name are one row, the app while its socket is open` ``.
  - `` `different names stay two rows` ``.
  - `` `a group route and another session's dynamic group are never rows` ``.
  - `` `a not-reachable row cannot be picked` `` — acceptance 4.
  - `` `with the server unreachable the local discovery list stands alone` ``.
- `BusyChoiceTest` (**U**, `seams/`, new) — on `busyChoice(row, session, holdsCastLink, householdControl)` and
  `sameKindElsewhere(sessions, kind)` (FR-R370-4, owner decision 2):
  - `` `a busy place started from another app asks play here instead or cancel and never add` ``.
  - `` `the choice is asked again the next time and nothing is remembered` `` — acceptance 2.
  - `` `no question while this app holds the busy session's Cast link` ``.
  - `` `someone else's session asks to stop them only with the switch on and is not offered without it` ``.
  - `` `a place busy outside Ravilo keeps the take-over question` `` (R324).
  - `` `the same kind playing for you elsewhere asks play there instead or play here` ``.
  - `` `a free place while something plays elsewhere just starts a second session` `` — FR-R370-5.
- `CastRelayTest` (**U**, `music/`, new) — the relaying app's side:
  - `` `a relay load launches with the session's CastLoadData and session_id` ``.
  - `` `once the receiver joins, the relay drops its link without becoming a controller` ``.
  - `` `dropping a relayed link hands nothing back` `` (`castHandBack(…, endedByApp = true)` is null, R353).
- `CastHandBackTest` (**U**, extend) — review item 9: `leavingACastThatKeepsPlayingForANewCastHandsNothingBack`.
- `CastMessagesWireTest` (**S**, from R369, extend) — review item 3: `castLoadDataCarriesSessionIdAndAnOlderReaderIgnoresIt`,
  `aHandoffWithNoBodyIsTodaysHandoff`, `aHandoffWithCastDeviceIdAndSessionIdDecodes`.
- `CastDiscoveryTest` (**D**, extend) — `` `the mDNS id becomes the cast_device_id the app reports` ``.

**2. Route and socket integration**

`PlaybackStartIntegrationTest` (**B**, new; the loopback harness of R369's `SessionCommandIntegrationTest`, a fake clock
for the timeout):

- `` `GET playback/targets lists the four tiers for this viewer` `` — acceptance 1.
- `` `a start on an app target sends session_load and the session is starting` `` (`play_item` envelope + `session_id`,
  the music queue for music).
- `` `a film session_load is not sent to an app off screen` `` (R293's gate, review item 7).
- `` `a load with no report within 10 s ends failed` `` (review item 8).
- `` `a start on a speaker from the web app relays cast_relay_load to the foreground Android app` `` (owner decision 1).
- `` `with no relay app online the speaker start is refused as not reachable` ``.
- `` `the receiver's first report with session_id joins the starting row` ``.
- `` `replace ends the busy session with end_reason replaced and keeps its resume point` ``.
- `` `replace across users is 403 with the switch off and allowed with it on` `` (review item 10).
- `` `a second start on a free place leaves the first playing and the list shows two` `` — acceptance 3.
- `` `targets_changed reaches sockets with features=sessions and no other` `` (review item 11).
- `` `an older app's castHandoff with no body still mints a code` `` (backwards compatibility).

`WireCompatTest` (existing) stays green: `Target`, `cast_device_id`, `session_load`, `cast_relay_load`, `targets_changed`,
`plays=` and the handoff body are additive.

**3. UI (Robolectric)**

`PlayOnSheetTest` (**R**, `components/`, new; `ScreensSheet` over `fakeTvApiClient`):

- `` `the sheet shows the four tier headings in order and no group row` `` — acceptance 1.
- `` `tapping a busy row opens the inline choice with no add, twice in a row` `` — acceptance 2.
- `` `a not-reachable row is dimmed and a tap does nothing` `` — acceptance 4.
- `` `a book's sheet lists no speaker` ``.

Strings: `RaviloStringsTest` `the_target_keys_resolve_in_every_language` (`target.playing_now`, `target.free`,
`target.unreachable`, `target.replace`).

**Only real devices can confirm** (the speaker is Gæsteværelse; no other room)

- *Relay launch.* With the Pixel on the home network and Ravilo open, start an album on Gæsteværelse from the web app.
  It plays, and the Pixel shows no remote and no hand-back. Then close Ravilo on the Pixel and reopen the web sheet:
  Gæsteværelse is under *Not reachable* with the reason.
- *The shared key.* The `cast_device_id` the Pixel (MediaRouter) and the desktop (mDNS) report for Gæsteværelse is the
  same string.
- *Android's one Cast session* (needs a second Cast device, which the owner names at the time). Cast an album to
  Gæsteværelse from the Pixel, then cast something to the second device from the same Pixel. Gæsteværelse keeps
  playing, nothing comes back to the phone, and the Pixel still pauses Gæsteværelse (now through the server).

## Dev review (2026-10-04, against `main` `5210045a`)

Read against R368's dev review, `RemoteRoutes` (236), `TvEventBus`, the `play_item` path in `RaviloApp`, `CastSender`
/ `CastRoute` / `rememberCastRoutes`, `CastSenderAndroid`, `ActiveCastSender`, `ScreenSender`, `MusicCast`, the music
engines, `RaviloDeviceService`, `CastService`'s hand-off, `ravilo-castv2` and the receiver. The four tiers and the
always-ask choice can be built. **The backend cannot load a Cast device** (item 1), so starting on a speaker stays
with the apps that have a Cast sender, and the phone's own discovery is half of the list, not a fallback (item 2).
Fourteen items; four are for the owner.

1. **Correction to FR-R370-1/-3: the backend neither scans nor loads.** There is no report §4.4 (the report ends at
   §4.3).
   - The backend runs in Docker on a bridge network (`docker-compose.yml`), with no mDNS. It is not a Cast sender.
   - An idle receiver has no events socket (it opens only while an item is loaded, `Receiver.kt:300`), and the receiver
     page doesn't run at all until a sender has launched the app on the device. So "a cast target is loaded by the
     backend through its channel" is not possible today.
   - That is R286's *road C* (the backend as a Cast sender). `ravilo-castv2`'s protocol is already commonMain; TLS to
     :8009 and mDNS are jvmMain (`ravilo-castv2/build.gradle.kts`). It would need a `linuxX64` target, native TLS that
     accepts the devices' self-signed certificates, and device addresses supplied by the apps. That is its own phase
     (owner question 1).
   - **As built here:** `POST /api/tv/playback/sessions` (R368 item 1 moves the family off `/api/tv/sessions`) creates
     the session in `starting`. **The starting app** does the Cast LOAD as today (`castHandoff` → LOAD → `castRedeem`).
     `CastLoadData` gains `session_id`, so the receiver's first report joins that row.

2. **The app's own discovery is half the list, not a fallback.** A Cast row starts only through
   `CastRoute.select` (`CastSender.kt:150`), and that closure exists only where this app's discovery found the route:
   Android through MediaRouter, the desktop through `ravilo-castv2` with Bonjour or jmdns.
   - The web app, the iPhone and the TV app can't start anything on a Cast device. Their *Play on…* lists Ravilo apps
     and paired screens. A Cast place reaches them only as a busy row through sessions, and can't be picked there.
   - The server's list adds the Ravilo apps, the screens, *busy with what* and *whose*. The client merges the two by a
     stable Cast device id (item 3).
   - R368's status note ("R360's device half reads R370's list instead of the sheet's own discovery") should not
     happen. R360's `hasDevices` keeps local routes for Cast places, and adds the server's app targets.

3. **A Cast route and its server record need a shared key.** Receiver rows share the receiver's `device_id` across
   users (phase 300, R368 item 5), but nothing on them names the Cast device. So the server can't tell the phone that
   the *Stue* route is the one playing Olivar's session.
   - `castHandoff()` (`TvApiClient.kt:477`, no body today) gains an optional body `{ cast_device_id, session_id }`:
     Android's `CastDevice.deviceId`, the desktop's mDNS `id`. The server stores `cast_device_id` on the receiver's
     device row. An older app sends no body, and that works as today.
   - `Target` carries `cast_device_id` for Cast places, and busy is keyed on it.

4. **One physical TV can be two places.** A Google TV running Ravilo is a Ravilo app (`kind tv`) while Ravilo is on
   screen, and a Cast route always. They share no id.
   - Show one row when the names match (the app's display name against the route's friendly name, ignoring case), and
     prefer the app while its socket is open: the native player, no hand-off.
   - When Ravilo is closed on it, the TV is still reachable as its Cast route. That is the honest answer to R293 (a TV
     app off screen holds no socket).
   - When the names differ, both rows show.

5. **Group rows go.** R324's `CastRoute.kind == "group"` rows (Google Home groups, when the platform lists them) and
   R355's dynamic-group route of another session (*Stue + 1*, which `ScreensSheet` lists as a *Speaker group* today)
   leave *Play on…*. That is the owner's single-places rule. A session on a group shows once in *Playing now*, named
   by its rooms (R371).

6. **Capabilities must come from the app, not from `kind`.**
   - **`kind` can't tell.** The desktop registers as `kind = tv` (`RaviloDeviceService.kt:151`, default `"tv"`), and
     `deviceKindOf` maps anything unknown to TV (`Models.kt:1551`).
   - **Not every app plays music.** The web app has no music engine (`MusicEngineWasm.kt`, `supported = false`). The
     TV app has no music mode (`!isTvPlatform`, `RaviloApp.kt:621`).
   - **Books never cast** (`MusicCast.kt:382`, R323).
   - So the events socket declares what the app plays, beside `remote=` and `features=`: `plays=video,music,book`.
     Receivers derive theirs from `platform` (`cast` = display: video and audio; `cast-audio` = speaker: audio).
   - **Correction to FR-R370-2:** "music and books list all of them" is wrong for books. Books list Ravilo apps that
     declare `book`, and no Cast place (owner question 4).

7. **An app is a place only while it holds its socket.** The TV and a phone's film player hold one only on screen
   (R293). A phone or computer playing music holds one off screen, and for 10 minutes after a pause (R354 FR-R354-5).
   - So the TV is a place only while Ravilo is open on it, and a phone in a pocket is not one.
   - A film `session_load` follows `play_item`'s on-screen gate (`RaviloApp.kt:545`, `:855`). A music or book load is
     accepted while the socket is held for music.
   - The `Target` row says so: `video = false` while the socket is held only for music.

8. **Loading an app target reuses `play_item`.** `notifyPlayItem` (`TvEventBus.kt:183`) and `/api/remote/play`
   (`RemoteRoutes.kt:126`) already open the player whatever page the app is on.
   - `session_load` is the `play_item` envelope plus `session_id`, and for music the queue (ids, index, position,
     shuffle/repeat). Music into `MusicEngine.playQueue` is new client work.
   - A load that brings no `starting` or `playing` report within 10 s ends the session as `failed`. The starting app
     then shows R299's copy (`cast.failed`).
   - The profile-picker drop rule stays (FR-R155-1.2/.3, `RaviloApp.kt:855`).

9. **Android keeps one Cast session per app.** Starting a cast to Soveværelse TV while the same phone casts to Stue
   ends the phone's first Cast session.
   - `setStopReceiverApplicationWhenEndingSession(false)` (`CastSenderAndroid.kt:103`) keeps Stue playing, so
     FR-R370-5 works. From then on the phone controls Stue only through the server (R369's receiver socket path).
   - Two things the build must respect. R353's hand-back on a session ended from outside must not fire when the phone
     leaves on purpose: it would pull Stue's song back onto the phone. And `ActiveCastSender`'s one-link rule stays,
     because it governs links, not sessions.
   - The desktop's own client could hold several links. Keep it to one, so both behave alike.

10. **Replacing a busy place.** `POST …/playback/sessions` takes an optional `replace { session_id, revision }`. The
    server ends that session (a stop to its target, `end_reason = replaced`, the resume point kept as today) and then
    loads the new one.
    - For a Cast place, the new LOAD replaces whatever the receiver plays anyway. R324's take-over stays for an app
      that isn't Ravilo.
    - Another user's session: 236's `/play` refuses with `409 ScreenBusy` (`RemoteRoutes.kt:138-147`). The new route
      allows `replace` across users only while 304's switch is on, and otherwise answers 403. The client offers the
      choice only when `controllable` is true, so it never decides this itself.

11. **The list is live.** The app fetches `GET /api/tv/playback/targets` when the sheet opens, plus a
    `targets_changed` signal (sent to sockets with `features=sessions`) while it is open. The same pattern R360
    settled for the sheet's own fetch.

12. **The Unreachable tier comes from records the server has.**
    - Paired screens.
    - Receiver rows whose last report is within 24 h but which this app's discovery doesn't find.
    - Ravilo apps with no socket: only if the owner wants them (owner question 3).

    No discovery reporting by apps is needed for this.

13. **Strings.**
    - `target.playing_now`, `target.free`, `target.unreachable` and `target.replace` are new.
    - Unreachable is not the same as R265's `screens.offline` (*Offline · last seen {when}*), which stays on screen
      rows. Use one or the other per row, never both.
    - *This phone* / *This computer* are `mode.label` / `mode.label_desk` (R368 item 14).

14. **Build order and tests.** After R368 and R369 (the remote opens straight away, FR-R370-3), and parallel with
    R371.
    1. The server: targets, the start route, `replace`, the 10 s load timeout, `cast_device_id`.
    2. The apps: `plays=`, `session_load`, the merged four-tier sheet.

    Tests on fakes: a busy place across users with the switch off and on; a load with no report fails at 10 s; the
    merge keeps one row per Cast device id; books never list a Cast place.

**For the owner**

1. **Should the server learn to start music on a speaker by itself?** Without it, only the Android and desktop apps
   can start or move anything onto a Cast device. The web app, the iPhone and the TV app can start on other Ravilo
   apps and screens, and control a speaker only once it plays. **Lean: not in this phase; a later phase if the iPhone
   should cast.**
2. **While this phone is already the speaker's remote, does pressing Play on another album still ask?** Today
   (R324) it plays on the speaker straight away. FR-R370-4's always-ask would add a question to every press while
   casting. **Lean: no question when this app holds the session's Cast link (as today). Ask only when the other
   session was started from another app.**
3. **Which places go in *Not reachable*?** Every phone in a pocket and every TV with Ravilo closed would sit there all
   day. **Lean: only TVs, displays and speakers (screens and Cast devices seen in the last 24 h). A Ravilo app with no
   connection is left out.**
4. **Audiobooks on a speaker.** Books have never cast (R323), and the receiver can't play them (parts, chapters,
   speed, sleep). **Lean: in this round books list only Ravilo apps; casting books is its own phase.**

**Shipped bugs found (not fixed)**

None.


## Owner decisions (2026-10-04, after the dev review)

1. **The server never assumes it is on the speakers' network** (owner: *"imagine this is a server … if the server can
   control our Chromecast devices in some other way, like through our connected devices, then let's do it, or through
   the internet"*). Roads, in order:
   - **A receiver already running Ravilo:** the server commands it directly over the receiver's own events socket
     (R354) — works today, from anywhere.
   - **A speaker not yet running Ravilo (launching the receiver):** the server **relays** the LOAD to a connected
     Android or desktop Ravilo app on the speaker's network (same public address, R368's household rule) that sees
     the speaker in its own Cast discovery. New: those apps report the Cast devices they see (`cast_device_id`,
     name, kind) on the events socket; the server keeps *who can reach what*; a `cast_relay_load` event asks one
     of them (prefer an app in the foreground, then the most recently active) to launch the receiver with the
     session's `CastLoadData` + `session_id`; the receiver then joins the server and the relaying app drops its
     Cast link (it must not become the session's controller or trigger R353's hand-back). No relay app online ⇒ the
     place is listed under *Not reachable* with the reason.
   - **Over the internet:** Google offers no public cloud API to launch a Cast receiver; the relay is the internet
     road. Revisit if Google publishes one.
   So the web app, the iPhone and the TV app **can** start on a speaker whenever a relay app is online on that
   network.
2. **No question while this app already holds the busy session's Cast link** — Play plays on the speaker as today
   (R324). A busy place asks only when its session was started from another app.
3. ***Not reachable* lists only TVs, displays and speakers** (screens and Cast devices seen in the last 24 h). A
   Ravilo app with no connection is left out.
4. **Audiobooks list only Ravilo apps in this round**; casting books to a speaker is its own phase.

## Build notes (2026-10-05)

Built against the review and the owner decisions (single places; the relay; no question while this app holds the
busy session's Cast link; *Not reachable* = Cast places seen in 24 h; books never cast).

**Server** (`tv/PlaybackTargets.kt`): `buildTargets` (Ravilo apps holding their socket — own anywhere, other members'
when nearby; Cast devices a relay-capable app on the viewer's network reports; receivers seen in 24 h that no relay sees
⇒ *Not reachable* with `reason = no_relay`; never a group), `appCapabilities` (from `plays=`; nothing declared ⇒
video), `chooseRelayApp` (Android phone / Mac / Linux, same public address, socket open, newest report), `CastReach`
(*who can reach what*: the apps' `cast_devices_seen` socket message; a closed socket drops it), `SessionStarter`
(`POST /api/tv/playback/sessions`: `starting` row; app place ⇒ `session_load` (+ the music tracks); a Cast device the
caller's own discovery sees ⇒ `load_here`; otherwise the relay: a hand-off minted for the requester and
`cast_relay_load` to the relay app; `replace` ends the busy session across users only when 304's switch allows; 409
`busy` / `unreachable`; a load with no report in 10 s ends `failed`). `GET /api/tv/playback/targets`;
`targets_changed` to `features=sessions` sockets. `POST /api/tv/cast/handoff` takes an optional
`{cast_device_id, session_id}`; the redeem joins the receiver to the `starting` row (the receiver needs no change).
`plays=` on the events socket; `CastLoadData.session_id`.

**Apps:** `plays=` (the web app and the TV: video only); Android and desktop report the Cast devices they see
(`CastRoute.deviceKey` = Android's `CastDevice.deviceId` / the desktop's mDNS id); `session_load` opens the player
(film/episode, on screen only) or plays the queue (music); `cast_relay_load` selects the route, LOADs, then leaves
(`CastSender.leave()` — Android `endCurrentSession(false)`, desktop closes quietly) with `MusicCast.relaying` so
nothing is mirrored or handed back. *Play on…* (`PlayOnStore`, `mergeTargets`, `playOnTiers`, `busyChoice`) shows the
four tiers when the server can say, merged with this app's discovery by device id (and a TV app with its same-named
route as one row); a busy row asks inline every time (*Play {title} here instead* · *Cancel*; someone else's:
*Stop {person}'s {title} and play here?*). A Cast row this app sees still starts through today's SDK path; any other
place starts through the server. The glyph counts the server's places too. Paired screens keep their own rows.

**Built 2026-10-05 (the gap above closed):** the *same kind already playing elsewhere* ask (FR-R370-4) on a film's
and an episode's Play on the phone, the desktop and the web app (never the TV; not while this app holds a Cast link,
which casts as before): *Already playing on {place}* with the other title, *Play on {place} instead* (a start with
`replace` on that place — a Cast place by its own device id, now on `SessionTarget.cast_device_id` — then the remote;
a Cast device this app sees is its own LOAD, `CastController.startLoad`) or *Play here* (the other keeps playing).
Strings `target.already_playing`, `target.play_there`. Music and audiobooks keep their own Play (no ask).

**Tests:** `PlaybackTargetsTest` (13), `PlayOnListTest` (15), `SameKindAskTest` (3), `WireCompatTest` (new roots), the
loopback `PlaybackStartIntegrationTest` (6: the targets list, `session_load` to an app and its first report joining the
row, a speaker start relayed from the web app, refused with no relay, `replace` ending the busy session with its resume
point, across users 403 → allowed with the switch). Not written: Robolectric `PlayOnSheetTest`.

**Fixed after the first Pixel 9 Pro + speaker test (2026-10-05):**
- *Play on…* did not scroll on the phone: with *Playing everywhere* and four tiers the list outgrew the sheet (72 % of the
  screen) and the *Not reachable* rows were never laid out. The sheet's body scrolls now (the computer's popover already
  did). Test: Robolectric `PlayOnSheetScrollTest`.
- The phone never reported the Cast devices it sees: the events socket's sender started after `onOpen`, and what
  `onOpen` emitted (`cast_devices_seen`, a remote's re-attach) went to a flow nobody collected yet — so the server could
  not relay through the phone, and its only row for the guest-room speaker was the receiver's own 8-hour-old record
  (`no_relay`). The sender now subscribes first (`launchEventsSender`). Test: `EventsSenderTest`.
- A speaker this app reaches itself was hidden behind that unreachable record: the record has no Cast id, the merge
  then dropped the local route of the same name. `mergeTargets` now matches by Cast id, else by name, and a place with a
  local route is reachable whatever the server's relay state. Test: `PlayOnListTest`.
- A session whose app reported its queue lost its title, artist, artwork and length: the queue report moved the index
  into the app's whole queue while the server held one song (after *Play here*, and at the next song boundary). A
  session's current item is now found by its id. Test: `PlaybackSessionsTest`.
- Not changed: an ended row stays in *Playing everywhere*, dimmed, for 60 s, then the server's next list drops it
  (FR-R368-7, review item 13). The phone's own local session after casting is such a row.

**Fixed after the second round (Pixel 9 Pro + Mac + speakers, 2026-10-05):**
- *Casting a song restored paused after a relaunch* started it at 0:00 and left the phone's paused session beside the
  cast (the same song twice). The hand-off takes the state's place when the player has none yet (`handOffPositionMs`),
  and a receiver's music start ends what its minting app held paused in that lane (`replaced`). Tests:
  `SpeakerRoundTwoTest`, `PlaybackSessionsTest`.
- *A song a receiver skipped to had no title* (row, remote, queue): its progress report came before its start, and
  changed the item without describing it. A report naming another song describes it; a start for that song replaces a
  queue that lacks it. Test: `PlaybackSessionsTest`.
- *A busy Cast place was listed under Free on the Mac*: a hand-off now names the Cast device the link is on
  (`linkedDeviceKey`, by the device's name — Android selects a group route), so the server knows which device a
  receiver is; and the list marks a Cast row busy from *Playing everywhere* when the server's row cannot say. An unknown
  title reads *Loading…*, never the hidden-title wording. Test: `SpeakerRoundTwoTest`.
- *Logging:* logcat tag `RaviloSessions` (cast start/stop/link, hand-off and hand-back with queue size and place, relay
  launch, room ops and their outcome, the remote's open/close/refusals/end) and backend INFO lines `Playback sessions:`
  (starts with their road, relay launches, moves, every command and room op with its route or why it is unreachable,
  the rooms each app reports, the Cast devices each app sees).
- (9) the queue after a relaunch was one song. Third round's log: a hand-back fired while the Cast session only moved
  onto a group route (RECONNECTING for 200 ms), with whatever queue the speaker had said — and a one-song queue, once
  back on the phone, stayed one song through every cast and relaunch after it. Now only a session that is gone (NONE)
  hands back (`castSessionGone`; the media card keeps its grace through RECONNECTING), and a hand-back that is part of
  the queue the phone still holds (one song, or a window) gives back the phone's whole queue at that song
  (`handBackQueue`). Tests: `SpeakerRoundTwoTest`. A phone that already holds a one-song queue keeps it until an album
  is started again. (14) the group's session ending 14 s after the room was added: nothing of ours ran (no rejoin,
  no stop command, the leftover release only follows this app's own *Stop*); the backend shows the leader's receiver
  reporting a stop — a STOP from some sender (an external status probe was connected to every device at the time).
  Recheck without the probe. (11) Google's Default Media
  Receiver left on a released speaker: not reproducible from the code. The Android app now releases a routing session it
  still holds 3 s after its own *Stop* (a leftover route is the one thing on the phone that can start that receiver);
  a relay leaving never releases. Confirm on the speakers.

**Open question (owner):** a TV that runs Ravilo *and* has Chromecast built in is two places — the Ravilo app (its
device name, e.g. the set's model name) and its Cast receiver (its Cast name). The merge joins them only when the names
match. Lean: let the TV app report its own Cast device id on its events socket so the server lists one place (the app
while its socket is open, else the receiver); until then they show as two.

**Only devices can confirm:** a relay launch from the web app with the Pixel online (and *Not reachable* once Ravilo is
closed on it); that the Pixel's `CastDevice.deviceId` and the desktop's mDNS id for the same speaker are equal.

## Amendment 2026-10-12 — a video queue handed over by the server stops at item 1 (DEB-781)

Found on the QA-C acceptance run (DEB-700), Stue TV, a `.debug` build of `main`, **reproduced twice**. A session
started on a TV app **through the server** with a two-item episode queue plays item 1 to its end and then stops for
good: the end card reads the **last-item** wording (*End of film*, no next title, no countdown), the player sits at
the item's full duration, and the next item never loads. The same episode started **from the app's own UI** is
correct, and is exactly R384's rule — *UP NEXT*, the countdown over the held last frame, the next episode 6 s after
the end.

So this is neither an R384 regression nor a server fault. The session carries the whole queue
(`GET /api/tv/playback/sessions/{id}` → `queue_size: 2`, both items, `index 0`) and `SessionLoadEnvelope` puts it on
the wire in `items` + `index`. The gap is in **this phase's own handler** (`RaviloApp.kt`, the `session_load`
collector added for review item 8): the `"film", "episode"` branch collapses the envelope to a single id —
`env.items.getOrNull(env.index) ?: env.items.firstOrNull()` — and builds a `PlayItemEnvelope` carrying only
`jellyfinId`, `kind`, `title` and `startPositionMs`. `next_id` and `segments` — R264 FR-R264-3, the fields the
next-up card and *Skip Intro* are driven by — are never set, so the player is correctly showing a last item: as far
as it was told, it is one. Only the `"music"` branch keeps a queue, through `tracks`.

**FR-R370-7 — a video queue survives the hand-over.** A `session_load` of kind `film` or `episode` opens the player
knowing what follows it:

- `next_id` is the queue's next entry (`env.items.getOrNull(env.index + 1)`), so the end of a handed-over item shows
  the same *UP NEXT* card and countdown it shows on the app's own road, and autoplay advances. When the played item
  is genuinely the queue's last, `next_id` stays absent and the last-item card is the right one.
- Advancing inside a handed-over queue **keeps the session**: the next item is reported under the same `session_id`,
  and the queue's `index` moves with it — it is not a new session.
- `segments` is carried the same way when the server holds the next item's markers. With none, R384's no-marker rule
  governs the card; that is the case this run met, as the series under test has no `media_segment` rows at all.
- **The wire does not change.** `items` and `index` are already sent and already read, so this is the mapping and not
  the protocol: an older client is unaffected and an older server still works.

**FR-R370-8 — the app's own player reads the next-up it is handed, whatever road it arrives on.** Filling `next_id`
in FR-R370-7 is only half a fix: read on `main`, `PlayItemEnvelope.next_id` / `next_title` / `next_kicker` /
`segments` (R264 FR-R264-3) are consumed in exactly **one** place in the tree — the receiver, `ravilo-screen`, which
does autoplay off them. Nothing in `ravilo-ui` reads them at all: the `live_play_item` collector opens
`Dest.Player(...)` and sets none of `episodes`, `currentEpIndex`, `nextEpId`, `nextEpLabel`, `nextEpTitle`, so
`nextEpId` is only ever filled from a detail screen, a resume record, or the player's own navigation. So **every**
server push into the TV app's own player lands without next-up, not just this hand-over: a plain `play_item` already
carrying `next_id` would read *End of film* the same way.

- `ravilo-ui`'s `play_item`/`session_load` road maps `next_id` → `nextEpId`, `next_title` → `nextEpTitle`,
  `next_kicker` → `nextEpLabel` and `segments` onto the player's own markers. One mapping, every push road.
- `shuffled` is carried with them, so a handed-over shuffle says *UP NEXT · SHUFFLED* (R343 FR-R343-8) rather than
  claiming an order it does not have.
- A push that carries none of these is unchanged: no next-up entry, last-item card, exactly today's behaviour. This
  keeps an older server working against a newer app.
- Again **no wire change** — the fields have shipped since R264 and the receiver already honours them. Only
  `ravilo-ui` is short.

**Acceptance (devices, on the QA queue — not verified here).** With the series under test (no `media_segment` rows,
so R384's no-marker path): a two-item `POST /api/tv/playback/sessions` to a TV app plays item 1 to its end, shows
*UP NEXT* with the second item's title and a countdown over the held last frame, starts item 2 about 6 s after the
end, and reports item 2 under the **same** `session_id` with `index` moved to 1. A one-item session is unchanged and
still ends on the last-item card.

**Not decided here.** Two things the same run saw, both left to their own ground:

- The finished session lingered `paused` rather than `ended`, so the following start was refused `busy`. That is
  R372's ground and FR-R372-8's 4 h / 10 min windows already own it; re-check it after this fix rather than chasing
  it now, as a player sitting at full duration with nowhere to go is the expected cause.
- On this road `seriesId` is set to the played item's own id for **every** kind — correct for a film, which is its
  own bucket, wrong for an episode, whose R181 remembered audio and subtitle choices then bucket under the episode
  instead of the series. Read from code, not device-verified. Fixing it properly needs an additive `series_id` on
  the push (the envelope carries `series_name` but no series id), which is R181's call and a wire addition, so it is
  **out of scope for this amendment** and does not travel with the fix above.

## Amendment 2026-11-16 — a push over a playing player stacks a second player (DEB-4765)

QA saw this on DEB-4434 (Android TV, `.debug` `1.67-35-gf1bded57`) in 2 of 8 plays. Both times a `POST
/api/remote/play` landed on the TV app's player while it was playing a **different** item:

- An episode posted over another one froze on its last frame: no *UP NEXT* card, no autoplay, no close.
- A series' last episode posted over another episode showed its last-item card, then the player **loaded the old item
  again**.

Plays posted onto a fresh app, or onto Home, were correct. The Play on… sheet and the `session_load` hand-over both
use the same collector, so a viewer can hit this. Two separate defects, both read from code on `main` `848238a0`:

1. **The push road stacks players.** The `live_play_item` collector (`RaviloApp.kt`, the `else` branch under
   R155's profile guard) always calls `push(Dest.Player(…))`. Over a playing player the stack becomes
   `[…, Player(A), Player(B)]`. `AnimatedContent` keys on the destination's class, so B plays inside A's composed
   `PlayerScreen`. When B's end closes the player (DEB-3950, R182 amendment FR-1) or the viewer presses Back,
   `pop()` lands on `Player(A)` and A starts again. Cast Connect already gets this right: it pops a playing player
   before it pushes (FR-R266-4, the `CastConnectInbox` collector in the same file). The push road never did.
2. **An advance latch outlives its item.** `PlayerBookkeeping.advanceRequestedForItemId` is set by `advanceNext()`
   and never cleared when the player moves on. Because the screen is reused across items, an item that already
   advanced once in this screen and is played again reads `advanceAlreadyRequested` at its end
   (`PlayerScreenState.pollTick`). Then the early card, the end-of-file card, the autoplay and the end close are all
   skipped, and the picture freezes. In the QA run the posted episode had auto-advanced earlier in the same screen.
   **This half needs no push.** A viewer reaches it from the series page: E1 autoplays into E2, the viewer presses
   *Previous episode* (or picks E1 in the episode rail), and E1's end then does nothing. The latch's siblings
   `endCloseRequestedForItemId` and `prefetchedForItemId` go stale the same way. A stale prefetch latch means a
   replayed item never prepares its next one.

Neither defect is the season-crossing logic (FR-R375-8/9), which passed on the same run.

**FR-R370-9 — a push over the app's own player replaces it.** A `play_item` or `session_load` of a film or episode
that arrives while the top of the app's stack is a `Dest.Player` takes that entry's place (`replaceTop`). It is not
stacked above it.

- Leaving the outgoing item is a leave, exactly as on Back. Its store closes, reports its stop and keeps its resume
  point. This is FR-R370-4's *"the current session there ends at its position"* and FR-R266-4's *"the interrupted
  viewer's position is saved first"*.
- Back from the new item, or the new item's end closing the player, lands where Back from the replaced player would
  have landed. The replaced item never plays again by itself.
- With any other page on top, the push is unchanged: the player is pushed over that page.
- Out of scope: a `kind = series` push, which opens the series page; a push of the item that is already playing; and a
  push over the TV's music *Now playing*.
- **No wire change.**

**FR-R370-10 — every item the player starts is a fresh play for its per-item latches.** When the player starts an
item (its `itemId` changes, so `startItem` runs), it clears the three latches that mean *"this play of the item has
already done X"*: the advance request, the end close and the next-episode prefetch. This holds on every road: a push,
auto-advance, *Previous episode*, an episode-rail pick, or a return to the item after FR-R370-9's replace.

- A navigation that fails leaves `itemId` unchanged, so `startItem` does not run and the latch holds. The auto-advance
  retry-loop fix's rule, *"exactly one advance attempt per episode"*, is untouched.

**Acceptance (devices, on the QA queue, not verified here).** On an Android TV, using a multi-season series and a
per-run throwaway local `qa-…` user:

1. From the series page, play an episode to its end and let it autoplay into the next one. Press *Previous episode*.
   Let the first episode end again. *UP NEXT* shows and autoplay advances (FR-R370-10).
2. While an episode plays, post `/api/remote/play` of a **different** series' last episode, starting near its end. Its
   last-item card shows, then the player closes to the page that was under the old player. The old item never
   loads again (FR-R370-9).
3. Play an episode that auto-advances. While the next one plays, post `/api/remote/play` of the first episode, near
   its end. *UP NEXT* shows and autoplay advances (FR-R370-9 and FR-R370-10 together, which is QA's 2026-11-16 case).
4. While anything plays, post `/api/remote/play` of a film. One Back press from the film lands on the page under the
   old player, never on the old player.

## Amendment 2026-12-07 — a pushed episode binges one step and then stops (DEB-7879)

QA saw this on DEB-6806 (2026-12-02, lab Android TV, prod `v1.76-1xx`). An episode was started on the TV by
`/api/remote/play`. It ended and auto-advanced to the next episode, as FR-R370-8 promises. That next episode then ran
to its end with **no** *UP NEXT* card and no countdown, and the player closed to Home. Logcat shows the media session
`STOPPED` and released at the end. The earlier runs on that row ended the same way.

Read on `main` `897c15ac2`, this is the push road, not the player:

- The `live_play_item` collector (`RaviloApp.kt` ~1278–1302) opens `Dest.Player` with `nextEpId = env.nextId`,
  `seriesId = env.jellyfinId` (the episode's own id) and no `episodes` or `seriesEpisodes`. The envelope carries one
  hop (`next_id`, `next_title`, `next_kicker`) and no series id.
- On the advance, the host's navigate lambda (`RaviloApp.kt` ~3443–3467) works out the episode after the new one from
  `dest.seriesEpisodes` / `dest.episodes`. On this road both are empty, so `nextEpId` becomes `null`. Its own comment
  says so: the fallback "carries no further next-episode target (so the binge stops cleanly at that episode)".
- With no next episode, the second episode counts as the last one. FR-RV-SKIP1-2's card is skipped and the
  end-of-file close (`endClosesPlayer`) pops the player.
- The local road (`playerDestFor`, from a series page) carries the series' episodes and chains for as long as the
  series lasts. A `session_load` hand-over chains through its queue (FR-R370-7). Only a plain push stops after one
  hop.

FR-R370-8 asked only that the first hop is read. It never said what comes after it, so this amendment adds it. The
2026-10-12 amendment's *Not decided here* already named the missing piece: an additive `series_id` on the push.

**FR-R370-11 — a pushed episode binges as far as the same episode started from its series page.** After a
`play_item` of an episode, the app's own player advances episode after episode by the same rules as the local road
(FR-R375-8/9's season crossing, a newest-first series' *nothing follows* from
`a-newest-first-series-lists-and-plays-its-latest-episode.md`, FR-R370-10's latches). It does not stop after the first hop.

- **Wire, additive.** A `play_item` whose `kind` is `episode` carries `series_id`, the episode's Jellyfin series id,
  next to `series_name`. It is optional and never retyped. An older app ignores it. A newer app on an older server
  finds it absent and keeps today's one hop.
- **The app fills the series in.** When a pushed episode carries `series_id`, the push road loads that series the way
  its page does (`TvApiClient.getSeries`) and hands the player the same `seriesEpisodes` the local road hands it.
  `seriesId` is `series_id`. The load runs beside the play and never holds the start:
  - Until it lands, `next_id` / `next_title` / `next_kicker` drive the first hop exactly as FR-R370-8 says.
  - After it lands, each advance picks its next episode from the series, as `advanceSeriesEpisode` does on the local
    road.
  - If the load fails, the play goes on with today's one hop. It writes one log line and shows nothing to the viewer.
- **Unchanged:** a push with `shuffled: true` (R343 FR-R343-8: the server picks each shuffle entry, so the app does not
  invent an order); a `session_load` with a queue, which keeps chaining through `serverQueue` (FR-R370-7); a film; and
  a push from a download.
- **R181's remembered choices** now bucket under `series_id` on this road, as they already do on the local road. That
  restores the case the 2026-10-12 amendment's *Not decided here* recorded as wrong. With no `series_id` they bucket
  exactly as today.
- **Out of scope:** the Cast receiver and Samsung (`ravilo-screen`) chain from their own payloads and were not part of
  this report.
- **Wire baseline:** the new field is recorded in `WireBaseline.kt` per R319.

**Tests (CI).**
- A backend `linuxX64Test`: an episode push writes `series_id`, and a film push does not.
- A `:ravilo-ui:desktopTest` on the push road's mapping, pulled out as a pure function the collector calls. A pushed
  episode with `series_id` and a loaded three-episode series gives a destination where two advances in a row each name
  the following episode. With no `series_id`, the destination is today's one hop. With `shuffled`, the series is not
  used.

**Acceptance (devices, on the QA queue, not verified here).** On an Android TV (`lab-tv` is enough), with a per-run
throwaway local `qa-…` viewer and a series of at least three episodes in one season:

1. `POST /api/remote/play` the first episode, starting about 30 s before its end. *UP NEXT* shows and autoplay starts
   episode 2.
2. Seek episode 2 to about 30 s before its end. *UP NEXT* names episode 3, and autoplay starts it. The player does not
   close to Home. This is QA's 2026-12-02 case.
3. Push the last episode of a season that has a next season. Autoplay crosses into the next season's first episode,
   and that episode's end offers the one after it.
4. Control: the same as step 1–2, started from the series page on the TV. The behaviour is the same.

## Amendment 2026-12-08 — a free screen signed in as someone else says so (owner decision; DEB-7917)

> Owner, 2026-12-08 (Decisions tab, decision `a13cd02c`, *"Should Play on a TV show a TV that is signed in as
> someone else?"*): **"Show it, with 'Signed in as {person}'"** — chosen over listing it as before and over hiding it.

A Ravilo app is a place for every member nearby, whichever account it is signed in as (`buildTargets`, the R368
household rule). What is sent to it plays under **that** account, because a `session_load` carries no user. So the
other member's Continue Watching, resume point and watched marks get the film, and the sender's do not. Until now a
free row showed only the place's name, so nobody could know this before the tap. DEB-7917 is the result: a phone sent a
film to a TV signed in as someone else, and the viewer read what followed as "nothing was sent". FR-R372-16 fixes what
the sender sees *after* the tap. This rule covers what they see *before* it.

**FR-R370-12 — a free Ravilo app signed in as another account names that account.** In tier 3 (*Free places*), a row
for a Ravilo app whose signed-in account is not the viewer's reads its name and, under it,
*Signed in as {person}* (`target.signed_in_as`). `{person}` is the account's first name, as a session's owner name
already is (`firstName`). The row stays a normal free row: same tier, same order, tappable, no dimming, and no
confirmation step.

- **Only the Ravilo-app rows.** A Cast receiver, a speaker and an unreachable row are unchanged. So is this device's
  own row, and any row signed in as the viewer's own account.
- **Not in tier 2.** A place that is playing already names its viewer (*{person} is watching*, FR-R372-5). That line
  stays as it is.
- **Wire, additive.** `PlaybackTarget` gains `signed_in_as: String?`, filled by the server in `buildTargets` for an
  app row whose `jellyfinUserId` differs from the viewer's, and null otherwise. It is optional and never retyped. An
  older app ignores it and shows the row as before. A newer app on an older server finds it null and shows nothing
  extra. Recorded in `WireBaseline.kt` per R319.
- **One disclosure decision.** This is the same class of disclosure as R270's busy and offline rows (FR-R270-5): a
  member's name shown to another member nearby. If a future guest mode ever withholds names, it withholds this one
  too, in the same server-side place. The field then goes null, and the row falls back to its name alone.
- **Strings** × en · da · fo (drafts): `target.signed_in_as` — *Signed in as {person}* · *Logget ind som {person}* ·
  *Ritað inn sum {person}*.

**Not changed:** what the screen plays under, which places are listed, and the order of the tiers.

**Tests (CI).**
- A backend `linuxX64Test` on `buildTargets`: for a viewer A and nearby apps signed in as A and as B, B's row carries
  `signed_in_as` = B's first name and A's own row carries null. A Cast row carries null.
- A `:ravilo-ui:desktopTest` on the free-tier line: a target with `signed_in_as` gives the `target.signed_in_as` line,
  and one without it gives no line.

**Acceptance (devices, on the QA queue).** A phone signed in as a throwaway viewer opens *Play on…* for a film, with an
Android TV nearby signed in as a different account and idle. The TV is under *Free* and reads *Signed in as {person}*.
The same TV signed in as the phone's own account reads its name alone.

## Amendment 2026-12-19 — an episode started through *Play on…* ends at Home (DEB-9339)

QA saw this three times: Óluva on the lab (2026-12-01), Høgni from a real phone to a real TV (2026-12-15) and on
2026-12-19 from the Mac to `lab-tv` (DEB-6509, build `1.83-31`, which contains FR-R370-11). An episode of a series that has a
following episode was started on a TV from *Play on…*. It ran out, the TV showed Home, and there was no *UP NEXT* card and
no advance. The same series started from the TV's own page advanced. FR-R370-11's own acceptance (step 1) pushes through
`/api/remote/play`, which is a different road.

Read on `main` `6f004eaba`. *Play on…* in the apps starts a session (`POST /api/tv/playback/sessions`), and the server
sends the TV a `session_load` whose `items` is **the one episode picked**. The app's `session_load` arm (`RaviloApp.kt`
~2119–2182) builds a `play_item` for it with `next_id` taken from the queue (none: it is a one-item queue) and **no
`series_id`**. `seriesToLoadForPush` also refuses any play that has a hand-over, and `withLoadedSeries` refuses a player
holding a `serverQueue`. FR-R370-7 says a genuine last queue item gets the last-item card, and that is right for a
queue; a *single episode picked from a series* is not the last item of anything, only the whole of what the sheet
named. Nothing in the app can tell the two apart, so the player counts the episode as the last and closes at its end.

**FR-R370-13 — an episode started through a session binges as far as one started from its series page.** A
`session_load` of kind `episode` whose queue has no entry after the one it opens is a series' episode picked on its own.
The TV plays it as FR-R370-11 plays a pushed episode: it loads the series beside the play, and each advance picks its
next episode from it.

- **Wire, additive.** `SessionLoadEnvelope` gains `series_id`: for kind `episode`, the Jellyfin id of the series of
  `items[index]`, read where `play_item`'s `series_id` is read. Null for every other kind, for an id the library does
  not hold, and from an older server. It is optional and never retyped. An older app ignores it; a newer app on an older
  server finds it absent and keeps today's single episode. Written on a start and on a *Move to…*.
- **The app.** The `session_load` arm hands `series_id` on to the `play_item` it opens. The push road loads the series
  when the claimed hand-over has nothing after the opened entry, and `withLoadedSeries` accepts a player whose queue is
  that single entry. A hand-over with a **next** entry is unchanged: it chains through the queue (FR-R370-7), the series
  is not loaded, and a shuffle is unchanged (FR-R370-11).
- **After the series lands** the advance uses the series order, so the session's queue report stays the one entry it
  was started with. The TV's own play of the next episode reports as any TV play does.
- **A failed load** keeps today's single episode and writes one log line, as FR-R370-11.
- **Unchanged:** a film, a book and music; a newest-first series (*nothing follows*, as FR-R370-11).

**Tests (CI).**
- A backend `linuxX64Test`: an episode start on an app target writes `series_id` on the `session_load`; a film start does
  not.
- A `:ravilo-ui:desktopTest`: a hand-over whose queue is the one opened entry gives a series to load and accepts the
  loaded series (two advances in a row each name the following episode); a hand-over with a next entry gives none.

**Acceptance (devices, on the QA queue, not verified here).** On `lab-tv`, a per-run throwaway viewer and a series of at
least three episodes: from the Mac or a phone, *Play on a TV* the first episode, seek to about 30 s before its end.
*UP NEXT* names episode 2 and autoplay starts it. Then the same for episode 2 to 3. Control: a *Play on…* of a film still
ends with the last-item card.

## Amendment 2026-12-23 — an episode or film started through *Play on…* offers no Skip Intro (DEB-10345)

Found on DEB-10320, the Soveværelse BRAVIA (Android TV release build from `2f59dd105`, the `.debug` id), viewer
`qa-viewer-sso`, with *New video player* ON and OFF. An episode whose intro marker is 2.6–129.5 s (the series detail's
`segments`), started with `POST /api/tv/playback/sessions` (`target_id` the TV, `start_ms` 30000 — inside the intro), shows
no Skip Intro at all: not in the 6 s window after entering the intro, and not with the controls raised by an arrow key
inside it. Sampled at 34, 37 and 58 s (ON) and 38 and 48 s (OFF). The same episode opened from its title page shows the
pill in both players.

Read on `main` `0ce9fabef`: the cause is the one FR-R370-7 named and half-fixed. FR-R370-7's third bullet says `segments`
is *carried the same way*, but the `session_load` has no `segments` field (`SessionLoadEnvelope`), and FR-R370-7's last
bullet says the wire does not change. The `session_load` arm in `RaviloApp.kt` therefore builds its `play_item` without
`segments`, `playerDestForPush` falls back to empty markers, and `Dest.Player.segments` — the one thing both players'
Skip Intro and credits logic read — is empty. `POST /api/remote/play` and the dashboard's *Play on* already write
`segments` on their `play_item` (R264 FR-R264-3, `PlayPushResolver`), which is why those roads work. FR-R370-7 and -8's
"no wire change" held for `next_id`, which the queue gave the app for nothing; it did not hold for the markers, which the
app has no other way to get. This amendment corrects that sentence for `segments`; the rest of FR-R370-7/-8 stands.

**FR-R370-14 — a video `session_load` carries the markers of the item it opens.**

- **Wire, additive.** `SessionLoadEnvelope` gains `segments`: the same object `play_item`'s `segments` is (R264 FR-R264-3,
  `TvSegmentMarkers`), the markers of `items[index]`. Written for kind `film` and `episode`, on a start and on a *Move
  to…*; absent for music and books, for an id the library does not hold, and from a server older than this. Optional,
  never retyped. An older app ignores it; a newer app on an older server finds it absent and keeps today's no pill.
- **The server** resolves them as the push road does (`PlayPushResolver`, i.e. the detail payloads' own lookup), so a
  start from any app offers Skip Intro at exactly the moment the title page does.
- **The app.** The `session_load` arm hands `segments` on to the `play_item` it opens; one mapping, as FR-R370-8.
  Nothing in either player changes: both already read the markers off `Dest.Player`.
- **Not changed:** `next_id`'s source (the queue, FR-R370-7) and the series load (FR-R370-13); advancing inside a
  handed-over queue picks each next item's markers as the player's own advance does today.

**Tests (CI).**
- A backend `linuxX64Test`: an episode start on an app target writes `segments` on the `session_load`; a film start with
  markers does too; an item with none writes no `segments`; a book or music start never does.
- A `:ravilo-ui:desktopTest` (`PushedEpisodeTest`): the `play_item` the `session_load` arm builds carries the envelope's
  markers, and `playerDestForPush` puts them on `Dest.Player.segments`.
- A `:shared:desktopTest` decode: an envelope without `segments` still decodes (an older server).

**Acceptance (devices, on the QA queue, not verified here).** On the BRAVIA (Android TV release build): *Play on a TV* an episode with an intro marker with `start_ms` inside the
intro; the Skip Intro pill appears within 6 s and OK skips to the marker's end — with *New video player* ON and OFF.
Control: the same episode from its title page; a *Play on…* of an episode with no markers shows no pill.
