# The player's colour focus over white video · REPORT

A narrow measurement for FR-24 of `specs/ravilo/requirements/a-calmer-video-player-behind-an-experimental-setting.md`
(the owner's answer *"Player follows the new look"*, decision `66c88285`). The player's focus is the theme's
`focusRing` face with a `#0a0c13` label, and FR-4 / FR-12's floor stands: **in focus, a control is ≥ 3 : 1 against
the page beside it, over plain white video too.** This round finds the shade value that holds that floor, and measures
Skip Intro, the Next-up card and the bar under the new face. Nothing here is adopted.

The DEB-11474 kit this would have extended was pruned to its report at adoption, so this is a small new kit. Its
geometry and colours are read from the shipped Kotlin (`PlayerCalmChrome.kt`, `PlayerCalmSlot.kt`, `Colors.kt`,
`Dimens.kt`, `Motion.kt`), not from that round's stand-in chrome. That changes the starting numbers; see *Why these
numbers differ from DEB-11474* below.

## The answer, per theme

| | aurora | midnight | noir | graphite |
|---|---|---|---|---|
| **Shade behind the chrome: the shelf** (holds the page floor for the row and the bar) | **74 %** | **56 %** | **54 %** | **76 %** |
| The shelf, if the face must also clear the control **at rest** (FR-4's other floor) | 86 % | 56 % | 54 % | 88 % |
| **The bar in focus:** the unplayed track becomes a dark groove | needed | needed | needed | needed |
| **Skip Intro:** its tight shade grows with the face, at strength k | k 1.00 | k 0.64 (today's) | k 0.64 (today's) | k 1.02 |
| **The Next-up card** | no change | no change | no change | no change |

**The shelf** is the bottom shade's new shape. It is clear at 300 dp above the foot, as today. It eases in
(smoothstep) to the value above at **117 dp**, the top of the bar's band, and holds that value down to the foot. It is
never lighter than today's ramp anywhere, so at the foot today's 82 % still wins. A straight ramp into the shelf drew a
visible corner just above the bar in the first render, so the ramp eases. The gradient stops are in the last table.

**Midnight and noir keep today's shade for the row** (their `focusRing` is light: 4.00 and 4.30 at the focused ▶'s top).
They still need the shelf for the bar. Their shelf is 56 % and 54 % against today's 50 % at that height, so the change
is slight.

## What looks heavy, plainly

- **The shelf (74 % / 76 %) does not look heavy.** Over the stand-in picture it is hard to tell from today
  (`row-aurora-shelf-picture` beside `row-aurora-today-picture`). Over white video it is a darker grey foot under the
  controls (`row-aurora-shelf-white`). **It holds the floor the brief names**: the face against the page, 3.23 aurora /
  3.33 graphite.
- **The deeper shelf (86 % / 88 %) does look heavy.** Over the stand-in picture the bottom fifth of the screen goes
  nearly black and reads like a letterbox bar under the controls (`row-aurora-deep-picture`, `row-graphite-deep-picture`).
  It is what it takes to also hold **FR-4's second floor, the face against the control at rest**. The row's
  buttons rest on white at 14 % (▶) and 10 % (a pill), which lifts them toward the face's own lightness. With the
  74 % / 76 % shelf, the focused ▶ against a resting one is **2.14 aurora / 2.18 graphite**. **This one goes back to
  the owner with the pictures.** The choice is whether the rest floor holds in aurora and graphite at the cost of the
  heavy foot, or the player keeps the lighter shelf and that one pair stays under 3 : 1 over white video. The DEB-11474
  round did not measure this pair against the shipped rest fills. A third way exists and is **not drawn**: resting
  buttons on a dark fill instead of white 10–14 %. That changes how every resting button in the player looks, so it is
  the owner's choice, not this round's.

## 1 · The row, ▶ in focus, over plain white video

The page beside a face is read at the face's highest edge, where the shade is thinnest: the focused (grown 5 %) ▶'s top
at 72.1 dp, and a pill's at 65.8 dp.

| | aurora | midnight | noir | graphite |
|---|---|---|---|---|
| ▶ vs the page · today | **2.03** | 4.00 | 4.30 | **1.93** |
| pill vs the page · today | **2.17** | 4.28 | 4.60 | **2.06** |
| ▶ vs the page · shelf | 3.23 | 4.00 | 4.30 | 3.33 |
| ▶ vs ▶ at rest · shelf | **2.14** | 3.52 | 3.79 | **2.18** |
| pill vs a pill at rest · shelf | **2.40** | 3.91 | 4.21 | **2.46** |
| ▶ vs ▶ at rest · deeper shelf | 3.23 | — | — | 3.29 |
| label `#0a0c13` on the face | 6.31 | 12.45 | 13.39 | 6.01 |

## 2 · Skip Intro and the Next-up card, over plain white video

**Skip Intro needs its shade changed, in every theme.** Its tight shade (six rounded rectangles of falling alpha,
`calmTightShade`) is drawn behind the face and **does not grow with it**. A focused Skip Intro is about 114 dp wide, so
it grows about 2.9 dp at each side and covers the shade's first, darkest ring. The pixel beside its side then sits on
rings 2–6 only, at 44 %. Against that, a mid-tone face disappears.

| controls hidden (its foot at 27 dp, no chrome shade) | aurora | midnight | noir | graphite |
|---|---|---|---|---|
| face vs its shade · today | **1.03** | **2.04** | **2.19** | **1.02** |
| face vs the page past the shade (white) | 3.09 | 1.57 | 1.46 | 3.25 |
| face vs its shade · the shade grows with the face, at k | 3.21 | 3.10 | 3.33 | 3.15 |
| face vs Skip Intro at rest · today | 3.07 | 6.05 | 6.51 | **2.92** |
| face vs Skip Intro at rest · chosen | 3.51 | 6.05 | 6.51 | 3.36 |
| for scale: today's white face vs its shade | 3.20 | 3.20 | 3.20 | 3.20 |

- **Change 1, all themes:** draw the tight shade inside the focus scale, so it grows with the face and the pixel beside
  the face keeps all six rings. Midnight and noir need nothing more (k stays 0.64).
- **Change 2, aurora and graphite:** k from 0.64 to **1.00 / 1.02**. Over white video this reads as a dark grey rim
  about 12 dp wide (`skip-aurora-chosen-white`). Over the picture it is hard to see (`skip-aurora-chosen-picture`). I
  would not call it heavy, but it is the darkest the shade has been, and it is in the pictures.
- With the controls up, Skip Intro stands over the chrome's shade and clears 5.51 or more under the shelf (2.13–4.75 today).
- The six steps of the shade show as faint bands over pure white. They already do in today's build, and this round
  does not change that.

**The Next-up card needs nothing.** Its buttons stand on the card's own near-opaque ground (`#0e1119` at 95 %), so
the focused button is 5.85 (aurora), 11.53 (midnight), 12.40 (noir) and 5.57 (graphite) against the card beside it,
and 5.81 or more against the other button at rest.

## 3 · The bar in focus, over plain white video

The played part and the knob in `focusRing`. The knob's top is at 113 dp. **It fails in all four themes under today's
shade, and the shelf alone does not fix it.**

| | aurora | midnight | noir | graphite |
|---|---|---|---|---|
| knob vs the page above it · today | **1.34** | **2.64** | **2.83** | **1.27** |
| knob vs the page above it · shelf | 3.23 | 3.15 | 3.14 | 3.33 |
| knob vs the unplayed track (white 24 %) · shelf | **1.61** | **1.97** | **2.02** | **1.62** |
| knob vs the buffered part (white 30 %) · shelf | **1.11** | **1.34** | **1.39** | **1.13** |
| knob vs the groove (`#0a0c13` 60 %) · shelf | 5.16 | 7.92 | 8.26 | 5.03 |
| knob vs the buffered part on the groove (white 12 %) · shelf | 3.55 | 5.43 | 5.68 | 3.47 |
| for scale: today's white knob vs the page / vs the track | 4.14 / 2.90 | | | |

`bar-aurora-today-white` shows the problem at a glance: the `focusRing` knob nearly vanishes into the light buffered
track. **The groove** is the answer drawn here. While the bar has focus, the unplayed track is `#0a0c13` at 60 % and
the buffered part is white at 12 % over it (instead of white 24 % and 30 %), with the shelf behind. The played part
and the knob then stand on a dark line. It is a change to how the focused bar looks, not only a value, so it goes to
Bárður with the pictures (`bar-*-shelf-groove-white`, `-picture`). The groove against the page is 1.51–2.63. That is
the unplayed part's own edge, not a focus mark.

## Why these numbers differ from DEB-11474

DEB-11474 measured bare `focusRing` against the row's page as **2.69 (aurora) and 2.56 (graphite)**. That kit drew
the player with a stand-in shade (a uniform 71 % at the row) and resting buttons in dark 55 %. The shipped chrome is
different: a linear ramp from clear at 300 dp to 82 % at the foot, and resting buttons in white 14 % / 10 %. Read at
the focused ▶'s top on the shipped ramp, the page is lighter (62 %), and that gives **2.03 / 1.93**. These are the
numbers FR-24 should cite. Midnight and noir move the same way (5.31 / 5.71 then, 4.00 / 4.30 now). Both still pass.

The same method puts today's white-face Skip Intro at 3.20 against its shade, where FR-12 records 3.67. The difference
is where the pixel is read: here it is beside the grown face's side, where the shade's first ring is covered.

## The shade as gradient stops

Black alpha at *h* dp above the foot, over the bottom 300 dp. Linear between these stops stays within 0.01 of the
curve.

| h | today | aurora | midnight | noir | graphite | aurora deep | graphite deep |
|---|---|---|---|---|---|---|---|
| 300 | 0.00 | 0.00 | 0.00 | 0.00 | 0.00 | 0.00 | 0.00 |
| 270 | 0.08 | 0.08 | 0.08 | 0.08 | 0.08 | 0.08 | 0.08 |
| 240 | 0.16 | 0.19 | 0.16 | 0.16 | 0.19 | 0.22 | 0.22 |
| 210 | 0.25 | 0.36 | 0.27 | 0.26 | 0.37 | 0.42 | 0.43 |
| 180 | 0.33 | 0.54 | 0.41 | 0.39 | 0.55 | 0.62 | 0.64 |
| 160 | 0.38 | 0.64 | 0.48 | 0.46 | 0.65 | 0.74 | 0.76 |
| 140 | 0.44 | 0.71 | 0.54 | 0.52 | 0.73 | 0.82 | 0.84 |
| 125 | 0.48 | 0.74 | 0.56 | 0.54 | 0.76 | 0.86 | 0.88 |
| 117 | 0.50 | 0.74 | 0.56 | 0.54 | 0.76 | 0.86 | 0.88 |
| 77 | 0.61 | 0.74 | 0.61 | 0.61 | 0.76 | 0.86 | 0.88 |
| 25 | 0.75 | 0.75 | 0.75 | 0.75 | 0.76 | 0.86 | 0.88 |
| 0 | 0.82 | 0.82 | 0.82 | 0.82 | 0.82 | 0.86 | 0.88 |

## What is drawn

1920 × 1080, 1 dp = 2 px. PNGs are named `player-colour-focus-<frame>`.

- `row-<theme>-<today|shelf|deep>-<white|picture>`: ▶ in focus (the row's first focus, and its highest edge).
  `deep` is drawn in aurora and graphite only. `row-aurora-deep-pill-white` has *Ljóð & undirtekstir* in focus.
- `bar-<theme>-today-white`, `-shelf-white`, `-shelf-groove-white` and `-shelf-groove-picture`: the bar in focus.
- `skip-<theme>-today-white`, `-chosen-white` and `-chosen-picture`: Skip Intro in focus, with the controls hidden.
- `card-<theme>-white` and `card-aurora-picture`: the Next-up card with *Spæl um 8s* in focus, controls hidden.

**Every number above is computed by `measure.mjs`** from `pc-data.js`, the same file the frames are drawn from. The
rendered PNGs were sampled pixel by pixel at the same points and agree within ±0.05.

## Stand-ins and strings

Viewer language fo. The series is *NORDVEST*, the episode `S2 · E3 · Djúpið`, and the card names *Fjøran*, `S2 · E4`.
These are the DEB-11474 player frames' fictional stand-ins. The video is either plain `#ffffff` or that round's sky
gradient. No new strings. All words are shipped keys (`player.previous`, `detail.episodes`, `player.audio_subs`,
`player.next`, `player.ends_at`, `player.skip_intro`, `player.play_in`, `player.watch_credits`, `player.up_next`).
`player.skip_intro` in `fo.json` is the English *Skip intro*. That is information, not this round's to change.

Rendered with `scripts/render-design.sh --html design/incoming/2026-12-31-player-colour-focus-shade/frames.html
--viewport 2000x1200 --all '.pc-frame' --prefix player-colour-focus-`. Linked, not copied: `../../ravilo/ravilo.css`
(fonts and reset only).

Nothing was dropped from the round's inputs: no `STATUS.md`, no `specs/`, no `scripts/`, no `CLAUDE.md`.
