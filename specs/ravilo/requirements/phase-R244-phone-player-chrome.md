# Phase R244 — The player on a phone

> `PlayerScreen` renders the **TV chrome verbatim on a phone**: 48 dp gutters, D-pad pills with focus
> rings, forced sensor-landscape, no gestures, no safe-area reads. A phone held upright has no player at
> all. This phase gives the handset its own chrome — transport centred on the picture, secondary controls
> on a thumb-reachable rail, the conventions every phone video app has made invisible — while leaving the
> TV untouched. It deliberately does **not** add playback speed.

## Scope

The phone's own player chrome; the TV chrome is untouched. Built from the research report
`ravilo-mobile-player-chromecast-ios-2026-09-16.md` §6; its Chromecast pair is R245. Dev review and
implementation notes are at the bottom. FR-R244-9's "No thumbnail preview" is superseded by DEB-8849 (amendment
below).

Design / reference implementation: `design/ravilo/Mobile Player - Directions.html` (+ its 8-page print
copy) for the three directions and all twelve states; the build in `design/ravilo/Ravilo Mobile.html` +
`design/ravilo/mobile/ravilo-mobile-player.css` (`.mp-*`); strings in `design/ravilo/ravilo-i18n.js`.

Reuses without change: **R218** (loading / stall / seek states), **R237** (per-cause failed-start copy),
**R180** + **R195** (the two-level flag-forward audio/subtitle picker), **R234** (the phone mockup's
46 px / 13 px floors), **R179** (the multi-episode file card), **R229** (phone padding), **R222**
(the slow-to-start note).

## Current state

Measured against the code on 2026-09-16:

| Convention | Today |
|---|---|
| Tap to show/hide controls, auto-hide | ✓ `CHROME_HIDE_MS = 3600` |
| Drag to scrub | ✓ bar only; no thumbnail preview (`trickplayUrl` is always `null`) |
| Double-tap left/right to seek | ✗ `detectTapGestures` has no `onDoubleTap` |
| Swipe for brightness / volume | ✗ no gesture surface, and **no brightness API in any seam** |
| Pinch to fit / fill | ✗ `PlayerVideoSurface` letterboxes by DAR only |
| Portrait playback / rotate / lock | ✗ `PlayerImmersiveEffect` forces `SCREEN_ORIENTATION_SENSOR_LANDSCAPE` |
| Lock controls (child-proof) | ✗ |
| Subtitle size on a phone | ✗ `SubtitleView` is the TV treatment (R55/R110) |
| Skip intro / next-up / episode rail | ✓ **but TV-sized** — `SkipIntroPill` is anchored `end 28 dp / bottom 160 dp`, and `NextUpCard` / `EpisodeRail` are unverified against a 412 × 915 frame |
| Safe areas (notch, punch-hole, gesture bar) | ✗ fixed 48 dp gutters, no `WindowInsets` read in the player |
| Haptics on seek / skip | ✗ |

`LocalHandset` (smallest side < 600 dp, orientation-stable) already exists and is correct. `PlayerScreen`
consults it at six sites, none of which is the chrome layout.

## Decisions taken (owner, 2026-09-16)

1. **Direction 2 · "Thumb rail"** — transport centred on the picture, secondary controls as a right-edge
   column in landscape that folds into a row above the seek bar in portrait.
2. **Auto-hide 3 000 ms**, not the TV's 3 600.
3. **Follow the sensor.** A rotate button appears *only* when the system has portrait locked.
4. **Both** brightness and volume swipes.
5. **Subtitle size** is a row inside the picker sheet.
6. **Playback speed is removed entirely** — no rail item, no sheet, no *More* entry, and **no new
   `RaviloPlayer` seam member**. This also removes a Wasm actual and a future iOS actual from the work.
7. **Haptics** on skip, lock and seek release.

## Functional requirements

**FR-R244-1 · A handset chrome layout, gated on `LocalHandset`.** The TV layout is not modified. On a
handset the chrome is: a top bar (back · kicker + title · cast · rotate-when-locked), a centred transport
(−10 s · ▶/❚❚ · +30 s), a seek bar with times at the bottom, and three secondary controls — **Subtitles ·
Next · Lock** (Episodes replaces Next on a film's chrome only where a season exists). Targets ≥ 46 px,
every readable label ≥ 13 px. The skip amounts render as labels **beneath** the arrow (`10 s`, `30 s`),
never as a numeral inside the glyph, because a numeral inside a 46 px circle cannot clear the floor.

**Dev review — `LocalHandset` is the right gate and already exists for this exact reason.** It is a
`staticCompositionLocalOf { false }` in `theme/Dimens.kt:22`, and its own doc comment records why it was
introduced: `LocalCompact` is width-only, so a player behaviour gated on it "silently stopped working in
landscape — tapping the video never brought the controls back once they auto-hid." `LocalHandset` is
described there as "the orientation-stable form-factor signal." A phone in landscape is still a handset,
which is precisely the property FR-R244-1 needs, so no new gate is required.

**FR-R244-2 · The rail's orientation rule.** Landscape: a right-edge column, vertically centred, inset
from the safe area. Portrait: the same items in the same order as a row above the seek bar. There is no
third arrangement, and the Skip Intro pill is anchored **left of the rail and above the seek bar** so the
two can never overlap at any frame size.

**FR-R244-3 · Auto-hide.** 3 000 ms after the last interaction. Held open indefinitely while a bottom
sheet is open or a seek drag is in progress. **Suspended entirely while locked.** A paused player keeps
its chrome. A tap on a control never counts as a tap that hides the chrome.

**FR-R244-4 · Double-tap to seek.** Double-tap in the outer left third seeks −10 s, in the outer right
third +30 s, with a ripple carrying the amount. Repeat taps inside the window **accumulate** (10 → 20 →
30) while the ripple is up. The chrome does not rise: a double-tap is not a request to see the controls.
The centre third is excluded so the transport is never double-tapped by accident.

**FR-R244-5 · Vertical swipes.** A vertical drag on the left half sets screen brightness, on the right
half volume, each with a transient pill at the edge it belongs to and no persistent slider. Brightness
needs a **new seam member** — there is no brightness API anywhere in the codebase today — and it must be
scoped to the player's window, never the device default.

**FR-R244-6 · Pinch to fit / fill.** A pinch toggles between letterboxed (fit) and cropped (fill) and
shows a one-word toast for ~900 ms. It may not zoom to an arbitrary scale, and the choice does not
persist across titles.

**FR-R244-7 · Portrait playback and the rotate button.** `PlayerImmersiveEffect` stops forcing
sensor-landscape on a handset and follows the sensor. In portrait the video is letterboxed and centred
and the chrome is laid over the black, not over the picture. When the *system* has rotation locked to
portrait, and only then, a rotate button appears in the top bar. A permanently present rotate button is
out of scope — it would be a second control contradicting the first.

**FR-R244-8 · Lock.** Lock hides everything but a lock glyph above the home indicator. A tap shows
**"Locked · hold to unlock"** for ~1.2 s; a long-press unlocks. Gestures are inert while locked;
auto-hide is suspended; the system back is **not** blocked.

**FR-R244-9 · Scrubbing.** Drag enlarges the thumb to 26 px, raises a time bubble above it, and shows a
ghost mark where the drag began. **No thumbnail preview** — `trickplayUrl` is `null` on every ticket, and
a blank tile is worse than no tile. A haptic fires on release, not during the drag.

**FR-R244-10 · The picker as a bottom sheet.** R180/R195's two levels, unchanged in content: language
rows with flags, then versions with the same forced / SDH / signs badges and R239's honest counting.
Tap-away dismisses. Added on phone only: a **Subtitle size** row (S · M · L) that applies live behind the
sheet and says *"Applies on this phone only."* The sheet is **one component with two destinations** — the
same sheet serves the local player and the casting remote (R245), and the only difference is one line
naming the device the choice applies to.

**FR-R244-11 · Episode rail → season sheet.** The TV's horizontal rail becomes a vertical list of the
season on a handset: thumbnail with progress, number, title, runtime, the current episode marked. R179's
multi-episode file card keeps its own treatment inside the row.

**FR-R244-12 · Skip intro, next-up, waiting and failure at phone scale.** The Skip pill and the Next-up
card take handset sizes (pill ≥ 46 px; next-up a corner card in landscape and a full-width strip in
portrait). Waiting states reuse **R218** verbatim, including the 400 ms debounce and the *"Still trying…"*
line from R237 FR-R237-5. A failed start renders **R237's existing per-cause sentence** in a bottom sheet
with *Try again* / *Back* — no new copy, nothing new to translate.

**FR-R244-13 · Safe areas.** The player reads `WindowInsets` and insets the chrome from every one:
nothing under a Dynamic Island, a punch-hole or a gesture bar, and the seek bar clears the home
indicator. On iOS there is no system back button — the edge swipe leaves, and leaving must do exactly
what Android's back does, i.e. end the session (phase 180).

**FR-R244-14 · Haptics.** A light tick on skip (both buttons and the double-tap), on lock, and on seek
release. Nothing on play/pause — the picture answers that.

⚠ **Dev review — this needs a new seam, exactly like brightness, and the spec did not say so.** There is
**no haptics code anywhere in `ravilo-ui`** — no `HapticFeedback`, no `performHapticFeedback`, no seam.
So FR-R244-14 is a new `expect`/`actual` pair on the same footing as the brightness gap open question 1
already flags: an Android actual (`LocalHapticFeedback` / `View.performHapticFeedback`) and a **wasmJs
actual that is a no-op**, following `PlayerImmersiveEffect`'s own precedent, whose web actual is an empty
function body. Counting it: this phase adds **two** seams, not one, and both are web-inert.

**FR-R244-15 · The Live TV player.** `LiveTvPlayerScreen` gets the same chrome with **no seek bar**: the
channel name and a Now/Next line replace the title, and a vertical swipe on the right edge changes
channel. It has no phone handling of any kind today.

**FR-R244-16 · Strings.** Thirteen new strings × en/da/fo (`ravilo-i18n.js`): `pl_subtitles`,
`pl_episodes`, `pl_next`, `pl_lock`, `pl_guide`, `pl_locked_hint`, `pl_rotate`, `pl_fit`/`pl_fill`,
`pl_play_now`, `pl_sub_size`, `pl_size_s`/`_m`/`_l`, `pl_sub_size_note`. **No speed strings.** Where a
string already exists — *Loading…*, *Cancel*, *Back*, R237's nine sentences — the existing wording wins;
the Danish and Faroese above are drafts and must be reviewed before release.

## Non-goals

- **Playback speed**, in any form. Removed by owner decision; no control, no sheet, no seam, no string.
- **Background audio, PiP, a local mini-player.** Local playback keeps today's contract: foreground only,
  session ends on `ON_STOP`. The only mini bar in Ravilo is the casting one (R245).
- **A lock-screen or notification card for local playback.** R193 stands: the phone never creates an
  OS-level `MediaSession`. The *casting* notification is R245's, and is the Cast SDK's own.
- **Thumbnail scrub previews.** Nothing to render.
- **Offline downloads. Tablets.** `LocalHandset` is the switch that keeps both the TV and a future tablet
  layout out of this.
- **Any AirPlay affordance**, ever (owner decision, 2026-09-16).
- **Quality on mobile data.** A real and separate gap — a phone on cellular gets no bitrate cap at all,
  because `detectLinkState()` returns `UNKNOWN` for everything that is not ethernet or Wi-Fi and
  `linkKind = "unknown"` means phase 177's cap never applies. It is a Settings row plus a server change,
  not a player change, and is its own phase.
- **Brief §D** — Home, Detail, Browse, Search, Discover, the Live TV *guide*, login and the Settings
  additions. Second design round.

## Acceptance

1. On a handset in landscape, every secondary control is reachable without changing grip, and the Skip
   Intro pill never overlaps the rail or the seek bar at any frame size.
2. A phone held upright plays. Rotating it is not required, and no rotate button is visible while the
   system allows rotation.
3. Double-tapping the right third three times in quick succession seeks +90 s, not +30 s, and the chrome
   does not appear.
4. With a sheet open, the chrome does not auto-hide. Locked, it does not auto-hide and no gesture does
   anything.
5. Subtitles are **one tap** from a visible chrome, and the sheet that opens is byte-for-byte the same
   component the casting remote opens.
6. No screen, string, log line or control anywhere in this phase mentions playback speed.
7. Nothing in the viewer's half names a product, a protocol, a codec, a bitrate or a status code.
8. The TV player is pixel-unchanged. `check-mobile-css.sh` passes, with the new `.mp-*` classes living in
   a served stylesheet rather than an inline block (the 187 lesson).

## Open questions

1. **Brightness.** There is no brightness seam. Android can set a window attribute; the Wasm build has no
   equivalent at all. Does the web player simply not offer the left-half swipe, or does it map to a CSS
   filter on the surface (which is not the same thing and would fight HDR)?
2. **Haptic strength** on the two devices in the house has not been felt. The design asks for a light
   tick; if the hardware only has one motor strength, is a tick on every skip still wanted?
3. **Auto-hide while paused.** This spec keeps the chrome up when paused. That is a judgement, not a
   measurement — worth revisiting if it reads as clutter on a phone held one-handed.
4. **The Live TV channel swipe** (FR-R244-15) collides with the volume swipe on the right edge. The
   design gives channel-change the *edge* and volume the *half*; whether that is distinguishable under a
   thumb needs a real device.
5. Whether `LocalHandset` is the right gate for the **fold** state of a foldable, where the smallest side
   changes mid-session. Out of scope here, but the gate is the thing that would have to change.

## Dev review (2026-09-16)

Reviewed against `main` at `21f5b1a3`. **This spec's factual claims about the code are accurate** — every
one checked out, which is not the norm for a design-authored spec this size. Two additions, no
corrections.

### Verified as stated

| Claim | On `main` |
|---|---|
| The phone renders TV chrome verbatim | `PlayerScreen.kt` is one layout; `LocalHandset` is never read in it |
| Forced sensor-landscape | `PlayerImmersiveEffect`'s Android actual sets `SCREEN_ORIENTATION_SENSOR_LANDSCAPE` |
| The web build has no equivalent | its wasmJs actual is `actual fun PlayerImmersiveEffect() {}` |
| No thumbnail scrub is possible | `StreamTicket.trickplayUrl` is always null, and `PlayerScreen` already documents it |
| `LocalHandset` is the right gate | exists, and its doc comment describes this exact failure mode |

FR-R244-7's "stops forcing sensor-landscape" is therefore a change to **one line** in one Android actual,
with the portrait-lock detection layered on top of it.

### Added

**FR-R244-14 needs a new seam.** No haptics primitive exists in `ravilo-ui` at all. The spec flagged
brightness as needing a seam but treated haptics as available, and it is not. Both are new
`expect`/`actual` pairs, and both are no-ops on web.

### On open question 1 (brightness)

Worth sharpening before build: the web actual for `PlayerImmersiveEffect` is already an **empty function
body**, not a CSS approximation. That is the precedent, and it argues for the first of the two options
the question offers — the web player simply does not offer the left-half swipe. A CSS filter on the
surface would be the only place in this client where a seam fakes a platform capability rather than
declining it, and it would fight HDR besides. Recommend closing the question that way unless someone
objects.

### Not in scope, but worth recording

`PlayerScreen.kt` is large and this phase adds a second full chrome layout to it. The standing hazard
noted in this project's own history — a release-only `VerifyError` when player chrome grows inside one
composable — argues for the handset chrome being **its own `@Composable`** from the first commit rather
than a branch inside the existing one.

## Implementation notes (2026-09-16)

- **FR-R244-1** — `PlayerHandsetChrome.kt` is its own file and its own `@Composable`s from the first
  commit (the release-only `VerifyError` precedent). `PlayerScreen` switches on `LocalHandset` at the
  chrome call site and nowhere else in the layout; the TV branch is byte-for-byte the code it was.
  Top bar (back · kicker + title · rotate-when-locked), centred −10 s / ▶ / +30 s with the amounts as
  labels **beneath** the arrows, a 4/6 dp seek bar with times, and the rail from `handsetRailFor()`:
  Subtitles · Next (or Episodes when there is no next but a season) · Lock. Targets ≥ 46 dp, labels ≥ 13 sp.
  With Next on the rail, the season sheet opens from a tap on the kicker + title.
- **FR-R244-2** — `LocalPortrait` decides column (landscape, `CenterEnd`) vs row (portrait, above the
  seek bar). The Skip Intro pill is anchored bottom-**start** above the seek bar on a handset.
- **FR-R244-3** — `HANDSET_CHROME_HIDE_MS = 3 000`; the one auto-hide effect holds while a sheet is
  open, a drag is live, the player is paused, or locked. The TV's 3 600 ms rule is unchanged.
- **FR-R244-4** — `HandsetGestureLayer`: double-tap in the outer thirds seeks ±10/30 s, repeats inside
  the 900 ms ripple accumulate (the ripple shows the running total), the centre third does nothing, and
  the chrome does not rise. The root's tap handler is disabled on a handset so a double-tap's first tap
  cannot toggle the chrome.
- **FR-R244-5** — new seam `rememberHandsetPlayerControls()` (`seams/HandsetPlayerControls.kt`):
  brightness is the window's own `screenBrightness` attribute (never the device default), volume is
  `STREAM_MUSIC`; the web actual answers null setters and the swipes are simply not offered there
  (open question 1 closed the way the dev review recommended — no CSS fake).
- **FR-R244-6** — `PlayerVideoSurface(fill = …)`: Android sizes the `SurfaceView` to cover the frame
  (`BoxWithConstraints` + `requiredSize`, a layout choice, not a graphicsLayer scale, because a
  SurfaceView is its own compositor layer); web sets `object-fit`. A pinch past ×1.25 / ×0.8 toggles it,
  a one-word toast for 900 ms, and the choice never persists across titles.
- **FR-R244-7** — `PlayerImmersiveEffect(followSensor = handset)`: the Android actual requests
  `SCREEN_ORIENTATION_FULL_USER` on a handset (follows the sensor, honours the system lock) instead of
  `SENSOR_LANDSCAPE`. The rotate button renders only while `Settings.System.ACCELEROMETER_ROTATION == 0`
  and toggles `SENSOR_LANDSCAPE` ↔ `FULL_USER` for the player.
- **FR-R244-8** — `HandsetLockOverlay`: drawn last (on top), takes every gesture; a tap shows *Locked ·
  hold to unlock* for 1.2 s, a long-press unlocks; the root's Back still leaves because the chrome is
  hidden while locked.
- **FR-R244-9** — thumb 14 → 26 px while dragging, a time bubble above it, the ghost mark where the
  drag began, no thumbnail. Haptic on release only (`commitScrub`).
- **FR-R244-10** — the SAME `TrackPicker` gains `handset` + `extraRow` and renders inside
  `HandsetSheet` (scrim tap-away, rounded top, safe-area inset, ≤ 72 % of the screen). The extra row is
  `SubtitleSizeRow` (S · M · L ⇒ 0.85 / 1.0 / 1.25) applied live through a new
  `RaviloPlayer.setSubtitleScale()` (Android: `SubtitleView.setFractionalTextSize`; web: a
  `video::cue` font-size rule). Its note is a parameter — *"Applies on this phone only."* here, R245's
  remote passes the device line — which is the one difference between the two destinations.
- **FR-R244-11** — `SeasonSheet`: a vertical list of the season in the same sheet container; `EpisodeTriptych`
  keeps R179's multi-episode treatment; current episode marked; the D-pad rail is untouched on TV.
- **FR-R244-12** — the pill got a tap handler and a ≥ 46 dp target; `NextUpCard` gained `handsetFull`
  (full-width strip in portrait, corner card in landscape) and tappable buttons at 46 dp;
  `PlayerSessionErrorOverlay` gained `handset` and renders the same R237 sentence + the same two
  actions as a bottom sheet. R218's waiting states are reused verbatim (their handset sizes already
  shipped in R218 itself).
- **FR-R244-13** — every handset layer is `windowInsetsPadding(WindowInsets.safeDrawing)`.
- **FR-R244-14** — **no new seam after all:** Compose's own `LocalHapticFeedback` /
  `HapticFeedbackType.SegmentTick` is the primitive (a no-op on web). Ticks on skip (buttons and
  double-tap), lock/unlock and seek release; nothing on play/pause.
- **FR-R244-15** — `LiveTvPlayerScreen`: the same `HandsetPlayerChrome` with `showSeek = false`,
  `showSkips = false`, kicker `LIVE · <number>`, title = channel name, a Now/Next line in the seek bar's
  place, Guide + Lock on the rail, a right-edge vertical swipe that zaps, the lock overlay, the
  immersive effect (it had never been called there), and the Now/Next overlay full-width + tap-away on
  a handset. The TV's ChannelBar and LIVE badge render only off-handset.
- **FR-R244-16** — 15 keys (`pl.*`) × en/da/fo from the design table; no speed string anywhere.
- **Not done / open:** device acceptance 1–7 (Pixel 9); haptic strength (OQ2); the Live TV edge swipe
  vs a thumb (OQ4 — volume is deliberately not offered on that screen); foldables (OQ5).

## Amendment (2026-09-28) — a sheet follows the thumb

**Owner, 2026-09-28:** *"This drawer that we have in the app for settings and other stuff. Like in the music player
the three dots on the bottom right, it nicely animates up. But we would like to have this nice drag feeling, where I
can when it's up drag it up or down with my thumb. So to remove it again it feels very nice, just like how most other
apps are handling these types of bottom up drawers."*

**What is there today.** `HandsetSheet` (`PlayerHandsetChrome.kt`, FR-R244-10) is the one sheet container on a
phone — every sheet since R244 uses it (the player's picker and season sheet, the cast remote's picker, R265's
screens sheet, the profile's language sheet, the music and audiobook sheets of R321–R323). It slides up, draws its
drag handle, and dismisses on a tap beside it — but the handle is only a picture: a finger on the sheet moves
nothing, so the only way out is a tap on the scrim, which on a tall sheet is a reach to the top of the screen.

**FR-R244-10a · The sheet follows the thumb.** Amends FR-R244-10's *tap-away dismisses*: tap-away stays, and a drag
is added, for every sheet the container draws.

1. **Down follows the finger one to one**, from anywhere on the sheet that is not itself scrolling — the handle, a
   heading, a row (a tap on a row still selects; a drag only starts past the touch slop). The scrim fades with it.
2. **Let go and it decides:** past **30 %** of the sheet's height, or a downward fling (~1 000 dp/s), and it leaves
   — the rest of the way at the finger's speed, then the same dismissal a tap beside it makes. Otherwise it springs
   back. An upward fling always keeps it.
3. **Up resists:** a sheet is as tall as its content, so there is nowhere to go — it gives a little (a rubber band,
   at most ~24 dp) and springs back on release.
4. **A list inside a sheet scrolls first.** Dragging down on a list that is scrolled into its content scrolls the
   list; at its top, the same drag moves the sheet (the nested-scroll rule every platform sheet follows). Dragging
   up on a sheet that has been pulled down brings the sheet back before the list scrolls.
5. **A sheet that must be answered stays.** A sheet whose tap-away does nothing (the audiobook failure sheet,
   R323 — only *Close* clears the player) is not dragged away either: it rubber-bands in both directions and
   springs back.
6. **A sheet of reading scrolls.** Found while testing this: the artist biography (R321) and the book description
   (R323) sheets did not scroll, so text longer than the sheet's 72 % was cut off with no way to read the rest. Both
   scroll now, and follow rule 4.
7. **Nothing else changes:** no new string, the TV (which never draws this container, R256) is untouched, and the
   opening animation is as it was.

**Acceptance (Pixel 9):** the music player's ⋯ sheet drags down and leaves past a third, springs back short of it,
and leaves on a quick flick; dragging up springs back; the audiobook chapters sheet scrolls its list, and at the top
of the list the same drag takes the sheet down; the audiobook failure sheet does not leave on a drag.

**Built 2026-09-28** (`HandsetSheet`, with the drag rules as a pure `SheetDrag` object and `SheetDragTest`). Two
things only a finger showed, both about where the drag is measured: (1) with the drag handler inside the moving
sheet, each step was read against a sheet that had already moved, so it travelled half as far as the thumb — the
handler now sits outside it; (2) the sheet moves by **placement** (`offset {}`), not a draw-time translation, or a
scroll inside it read the finger as standing still after two steps. **Seen on the Pixel 9:** one to one (282 px for a
300 px pull, the rest touch slop), springs back from a quarter, leaves past a third and on a 170 px flick, up gives
24 dp and springs back, and a drag on the biography's scrolling text moves the sheet (rule 4). A drag that *starts*
in the bottom ~10 % of the screen belongs to Android's home gesture, which takes it over — for every app, not this
sheet. **Not tried on a device:** the two-level pickers (the player's and the cast remote's) coming back up at their
first level, and a long list (the chapters sheet) scrolled into its content.

## Amendment 2026-12-17 (DEB-8849) — the drag shows a picture of the moment

FR-R244-9's **"No thumbnail preview"** is withdrawn. Its reason, `trickplayUrl` is null on every ticket, stopped being
true with DEB-5849: tickets now carry a `scrub_previews` descriptor. While the bar is dragged, the phone shows the tile above the
thumb with the time, as
[`seek-previews-on-every-seek-and-every-client.md`](seek-previews-on-every-seek-and-every-client.md) FR-4 says, drawn by
its design round. The rest of FR-R244-9 stands: the thumb grows, the ghost mark, the haptic on release only. A title with no
pictures still shows the time bubble alone.

## Amendment 2026-12-27 (DEB-11088) — the new video player is the default from v1.88

From v1.88, films and episodes on the phone held sideways play in the new video player
([`a-calmer-video-player-behind-an-experimental-setting.md`](a-calmer-video-player-behind-an-experimental-setting.md),
FR-17). The phone held upright keeps this phase's chrome, mid-play too (FR-10's amendment of 2026-12-23 there). For a film
or an episode held sideways, in v1.88 the rules below hold only for the old player behind the *Old video player* switch
(FR-18 there). From v1.89, which removes the old player (FR-19), they govern only the phone held upright, and Live TV's
player (FR-R244-15), which is not that player.

- **FR-R244-1** (the handset chrome): sideways, the kicker and title leave the top bar for the bottom left, as the logo
  and the episode line, and the clock stands beside *Play on a TV* (FR-9 there). The rail's *Subtitles · Next · Lock*
  become *Audio & Subs* by name and ⋯, which holds *Episodes*, *Next*, *Lock* and *Picture in picture* (FR-9). −10 s ·
  ▶/❚❚ · +30 s with the amounts beneath stays. Targets are ≥ 48 dp (FR-9).
- **FR-R244-2** (the rail's orientation): sideways there is no right-edge column (FR-9), and the Skip Intro pill stands
  bottom right, one gap above the bar (FR-7). The upright row is unchanged.
- **FR-R244-12** (skip and next-up): sideways, the pill and the Next-up card stand in that one place (FR-7), and the
  card's button is a lifted grey fill, not the white face (FR-4). The upright strip, R218's waiting states and R237's
  failure sheet are unchanged.
- **FR-R244-3** (auto-hide) and **FR-R244-8** (lock) hold in the new player: the auto-hide times and the lock are kept
  (Scope there). Lock is reached from ⋯ (FR-9), and paused, FR-6 adds the card at once and the page after 5 s.

## Amendment 2027-01-01 (DEB-11787) — double-taps land once, and a sideways swipe scrubs

Owner, DEB-11787, decision `7f87d7f0`. [`fast-forward-and-rewind-a-tap-jumps-a-hold-glides.md`](fast-forward-and-rewind-a-tap-jumps-a-hold-glides.md) FR-4 takes over on both phone chromes:

- **FR-R244-4:** a run of double-taps no longer seeks at each one. It moves one pending target and lands once, 0.8 s
  after the last tap. The ripple carries the running total until then, and the video keeps playing. The −10 and +30
  buttons do the same.
- **New beside FR-R244-5:** a sideways swipe anywhere on the video scrubs, 3 minutes for the width of the video, with
  the picture, and lands on lift. A drag is a sideways swipe or a vertical one (brightness, volume) for its whole
  length, never both.
