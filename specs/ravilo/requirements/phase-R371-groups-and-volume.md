# Phase R371 — More rooms one at a time, and volume for all of them and each room

## Scope

Written 2026-10-03 (design-authored), **dev-reviewed 2026-10-04** (see the end: the master volume works everywhere
through the receiver; adding a room is new Android work through `MediaRouter2`, unproven on the desktop; only a linked
Android app sees the rooms). **Phase 4 of 6** (see R368). Depends on R368–R370, R355 (speaker groups from the phone)
and R357 (every player reports its volume). Designs: `Playback Sessions - Directions.html` §B4 and
`… - Desktop, TV & Admin.html` §B4a. Where the volume sits and how the slider behaves are amended on 2026-10-23 (end of
file).

## Requirements

**FR-R371-1 — Pick one, then add another (owner, 2026-10-03).** There is **no cast-everywhere button**, no
*Make a group…*, and no saved or *whole house* group anywhere in Ravilo. Every playback starts on **one** place
(R370). A session grows only by adding rooms to it while it plays. The rooms form a Cast group that Ravilo builds on
the fly (R355's path), with `cast_group` as the session's `target_kind`. Only speakers and displays join; a Ravilo
app (phone, computer, TV app) is never one of the rooms. Groups the household made in the speakers' own app aren't
listed (R370).

**FR-R371-2 — *Add a speaker…*** (canvas §B4·a). In the remote's **Speakers** sheet (phone) or the volume popover
/ Speakers card (desktop, web, TV panel), the last row is *Add a speaker…*. It lists the free speakers and displays
with their current level. **One tap adds one room**: it joins in sync at its own level, with no ticks, no *Play on N
speakers* button and no confirm. The sheet stays open, so another can follow. A busy room is listed but can't be
tapped. Removing: swipe a room's row left (phone) or its × (desktop). Removing the second-last room leaves an ordinary
one-place session, and removing the last stops it.

**FR-R371-3 — The place line names the rooms** in the order they joined: *Stue* → *Stue + Gæsteværelse* →
*Stue + 2* (the full list is in the Speakers sheet). When a room leaves on its own (unplugged, R355), the line says
*{room} left* for 5 s.

**FR-R371-4 — Volume: one master and one per room** (canvas §B4a):

- **One place:** one slider, the place's own volume.
- **Several rooms:** a **Volume** slider on top (labelled *Volume*, never *All speakers*, so it can't read as a
  play-everywhere button) and one slider per room under it. The master moves every room by the same
  ratio, keeping their balance. A room slider moves only that room. Each room has its own mute.
- Phone: in the remote's ⋯ volume panel, and the hardware buttons drive the master (R324's HUD).
- Mac capsule and GNOME bar: the volume button opens a popover with the same sliders.
- Desktop Playing page and the web player: an inline row under the transport.
- The state comes from R357's volume reports. A room that doesn't report shows *—* and its slider is disabled with the
  reason *{place} doesn't report its volume*.

**FR-R371-5 — Volume commands.** R369's `command` gains `set_volume { level }` (master) and
`set_volume { target_id, level }` (one room), plus `set_mute` in both forms. The server sends them to the receivers
and shows what they report back.

**FR-R371-6 — Strings** × en · da · fo (drafts):

| Key | en | da | fo |
|---|---|---|---|
| `group.add_speaker` | Add a speaker… | Tilføj en højttaler… | Legg ein hátalara afturat… |
| `group.left` | {room} left | {room} forlod gruppen | {room} fór úr bólkinum |
| `volume.master` | Volume | Lydstyrke | Ljóðstyrki |
| `volume.no_report` | {place} doesn't report its volume | {place} oplyser ikke lydstyrken | {place} sigur ikki ljóðstyrkina |

## Acceptance

1. Eyð plays *Cannery Lights* on Stue. In the remote's Speakers sheet she taps *Add a speaker…* → Gæsteværelse.
   It joins in sync, and the place line reads *Stue + Gæsteværelse*. *(Tests: `SpeakersSheetTest`, `SessionRoomsIntegrationTest`; the join itself is a manual check.)*
2. On the MacBook capsule she drags *Volume* from 60 % to 30 %. Stue goes 70 → 35 and Gæsteværelse 50 → 25. *(Test: `SessionRoomsIntegrationTest` for the route; the exact levels are Cast's own scaling, a manual check.)*
3. She adds Kontor the same way, and the line reads *Stue + 2*. Kontor is unplugged, and the line reads *Kontor left*
   for 5 s, then *Stue + Gæsteværelse*. *(Tests: `PlaceLineTest`, `SessionRoomsTest`; unplugging is a manual check.)*
4. No *Play on…* list, sheet or menu in any Ravilo app offers several places at once. *(Tests: `PlayOnListTest`, `PlayOnSheetTest`.)*

## Decided by the owner (2026-10-03)

- No cast-everywhere button, no *Make a group…*, no saved groups. Pick one place, then add another.
- 2026-10-04: one tap adds a room straight away, with no ticks and no confirm.

## Taken as leans

- *Volume* scales the rooms by the same ratio and keeps their balance.
- A phone, computer or TV app is never one of the rooms.

## Tests

Written against the reviewed design and the owner's decisions: *Add a speaker…* and each room's slider are on **every**
app. Android (`MediaRouter2` routing controller, API 30+) and the desktop (once the speaker test passes) act directly;
every other app sends `add_room` / `remove_room` / a room `set_volume` to the server. The server relays it to the app
holding the session's Cast link, or else to a relay app on that network, which then holds the link. The master always
goes to the receiver. Music only.

Paths as in R369: **B** backend `linuxX64Test`, **S** `:shared` `commonTest`, **U** `ravilo-ui` `commonTest`, **R**
`ravilo-ui` `androidUnitTest` (Robolectric), **C** `ravilo-castv2/src/commonTest/kotlin/dev/jellystructure/ravilo/castv2/`.

**1. Pure decisions**

- `RoomOpRouteTest` (**B**, new) — on `roomOpRoute(op, session, linkHolder, relayApps)` in `tv/SessionCommands.kt`
  (FR-R371-5, review item 8, owner decisions 1 and 2):
  - `` `the master set_volume and set_mute go to the receiver's socket` ``.
  - `` `a room op goes as session_command to the app holding the Cast link` ``.
  - `` `with no link holder a room op goes to a relay app on that network, which then holds the link` ``.
  - `` `with neither it is 409 unreachable` ``.
  - `` `add_room and remove_room take the same road as a room's volume` ``.
- `SessionRoomsTest` (**B**, new, on R368's `PlaybackSessions` with a fake clock) — review items 5–7:
  - `` `a members report replaces the server's room list and makes the target a cast_group` ``.
  - `` `the master never writes a room's level; only reports do` ``.
  - `` `a room's mute sets 0 and the server keeps the level before it; unmute restores that level` ``.
  - `` `a room missing from the next members report left, and the session keeps its other rooms` ``.
- `PlaceLineTest` (**U**, `seams/`, new) — on `placeLine(rooms, left, nowMs)` (FR-R371-3); extends what `CastGroupTest`
  does for R355's names:
  - `` `one room, two rooms, then the first plus a count` ``.
  - `` `a room that left is named for 5 s, then the line drops it` `` — acceptance 3.
  - `` `rooms are named in the order they joined` ``.
- `AddSpeakerTest` (**U**, `seams/`, new) — on `addSpeakerRows(targets, session)` and
  `addSpeakerRoad(app, sdkInt, linkHolder, relayOnline)` (FR-R371-1/-2, review items 2–4):
  - `` `only free speakers and displays are offered, each with its level` ``.
  - `` `a busy room is listed and cannot be tapped` ``.
  - `` `a Ravilo app is never a room` ``.
  - `` `the row is present only on a music session` `` (Cast groups carry audio only; books never cast).
  - `` `Android 30 and up adds directly; below 30, and on web, iPhone, TV and admin, it goes by relay` ``.
  - `` `the desktop adds directly only once the proven flag is set` ``.
  - `` `no link holder and no relay app shows the row disabled with its reason` `` (owner decision 1).
- `RoomRemovalTest` (**U**, `seams/`, new) — on `removeRoomPlan(rooms, room)` (FR-R371-2, review item 10):
  - `` `removing a room that isn't the first deselects it` ``.
  - `` `removing the first room is a move to the remaining one` `` (R372's *Move to*).
  - `` `removing the second-last leaves a one-place session` ``.
  - `` `removing the last stops it` ``.
- `VolumeRowsTest` (**U**, `seams/`, new) — on `volumeRows(session)` and `volumeKeysTarget(linked, onScreen)`
  (FR-R371-4, review items 9 and 11; owner decision 2):
  - `` `one place has one slider` ``.
  - `` `several rooms have the master labelled with cast.volume, then one slider each with its own mute` ``.
  - `` `a room with no reported level shows a dash, is disabled, and says why` ``.
  - `` `room sliders are live on every app while a link holder or relay app is online` ``.
  - `` `the phone's keys drive the linked cast, a server session only on screen, and the phone's own volume off screen` ``.
- `GroupControllerTest` (**U**, `seams/`, new) — on the `GroupController` seam (the Android actual wraps
  `MediaRouter2.RoutingController`), with a fake:
  - `` `add a speaker selects that route and leaves the sheet open` ``.
  - `` `the selectable routes are the add list` ``.
  - `` `a member route's level change reports members to the server` ``.
  - `` `members are reported on change only` ``.
- `RemoteCommandTest` (**S**, extend) — `volumeCommandsCarryAnOptionalCastDeviceIdAndAPercent` (master vs room, 0–100);
  `theOldPlayerCommandSetVolumeStillReads` (236's form, older apps).
- `CastMessageTest` (**C**, extend) — `` `SET_VOLUME to a member speaker carries a level or muted on the receiver namespace` ``
  (review item 7, the desktop's road).

**2. Route and socket integration**

`SessionRoomsIntegrationTest` (**B**, new; R369's loopback harness, with a fake receiver and a fake Android socket that
declares it holds the Cast link):

- `` `a master set_volume from the web app reaches the receiver and the reported level reaches every controller` `` —
  acceptance 2 (the server's side of it).
- `` `add_room from the web app reaches the link holder, and its members report updates every controller` `` —
  acceptance 1.
- `` `a room set_volume from the TV app reaches the link holder` ``.
- `` `with the link holder gone the add goes to the relay app` ``.
- `` `with no app able to reach the speakers the room op is 409 and the master still works` ``.
- `` `an older app's player_command set_volume still sets the master` `` (backwards compatibility).

`WireCompatTest` (existing) stays green: `members`, the room fields on `set_volume`/`set_mute`, `add_room` and
`remove_room` are additive.

**3. UI (Robolectric)**

`SpeakersSheetTest` (**R**, `music/`, new; the phone's Speakers sheet over `fakeTvApiClient` and a fake `GroupController`):

- `` `Add a speaker is the last row and one tap adds a room with no confirm and the sheet stays open` `` — acceptance 1.
- `` `a busy room's row does nothing` ``.
- `` `swiping a room left removes it` ``.
- `` `the master reads Volume and each room has its slider and mute` ``.
- `` `with no app able to reach the speakers, Add a speaker is disabled with its reason` ``.

`PlayOnSheetTest` (**R**, from R370) `` `no Play on list, sheet or menu offers several places` `` — acceptance 4.

Strings: `RaviloStringsTest` `the_group_keys_resolve_in_every_language` (`group.add_speaker`, `group.left`,
`volume.no_report`; the master reuses `cast.volume`).

**Only real speakers can confirm** (Gæsteværelse plus a second Cast speaker the owner names at the time; no other room
is named here)

- *Building the group from Ravilo* (`MediaRouter2`, Android 30+). From the Pixel playing on Gæsteværelse, *Add a
  speaker…* → the second speaker. It joins in sync with no new LOAD, and the line names both. Remove it: Gæsteværelse
  carries on alone.
- *The relay.* Do the same from the web app with the Pixel online and holding the link, then with only a relay app
  online.
- *Cast's group volume.* Set the rooms to 70 % and 50 % and drag the master from 60 % to 30 %. Record what Cast does to
  each room; acceptance 2 follows Cast's own scaling if it isn't exactly proportional.
- *Removing the first room.* Remove Gæsteværelse while it leads the group. Note the gap the move makes.
- *A room unplugged.* Unplug the second speaker: *{room} left* shows for 5 s on the Pixel and on the computer.
- *The desktop* (gates the desktop's direct road). From the Mac, try to grow a group through `ravilo-castv2`, and send
  `SET_VOLUME` to a member speaker that is in a group. Until both work, the desktop uses the relay.

## Dev review (2026-10-04, against `main` `5210045a`)

Read against R355 (spec and build notes), R357, R354's receiver half, `CastSender`/`CastSenderAndroid`, `ravilo-castv2`,
`Receiver.kt`, the resolved `androidx.mediarouter` (1.8.0-beta01, from the Gradle cache), the canvases
(`sessions-phone.js` §B4, `sessions-desk.js` §B4a, `sessions-rest.js` §B9) and `i18n/*.json`.
- **The master volume works from every app today**, through the receiver (item 6).
- **Adding a room from Ravilo is new work on Android** (R355 never built it) and **unproven on the desktop**.
- **Nobody but a linked Android app can see a group's rooms or their own levels** (item 5).

Twelve items; two are for the owner.

1. **Correction: R355 builds no group.** Android's output panel (⊕) builds it. R355 only **reads** the result.
   - `CastSender.members` comes from MediaRouter's selected route (its `SELECTED` members, R355 build note 1), and
     `castSessionName` names it.
   - "A Cast group that Ravilo builds on the fly (R355's path)" is therefore new. What R355 proved is the effect: the
     receiver moves onto the group alive, with no new LOAD, enrolment or Jellyfin session.

2. **Android: adding a room is possible, through a framework API.** In the resolved `androidx.mediarouter`
   1.8.0-beta01, `MediaRouter.addRouteToSelectedGroup`, `removeRouteFromSelectedGroup` and `transferToRoute` exist, but
   are `@RestrictTo(LIBRARY)` (checked in the jar). Don't build on them. The public road is the framework's
   `MediaRouter2.RoutingController.selectRoute`/`deselectRoute` (API 30+). The controller is the one androidx creates
   for the Cast session when media transfer is on.
   - `getSelectableRoutes()` is the *Add a speaker…* list.
   - The app's `minSdk` is 24, so the row is absent below API 30 (a check on `Build.VERSION.SDK_INT`).
   - Needs one device session on the two speakers before the UI is built.

3. **Every other app: no Cast, so no adding.**
   - **Desktop:** `ravilo-castv2` has no public way to grow a group. The multizone namespace is undocumented (report
     §8 Q5). The canvas itself marks it: *desktop depends on §8 Q5* (`sessions-phone.js:123`).
   - **Web, iPhone, TV app and admin (304):** no Cast at all.
   - A relay through an attached Android app is possible but fragile: it works only while that phone is awake and
     linked.

   Owner question 1.

4. **Music only.** Cast groups carry audio only (R355 *Out of scope*: video), and books never cast (R323,
   `MusicCast.kt:382`). So *Add a speaker…* appears only on a music session. The FR should say so; R372-2 already
   limits it to "music and books".

5. **Who knows the rooms.** The backend sees nothing when a speaker is added or removed (R355 point 2). The receiver
   runs on the group's endpoint, and CAF gives it only the group's own volume.
   - **The group's members and each member's level are known only to the Android app holding the session's Cast
     link** (`CastSender.members`, plus each member route's volume).
   - So that app reports them to the server: a `members [{ cast_device_id, name, volume, muted }]` field on its
     session report, on change. The server keeps them in `options_json`, with `target_kind = cast_group`.
   - **Consequences, recorded rather than hidden:**
     - FR-R371-3's *{room} left* shows only while such an app is linked.
     - A room added in Google Home with no Ravilo app watching never reaches the server.
     - With no linked Android app, the room rows show *—*, and R357 has nothing to report for them: its receiver report
       is the group level, not a member's.

6. **The master: use Cast's own group volume.** The receiver already obeys a volume command on its events socket
   (`ReceiverRemoteAction.Volume` → `context.setSystemVolumeLevel`, `Receiver.kt:372`) and reports the result (R357
   FR-R357-4).
   - On a group endpoint that is the group's volume, and Cast spreads it over the rooms itself. So `set_volume
     {level}` goes to the receiver from any app, the web and the TV included.
   - **The server never computes room levels from the master.** Two writers would race Cast's own scaling.
   - Acceptance 2's arithmetic (60 → 30 halves 70 and 50) must be checked on the speakers. Cast's group volume may not
     be exactly proportional. If it isn't, the acceptance follows what Cast does.

7. **One room's level.**
   - **Android:** a member route's `requestSetVolume`/`getVolume` (public). MediaRouter has no per-route mute, so a
     room's mute sets the level to 0. The level before the mute is held **on the server** (`options_json`), not in the
     app, so every app shows the same thing.
   - **Desktop:** `ravilo-castv2` can open a connection to each member speaker's own endpoint and send the receiver
     namespace's `SET_VOLUME {level | muted}`, which R330 already sends to one device. It needs a device test that a
     speaker running Google's multizone follower app accepts it.
   - **Web, TV and admin:** only by relay through an attached capable app (item 3).

8. **Wire.** R369's command gains `set_volume { level }` and `set_mute { muted }` (master), plus the same with
   `cast_device_id` (one room).
   - Levels are integer percent 0–100, R354's `RemoteVolume` scale. 236's `player_command` `set_volume {volume}` stays
     for older apps.
   - The master goes to the receiver's socket. A room op goes as `session_command` to the linked Android (or desktop)
     app, which applies it through its own Cast access. With no such app, the server answers `409 unreachable`, and the
     room's slider is disabled.

9. **Phone buttons.** R324's HUD drives the volume of a cast this phone is **linked** to (the Cast SDK). For a session
   the phone controls only through the server, the keys can be caught only while Ravilo is on screen (`onKeyEvent` →
   `set_volume`). With no media session for it, the keys stay the phone's own off screen. FR-R371-4's phone bullet
   holds for the linked case only.

10. **Removing a room.** The **first** room (the group's leader) can't be dropped without `STREAM_TRANSFER` (R355
    point 4 and open question 1).
    - So "removing the second-last room leaves an ordinary one-place session" works only when the room removed isn't
      the first.
    - Removing the first is a R372 *Move to* the remaining room: a new LOAD and a stop, with a short gap. That stands
      until stream transfer is built.
    - Swipe and × are fine.

11. **Strings.** `volume.master` repeats the shipped `cast.volume` word for word in all three languages (*Volume* ·
    *Lydstyrke* · *Ljóðstyrki*), so reuse it. `group.add_speaker`, `group.left` and `volume.no_report` are new.
    `cast.group` (*Speaker group*) stays where a row needs a noun for the group.

12. **Build order.** After R369, which is where commands exist. The master is small: the server forwards to the
    receiver, and the client gets the slider row. It can ship first on every app.
    - Then the Android room work: `MediaRouter2` add and remove, member reporting, member volume.
    - Then the desktop rooms, if the speaker test passes.
    - Tests: the members report replaces the server's room list; a room op with no capable app answers 409; the master
      never writes per-room levels.

**For the owner**

1. **Which apps get *Add a speaker…* now?** **Lean: the Android app in this phase. The desktop follows only if a test
   on the speakers shows our own Cast client can grow a group. The web app, the iPhone, the TV app and the admin
   don't get it,** since they can't reach the speakers.
2. **Each room's own slider where the app can't reach the speakers** (web, TV, admin, and a desktop if item 7's test
   fails). **Lean: show the master everywhere. Show the rooms' names and levels as last reported by the linked
   Android app, with no slider and the reason *{place} doesn't report its volume* when none is linked.** A relay
   through someone's phone is not worth its failures.

**Shipped bugs found (not fixed)**

None.


## Owner decisions (2026-10-04, after the dev review)

1. ***Add a speaker…* is on every app, through the relay** (R370 decision 1): Android and desktop build the group
   directly (Android via `MediaRouter2` routing controllers; desktop after the speaker test proves our Cast client
   can), and the web app, iPhone, TV and admin send `add_room`/`remove_room` to the server, which relays it to the
   Android/desktop app holding the session's Cast link — or, if none, to a relay app on that network, which then
   holds the link. No such app online ⇒ the item is shown disabled with *No phone or computer nearby can reach the
   speakers*.
2. **Each room's own slider on every app, through the same relay.** The linked Android/desktop app reports each
   room's level and applies room changes; the server fans them out. With no linked or relay app, the room sliders
   are disabled with *{place} doesn't report its volume*; the master still works (receiver path).
3. **Android below 11 (no `MediaRouter2` routing controller) adds a speaker through the relay**, like the web app
   (owner, 2026-10-04); the item is not hidden.

## Build notes (2026-10-05)

**Server:** room ops (`add_room`, `remove_room`, a room's `set_volume` / `set_mute` with `cast_device_id`) go to the
app holding the session's Cast link (`roomOpRoute`: link holder · relay app · 409 unreachable); music only. A room's
mute is a level of 0 with the level before it kept in `options_json`. The master `set_volume` goes to the receiver
(R369's routing, legacy `player_command` for an older one). `POST /api/tv/playback/sessions/members` takes the rooms
from the link holder (`SessionMembersReport`); `roomsDiff` writes *room added / removed* to the timeline and sets
`left_room` / `left_at` (FR-R371-3); `target.kind` becomes `cast_group` and the place line *A + B* / *A + 2*.
`SessionDetail.ops` carries `add_room` / `remove_room` / `room_volume` only while an app can reach the speakers.

**Apps:** `GroupController` seam; the Android actual (11+) wraps `MediaRouter2.RoutingController`
(`selectRoute` / `deselectRoute`; a room's level is NOT `setRouteVolume` — see the DEB-1959 note below); null on the web, the desktop and Android < 11 (they go through the
server). While a music cast is linked the Android app reports the rooms every 3 s on change. The remote's
`SessionVolumePanel`: one slider, or *Volume* + one per room with mute and ×, *—* with *{place} doesn't report its
volume*, *Add a speaker…* (one tap, no confirm, stays open; disabled with *No phone or computer nearby can reach the
speakers*). The admin row gets the same sliders. Strings `group.add_speaker`, `group.left`, `volume.no_report`,
`group.no_reach` (`volume.master` reuses `cast.volume`).

**Completed 2026-10-05:** (1) **the relay joins the link.** An app whose platform can group declares
`group_control` on its events socket (Android 11+, where `platformGroupController()` exists); the server sends a room
op only to such an app — the link holder if it declared it, else a relay app on that network that sees the device —
and names the session's Cast device in the envelope (`place_cast_device_id`). A relay with no link selects that route
(joining the running receiver, `MusicCast.relaying` so it mirrors nothing), acts once connected, and keeps the link so
the next room op is immediate (`roomOpJoinPlan`: act · join · cannot; `CastController.joinForRooms`). (2) **The
desktop goes through the relay** — its Cast stack is a plain CASTV2 sender, which cannot form a multi-room group (that
is the Cast SDK's routing controller on Android, and Google's own apps); it declares no `group_control`, so a room op on
a session the Mac or Linux app cast goes to an Android app on that network, and with none the rooms are disabled with
*No phone or computer nearby can reach the speakers* while the master still works. (3) **Removing the first room is a
move** to the next room (`removeRoomPlan` in the remote's ×: R372's *Move to*, the session keeps its id; the last room's
× stops the session; any other room is deselected). (4) unchanged: the phone's own Now playing ⋯ Speakers sheet;
*Add a speaker…* lives in the session remote. MediaRouter2's route ids are matched to Cast device ids by the id's tail
or the name; only a device session confirms it.

**Tests:** `SessionCommandRuleTest` (room routing, room ops, `roomsDiff`, `roomOps`), `GroupRulesTest` (11),
`RoomJoinPlanTest` (5), the loopback `SessionRoomsIntegrationTest` (4: the master to the receiver; `add_room` to a
`group_control` link holder and its members report reaching the controllers; a link holder that cannot group hands the
op to the relay with `place_cast_device_id`; nobody ⇒ 409 and no room ops offered, the master still works).

**Fixed after the Pixel 9 Pro test (2026-10-05):** *Add a speaker… → a Nest Hub* started Google's Default Media Receiver
on the hub, grouped nothing, and the remote said *Can't reach* the speaker. Now: only speakers are ever offered (a display
— a route with remote video playback — is filtered out on the routing controller and in the list), and once the link
holder has reported what its controller says can join (`SessionMembersReport.selectable` → `SessionDetail.addable`),
exactly those; an add that the controller refuses or that does not show among the members within 6 s is reported
(`failed`) and every remote says *Couldn't add {room}* for 5 s (`group.add_failed`; `SessionView.room_failed`), the
session keeps its rooms; a room op no longer waits on the session's revision, so it never turns into *Can't reach*.
Tests: `SpeakerRoundTwoTest`, `PlaybackSessionsTest`. Whether two speakers group from the Pixel is still the device check.

**Add a speaker on the Pixel 9 Pro, round 4 (2026-10-05) — what Play services does, and what Ravilo does about it.**
From the system log (MediaRouter2 service + Play services' Cast provider):
1. *Add (works):* `selectRouteWithRouter2` on the member's route → Play services publishes a `Stue + 1` dynamic-group route
   and one `…-member` route per room; the app's Cast session moves onto the group route (RECONNECTING ~200–240 ms, then
   CONNECTED — since round 3 not treated as an end). The group then held for more than 30 s.
2. *A room "drops" 3 s later:* Play services rediscovered devices over mDNS and republished its routes (`Published 10 routes`,
   `CastDynamicGroupRC … Published 6 dynamic routes`); the selected routes read right then listed the leader alone. Ravilo
   read membership once per 3 s poll and reported Gæsteværelse gone. Now a room gone is reported only when two reads in a
   row agree (`MembershipDebounce`; a room added or a level change is reported at once; an empty read — no controller —
   never). Whether the speaker really stopped playing that time cannot be told from the logs.
3. *Re-adding the room right after it left ended the session:* 400 ms after `onAddMemberRoute`, Play services' process
   **died** (`unregisterManager … died: true`, `Scheduling restart of crashed service CastMediaRoute2ProviderService`),
   every Cast route vanished, the session ended with it (unselect reason 2) and the receiver played on with no controller.
   This is a Play services crash, not something Ravilo can prevent by itself. Ravilo now (a) waits until a room has been
   gone 10 s before adding it again (`RoomCooldown`), and (b) when the Cast session drops within 15 s of a room op while the
   server still has the session, rejoins it: it looks for the Cast device again for up to 30 s (the restarted provider
   republished the routes after ~2 s) and selects it, which joins the receiver still playing — no LOAD (`rejoinAfterDrop`,
   `CastController.rejoin`). The phone's paused copy from the hand-back is replaced by the speaker's state once joined.
   Tests: `SpeakerRoundTwoTest`.
**Known limits:** a dynamic group lives in Play services, not in Ravilo; its routes are republished whenever devices are
rediscovered, a member can leave on Play services' own decision, and adding a member can crash Play services' Cast
provider (seen once, re-adding a room that had just left). Ravilo reports what the group's route says after two agreeing
reads, refuses nothing that Play services offers, and rejoins a session such a crash dropped; a group that Play services
itself dissolves is not rebuilt. A display (Nest Hub) never joins a speaker group (round 2).

**Removing a room, round 5 (2026-10-05):** deselecting Gæsteværelse from *Stue + Gæsteværelse* made Play services move
the session to another endpoint (`setPlaybackDevicesForSession` → `Endpoint switch status code 2310` →
`onApplicationDisconnected`): Cast's stream transfer, which asks the playing receiver for its state and resumes a new
instance from it. Ravilo's receiver handed on nothing of its own, the resumed LOAD carried no songs and failed, and the
receiver went idle and closed on both speakers; the phone's link sat in RECONNECTING and then ended. Now the receiver
answers `SESSION_STATE` with its queue, song and place (`castTransferState`) and runs `RESUME_SESSION` as a LOAD of that
state at the place Cast reports (`castResumedLoad`) — on the device it is already signed in on, no hand-off code. And on
the phone, a session that drops within 15 s of a room op is rejoined on the group's leader (the place the server names;
a group's link name reads *Stue + 1*, now resolved to its leader); if nothing plays there 4 s after the join, the music
the phone took back is sent there again from its place (a move, not a loss). Tests: `CastTransferStateTest`,
`SpeakerRoundTwoTest`. The receiver ships with the backend (`/cast/`); only the speakers can confirm the transfer.

**Main-thread audit (bug 15):** every `CastRoute.select()` (move, start, relay, room-op join, rejoin) reaches Android's
`selectRoute`, which re-posts to the main looper (ebb156cf); Cast SDK calls go through `onMain`; the room ops, the members
poll and the leftover release run in `LaunchedEffect` (main); MediaRouter2 calls log if they are ever made off the main
thread.

**Only real speakers can confirm:** building the group from the Pixel; Cast's group volume scaling; a room unplugged;
the desktop road.

**DEB-1959 note (2026-12-01, restores FR-R371-4/-5; no change to what the spec promises).** `MediaRouter2.setRouteVolume`
throws on an app's own router (proxy routers only, SDK 36.1 `MediaRouter2.java:4273`), so no phone ever moved a room's level
(DEB-1983, step 1). The link holder now sets the member speaker's own receiver over CASTV2: it finds the device as R378's
relay does (`_googlecast._tcp`, `AndroidCastDiscovery`), matches the room by TXT `id` then by name (`matchCastRoom`), and sends
`SET_VOLUME` on the platform receiver (`CastSession.setVolumeConfirmed`). The members are read again 1.5 s after the write.
Every refusal is logged under `RaviloSessions`.

## Amendment 2026-10-23 — where the volume sits, and how the slider behaves (DEB-2185)

**FR-R371-4:**
- **Where.** On the phone, the volume row is on the one remote itself (`one-remote-for-every-playback.md` FR-10), not
  only in a ⋯ panel, for every kind (a TV included). The exact placement for music is revision 3's (DEB-2222). The
  master + rooms rule, *Volume* never *All speakers*, and the *—* / *{place} doesn't report its volume* rule stand.
- **How the slider behaves.** That spec's FR-11 and FR-12 now apply to every slider here, master and room alike:
  - it opens at the reported level, never 0;
  - no report moves the thumb during a drag;
  - the requested level is held while in flight;
  - it returns to the reported level 3 s after release if no matching report came;
  - it follows changes from elsewhere live.

## Amendment 2026-12-14 — *Add a speaker…* for a TV film's sound (DEB-8494)

Dev review item 4 and the server's guard limited *Add a speaker…* to music, because a Cast group carries audio only.
A TV film whose **sound** plays on a speaker is audio on the speakers too, so the room ops (`add_room`, `remove_room`,
a room's volume) are also offered for a film or episode session that names a speaker in its `sound` field. They go
by the same road: a `group_control` Android app, with no gateway ⇒ disabled. FR-R371-1 to FR-R371-5 otherwise hold.
Spec: [`a-films-sound-plays-on-a-cast-speaker-in-sync.md`](a-films-sound-plays-on-a-cast-speaker-in-sync.md) (FR-10,
FR-11).

## Amendment 2026-12-15 — a room op the phone cannot act on is never a silent nothing (DEB-8808)

Found by QA on the Pixel 9 Pro (Android 17, Play services' Cast routes): *Add a speaker…* did nothing and said nothing — the session log read
`add_room … (link NONE, on null, place <a>)` then `cannot reach <a> for add_room`. `roomOpJoinPlan` returned `CANNOT` because no route in the
phone's list had `deviceKey == place`. FR-R371-2's own text and the Pixel 9 Pro fix above (`failed`, *Couldn't add {room}*) promise the person a
line; this is the road that never gave it. Amended:

1. **The place's route is found the way `GroupController` finds a device** — by `deviceKey`, else by the tail of the route's id (a Cast route
   provider ends its id with the device's id; with no `CastDevice` in the route's extras the key falls back to that id), else by the place's name
   as the server lists it (`routeForKey`). A group route is never taken by tail or name. The same lookup serves a move, a start, a relay and a rejoin.
2. **A route that is missing for a moment is waited for** (3 s, as a move waits): Play services republishes its list after a LOAD.
3. **An add the app cannot act on is reported `failed`** (`SessionMembersReport.failed`, by session id; no wire change): every remote says
   *Couldn't add {room}* for 5 s and the session keeps its rooms. A removal or a level has no such line and stays logged.
4. **The log names the cause**: the `cannot reach` line carries the phone's route names, device keys and route ids, so the next device run shows
   whether the key, the id or the route itself was missing.

Tests: `RoomJoinPlanTest` (`routeForKey`, `unreachableRoomReport`). Not provable in CI: whether the Pixel 9 Pro's routes now resolve — that is the
device check (DEB-8120, DEB-2613).

## Amendment 2026-12-18 — one song on two rows keeps one list of rooms (DEB-9222)

Found by QA on the Pixel 9 Pro (DEB-8809): after *Move to… → Stue* the server held two live rows for the one song — the phone's own
(target kind `app`, the one the phone's members report is keyed to) and the one the Stue receiver made about a second later (target kind
`cast`). The remote opened the receiver's row, whose `rooms` and `addable` were null, so *Add a speaker…* opened an empty list, with nothing
to tap and no *Couldn't add {room}* — a silent nothing, which FR-R371-2 (as amended 2026-12-15) forbids. The phone reports its members on
change only, so the second row never heard them. `add_room` sent through that row worked; only the list was missing. Amended:

1. **A members report reaches every live row of the song the reporting app holds or minted** (same item, lane and owner; target the app
   itself or a receiver it redeemed), not only the one row it named. The rooms, the `addable` list, a room that left and a failed add
   (*Couldn't add {room}*) are the same on each, whichever row a remote opens.
2. **A row a receiver makes for a song its minting app already reported rooms for starts with those rooms and that `addable` list.**
   The wire is unchanged: `rooms` and `addable` already exist on the session detail.

Tests: `PlaybackSessionsTest` (*the phone's room report reaches the row its receiver makes later and the one made before it*). Not provable
in CI: that the Pixel 9 Pro's remote now lists Gæsteværelse under *Add a speaker…* — the device check (DEB-8809 step 1, DEB-8120, DEB-2613).

## Amendment 2026-12-27 — *Couldn't add {room}* is drawn again, and a room op asks for an active scan (DEB-11017)

Found by QA on the Pixel 9 (DEB-2613, build `1.86-17`): *Add a speaker…* listed the speaker, accepted the tap and nothing happened and nothing was
said. Two defects stood behind the one silence:

1. **The line was never drawn.** The server held the failure (`room_failed`, `room_failed_at` on the session row — the backend's log read
   *couldn't add {room}* for each of the four attempts), but the screen that drew it (the Pixel 9 Pro fix of 2026-10-05) retired with DEB-2223's one
   remote, and the remote that replaced it reads neither field. Amended: **the remote's state line reads *Couldn't add {room}* (`group.add_failed`,
   in the warning colour) for 5 s from `room_failed_at`**, on the server's clock as every other session time is drawn, from the server's driver and
   from this app's own link alike. It never outranks *Moving to…* or *Couldn't move to…*. No wire change: both fields already ride on the row.
2. **The phone's routes held the two TVs and no speaker** (`activeScan=false` in Play services' discovery request: Ravilo asks for
   `CALLBACK_FLAG_REQUEST_DISCOVERY`, which only listens, and a speaker that has not announced itself lately is not in the list). Amended: **a room
   op whose place is not in the phone's routes asks Play services for an active scan (`CALLBACK_FLAG_PERFORM_ACTIVE_SCAN`) while it waits**, and the
   wait for the route is 6 s instead of 3 s while it scans. The scan is released when the wait ends, found or not; a place still missing after it is
   `CANNOT` and says *Couldn't add {room}* (1).

Tests: `RoomFailedLineTest` (the 5 s window on the server's clock). Not provable in CI: that the Pixel 9's Play services now lists the speaker after
the scan — the device check (DEB-2613; DEB-8809's step, three times in a row after a force-stop and relaunch).
