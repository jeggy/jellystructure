# The seek glide's speed mark, the phone swipe's picture, a double-tap run — design round report

Round: `design/incoming/2027-01-01-seek-glide/`
Kind: **product design**. Every instance ships it, so it lands under `design/incoming/`.
Surfaces:
- the TV's new player at 1920 × 1080, in all four themes;
- the Samsung's player (`screen.css`, `#ov-trick` / `#ov-scrub`) at 1920 × 1080;
- the Pixel 9 upright (412 × 915, `HandsetPlayerChrome` as the mockup draws it) and sideways (915 × 412, the new player's
  phone surface), in aurora, daylight and noir.

Chromecast and the cast remote are unchanged and not drawn.

Sources:
- `sg-data.js` holds every number.
- `sg-kit.js` draws every frame.
- `sg-round.css` holds the canvas and the round's rules.
- `frames.html` draws the TV and the phone. It links `ravilo/mobile/ravilo-phone.css` and `ravilo-mobile-player.css`.
- `samsung.html` links the app's own `ravilo-screen/wgt/screen.css` and the overlay markup of its `index.html`.
- `measure.mjs` computes every number in § 4.
- `directions.html` is the one-page view.

**83 PNGs** in `png/`, named `seek-glide-<question>-<option>-<state>[-<skin>].png`:

```
scripts/render-design.sh --html design/incoming/2027-01-01-seek-glide/frames.html --query '?set=tv' \
  --viewport 1980x1300 --all .sg-frame --prefix seek-glide-
scripts/render-design.sh --html design/incoming/2027-01-01-seek-glide/frames.html \
  --viewport 2200x1300 --scale 2 --all .sg-frame --prefix seek-glide-
#   and again with --query '?skin=daylight' and '?skin=noir' (the recommended options only)
scripts/render-design.sh --html design/incoming/2027-01-01-seek-glide/samsung.html --query '?f=samsung-<option>-<shot>' \
  --viewport 1920x1080 --element '#shot' --name samsung-<option>-<shot> --prefix seek-glide-
```

The stand-in data is the brief's, exactly:
- *Northbound*, S2 · E5, *The Long Crossing*, 44:12 long, playing at 18:04;
- the glide on the ramp of spec `f19a79583` (Bárður's brief change, 01:42Z): it starts at 30×, doubles every 0.8 s and
  tops out at max(240×, runtime ÷ 5 s), which is **530×** here. Forward from 18:04, by seconds held: 1 s 50× → 18:57,
  2 s 120× → 20:17, 3 s 285× → 23:28, 4 s 530× (the top) → 30:42. Back, held 2 s: 120× → 16:10. A tap: +30 s → 18:34.
  Each target includes the press's opening tap (+30 s / −10 s) and is shown while the key is still held, before the
  release's 0.2 s take-back;
- swipes to 19:34 and 17:19;
- the double-tap run to 19:34.

The stills come from the 2026-12-17 round's generator, copied into `sg-data.js`: one per 10 s tile. None is a frame from a library.

## 1. Recommendations

| Question | Options drawn | Recommended | In one line |
|---|---|---|---|
| 1 · The speed mark (TV) | A Chevrons at thresholds · B Streak · C Number | **A · Chevrons at thresholds** | ▶▶ while the glide is still slow, ▶▶▶ from 100×, ▶▶▶▶ at the top speed: rising reads as a count, and the top looks different. |
| 1b · The speed mark (Samsung) | A Chevrons in the chip · B Streak in the chip | **A · Chevrons in the chip** | The same chevrons, in `#0a0c13`, inside the white time chip. 19.5 : 1 whatever the video. |
| 2 · The phone swipe's tile and time | A Over the bar · B Centred, above the finger · C Near the finger | **B · Centred, above the finger** | A fixed place that no thumb reaches: the top middle sideways, the black above the picture upright. The bar still shows the knob at the target. |
| 3 · A double-tap run | A The ripple alone · B The ripple and a thin bar · C The ripple and the tile (sideways only) | **B · The ripple and a thin bar** | The ripple says "+90 s", and a 3 dp bar at the picture's foot says where that lands in the episode. The controls stay down. |

### 1 · The speed mark: A · Chevrons at thresholds

*Redrawn for the ramp* (spec `f19a79583`, FR-6: *"shows its direction and that the speed is rising"*). The first return
drew three steps that no longer exist.

- **Frames:**
  - `tv-chevrons-<theme>-<shot>`: all four themes × the tap, the four forward holds and the backward hold;
  - `tv-compare-chevrons`: the five glides side by side at stage size;
  - `tv-ramp-chevrons`: the mark second by second from 0.5 s to 4.5 s held, as it runs and under reduced motion.
- **What A draws:**
  - solid white chevrons, 18 × 26 stage px each (the time's cap height), touching tip to base;
  - 16 px from the time, vertically on its cap height;
  - forward after the time, pointing right; back before it, pointing left;
  - the time stays centred under the tile, and the mark hangs off its side, so the time never shifts;
  - a tap glides nothing and shows nothing (`…-tap`).
- **Where the thresholds sit on the ramp:**
  - **▶▶ from the start** (30×). A single ▶ beside a time reads as Play, which the first render showed.
  - **▶▶▶ from 100×**, held 1.79 s. 100× is ten preview pictures a second (one tile per 10 s). Below it the viewer can
    still see each picture go by; above it they cannot. So the count changes where the glide changes from "watching it
    move" to "covering ground". The threshold is the same for every title, because it is about the pictures, not the
    runtime.
  - **▶▶▶▶ at the top speed only**: 530× here, held 3.71 s; 1440× on a 2 h film, held 4.87 s.
- **The top looks different from "still rising": yes.** The fourth chevron comes only when the ramp stops. Between 100×
  and the top the mark holds three, so it does not show *how fast* inside that band. It shows *faster than you can watch,
  still gaining*. The ramp covers that band in 1.9 s on this episode and 3.1 s on a film, and the tile's picture, changing
  faster, carries the rest.
- **Motion:** each new chevron appears over 120 ms (opacity). The mark shows while the key is held and goes on release.
  The tile and the time stay until the landing.
- **Reduced motion: the same three states, each a cut.** A is stepped already, so under *Remove animations* it changes
  at the same two thresholds, in one jump each (`tv-ramp-chevrons`, lower row, identical to the upper).
- **Focus:** the bar holds focus throughout, with the played part and the knob in the theme's focusRing over the groove
  (FR-24, as shipped). Nothing on the row changes, and nothing covers ▶.

**B · Streak** (`tv-streak-*`, `tv-compare-streak`, `tv-ramp-streak`):
- One chevron with a solid white streak trailing behind it. The streak lengthens continuously on the ramp's log scale:
  12 px at 30× up to 80 px at the top (24 / 45 / 65 / 80 px at 1 / 2 / 3 / 4 s). It is the honest picture of a ramp with
  no steps, and it is as bright as the chevrons (solid white, 3.99 : 1 at worst).
- Why it is not the recommendation:
  - It reads as an arrow → rather than as fast-forward, and backward as ← *Back*.
  - The difference between 45 and 65 px beside a time is hard to judge at 3 m. What a viewer notices is "longer", which
    is what A's count already says.
  - The top is only "the longest it gets": nothing marks that the ramp has stopped.
  - Under reduced motion it has to move on at the doublings (60, 120, 240, 480× and the top): five jumps instead of A's two.
  - On the Samsung it widens the chip at every frame, and the chip re-centres on the knob as it grows.

**C · Number** (`tv-number-*`, `tv-compare-number`, `tv-ramp-number`):
- ▶▶ and the speed as it climbs: 50×, 120×, 285×, 530×.
- Why it is not the recommendation:
  - It is exact, but it is a number changing many times a second beside another number (the time). At 3 m the eye reads
    flicker, not speed.
  - "530×" is the widest mark, about 146 px beside the time.
  - Backward it sits on the episode line's row and reads as its continuation: *"The Long Crossing   120× ◀◀ 16:10"*
    (`tv-number-aurora-back-held-2s`).
  - Reduced motion would have it show the doublings only (30, 60, 120, 240, 530×), a number that is wrong most of the time.

### 1b · Samsung: A · Chevrons in the chip

- **Frames:** `samsung-in-chip-<shot>` for all six shots, and `samsung-streak-in-chip-<shot>` for the four holds of 2 s or
  more.
- The Samsung's time is a white chip (`#ov-scrub`: white, `#0a0c13` text 24 px). In A the TV's mark, at the chip's type
  size (14 × 20 px chevrons, 10 px gap), goes inside the chip after the time, or before it going back. It uses the same
  thresholds.
- Both marks read **19.54 : 1** in the chip on any video. White marks beside the chip would be 3.59 : 1 over white video,
  so the chip is the place. The markup uses margins and inline SVG only (no flex `gap`), so the 2016–2018 engines can draw
  it.
- **Found in the pictures:** the app's `#ov-track i { position: absolute; width: 0 }` collapses any `<i>` inside the
  track, so the streak vanished from the chip in its first render. The streak is now a `<span>`. If B were built, the
  element must not be an `<i>`.
- **Not the round's:** the Samsung's tile is still 592 × 332, the TV's old size, and going back to 16:10 it covers the
  episode title (`samsung-*-back-held-2s`). The `>> Next` label sits on the same row as the new ▶▶. Both are in § 3.

### 2 · The phone swipe: B · Centred, above the finger

- **Frames:** `swipe-<option>-<side|up>-<fwd|back>`; the recommended option in daylight and noir as `…-daylight` / `…-noir`.
- **The finger is drawn:** a right thumb with a 46 dp contact (8–9 mm), its body running off toward the hand, and the
  swipe's trail from where it began.
- **A · Over the bar** is a bar drag's place, with the controls up.
  - Upright it works on these two targets: the thumb is on the picture and the tile is far below it
    (`swipe-over-bar-up-*`). But the thumb's body crosses the lower screen on its way to the hand. For a target in the
    right half of the bar, the tile sits under the thumb's body.
  - **Sideways it fails.** The tile's band (149–277 dp) is the band a thumb swipes in. On the backward swipe the fingertip
    lands on the tile (`swipe-over-bar-side-back`): the finger ends at 391 dp and the tile is centred at 368.
- **B · Centred, above the finger** is the recommendation:
  - Sideways, the tile is centred at the top (24–152 dp), under the top strip's empty middle, between Back and the clock.
  - Upright, it is centred in the black above the picture (147–275 dp).
  - The fingertip's top is at 183 dp sideways and 447 dp upright, so the column clears it by 31 dp and 172 dp.
  - It never moves, so the eye stays on one place while the thumb moves.
  - The bar below shows the knob at the target, with the faint mark at where the swipe began, as a bar drag does. The bar
    has no bubble of its own, because the time is under the tile.
- **C · Near the finger:** the column stands 20 dp above the fingertip and follows it, kept inside the edges. It is never
  under the finger, but:
  - it moves with every movement of the thumb;
  - upright it straddles the picture's top edge;
  - **sideways, near the right edge, it runs into the clock and the cast button** (`swipe-near-finger-side-fwd`: 10 dp from
    the clock at 19:34; a target further right clamps over them).
- **Dead centre** (the brief's "centred on the screen", taken literally) is where a mid-screen thumb is. I did not draw it
  as an option: on both orientations it is A's failure without A's link to the bar. B is "centred" moved up out of the
  thumb's way.
- **Rule carried over from the 2026-12-17 round:** upright, while the finger is down, the rail and the centre transport
  step aside (opacity 0.2 s). In upright B that takes away the transport, which sits over the picture where the thumb is.
  **Sideways nothing steps aside.** In all three options the tile clears the row and the ident.
- **Skins:** the player is dark in every skin (ravilo-phone.css pins `.mp` dark in daylight), so the skins differ only in
  their accent: the played part, ▶, and the thin bar.

### 3 · A double-tap run: B · The ripple and a thin bar

- **Frames:** `run-<option>-<side|up>`; the recommended option in daylight and noir.
- **What changed since the 2026-12-17 round:** the picture no longer jumps at each tap. FR-4 now keeps the video playing
  at 18:04 until the landing. So "+90 s" alone says *how far*, and nothing says *where that is in the episode*.
  - **A** (`run-ripple-*`) is the ripple with the running total, and the controls down.
  - **B** adds a 3 dp bar at the picture's foot:
    - played to now in the skin's accent;
    - the pending stretch, 18:04 → 19:34, in white 60 %;
    - a 10 dp white knob at 19:34, with a 1.5 dp `#0a0c13` 70 % edge.
    - No times and no buttons. The controls stay down, and it goes with the landing.
    - Upright it lies along the picture's foot (16 dp in from each side, 8 dp up). Sideways it sits at 44 dp from each
      side and 28 dp up, clear of the gesture bar.
  - **C** (`run-ripple-tile-side`, sideways only) puts the tile of 19:34 and its time inside the ripple, above "+90 s".
    It fits sideways (348 dp ripple, 160 dp tile). Upright it does not (157 dp ripple, 160 dp tile), as the 2026-12-17
    round found, so upright stays A.
- **Landscape and the tile:** C is now not redundant. In the 2026-12-17 round the tile showed the picture already on
  screen; now it shows the moment the run will land on. But it covers a 160 × 128 dp block of the right third, over a
  picture that is still playing, for a gesture whose whole point is to keep watching. **I recommend B without the tile.**
  If the owner wants the picture, C is drawn and works sideways only.
- **The knob's edge was found in the pictures.** Over bright video the track and the pending stretch have nothing to stand
  on. The white knob with a dark 1.5 dp edge holds **7.46 : 1** against white video, and it carries the target.

## 2. What only the PNGs showed

1. **A single chevron read as Play** (first return). That is why A starts at ▶▶ (§ 1).
2. **The swipe's trail was drawn across the tile** in A sideways, which looked like a line through the picture. It now
   passes under the tile.
3. **The upright thumb stopped mid-screen** in the first render, so it looked like a thumb floating on the glass. It now
   runs off the edge.
4. **The sideways row sat on the gesture bar.** The calm round's phone frames carry no insets. Drawn inside a bezel, the
   gesture bar crossed ▶. The sideways chrome is now lifted 16 dp, as `safeDrawing` would lift it.
5. **The tap's finger ring sat on "+90 s"** and on C's time. It now sits low in the right third, where the last tap lands.
6. **The thin bar's knob vanished against a bright frame.** It now has the dark edge (§ 1, question 3).
7. **C's backward number continued the episode line** (§ 1, question 1).
8. **The Samsung's streak vanished inside the chip**, collapsed by the app's `#ov-track i` rule (§ 1b).
9. **Between 100× and the top, A holds three chevrons** while the speed keeps climbing. The ramp strip shows it (`tv-ramp-chevrons`), and § 1 says what that band means.

## 3. Found, not this round's, for Bárður to route

- **In a backward glide the knob sits on the played part in the same colour.**
  - The shipped `CalmSeekBar` draws the played part to the real position (18:04), and the knob at the target (16:10)
    sits inside it, both in focusRing (`tv-chevrons-*-back-held-2s`). The knob reads only by its size.
  - Ending the played part at the knob while a seek is pending would fix it. That is a change to FR-24's bar, not to
    this round.
- **The time under the tile is below 4.5 : 1 over white video on the two lighter shelves**: noir 4.35 (3.99 at the line's
  top) and midnight 4.67 (4.27). It is the shipped time, on the shipped shelf (54 % / 56 %). The chevrons clear their
  3 : 1 there, at 3.99 and above.
- **The tile's column can cover the series logo.** It is clamped to the bar, not to what is above it. At 16:10 it clears
  "NORTHBOUND" by about 20 px. An earlier target, or a longer logo, goes under the tile. This is shipped.
- **The Samsung's tile is the old 592 × 332** (§ 1b).
- **The sideways new player draws its time under the tile as plain 19 sp text** (`CalmScrubPreview`), not the dark
  `.mp-bub` the brief names. I drew the `.mp-bub`, as the brief says, on both phone chromes. If the build keeps plain
  text sideways, B still works: the time is white on the top shade instead of in a pill.
- **The upright mockup's kicker in daylight is `#0f73c2` on the pinned-dark player**, about 3.9 : 1
  (`swipe-centred-high-up-*-daylight`). That is mockup CSS (`.mp-kick`, `var(--accent-2)`). I have not checked it
  against the build.
- **The thin bar's played part in daylight** (`#5b4ee0`) is 2.60 : 1 against a dark picture. The knob carries the
  meaning, so this is a note, not a fail.

## 4. Accessibility

**Contrast** (from `measure.mjs`; the worst case is plain white video behind the shade):

| What | Against | aurora | midnight | noir | graphite |
|---|---|---|---|---|---|
| A · white chevrons (icon, ≥ 3) | the shade over white video, line middle | 9.23 | 4.67 | 4.35 | 9.98 |
| A · white chevrons | the same, at the line's top (worst pixel) | 8.08 | 4.27 | **3.99** | 8.71 |
| A · white chevrons | over the stand-in picture | 19.73 | 18.84 | 18.72 | 19.81 |
| white mark | the tile's ground `#0a0c13` | 19.54 | 19.54 | 19.54 | 19.54 |
| B · the streak (solid white) | the same as A's chevrons | 8.08 | 4.27 | **3.99** | 8.71 |

| What | Against | Ratio |
|---|---|---|
| Samsung A · `#0a0c13` chevrons | the white chip | 19.54 |
| Samsung B · `#0a0c13` streak | the white chip | 19.54 |
| (for scale) white marks beside the chip | `#ov-bottom` (47 %) over white video | 3.59 |
| phone · bubble time `#f3f4fb` | its ground, over white video / over the picture | 15.75 / 17.63 |
| phone · tile edge, white 55 % | `#0a0c13` | 6.25 |
| phone · "+90 s" | the ripple over the picture | 9.69 |
| phone · thin bar knob edge | white video | 7.46 |
| phone · thin bar pending stretch | its track, over the picture | 2.90 |

Every recommended mark clears its floor in every theme, including over white video.

**Sizes.** These are drawn from the data (`measure.mjs`), not measured off pixels:
- TV: the time is 38 px. A's chevron is 18 × 26 px, and the mark is 36 / 54 / 72 px wide with 2 / 3 / 4 chevrons.
  B's streak is 10 px thick at the head and 3 px at the tail, and 12–80 px long. Both are above the 20 px badge floor.
  The mark is not text and not a target.
- Phone: the bubble is 14 px, as shipped. The ripple's total is 22 px. There is no new target.

**Reduced motion:**

| Motion | Reduced |
|---|---|
| A · a new chevron's 120 ms fade (at 100× and at the top) | becomes a cut; the same two thresholds |
| B · the streak lengthening continuously | moves on only at each doubling and at the top, one jump each |
| C · the number climbing | shows the last doubling passed (30, 60, 120, 240, then the top) |
| the mark going on release | becomes a cut |
| the tile's and bubble's 0.18 s fade | a cut (shipped) |
| the upright step-aside's 0.2 s fade | a cut |
| the thin bar appearing and going | a cut |
| the ripple's 0.5 s fade | becomes a cut (shipped) |

No resting picture differs under reduced motion, so no extra frame was drawn.

**Names:** no new control and no new string. The mark is decorative: the seek bar already speaks its value, *"{position}
of {duration}"*, and it speaks the target while a seek is pending. It is hidden from the tree. The thin bar and the
swipe's tile are also decorative. Reading order is unchanged.

**i18n:** nothing to translate, as the spec says. The mark is a glyph and the times are numbers. The TV's row words and
*Ends at* are the shipped `i18n/en.json` strings.

## 5. Still open

1. The three picks: A · Chevrons at thresholds for the mark (and chevrons in the chip on the Samsung), B for the swipe,
   and B for the double-tap run. Questions 2 and 3 were accepted as drawn (Bárður, 02:09Z). If the owner wants the tile
   in a sideways run, C is drawn.
2. Whether 100× is the right place for the third chevron. It is a judgement (ten pictures a second), and `sg-data.js`
   holds it as one number.
3. The § 3 items for routing. The two that touch this feature directly are the knob on the played part in a backward
   glide and the Samsung's tile size.

Nothing out of bounds turned up in the inputs: no `STATUS.md`, `specs/`, `scripts/` or `CLAUDE.md` file. The round names
no phase and no task.
