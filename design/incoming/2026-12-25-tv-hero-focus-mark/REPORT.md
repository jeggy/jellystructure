# A focus mark on the TV Home hero that is not a border — report

Round `2026-12-25-tv-hero-focus-mark`. Product design (every instance ships it). Surfaces: the TV Home
hero on Android TV and on the Samsung. Nothing on the phone, desktop, web or cast.

Files: `frames.html` (every still) and `motion.html` (the lean on a clock), both drawn by `hf-kit.js`
from one data file, `hf-data.js`. Styles are in `hf-round.css`, and each shipped number there names its
source. `contrast.py` measures the marks in the PNGs, and `motion.mjs` photographs the clip. Linked, not
copied: `../../ravilo/ravilo.css` and `../../ravilo/ravilo-data.js`. Pictures are in `png/`, named
`tv-hero-focus-mark-<option>-<surface>-<nn>-<state>[-<theme>].png` (surface `atv` = Android TV,
`tz` = Samsung). Each PNG has a caption strip above the 1920 × 1080 stage that names its option and
state.

## What is fixed (every option holds it)

- No border, ring, outline, inset shadow or glow, on the hero or along any edge of it. F is drawn only
  to show what breaking this looks like.
- Focus behaviour does not change. The hero is the focus target on arrival, Left and Right change the
  slide, Up, Down and OK do what they do today, and the hero keeps advancing while it has focus.
- **Nothing moves or changes size when focus arrives or leaves.** Every mark is opacity or transform.
  On the Samsung, A's countdown is a `scaleX` on a fixed 56 px fill, and no width is animated.
- **The today control** is drawn from the code as of 2026-12-25:
  - Android TV, from `HeroCarousel.kt`, `HeroScrims.kt` and `Dimens.kt`: the hero is 56 % of the
    screen (605 px), the dots sit 48 dp from the right and 44 dp from the hero's foot, the pill is
    28 × 8 dp, the dots 8 dp, inactive ink textSecondary at 0.35.
  - Samsung, from `screen.css` and `ScreenHero.kt`: the hero is a 1728 × 605 card with a 14 px radius,
    and the dots sit 96 / 88 px in.
- **The stand-ins** are exactly the brief's two slides from `ravilo-data.js`, with a 7 s interval and
  the corpus's Continue Watching row.
  - Big Buck Bunny uses its own backdrop and logo assets.
  - Cosmos Laundromat has no backdrop asset in the repo, so it is a painted dark dusk island (the
    brief's "dark one"), with its title as text the way `TitleLogoOrText` falls back.

## The options

| Option | What it gives | What it costs |
|---|---|---|
| **E — the dots get arrows** (new; my read) | Focused: a ‹ and a › on either side of the dots. It says "Left and Right work here", which is the one thing about the hero a viewer can't guess, and it says it on arrival, with no comparison needed. Measured 12.8–17.9 : 1. | The dots sit 44 px further in **at all times**, so the › fits inside the 48 dp gutter. That is a permanent move of 22 dp, not a move on focus. Adds two glyphs, no words. One slide: nothing to page, so it needs the key hint. |
| **B — the dots wake up** | Focused: every dot goes to full ink and the group grows 1.25× from its right edge. The other dot goes from 1.9–2.8 : 1 to 6.4–9.4 : 1. Simple, and holds in every state with dots. | The change is real but small (16 → 20 px dots), and on arrival there is nothing to compare it with. One slide: needs the key hint. |
| **A — the pill counts down** (the brief's lean) | Focused: the pill becomes a track that fills over the interval, so it says "you are here" and "this changes soon" at once. Elsewhere it is today's solid pill. | (1) **For about a second after every advance, the current pill is almost all grey track**, so the accent that says which slide is showing goes missing (states 3 and 4, and frame 0 of the motion clip). (2) **It misleads inside the 1,500 ms grace**: it says "slide 2 has just begun", yet OK still opens slide 1. (3) **It needs two fallbacks**: B's wake when there is no countdown (state 6) and the key hint for one slide (state 5). That is three looks for one meaning. (4) Focused against unfocused is a 32 × 16 px stretch of grey in a 56 px pill. |
| **C — the words lift** | Unfocused: the text column at 55 %. It is the largest difference between states 1 and 2, the only option that holds every state with no fallback (one slide, still), and the picture never changes. | **On arrival it looks exactly like today.** Focused is full ink, which is what today already draws, so it shows focus only once the viewer has left. That alone does not fix the tester's report. The dimmed synopsis is at 55 % of `textSecondary` (see contrast). |
| **D — the hero recedes** (weak) | Unfocused: a 35 % veil over the whole hero. | Breaks no rule, but has C's arrival problem and darkens the picture as well. Not recommended. |
| **F — a line under the hero** (failed) | Focused: a 4 px accent line along the hero's bottom edge. | **Fails the owner's rule.** It is a frame-shaped edge and reads as "this picture is selected". Drawn so that the reasoning is visible. |

**The decision is open and belongs to the owner. The lean was A.** My read from the pictures is
E first, then B. C would pair well with either if leaving the hero should look different too (not
drawn as a pair). I rank A below both because of costs (1) and (2), which only the states-3 and 4
pictures show.

## The ladder, option by option

| State | Today | A | B | C | E |
|---|---|---|---|---|---|
| 01 arrival | nothing shows | track 43 % filled | dots awake | = today | arrows |
| 02 remote on the row | same as 01 | solid pill | today's dots | words at 55 % | no arrows |
| 03 0.5 s after auto-advance (grace) | — | **misleads**: fresh countdown on slide 2 while OK opens slide 1, and the pill is almost all grey | neutral: says focus, nothing about time | neutral | neutral |
| 04 Right just pressed | — | pill restarts, almost all grey | awake | = today | arrows (Right just used them) |
| 05 one slide | no dots | key hint `OK  More Info` | key hint | holds alone | key hint |
| 06 auto-advance 0 / reduced motion | — | no countdown, falls back to B | awake | holds | arrows (Left and Right still page) |
| 07 remote on the app bar | — | solid pill (Home tab inverted) | today's dots | words at 55 % | no arrows |

Under reduced motion, state 6 is the same picture as auto-advance 0: no drift, a cut between slides.
Ken Burns can't be seen in a still, so one frame stands for both.

**States 5 and 6 for the option that wins** are the open decision the brief names:
- **State 5, one slide.** With no dots, A, B and E have nothing to draw. The drawn answer is a key
  hint in the dots' place: a keycap reading `OK` and the shipped string *More Info*. It uses no new
  string, and it shows only while the remote is on the hero.
- **State 6, still.** B, C and E hold unchanged. A has no countdown and falls back to B.

## Seen only in the PNGs

1. **My own first render collided with `ravilo.css` twice**, and only the pictures showed it:
   - `.tile` and `.track` painted a focus ring on a tile that did not have focus and moved the row
     64 px. All round classes are now `x`-prefixed.
   - In `motion.html`, `#stage` (the TV's own stage id) threw the frame off the page. It is now
     `#hfstage`.
2. **A's track at the dots' own 0.35 ink measured 1.4–2.3 : 1 and disappeared.** A read as a short
   pill, not a countdown. It is now 0.6 (2.4–4.4 : 1).
3. **A's grey pill after every advance** (cost 1 above). It is visible at the start of every interval,
   in the stills and in the clip.
4. **On the Samsung the dots sit on the raw picture.** `screen.css` has only the left-to-right scrim,
   so on Big Buck Bunny they sit on bright grass with a flower under them.
   - **Every Samsung option frame therefore adds Android TV's `homeFloor` verbatim** under the words
     and the dots. It is static, the same in every state, so it is not a focus mark.
   - It is still a change to the Samsung hero's picture (the bottom of the card darkens). **Bárður,
     this is an addition beyond the brief: please carry it to the owner with the pick, or drop it.**
   - The today Samsung frame is drawn without it.
5. **The Samsung floor first painted over the words.** It now sits under the copy, inside each slide.
6. **Android TV, shipped geometry rather than this round:** with the Big Buck Bunny logo, the text
   column is about 430 px tall in a 605 px hero under a 120 px transparent bar, so the 4K badge's top
   lands right under the Ravilo wordmark (every atv frame). I drew it from the Kotlin numbers and did
   not change it. Worth checking on a set.
7. **Brief vs shipped:** the Samsung's inactive dots are `rgba(255,255,255,.72)` at opacity 0.35, not
   textSecondary. They are drawn as shipped.

## Contrast (from the PNGs, `contrast.py`)

Each mark's pixel is measured against the lightest and the darkest scrim pixel in two bands just above
and below the dot row: worst case / best case. The floor for a focus indicator and a meaningful mark is
3 : 1.

| Mark | Aurora atv | Graphite | Midnight | Noir | Samsung (with the floor) |
|---|---|---|---|---|---|
| Accent pill / A's fill | 3.34 / 4.91 | 3.32 / 5.29 | 6.97 / 10.41 | 7.65 / 10.92 | 3.37 / 4.98 |
| A's track (0.6) | 2.74 / 4.03 | 2.42 / 3.86 | 2.85 / 4.26 | 3.10 / 4.43 | 3.19 / 4.72 |
| Inactive dot, today (0.35) | **1.89 / 2.78** | 1.78 / 2.83 | 1.97 / 2.94 | 2.05 / 2.92 | 1.69 / 2.49 |
| B's awake dot | 6.38 / 9.38 | | | | 6.96 / 10.31 |
| E's arrows (ink) | 16.97 / 17.74 | | | | 12.83 / 17.89 |

- **Shipped gap:** today's inactive dot is under 3 : 1 everywhere (1.7–2.9). Only B lifts it, and
  only while focused. I did not fix it in the other options.
- **A's track** passes 3 : 1 only in its best case, apart from noir. It is a track, so it does not
  have to carry meaning alone, but it is the half of A that says "countdown".
- Graphite's accent `#4f8ef0` is the weakest pill (3.32 worst case).
- **C's dimmed synopsis:** `textSecondary` at 55 % over the scrim behind it measures 3.54 : 1 (9.18 at full ink), under 4.5. It
  is dimmed while the viewer reads the row, not the hero, and that is the trade C makes.

## Sizes

Read from the stylesheet, not measured from the DOM:
- The keycap label is 20 px (the TV floor for a caption), and *More Info* is 26 px.
- The arrows are 20 × 32 px with a 4 px stroke.
- The dots are 16 px, 20 px awake, as shipped.
- No new focus target. The hero stays one target, and the dots, arrows and hint are not focusable.

## Motion

Reduced-motion variants:
- **A:** the fill is linear over the interval, `scaleX` from the left. On focus loss it snaps to the
  solid pill. Reduced motion: *does not run* (falls back to B).
- **B:** a 300 ms transform with `--ease`. Reduced motion: *becomes a cut*.
- **C:** a 300 ms opacity change. Reduced motion: *becomes a cut*.
- **E:** a 250 ms opacity change. Reduced motion: *becomes a cut*.
- **The key hint:** opacity. Reduced motion: *becomes a cut*.

Tizen 5.0 (Chromium 63) needs nothing new: transform and opacity transitions only. A's restart uses
the same reset-and-reflow `ScreenHero.kt` already does for the drift.

The clip is `png/tv-hero-focus-mark-motion-a.webp`: 16 s at 12.5 fps, half size, with a clock readout
on top. `-motion-a-dots.webp` is the dots at 1:1.
- 0–7 s: focused, filling.
- 7 s: auto-advance (the pill jumps; the shipped 300 ms dot tween is not modelled).
- 9 s: Down to the row, and the pill turns solid.
- 14 s: unfocused advance, with no countdown.

## Names, reading order, words

- **Screen reader:** the dots, arrows and key hint are decorative and hidden from the tree. The hero's
  own node and its announcement are unchanged, and so is the reading order.
- **No new string.** The key hint uses `action.more_info`:
  - en *More Info*
  - da *Mere info*
  - fo *Meira kunning*
- `OK` on the keycap is the remote key's printed label, drawn as a glyph, the way `↵` is in
  `player.rail_hint`.

## Coverage

- **Drawn:** all seven states for A, B, C and E on Android TV. All seven for A on the Samsung. States
  1 and 2 for B, C and E on the Samsung, and for today on Android TV. State 1 for today on the
  Samsung. A's states 1 and 2 in midnight, noir and graphite. D's states 1 and 2, and F's state 1.
- **Skipped:**
  - Loading, empty, error and offline: the hero exists only with slides.
  - Longest string: none new; *Meira kunning* is the longest hint and fits.
  - The rows' own focus look is out of scope and drawn with the established ring.
- Nothing from outside the repository came in. No `STATUS.md`, `specs/`, `scripts/` or `CLAUDE.md`
  file is in the round.
- **Weight:** 53 stills at 1920 px plus two clips come to about 69 MB, roughly three times a usual
  round, because every frame carries a photographic backdrop.
