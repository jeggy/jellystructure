# A picture of the moment while dragging the phone's seek bar — design round report

Round: `design/incoming/2026-12-17-seek-preview-on-the-phone/`
Kind: **product design**. Every instance ships it, so it lands under `design/incoming/`.
Surfaces: the phone only. The player in portrait (412 × 915) and landscape (915 × 412), and the remote
while casting. The TV, desktop, web and Samsung keep `.pl-trick` and are not drawn.
Sources: `seek-data.js` (every number), `seek-round.css` (canvas, stand-in still, `.mp-trick`),
`frames.html` (links `ravilo/mobile/ravilo-phone.css` and `ravilo-mobile-player.css`, copies nothing),
`directions.html`, `measure.mjs`. **16 PNGs** in `png/`, rendered at 2×:

```
scripts/render-design.sh --html design/incoming/2026-12-17-seek-preview-on-the-phone/frames.html \
  --viewport 2200x1200 --scale 2 --all .sk-frame --prefix seek-preview-phone-
# and again with --query '?skin=daylight' and '?skin=noir' for the two remote twins
```

## 1. The open decisions

| Decision | Lean | Recommended | Why |
|---|---|---|---|
| Tile size | 160 × 90 portrait, 200 × 112 landscape | **160 × 90 in both** | A 320 × 180 px tile on the Pixel 9 (2.625×) is 1 : 1 at 122 dp. 160 dp is 420 px, upscaled **1.31×**. 200 dp is 525 px, upscaled **1.64×**. Using one size keeps it one object, and the sharper one. Both are drawn side by side (`s3c` and `s3b`). This one is the owner's pick. |
| Double-tap chain | A | **A** | B puts the tile of 18:34 over the picture that already shows 18:34 (`s6b`). In portrait the ripple is 157 wide and the tile 160, so B cannot fit inside its own ripple. It has to be held off the screen edge and covers the right third of the picture (`s6-portrait-double-tap-a-b`). |
| Spinner state | Draw it | **Draw it** (`s4`) | It is the TV's moment D, so it is the same component. It holds the tile's place for the few hundred ms of a first decode, and nothing pops in above the bubble. |

## 2. What the round fixes, and one new behaviour

- **The tile is `.pl-trick` at the handset's size.** It has the same 2 px white edge at 55 %, the same
  `#0a0c13` ground, the same shadow family, and the time under it. The radius is 10 rather than 12,
  for the smaller box. It carries no label of any kind (invariant 12), and the TV's `.lbl` is not used.
- **The time under the tile is today's `.mp-bub`, unchanged**, and the tile stacks on top of it. Take
  the tile away and today's bubble is left in today's place. That is what makes state 5 "exactly
  today's" by construction.
- **Placement is the TV's rule from `ScrubPreviewTileOverlay`**: centred on the thumb and clamped to the
  bar's ends. The bar is already inside `safeDrawing` (cutout 34, gesture 24), so the tile can never
  reach either. `s2` and `s3-…-safe` draw the safe area to show it. At a clamped end the thumb runs out
  from under the tile, and the bubble stays centred under its picture, as the TV's time does.
- **New, found only in the pictures: while the finger is down and a tile shows, what sits under the
  tile steps aside.** That is the rail and the centre transport in the player, and the title block on
  the remote. They fade with the chrome's own 0.2 s and return on release. Three renders forced it:
  1. Portrait, first render: the tile sat over the three rail buttons, and the rail's "Episodes" label
     showed through the 94 %-opaque bubble.
  2. Landscape at mid-bar: the tile landed squarely on play/pause, because the transport sits at the
     vertical centre of a 412-tall screen. This is the strongest case.
  3. Remote: the title "The Long Crossing" showed on both sides of the tile.

  None of those controls can be pressed mid-drag. **This is new behaviour that FR-4 does not say yet.**
  If it is adopted, it needs a line in the spec. In state 5 (no pictures) nothing steps aside, so it
  stays exactly today's.

## 3. What only the PNGs showed

1. The overlaps in § 2: the rail, the transport, and the remote title.
2. **In Daylight the remote's bubble text vanished.** The shipped `.mp-bub` takes `--ink`, which is
   `#15171f` in Daylight, on its own dark ground. The remote is the only place a bubble sits on a light
   theme (the player is pinned dark). The round pins the tile's bubble to dark-surface ink.
3. The landscape rail sits outside `.mp-bot`, so `.mp.hid` did not hide it during a double-tap. That is
   fixed in the round.
4. Stand-in still artefacts: a striped water reflection read as a ≡ icon, and the sky leaked as a warm
   hairline under the ridges. Both are fixed.

## 4. Found, not this round's, for Bárður to route

- **The double-tap step disagrees three ways.** FR-R244-5 says ±10 s. The build adds **+30 s** per tap
  on the right (`PlayerHandsetChrome.kt:688`, `inc = … 30_000L`), so three taps are +90 s today. The
  brief says three taps make +30 and shows "+30". I drew +30 s from 3 × 10, as the brief and spec say,
  and labelled it "+30 s", as the shipped ripple does.
- **The built bubble is not the drawn bubble.** The build draws a white 64 dp pill with Sora 13 at
  −30 dp (`PlayerHandsetChrome.kt:516-523`). The mockup's `.mp-bub` is a dark pill in JetBrains Mono 14.
  I drew the mockup's. If the build's pill is "today", the tile still works, but its time becomes a
  white pill under a dark tile.
- **Today, the 26 dp thumb at either end of the bar covers the first character of the time label under
  it** (`s2` 0:41, `s3` 44:12). This is pre-existing.
- **Today, in portrait, the bubble alone collides with the rail's centre label** (`s5`). The mockup
  spaces the rail around the full width, and the build right-aligns it, so where it collides depends
  on the thumb. Pre-existing. The step-aside rule above would cure it if applied to every drag, but I
  did not draw that, because state 5 had to be exactly today's.
- **The shipped remote is broken in Daylight**, outside the tile: the white pause button on `#fbfbfd`,
  the white "10 s"/"30 s" labels, and a pale "Stop casting" (`s7-…-daylight`). This is in the mockup's
  `ravilo-mobile-player.css`. I have not checked it against the build.

## 5. Accessibility

**Contrast** (from `measure.mjs`):

| What | Against | Ratio |
|---|---|---|
| Bubble time `#f3f4fb` on `rgba(10,12,19,.94)` | over black video / over white video | 17.89 : 1 / 15.75 : 1 |
| Tile edge, white 55 % | player ground `#0a0c13` (all skins) | 6.25 : 1 |
| Tile edge, white 55 % | Daylight remote `#fbfbfd` | **1.02 : 1** |
| Spinner `#7b6ef0` (Aurora accent) | tile ground `#0a0c13` | 4.96 : 1 |

The Daylight edge gives no contrast, but the tile's boundary there is its own picture and its shadow,
and a video frame is almost always darker than `#fbfbfd`. A very bright frame (snow, a white room)
would rest on the shadow alone. This is still open; see § 6.

**Reduced motion:** the tile's 0.18 s fade, the step-aside 0.2 s fade and the bubble all appear and
disappear at once. The spinner shows as a still 270° arc, which is the picture in `s4`. No resting
picture differs, so no extra frame is needed.

**Names:** no new control and no new string. The tile is decorative. The seek bar keeps its
screen-reader name and state ("{position} of {duration}", DEB-5838 FR-5). Reading order is unchanged.

**Sizes:** the smallest new text is the bubble at 14 px (the existing times are 13). There is no new
target. The bar's 46 dp target and the 26 dp drag thumb are R244's.

**i18n:** nothing to translate. The time is `hmsLabel` (m:ss under an hour, as the build formats it).

## 6. Still open

1. The tile size, 160 × 90 in both orientations or 200 × 112 in landscape. This is the owner's pick on `s3c` / `s3b`.
2. Whether the step-aside rule (§ 2) is adopted. If it is, it needs a line in FR-4, and should it also
   apply to a drag with no pictures?
3. The tile edge in Daylight on the remote. Keep the TV's white edge (1.02 : 1 there), or give the
   remote's tile `--line-2` in light themes? I kept the TV's, for parity.
4. The routing of the § 4 items: the double-tap step, the built bubble, the Daylight remote.

Nothing out of bounds turned up in the inputs: no `STATUS.md`, `specs/`, `scripts/` or `CLAUDE.md` file.
The tile picture is generated from `seek-data.js` and is never a frame from a library.
