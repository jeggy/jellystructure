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
>
> Then, on DEB-11787 (2027-01-01 01:31Z): *"what I'm also very much interested in is (especially on TV / DPAD remote) is
> when holding that it gets faster and slower in the perfect rate. So it starts slow but goes faster and faster (please
> get inspired by other players for how and what rate etc). Currently it's annoying to fast-forward/backwards 40minutes
> etc."* FR-1's glide was rewritten for it the same day, before any of it was built: the first table (20× / 60× / 180×)
> took about 16 s of holding for 40 minutes.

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
| Glide speed while held | starts at **30×** real time when the press becomes a hold, and **doubles every 0.8 s**, continuously, up to the top speed; the same both ways |
| Top speed | **max(240×, runtime ÷ 5 s)**: at top speed the whole title passes in 5 s |
| Overshoot correction | on release the target **takes back the last 0.2 s of travel** |
| A glide lands | **0.8 s after the release**, so a tap right after it nudges the target, and the nudge restarts the 0.8 s |
| Bounds | the target stops at 0 and at today's end clamp; a glide that reaches a bound waits there |

What that gives (a press of → held; the tap's +30 s included):

| Held | Speed | Covered | On a 44 min episode (top 530×) | On a 2 h film (top 1440×) |
|---|---|---|---|---|
| 1 s | 50× | ~53 s | | |
| 2 s | 120× | ~2 ¼ min | | |
| 3 s | 285× | ~5 ½ min | | |
| 4 s | | | 530× (top), ~12 ½ min | 680×, ~13 min |
| 5 s | | | ~21 ½ min | 1440× (top), ~31 min |
| **to go +10 min** | | | **3.7 s** | 3.7 s |
| **to go +40 min** | | | — | **5.4 s** |

**Why these numbers.** No player publishes its rates, so they are set from what the good ones share:
- **The first second stays fine.** 30× is three preview pictures a second, slow enough to see where you are, like a
  Roku's or Apple TV's first speed and YouTube TV's first 15 s steps.
- **The ramp has no steps.** A stepped ramp (YouTube TV 15 s → 30 s → 1 min; Roku's three speeds) makes the viewer wait
  for the next step. Doubling every 0.8 s is felt as "faster and faster".
- **The top speed scales with the title.** A fixed top speed is the classic complaint. Roku's is about 1 min per second,
  and Plex users call it too slow on a film. Here any jump in any title takes at most about 5 s of holding past the ramp.
- **The take-back answers the overshoot.** A viewer lets go a fraction of a second after seeing the spot, so at speed
  they land past it. TiVo's "overshoot correction" steps back on play for the same reason. 0.2 s at 50× takes back
  10 s, and at 530× about 1 ¾ min.
- **Slower** is a new hold: release, and hold again or tap, and it starts at 30× or ±10/30 s from where the last glide
  stopped. So a coarse hold then a fine one reaches any minute of a film in two holds.

The five values (start speed, doubling time, top speed's floor and divisor, take-back) are constants in one place, so a
QA tuning is a constant change and not a spec change within ±50 %.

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
- Tested in `shared/src/commonTest` with a fake clock: one tap; three taps land once at +90 s; a 1 s hold (50×, about 53 s
  covered); a 4 s hold reaching the top speed of a 44 min title (530×) and a 2 h one still ramping; the take-back on
  release; a glide to 0 and to the end; press-release-press within 150 ms; reversing; OK; Back.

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
- **Amendment 2027-01-01 (DEB-11792).** A key that has been down 1.2 s with no repeat and no release was lost (focus moved, the window
  switched): the player treats it as released, so a lost key-up never glides a film to its end. Android repeats a held key every
  50 ms after a first 500 ms.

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
- **Amendment 2027-01-01 (DEB-11794), what the build settled; the picture of the moment, the tile's and time's place and the double-tap run's drawing wait
  for the round's pick (FR-6).**
  - The drag's kind is decided once, at the first movement past the touch slop, and kept: |dx| > |dy| scrubs, otherwise it is R244's brightness or
    volume (the 1.5 × margin of R244 FR-R244-5 no longer applies). A sideways drag with scrubbing off does nothing.
  - The target starts at the playing position **where the swipe was decided**, not where the finger touched down, so crossing the slop does not jump it.
    "Within 1 s of the starting position" is about the target against the playing position it began from, not elapsed time.
  - A second finger (the pinch) ends the swipe and lands nothing.
  - A double-tap run and a run of the −10/+30 buttons are one seek model: a tap of either continues the other's target, and it lands once.
  - Where the layer is not used (Live TV) there is no swipe. Picture in picture is not detected by the shared code; it is checked on a phone by QA.
- **Amendment 2027-01-02 (DEB-12097).** The round's picks are in FR-6. The swipe's tile and time sit centred above the finger (top middle
  sideways, the black above the picture upright), and a double-tap run shows the ripple with a thin bar whose knob is at the target.

### FR-5 — The picture keeps up with a glide

This amends `preview-pictures-while-scrubbing.md` FR-4.3. Its other items stand: nothing at Play, at most two decoded
sheets, freed when the controls hide.

- **The sheet fetched next is the one the target will be in 1 s from now** at the current glide speed, in the direction of
  travel. At the start of a glide, and outside one, that is the neighbour, fetched when the target comes within 3 tiles
  of the edge, as today. A 10 × 10 sheet of 10 s tiles is 1000 s, so at top speed (530× to 1440×) the target
  crosses one in under 2 s. Sheets it will pass before a fetch could land are skipped, never queued. Still one sheet in
  flight at a time.
- **Two sheets are kept: the one under the target and the one ahead.** The one behind is freed first.
- **While the target's sheet is not yet decoded during a glide**, the tile keeps the last picture it drew, with the
  small spinner over it, rather than blanking. At top speed that is most of the time, and the knob and the time carry
  the place. Outside a glide, DEB-5849's rule stands: the spinner tile until the sheet is decoded. When a glide lands,
  the landing's sheet is fetched first if it is not held.
- **Amendment 2027-01-01 (DEB-11792).** "The last picture it drew" is, in the build, the tile of the **held sheet nearest the
  target**, nearest tile first (`ScrubPreviewFrame.Stale`): keeping the last frame's own sheet after it is let go would hold a
  third decoded sheet, which this FR's two-sheet cap forbids. With no sheet held yet the spinner stands alone.
- `ScrubSheetHolder`'s counting-loader test gains:
  - a 120× glide across three sheets fetches each once, in order;
  - a 1440× glide across a 2 h title never has two in flight, never holds more than two, and skips sheets;
  - the landing's sheet is fetched at release.

### FR-6 — What the glide and a landed seek look like

- **The speed mark.** While a glide runs, a small mark beside the time under the tile shows its direction and that the speed
  is rising (FR-1's ramp has no steps; how the mark shows a continuous ramp is the round's). On the TV, the Mac, Linux and Ravilo Web it sits in the new player; on the Samsung in
  `screen.css`.
- **The phone swipe's tile and time.** While the finger is on the video rather than on the bar, the tile has no thumb to
  sit over. Where the tile and the time sit, sideways and upright, is drawn.
- **A double-tap run.** Whether the ripple alone carries the pending total, or the bar's knob also moves to the target
  with the controls down, is drawn.
- These three are drawn by one round (Rannvá, this task's design row) before they are built. The pick is written back
  here. Until the speed mark is built, a glide shows the tile and the time without it.
- **Amendment 2027-01-02 (DEB-12097): the owner's picks from the round.** Round `design/incoming/2027-01-01-seek-glide/`
  (`9a011c3b7`, question 1 redrawn for the ramp in `7f02e9a0d`). The pictures and `REPORT.md` there are the reference.
  The owner picked the recommended option in all three (Decisions bundle `883c26fc`, 2027-01-02):
  - **The speed mark: chevrons at thresholds** (decision `c96dbcad`, `a-chevrons`).
    - ▶▶ from the start of a glide (30×). ▶▶▶ from **100×** (about 1.8 s held), the speed past which a viewer can no longer
      see each preview picture go by. ▶▶▶▶ **only at the top speed** (FR-1's `max(240×, runtime ÷ 5 s)`). The thresholds
      are the same for every title. A tap glides nothing and shows no mark.
    - On the TV, the Mac, Linux and Ravilo Web (new player): solid white chevrons, each the time's cap height (18 × 26
      stage px), touching tip to base, 16 px from the time on its cap height. Forward they follow the time and point right.
      Backward they come before it and point left. The time stays centred under the tile, and the mark hangs off its side,
      so the time never shifts.
    - On the Samsung: the same chevrons and thresholds inside the white time chip (`#ov-scrub`), in `#0a0c13` at the chip's
      type size (14 × 20 px, 10 px apart), after the time going forward and before it going back. Margins and inline SVG
      only, no flex `gap`. The chevron element is not an `<i>` (`#ov-track i` is collapsed in `screen.css`).
    - Each new chevron fades in over 120 ms. The mark shows while the key is held and goes on release. The tile and the
      time stay until the landing. Under reduced motion each change is a cut, at the same two thresholds.
    - The mark is decorative and hidden from the accessibility tree. The seek bar already speaks the target.
  - **The phone swipe's tile and time: centred, above the finger** (decision `0e0d98bb`, `b-centred-high`).
    - Sideways: the tile and the time under it are centred at the top of the screen (24–152 dp), in the top strip's empty
      middle between Back and the clock.
    - Upright: they are centred in the black above the picture (147–275 dp).
    - They stay in that one place for the whole swipe and never follow the finger.
    - The bar below shows the knob at the target, and a faint mark where the swipe began, as a bar drag does. It has no
      bubble of its own, because the time is under the tile.
    - Upright, while the finger is down, the rail and the centre transport step aside (0.2 s fade; a cut under reduced
      motion), as the 2026-12-17 round ruled. Sideways nothing steps aside.
  - **A double-tap run: the ripple and a thin bar** (decision `2df33bef`, `b-ripple-bar`).
    - The ripple carries the running total ("+90 s"), as FR-4 says. While the run is pending, a **3 dp bar** at the
      picture's foot shows where it lands: played to now in the skin's accent, the pending stretch in white 60 %, and a
      10 dp white knob at the target with a 1.5 dp `#0a0c13` 70 % edge (7.46 : 1 against white video).
    - Upright it lies along the picture's foot, 16 dp in from each side and 8 dp up. Sideways it is 44 dp in from each
      side and 28 dp up, clear of the gesture bar.
    - No times, no buttons, and the controls stay down. It goes with the landing. It appears and goes as a cut.
    - It is decorative and hidden from the accessibility tree.
  - Verification reads the drawn pixels (`a-shade-is-proven-by-what-it-draws.md`): the chevron count at 1 s, 2 s, the top,
    and backward; the swipe's tile in its fixed place sideways and upright; the thin bar's knob at the target.
  - Not picked, and not built: B · Streak and C · Number for the mark, A · Over the bar and C · Near the finger for the
    swipe, A · The ripple alone and C · The ripple and the tile for the run.
- **Amendment 2027-01-02 (DEB-11794), what the build settled for the drawn parts.**
  - The chevron count is one function in `shared`, `SeekGlideTuning.chevrons(speed, duration)`: 0 with no glide, 2 below 100×, 3 from 100×, 4 from the title's top
    speed. The new player and the Samsung both read it. The mark goes on the release (the 150 ms a remote's down/up pairs take is still a glide).
  - The new player draws the mark beside the time **under the tile**, so a title with no preview picture (no tile) draws no mark; the seek bar's time stands as before.
    A swipe with no picture shows the time alone on a dark pill in the same fixed place.
  - The Samsung's chip is centred on the bar's knob, so it grows by the mark and the time moves half the mark's width; the new player's time never shifts.
  - Upright, the swipe's column is centred between the top bar's foot (the status bar and 58 dp) and the top of the picture, which is taken to be 16:9 and centred on the
    screen (147–275 dp on the round's 412 × 915 frame). The double-tap run's bar stands on the same assumed picture foot. A picture of another shape moves both by the
    difference; QA checks them on the phone.
  - The run bar's pending stretch is white 60 % laid over the bar's 24 % track, as the round's mockup composites it (70 % over black).
  - Picture in picture: the shared code does not know it, so a swipe there is not blocked in code. QA checks it on a phone.
  - Verification is by pixels: `SeekGlideDrawnTest` (`:ravilo-ui:desktopTest`) counts the chevrons at 1 s, 2 s, the top and backward, reads the swipe's tile in its place
    sideways and upright, and the run bar's knob; `ravilo-screen-player.spec.ts` counts the Samsung's chevrons from a painted row.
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
2. **Android TV, a 2 h film, → held from 20:00 until the time reads about 1:00:00** (about 5.4 s): the first second
   moves slowly enough to see each picture, the speed keeps rising with no step, and the release lands a little before
   the spot shown at release (the take-back). The tile keeps a picture the whole way (a spinner over the last picture
   at most, never blank). It lands 0.8 s after release. A → within 0.8 s of the release nudges it +30 s and restarts the
   wait; a new hold starts slow again from there.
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
