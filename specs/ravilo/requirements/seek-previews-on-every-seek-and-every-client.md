# A picture of the moment on every seek, on every client

Task: DEB-8849

> Owner, DEB-8849 (2026-12-17): *"it should always provide the preview for all tvs, phones, web and desktop while doing
> fast forward/backwards. Please create tasks to make sure itll always work."* It follows a viewer's report from the
> evening of 2026-12-16: on an Android TV running 1.80, fast forward and rewind showed no picture.

## Scope

Extends DEB-5849 (`preview-pictures-while-scrubbing.md`), which put the tile on the TV chrome's bar and on Samsung's time
chip. DEB-5849's sheet route, ticket descriptor, tile arithmetic (`ScrubPreviewTile`), sheet holder (`ScrubSheetHolder`)
and the drawn `.pl-trick` tile are reused unchanged. This spec adds the seeks and the clients DEB-5849 left out.

- **Seeks in:** the remote's ◀◀ and ▶▶ keys on Android TV (Google TV and other Android TV sets) and on Samsung; ← and → on the
  Mac and Linux players; a drag on the phone's bar; a chain of double-taps on the phone; the phone's scrubber while it
  casts.
- **Seeks unchanged:** Left/Right with the chrome hidden on Android TV keep R251/R350's rule (the first press only reveals
  the chrome); D-pad steps on the bar already show the tile. A seek that comes from outside the app (a voice command, a
  media notification, Google Home, the Jellyfin dashboard) lands at once and shows nothing, as today.
- **Chromecast's own screen** stays without an overlay of ours on a seek (owner, 2026-10-05, `Receiver.kt:387`). When casting,
  the picture is drawn on the phone that scrubs (FR-6).
- Amends, each with a dated note in its own file: DEB-5849 (its "Clients out" and "What this does not do yet"), R244
  FR-R244-9 (the phone's "No thumbnail preview"), R329 FR-R329-6 (← and → seek at once) and the Samsung full-app spec's
  media-key line (rewind −10 s, fast-forward +30 s at once).

## Why it failed on 2026-12-16

**Found on DEB-8853 (prod evidence, 2026-12-17): no film has preview sheets at all.** Every title the viewer played that
evening was a film. The media server returned an empty `Trickplay` for each of them, so every ticket's `scrub_previews` was null and
the TV showed the time only. That is DEB-5849's designed fallback, not a client defect. Preview extraction is off on the film library, and on
the second film library. "Extract during library scan" is on there, but it does nothing while extraction is off. Over the media server's
list: 4998 of 5000 episodes have sheets, and none of the films do. The set and the app (1.80) were fine. No sheet was requested, and
a title's single media source matches its id. So DEB-5849 P-1 was still true: *"Until a film library is turned on and its
backfill finishes, films show the time only"*. It was never acted on.

The code shows two more ways a 1.80 client shows the time only. Neither caused this report, and this spec closes both:

1. **◀◀ and ▶▶ never show a tile.** `onMediaKey` (`PlayerScreenState.kt:1566-1567`) maps them to `skip()`, an immediate seek
   that never sets `scrubbing`, so `SeekRow` never draws the tile. Samsung's `Screen.kt:1592-1593` does the same with
   `seekBy`. Only D-pad steps *on the focused bar* scrub. A Sony or Samsung remote has dedicated ◀◀/▶▶ keys, and they are
   what a viewer reaches for to fast forward. DEB-5849's QA (DEB-6309) tested D-pad steps on the bar only.
2. **Nothing records whether a tile was offered or drawn.** The ticket's descriptor is not logged, the sheet route writes
   no request line, and a failed fetch or decode leaves no trace on the server. DEB-8853 could only prove "nothing was
   fetched" from the absence of files in the cache directory.

## Requirements

### FR-1 — ◀◀ and ▶▶ scrub, with the picture, and land once

On Android TV and on every client drawing the TV chrome that receives the media keys:

- ◀◀ or ▶▶ starts a scrub from the playing position, or moves the scrub already running: −10 s for ◀◀ and +30 s for ▶▶,
  today's `SKIP_BACK_MS`/`SKIP_FWD_MS`. The chrome shows, focus goes to the bar, and the tile shows exactly as on a D-pad
  step (DEB-5849 FR-4, FR-6), with the spinner until the sheet is decoded.
- A held key repeats at the platform's key repeat, one step per repeat.
- The seek lands **once**: 1.5 s after the last ◀◀/▶▶, or at once on OK or Play. Back cancels: the scrub ends and the video
  keeps playing where it was. Left/Right during the scrub step it as on the bar (−/+ `scrubStep()`).
- Playback does not pause during the scrub; the picture keeps playing under the chrome until the seek lands.
- No descriptor, or a failed fetch: the same accumulate-and-land rule, with the time only. One seek instead of one per press
  is a QoE gain of its own: each press today restarts the buffer.
- `commitScrub` is the one place the seek lands, so R363's `viewerSeek` and R244's release haptic behave as for a bar scrub.

### FR-2 — The Mac and Linux players: ← and → follow FR-1

`playerArrowsSeek` platforms (desktop) treat ← as ◀◀ and → as ▶▶ under FR-1 (scrub, tile, land 1.5 s after the last key or
on Return/Space, Esc cancels). A drag on the bar is unchanged (DEB-5849 FR-6). Ravilo Web keeps its arrows as D-pad moves,
which already scrub on the bar; it gains FR-1 for the media keys a browser forwards.

### FR-3 — Samsung: ◀◀ and ▶▶ follow FR-1

`MediaRewind`/412 and `MediaFastForward`/417 (`Screen.kt:1592-1593`) start or move the `#ov-seek.scrub` state that arrow steps
use today, so `#ov-trick` shows the tile (DEB-5849 FR-7). Same steps, same 1.5 s landing, Enter or Play lands at once, Back
cancels. Through `ScrubSheetHolder`, as the arrow steps.

### FR-4 — The phone: a tile above the thumb while dragging

Replaces R244 FR-R244-9's "No thumbnail preview". Drawn by a design round (DEB-8856) before it is built; its pick is written back
here.

- While the bar is dragged, the tile (DEB-5849 FR-5's rectangle) shows above the thumb with the time bubble, clamped inside
  the screen's safe area in both orientations. The rest of FR-R244-9 stands: the thumb grows, the ghost mark, the haptic on
  release only.
- The same fetch rule as the TV (DEB-5849 FR-4, `ScrubPreviewSheets`): nothing at Play, one sheet on the first movement,
  at most two decoded, freed when the chrome hides.
- A chain of double-taps (R244 FR-R244-4: −10 s left, +30 s right, accumulating) keeps landing as today; the round decides
  whether the chain also shows the tile beside its ripple. Until then it shows what it does today.
- Descriptor null or a failed fetch: the time bubble alone, as today. Never an empty frame.

**The round's pick (DEB-8856, `d3459e98a`; written back 2026-12-17, DEB-8862).** The round's recommendation is adopted on
every point. Each is a choice about how the tile is drawn, so this team decides it (owner, DEB-8494, 2026-12-14) and the
owner can overrule it on the pictures on DEB-8862.

- **The tile** is the TV's `.pl-trick` at **160 × 90 dp in portrait and in landscape**, radius 10, the same 2 px white edge
  at 55 %, the `#0a0c13` ground and the TV's shadow, with no label. One size in both orientations: a 320 × 180 px tile on
  a Pixel 9 is drawn at 1.31× rather than 200 × 112's 1.64×, and stays sharp. A tile shorter than 16:9 is letterboxed
  inside it (DEB-5849 FR-6).
- **Placement** is `ScrubPreviewTileOverlay`'s rule: centred on the thumb and clamped to the bar's two ends. The bar is
  already inside the safe area in both orientations, so the tile is too. At a clamped end the thumb runs out from under
  the tile, and the bubble stays centred under the tile.
- **The time bubble** sits under the tile. It is the drawn `.mp-bub` (`design/ravilo/mobile/ravilo-mobile-player.css:65`):
  a dark pill, `rgba(10,12,19,.94)`, JetBrains Mono 14 semibold, with dark-surface ink (`#f3f4fb`) in every theme.
  This replaces the built white Sora pill (`PlayerHandsetChrome.kt:516-523`), which never matched R244's drawing. The
  bubble is the same with no tile.
- **Before the first sheet is decoded,** the tile's frame shows with the TV's small spinner (DEB-5849's moment D), so
  nothing pops in above the bubble. Reduced motion shows the spinner as a still arc.
- **What sits under the tile steps aside while the finger is down:** the rail and the centre transport in the player, and
  the title block on the cast remote (FR-6). They fade with the chrome's own 0.2 s and come back on release. Reduced
  motion: they go and come back at once. This applies to every drag, with or without a tile: none of them can be
  pressed mid-drag, and in portrait today's bubble alone already collides with the rail's centre label.
- **A chain of double-taps shows no tile.** It keeps today's ripple and accumulated amount: the video has already jumped,
  and in portrait a 160 dp tile does not fit inside the 157 dp ripple.
- The drawn round is `design/incoming/2026-12-17-seek-preview-on-the-phone/` (`seek-round.css`, PNGs `s1`–`s7`).

### FR-5 — Downloads carry their sheets

A downloaded film or episode on the phone or desktop stores its preview sheets with it (a two-hour film at 10 s per tile
and 10 × 10 per sheet is 8 sheets, about 2–3 MB). The download fetches them through the sheet route after the file, and a
failure to fetch them never fails the download. `buildLocalTicket` (`LocalPlay.kt:31`) gives a descriptor whose `url` reads
the stored sheets, so FR-1, FR-2 and FR-4 work offline. A download made before this change has no sheets and shows the time
only.

**How the phone learns the cut (DEB-8864, 2026-12-17).** The download ticket (`POST /api/tv/download/start`) carries the same
`scrub_previews` descriptor a play ticket does, chosen for the ticket's own media source, additive and null when the title has
none or from an older server (an older phone ignores the key). The phone keeps the descriptor beside the media when the ticket
arrives, and when the download is complete it fetches each sheet it does not yet hold through the sheet route, one at a time,
with the device token. A sheet that fails is left out and tried again the next time the app starts; it never changes the
download's state. An offline play reads each sheet from the phone's own storage and fetches nothing: a sheet that is missing
shows the time only. Downloads exist on the Android phone only, so that is where this is built; the desktops have no download
surface to carry sheets.

### FR-6 — Scrubbing while casting shows the picture on the phone

When the phone is the remote of a cast (Chromecast or a Ravilo TV), dragging its scrubber shows FR-4's tile on the phone.
The phone reads the descriptor of what is playing from the backend, additively on the remote's existing now-playing data,
with the cast's own media source. The TV's screen shows nothing new (Scope).

The remote's tile, bubble and step-aside are FR-4's (the round's `s7`, in Aurora, Daylight and Noir). The bubble keeps its
dark ground and light ink on the Daylight remote: the shipped `.mp-bub` takes `--ink`, which is dark in Daylight, and
the time would vanish. The tile keeps its white edge on Daylight for parity with the TV, and its picture and shadow carry
its boundary there.

**How the phone learns the cut (DEB-8865, 2026-12-18).** The session row (`SessionView`, the remote's existing now-playing
data) carries the same `scrub_previews` descriptor a play ticket does, additive and absent for music and books, for a
title with no sheets for the place's media source, for a viewer who may not see the title (the row's other fields are
blanked for that viewer too), for a row that has ended, and from an older server (an older phone ignores the key).
The server keeps the descriptor each ticket it builds for a place carries, by that place and item, and the row reads it
back: it is the cut of the **cast's own** media source, never the phone's. A server restart forgets it until the place
asks for its next ticket, and the remote shows the time alone until then. The phone fetches the sheets through the same
sheet route as itself (its own device token; the visibility gate is the phone's), with FR-4's rule, and frees them when
the remote closes. A cast this app holds the link to takes the descriptor from the server's row for that cast, since the
receiver's own status has none. The remote's title (kicker and title) fades with FR-4's step-aside on every drag.

### FR-7 — Every play says whether it could show a picture

So the next report is answered from data:

- When a ticket is built, the backend writes one log line per start with the item, the media source and the outcome:
  `scrub previews: offered <width> <count>`, or `none: no sheets for this source`, or `none: no sheets for this item`. The
  playback session keeps the same outcome.
- The sheet route counts the sheets it serves per playback session, and logs an upstream failure with the item.
- `PlaybackQoeReport` gains, additively, `scrub_tiles_shown` (count), `scrub_tiles_missing` (count of scrubs that ended
  with no picture) and `scrub_tile_failure` (null, `no_descriptor`, `fetch` or `decode`; the last one seen). Old clients
  omit them; old servers ignore them. `playback_qoe` stores them.

### FR-8 — Every video library makes sheets (estate precondition, and the admin says when one does not)

- **Estate (not ours to execute):** preview extraction on for every video library, including both film libraries, and set to
  run during the library scan so a new arrival has its sheets before its first play. This is the change that fixes the
  2026-12-16 report; nothing in the clients does. When DEB-8854 read it on 2026-12-17, about 500 films (around 770 h) and 21
  episodes had no sheets, and the server-wide settings were software decode, every frame, one thread. The cost settings
  (key frames only, hardware decoding once tested against live transcodes, the existing 03:00Z task as the backfill
  window) are the estate's call. DEB-8854 carries it: Munin read the state, Viti makes the change.
- **Admin:** the advisor's per-library preview row (DEB-5849 FR-8) is raised from a suggestion to a warning on any video
  library with extraction off, and says how many of its titles have no sheets. Admin only; no viewer text.

### Strings

FR-1 to FR-6 add none. FR-8's advisor wording is admin-only English, as every advisor row.

## Design

FR-1, FR-2 and FR-3 reuse the drawn TV tile and Samsung's `#ov-trick`; no round. FR-4 (and with it FR-5 and FR-6 on the
phone) needs a round: DEB-8856, Rannvá, returned in `d3459e98a`. Its pick is written into FR-4 and FR-6.

## Acceptance

1. Android TV: during a series episode with sheets, three presses of ▶▶ show the tile at +30, +60 and +90 s and the seek lands
   once at +90 s 1.5 s later; the backend sees one seek, not three.
2. Android TV: ◀◀ then Back leaves playback where it was; ▶▶ then OK lands at once.
3. Samsung: the same two checks with the Samsung remote's ◀◀/▶▶.
4. Mac or Linux: → three times shows the tile and lands once; Esc cancels.
5. A title with no sheets: ◀◀/▶▶ accumulate and land once with the time only, on each TV client.
6. Phone: dragging the bar shows the 160 × 90 tile above the thumb in portrait and in landscape, inside the screen at
   both ends of the bar, with the rail and the centre transport gone until release; a title with no sheets shows the
   dark time bubble alone; a chain of double-taps shows no tile.
7. A downloaded episode played with the network off shows the tile on a drag.
8. Casting from the phone: dragging its scrubber shows the tile on the phone; the TV shows none.
9. Every start logs its preview outcome; a QoE row after a scrub with no picture carries the reason.
10. The admin advisor warns on a video library with extraction off.
11. A released 1.80 APK against the new backend plays, scrubs and fast-forwards exactly as before.

## Build order

One engineer, in order. FR-4's slices wait for DEB-8856's pick.

1. **FR-1 + FR-2** (DEB-8857) — `PlayerScreenState.kt` (`onMediaKey`, `dpadLeft`/`dpadRight` on `playerArrowsSeek`, a landing timer
   beside `commitScrub`), `PlayerScreen.kt` only if `SeekRow` needs the scrub flag earlier. Tests in
   `ravilo-ui/src/desktopTest`: three ▶▶ → one `seekTo` at +90 s after 1.5 s; OK lands at once; Back cancels with no
   `seekTo`; no descriptor → same landing; the tile node is present while the scrub runs.
   `JAVA_HOME=~/.jdks/jbr-21.0.11 ./gradlew :ravilo-ui:desktopTest --tests '*PlayerMediaKeyScrub*' --console=plain`.
2. **FR-7** (DEB-8858) — backend log line and session outcome (`PlaybackService.scrubPreviewsFor`), the sheet route's per-session count
   (`ScrubPreviewService`), the three QoE fields (`shared/.../tv/Models.kt`, the QoE store's migration, each client's report).
   Tests: `PlaybackScrubPreviewTicketTest` (outcome per case), `SessionWireTest` (QoE fields absent → defaults),
   `WireCompatTest` untouched. `./gradlew linuxX64Test --tests '*ScrubPreview*' --console=plain`.
3. **FR-3** (DEB-8859) — `ravilo-screen/.../Screen.kt` and `ScreenPlayerChrome.kt`; Playwright in `tests/e2e/ravilo-screen-player.spec.ts`:
   three `MediaFastForward` presses → the tile's `background-position` for +90 s, one seek, Back cancels.
4. **FR-8 admin** (DEB-8860) — `advisor/JellyfinAdvisorService.kt` and its test.
5. **FR-4** (DEB-8862) — after DEB-8856: `PlayerHandsetChrome.kt` (the bubble at `:516`), reusing `ScrubPreviewSheets` and the tile drawing.
6. **FR-5** (DEB-8864) — the download store and `LocalPlay.kt`.
7. **FR-6** (DEB-8865) — the remote's now-playing data (additive) and the phone's cast scrubber.

## Amendment 2026-12-27: the new video player is the default from v1.88 (DEB-11088)

From v1.88, films and episodes on Android TV, the phone held sideways, Ravilo Web, the Mac and Linux play in the new
video player (`a-calmer-video-player-behind-an-experimental-setting.md`, FR-17).

- **FR-1** (◀◀ and ▶▶ scrub): in the new player, Left and Right on the bar do what ◀◀ and ▶▶ do: −10 s and +30 s,
  with the picture, landing 1.5 s after the last press (FR-3 there). So Left/Right during a scrub step it by −10 s and
  +30 s, not by `scrubStep()`. The rest of FR-1 holds. In v1.88 the `scrubStep()` step holds only for the old player
  behind the *Old video player* switch (FR-18 there). From v1.89, which removes the old player (FR-19), it governs
  nothing.

## Amendment 2027-01-01 (DEB-11787) — a tap jumps, a hold glides

Owner, DEB-11787, decision `c1c57140` (*Tap jumps, hold glides*). FR-1 changes in two places, taken over by [`fast-forward-and-rewind-a-tap-jumps-a-hold-glides.md`](fast-forward-and-rewind-a-tap-jumps-a-hold-glides.md)
(FR-1, FR-2, FR-3):

- *"A held key repeats at the platform's key repeat, one step per repeat"* ends. A press is one step at once, and a press
  still down after 400 ms becomes a glide that starts at 30×, doubles every 0.8 s and tops out at max(240×, runtime ÷ 5 s), taking back the last 0.2 s of travel on release. Key repeats are never steps.
- *"1.5 s after the last ◀◀/▶▶"* becomes **0.8 s** after the last tap or after a glide's release. The same holds for the
  2026-12-27 amendment's Left and Right on the bar, for FR-2's Mac and Linux arrows, and for FR-3's Samsung keys.

The rest of FR-1 holds: the picture, OK or Play lands, Back cancels, no pause, and `commitScrub` is the one landing.
