# Fast forward and rewind: a tap jumps, a hold glides

Task: DEB-11787

> Owner, DEB-11787 (2027-01-01): *"The new media player is great. But one thing it lacks, which the previous one also
> did lack. Is better experience when doing fast-forward/backwards. Let's get inspired by other players and have
> something perfectly good here."*
>
> He answered the three decisions of bundle `7982cb01` on 2027-01-01, each with the recommended option:
> `c1c57140` *Tap jumps, hold glides*, `e4d9a19c` *Yes, ← / → seek* (with the controls hidden on a TV), and `7f87d7f0`
> *Swipe to scrub, double-taps land once*. The investigation behind them is the `investigation` document on
> DEB-11787: the code map, the prior art, and the options that were not picked.

## Scope

This spec is about how a seek **moves**. The picture of the moment (DEB-5849, DEB-8849) already shows on every client
and is reused unchanged, except for FR-5's prefetch rule.

- **Clients in:**
  - Android TV, the Mac, Linux and Ravilo Web, which all draw the new player (`PlayerCalmChrome`);
  - the Samsung app (`ravilo-screen`);
  - the Android phone, sideways (the new player) and upright (`HandsetPlayerChrome`).
- **Unchanged:**
  - the Chromecast receiver (no overlay of ours, owner 2026-10-05);
  - the phone's cast remote (its 10 s / 30 s buttons and its scrubber);
  - Live TV, music and books;
  - a seek from outside the app (voice, a media notification, Google Home, the Jellyfin dashboard, the browser's Media
    Session, the Mac's Now Playing), which lands at once and shows nothing, as today.
- **No wire change a released app reads.** FR-7 adds three optional QoE fields that old clients omit and old servers
  ignore.
- **Amends**, each with a dated note in its own file:
  - `seek-previews-on-every-seek-and-every-client.md` FR-1 and its 2026-12-27 amendment;
  - `a-calmer-video-player-behind-an-experimental-setting.md` FR-3 and FR-10;
  - `preview-pictures-while-scrubbing.md` FR-4;
  - R350 FR-R350-7 (which already carries R251's rule for Left and Right);
  - R244 FR-R244-4;
  - `ravilo-on-a-samsung-tv-is-a-full-app.md` FR-29.
- **Not built:** 2×/4×/8× speed playback (a transcoded play would need our encoder to run at that speed), chapters
  on the bar, hover previews, and Kodi-style growing taps. All four are in the investigation note.

## Why

Measured in the code on 2027-01-01:

- **A held key jumps a full step on every key repeat, with no ramp** (`FocusModifiers.kt:197-213` never reads the repeat
  count). At Android's default repeat of about 50 ms, a held ▶▶ runs at roughly 600× and a held ◀◀ at 200×. The rate
  depends on the remote, the picture cannot keep up, and the release overshoots.
- **Google TV remotes have no ◀◀/▶▶.** With the controls hidden, ← and → walk the button row from ▶ (R350), so the first
  seek costs an Up to the bar.
- **On the phone, every double-tap and every −10/+30 button seeks at once**, and each one restarts the buffer. There is
  no sideways swipe to scrub.
- **A single tap lands 1.5 s later**, which feels slow for one jump.
- **After a seek lands, the new player draws nothing while it loads**: its ▶ spins only for a stall
  (`PlayerCalmChrome.kt:639`).
- **Nothing measures how long the picture takes to move again after a seek.**

What the best players share (research in the investigation note): **a tap stays cheap and predictable, a hold gets faster
the longer it is held, and the picture keeps up.** This is the Android TV guideline (press jumps, hold scrubs), Apple TV
(tap 10 s, hold continuous), YouTube TV (progressive hold), and the phones' swipe-to-scrub (YouTube, VLC, MX Player).

## Requirements

### FR-1 — One seek model, in one pure state machine in `shared`

One state machine in `shared/src/commonMain/.../tv/` holds the pending target and decides when it lands. Compose and
the Samsung app both use it. It knows nothing about keys or pixels: it takes *tap(direction)*, *holdStart(direction)*,
*holdEnd*, *land*, *cancel* and a clock, and answers the target and whether a landing is due. Its values:

| | Value |
|---|---|
| Tap step | **−10 s** back, **+30 s** forward (today's `SKIP_BACK_MS` / `SKIP_FWD_MS`) |
| Taps add up and land | once, **0.8 s after the last tap** (today 1.5 s, `KEY_SCRUB_LAND_MS`) |
| A press becomes a hold | still down **400 ms** after it began |
| Glide speed while held | **20×** real time from 0.4 s, **60×** from 2 s, **180×** from 4 s, the same both ways |
| A glide lands | **0.8 s after the release**, so a tap right after it nudges the target, and the nudge restarts the 0.8 s |
| Bounds | the target stops at 0 and at today's end clamp; a glide that reaches a bound waits there |

- **A press is a tap step at once, then a glide if it is held.** The glide starts from the target the tap left. Key
  repeats are never steps: while a key is held, its repeats are ignored (Android `repeatCount > 0`; a desktop
  key-pressed with no release between; Tizen `KeyboardEvent.repeat`).
- **A remote that sends a hold as rapid presses** (some IR remotes send a down/up pair per IR frame, about 110 ms apart):
  a press of the same key that begins within **150 ms** of that key's release continues the press rather than starting a
  new tap. So such a remote glides as well.
- **The other direction during a glide** ends the glide and is a tap from the current target.
- **OK or Play/Pause** while a landing is pending lands it at once. **Back** cancels it, and playback stays where it was.
  Both are today's rules.
- **Playback does not pause** while a seek is pending. The picture keeps playing under the controls until the seek lands,
  as today.
- The landing goes through today's `commitScrub` path, so R363's `viewerSeek`, R244's release haptic and the QoE
  counters behave as for any scrub.
- Tested in `shared/src/commonTest` with a fake clock: one tap; three taps land once at +90 s; a 1 s hold; a 5 s hold
  reaching the 180× speed; a glide to 0 and to the end; press-release-press within 150 ms; reversing; OK; Back.

### FR-2 — The TV, the Mac, Linux and Ravilo Web: keys

The new player (`PlayerScreenState`) feeds FR-1 from these keys:

- **◀◀ / ▶▶, and ← / → on the bar** are FR-1's back and forward, tap and hold. This replaces the 1.5 s landing of
  the calm player's FR-3 and the seek-previews FR-1, and on the Mac and Linux the ← / → of FR-10 there.
- **← / → with the controls hidden** (owner, decision `e4d9a19c`) are the same as ◀◀ / ▶▶ on Android TV and Ravilo Web.
  The Mac and Linux already seek on any arrow. The first press shows the controls **and** seeks, with focus on the bar.
  While the controls are up, ← / → still walk the row when the row has focus. This replaces R350 FR-R350-7's
  "Left/Right act from the remembered control" in the video player; **Up and Down keep R350's rule**. These still
  hold the keys as today:
  - the Next-up card;
  - the *Still watching?* prompt;
  - the episode rail, the Audio & Subs panel and ⋯;
  - the paused card and page (FR-6 of the calm spec).
- **The picture of the moment** shows throughout, as on a bar step today, with FR-5's prefetch.
- **While a seek is pending the controls do not hide.** They hide on today's timer counted from the landing.
- **The speed mark** (FR-6) shows while a glide runs.

### FR-3 — The Samsung app: the same keys

`ravilo-screen` feeds the same `shared` state machine:

- **◀◀/412 and ▶▶/417**: FR-1's back and forward, tap and hold.
- **← / → on the seek bar**: the same, tap and hold. The `min(10 s, max(5 s, 1.2 %))` step and the wait for Enter or ↓
  end (FR-29 there).
- **← / → with the controls hidden**: the same as ◀◀ / ▶▶. The first press shows the controls and seeks, with focus on
  the seek bar. ↑ and ↓ keep FR-29's rules.
- **The −10s / +30s buttons on the row**: each OK is a tap, and taps add up and land once.
- **Enter or Play** lands at once; **Back** cancels.
- **The tile** (`#ov-trick`) and the time chip follow the target as they do today. **The speed mark** (FR-6) shows in
  `screen.css` as drawn.

### FR-4 — The phone: swipe to scrub, and taps that land once

Owner, decision `7f87d7f0`. On both phone chromes: the new player sideways and `HandsetPlayerChrome` upright.

- **A sideways swipe on the video scrubs.**
  - A drag anywhere on the video whose movement first passes the touch slop with |dx| > |dy| is a scrub.
  - One whose |dy| wins stays R244's brightness or volume swipe for the whole drag. The two never mix.
  - The target moves **3 minutes for the width of the video**, linearly, from the playing position. A longer jump is
    the bar's job.
  - The picture of the moment shows, with the time (the round places both; FR-6).
  - The controls rise while the finger is down.
  - It lands **once, on lift**, with the release haptic.
  - A lift within 1 s of the starting position lands nothing.
  - Off while the screen is locked (R244 *Lock*), in picture in picture, and in Live TV, as the other gestures are.
- **Double-taps add up and land once.** A run of double-taps in the outer thirds (R244 FR-R244-4: −10 s left, +30 s
  right) moves FR-1's target instead of seeking at each one. It lands **0.8 s after the last tap**. The ripple carries
  the running total until the landing, and the video keeps playing until then. The controls still do not rise.
- **The −10 and +30 buttons** on both chromes are FR-1 taps: they add up and land once.
- The phone has no key hold, so no glide and no speed mark there.

### FR-5 — The picture keeps up with a glide

This amends `preview-pictures-while-scrubbing.md` FR-4.3. Its other items stand: nothing at Play, at most two decoded
sheets, freed when the controls hide.

- **The neighbour sheet is fetched early enough.** It is fetched when the target comes within
  **max(3 tiles, the distance 3 s of the current glide covers)** of the current sheet's edge in the direction of travel.
  At 180× that is 540 s, about half of a 10 × 10 sheet of 10 s tiles. Still one sheet in flight at a time.
- **Two sheets are kept: the current one and the one ahead.** The one behind is freed first.
- **While the target's sheet is not yet decoded during a glide**, the tile keeps the last picture it drew, with the
  small spinner over it, rather than blanking. Outside a glide, DEB-5849's rule stands: the spinner tile until the sheet
  is decoded.
- `ScrubSheetHolder`'s counting-loader test gains: a 180× glide across three sheets fetches each once, in order, never
  two at once, and never more than two held.

### FR-6 — What the glide and a landed seek look like

- **The speed mark.** While a glide runs, a small mark beside the time under the tile shows its direction and its speed
  step, three steps (FR-1). On the TV, the Mac, Linux and Ravilo Web it sits in the new player; on the Samsung in
  `screen.css`.
- **The phone swipe's tile and time.** While the finger is on the video rather than on the bar, the tile has no thumb to
  sit over. Where the tile and the time sit, sideways and upright, is drawn.
- **A double-tap run.** Whether the ripple alone carries the pending total, or the bar's knob also moves to the target
  with the controls down, is drawn.
- These three are drawn by one round (Rannvá, this task's design row) before they are built. The pick is written back
  here. Until the speed mark is built, a glide shows the tile and the time without it.
- **A landed seek that is loading.** On the TV, the Mac, Linux and Ravilo Web, when R218's seek moment starts (the
  picture has not moved 400 ms after the landing, `PlBufferMoment.SEEK`):
  - the new player's ▶ spins as it does for a stall;
  - the controls stay up until the picture moves.

  No new drawing is needed. The upright phone's halo and the Samsung's buffering view are unchanged.

### FR-7 — Every seek is measured

`PlaybackQoeReport` gains, additively:

- `seeks`: viewer seeks landed since the last report;
- `seek_to_picture_ms_sum`: for those seeks, the time from the landing's seek call to the first frame the engine reports
  at the new position, summed;
- `seek_to_picture_ms_max`: the longest of them.

All are 0 from an older app, and an older server ignores them. `playback_qoe` stores them (one migration).

- Each client measures with its own engine:
  - Media3's first rendered frame after the seek on Android;
  - the desktop engine's first frame after the seek;
  - the `<video>` element's `seeked` followed by advancing time on the web;
  - AVPlay's seek-completed callback then advancing time on the Samsung.
- A seek superseded by another before its picture moved counts once, as the later one.
- Admin only. No viewer text. The numbers serve the next seek-speed work and the deploy needles; this spec sets no
  budget on them.

### Strings

None. The speed mark is a glyph, the times are numbers, and nothing new is said.

## Design

One round (FR-6), briefed on its own row. FR-1 to FR-3, FR-5, FR-6's loading rule and FR-7 need no drawing and do not
wait for it.

## Acceptance

1. **Android TV, a series episode with preview sheets, controls hidden:**
   - → once: the controls show with focus on the bar, the tile shows +30 s, and the seek lands 0.8 s later; the backend
     sees one seek.
   - ▶▶ three times fast: it lands once at +90 s.
2. **Android TV, a held → for 6 s:** the target moves at 20×, then 60×, then 180×. The tile keeps a picture the whole
   way (a spinner over the last picture at most, never blank). It lands 0.8 s after release. A → within 0.8 s of the
   release nudges it +30 s and restarts the wait.
3. **The same hold on a remote whose repeats arrive as down/up pairs** glides the same way; the FR-1 test with 110 ms
   pairs proves it.
4. **Back during a glide or a pending tap:** playback stays where it was. **OK:** it lands at once.
5. **With the Next-up card, the episode rail or Audio & Subs open,** ← / → do what they do today.
6. **The Mac or Linux, → held:** it glides and lands on release + 0.8 s. **Ravilo Web, controls hidden, →:** it seeks.
7. **Samsung:** items 1, 2 and 4 with its remote. ← / → on the seek bar take −10 / +30 and land by themselves.
8. **The phone, sideways and upright:**
   - a sideways swipe across half the video moves the target 90 s with the tile, and lands on lift;
   - a swipe that ends back at its start lands nothing;
   - an up/down swipe on the left half still sets the brightness;
   - three double-taps on the right land once at +90 s 0.8 s after the last one.
9. **After a landing on a slow path,** the new player's ▶ spins until the picture moves.
10. **A QoE report after three landed seeks** carries `seeks = 3`, and a sum and max that are > 0.
11. **A released 1.89 APK and a released Samsung widget against the new backend** play and seek exactly as before.

## Build order

One engineer, in order. Piece 5 waits for the round, the rest do not.

1. **The state machine** (FR-1), in `shared`, with its tests:
   `JAVA_HOME=~/.jdks/jbr-21.0.11 ./gradlew :shared:desktopTest --tests '*SeekGlide*' --console=plain`.
2. **The TV, desktop and web player** (FR-2, FR-5, FR-6's loading rule):
   - `PlayerScreenState.kt` (`mediaScrub`, `dpadLeft`/`dpadRight`, the hidden-controls branch, key-up handling);
   - `FocusModifiers.kt` (pass key-up and the repeat flag through; today it acts on KeyDown only);
   - `PlayerScreen.kt` (`KEY_SCRUB_LAND_MS`);
   - `PlayerCalmChrome.kt` (▶ spin on the seek moment);
   - `ScrubPreviewSheets.kt` (FR-5).

   Extend `PlayerMediaKeyScrubTest` and `ScrubSheetHolder`'s tests. `:ravilo-ui:desktopTest`, then
   `:compileDebugKotlinAndroid` and `:compileKotlinWasmJs`.
3. **Samsung** (FR-3): `ravilo-screen/.../Screen.kt`, `ScreenPlayerChrome.kt`; Playwright in
   `tests/e2e/ravilo-screen-player.spec.ts` (hold → glides; three ▶▶ land once; hidden → seeks; Back cancels).
4. **The measure** (FR-7): `shared/.../tv/Models.kt`, the QoE store and its migration, each client's report.
   `linuxX64Test --tests '*PlaybackQoe*'` and `SessionWireTest`.
5. **After the round:** the phone (FR-4) in `PlayerHandsetChrome.kt`, `PlayerCalmChrome.kt`'s phone surface and the
   gesture layer; the speed mark (FR-6) in the new player and `screen.css`.
