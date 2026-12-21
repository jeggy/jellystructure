# The film and episode player, three directions — round report

Surfaces: the TV at 1920 × 1080 (D-pad only), the phone held sideways at 915 × 412, the desktop and
web window at 1440 × 900. Product design round; it lands under `design/incoming/`. **This round asks
for a direction, not a finished player**: the picked direction's full state set is the next round.

- **79 PNGs** in `png/`, rendered with `scripts/render-design.sh` in Docker with no network — 42 TV,
  18 phone (at 2×), 18 desktop, and the focus sheet. **Every one was looked at magnified, one at a
  time**, before this was written.
- `frames.html` **links** `../../ravilo/ravilo.css`, `../../ravilo/ravilo-player.css` and
  `../../flags.css`. Nothing is copied: every token, skin, flag and track row in the pictures is the
  shipped one. `pd-round.css` adds only the canvas, the stand-in pictures and what the three
  directions add.
- Every word and number on a frame comes from `pd-data.js`. The two titles, the viewer, the tracks
  and the clock are the brief's stand-ins, unchanged; the pictures are gradients.
- `Player - Directions.html` is the page to read: it builds every screen from the same kit as the
  PNGs, so the page and the pictures cannot disagree.
- Nothing in the round's inputs was a file that never lands under `design/`. Nothing was dropped.

File names: `player-directions-<A|B|C>-<tv|phone|desktop>-<nn>-<state>.png`, and
`player-directions-focus-sheet.png`.

## The three directions, in one paragraph each

**A · Calm.** One group at the bottom: the logo with the episode line under it, the bar, one row
with ▶ in the middle. On the TV the row is ▶ · *Next* · *More*. *More* opens one two-level panel:
Audio & Subs, Speed, Episodes, Speakers, each row saying what is chosen now. Colour is the skin's
accent on the played part of the bar and nowhere else. Paused, a quiet card says what this is and
when it ends.

**B · Colour from the picture.** The same structure as A. The bar, the control in focus and the
selected rows take one colour that belongs to the title — cold blue `#5b8def` for the series, teal
`#2fb89a` for the film — and the bottom of the picture is washed with it. Paused, the chrome becomes
an editorial page: the logo large, the synopsis, the next episode, the time of day large top right.

**C · Tabs.** The chrome is only the bar and one row (`18:42 … ▶ … −33:28 · Ends at 21:48`). Under
it a strip of tabs — *Info · Episodes · Audio & Subs · Speed*, and *Speakers* on a TV — and one panel
that rises over the lower third when a tab is entered. No *More*, no second level.

## What every direction adds, and where it sits

| | A and B | C |
|---|---|---|
| **The logo** | Left end of the row above the bar; the episode line under it (beside it on the phone) | The same place; once the panel is open it is smaller and on one line with the episode |
| **The clock, 21:14** | Right end of the same row, directly above *Ends at* | Right end of the same row |
| ***Ends at 21:48*** | Under the bar, right end, after the time left | Right end of the transport row, after the time left |
| **Paused** | A: logo larger in the card; clock where it was. B: logo top left at its largest, clock large top right with *Ends at* as a pill under it; the bar keeps only the time left | Nothing moves; the *Info* tab repeats it |
| **Speed** | A row in *More* → its own list | Its own tab |
| **Chapter ticks** | On the bar, one frame each (`…-tv-10-chapters.png`) | The same |

- The logo and the clock sit at opposite ends of one row, so they cannot collide; a long episode
  title ellipsizes before it reaches the clock.
- The clock is text with a small clock glyph, `role="img"`, spoken as *Time 21:14*. It is never a
  focus stop.
- *Ends at* follows the thumb while scrubbing: at 31:05 the frames say *Ends at 21:36*.
- A title with no logo gets its name on a plate in the logo's place (`…-tv-11-no-logo.png`, one per
  direction).
- **Phone, C, panel open:** the panel takes the group's place, so logo, clock and *Ends at* move to
  one strip along the top edge.

## Focus — the doubled border

**What is doubled today.** Read from the TV app's code: only the app's buttons (`RaviloButton`) draw
two edges in focus — the filled or bordered face, a 6 px gap, then a 4 px ring. Chips, poster tiles,
the round back button and the player's ▶ each already draw one edge. So the complaint is about one
component, and the sheet shows it in the first two rows of the *Today* column.

**What each direction does instead — one treatment, on every control:**

| | Treatment | A resting edge… |
|---|---|---|
| **A** | **Inverted fill.** The face turns the skin's ink colour, the label turns dark, the control grows 5 %. No ring. A poster tile has no face to turn, so it takes one 4 px edge in the same ink colour and grows 7 %. | …is an inset hairline, and the fill covers it. |
| **B** | **Colour fill, lift and glow. No stroke at all.** The face fills with the title's colour (the skin's accent outside the player), rises 2 px and throws a soft glow of the same colour. | …is an inset hairline, and the fill covers it. |
| **C** | **One ring, flush on the edge**, in the skin's ring colour. | …is an inset hairline, and it *becomes* the ring — same place, thicker. |

A and C are the two treatments the app already has. **B's is a third, and its reason is the
direction itself:** B's promise is that the chrome carries the picture's colour, and a ring is the one
place a second colour (the skin's) would have to come back in. A filled face in the title's colour
keeps the player to one colour, and a glow is not a stroke, so nothing can double. If the owner picks
B's structure but not a third treatment, B works with A's inverted fill unchanged.

`player-directions-focus-sheet.png` — TV width, aurora then noir; rows primary button, ghost button,
chip selected, chip unselected, poster tile, round icon button, player transport; columns Today · A ·
B · C, each resting and in focus.

**One consequence on the TV:** ▶ rests as a dark translucent disc in every direction. A ring on an
already-filled accent disc cannot reach 3:1 against it, and a fill on a fill is no change at all.
On the phone and the desktop, where nothing takes focus, ▶ is filled.

## Contrast

**How each number was read.** Chrome over video has no fixed background, so every run of text was
measured against the **worst pixel under it**, twice: over the round's stand-in picture, and with the
picture replaced by **plain white video**. Focus was measured as the mark in focus (A and B: the
filled face; C: the ring) against the same control at rest, and against the page just outside the
control. `measure.mjs` does all of it from the rendered DOM; midnight is measured, not drawn.

### Text — lowest ratio on any TV frame (4.5:1 needed; 3:1 from 48 px)

| | aurora | midnight | noir | over white video (any skin) |
|---|---|---|---|---|
| **A** | 7.90 | 8.18 | 7.94 | 5.25 |
| **B** | 5.91 | 5.91 | 5.91 | 5.25 |
| **C** | 8.46 | 8.76 | 8.46 | 4.53 |

- A's lowest is the 20 px *Normal* caption on the selected speed. B's is the dark label on the row in
  focus, the same on every skin because the fill is the title's colour. C's is the lifted logo's
  light half over white video.
- **No run of text is under its minimum on any surface, on any skin, over either picture.**
- Phone, lowest: A 9.13, B 6.05, C 9.13 over the stand-in; A 6.50, B 6.04, C 4.88 over white.
- Desktop, lowest: A 9.14, B 6.05, C 9.14 over the stand-in; A 7.15, B 6.05, C 7.15 over white.
- **Label ink is picked per fill**, never assumed white: dark `#0a0c13` on the series blue, the film
  teal, noir's amber and aurora's own accent.

### Focus — the mark against the control at rest · against the page (3:1 needed, both)

On the sheet's own page:

| | A · inverted fill | B · colour fill | C · flush ring |
|---|---|---|---|
| **aurora** — primary | 8.61 · 17.81 | 3.79 · 4.96 | 3.83 · 6.31 |
| ghost (its resting face is the page) | 17.81 · 17.81 | 4.96 · 4.96 | 6.31 · 6.31 |
| chip, selected | 10.81 · 17.81 | 3.79 · 4.96 | 4.09 · 6.35 |
| chip, unselected | 15.02 · 17.81 | 4.45 · 4.96 | 6.31 · 6.31 |
| poster tile | — · 17.81 | — · 4.15 (the glow) | — · 6.25 |
| round icon, transport | 7.92 · 12.29 | 3.85 · 4.17 | 5.54 · 4.36 |
| **midnight** — lowest figure in any row | 8.22 | 3.85 (the two on-picture rows, which keep the title's blue; 6.37 elsewhere) | 7.28 |
| **noir** — lowest figure in any row | 7.85 | 3.85 (the same two rows; 6.91 elsewhere) | 8.54 |

In the player, over video — lowest across every TV frame:

| | A | B | C |
|---|---|---|---|
| **aurora**, stand-in picture | 8.22 · 17.02 | 3.70 · 4.89 | 3.32 · 5.79 |
| aurora, white video | 7.48 · 11.86 | 3.49 · 3.70 | 3.29 · 4.02 |
| **midnight**, stand-in | 8.53 · 17.67 | 3.70 · 4.89 | 6.54 · 11.31 |
| midnight, white video | 7.76 · 12.31 | 3.49 · 3.70 | 6.48 · 7.93 |
| **noir**, stand-in | 8.25 · 17.01 | 3.78 · 4.99 | 7.03 · 12.21 |
| noir, white video | 7.48 · 11.75 | 3.57 · 3.65 | 7.03 · 8.53 |

- **All three pass on every TV skin. They do not pass by the same margin:** A clears 3:1 by a wide
  gap everywhere; B and C on aurora clear it narrowly (C's lowest, 3.29, is the ring against an
  episode thumbnail).
- **A poster tile has no face**, so in every direction — today's included — the mark's contrast
  against the poster itself depends on the poster. The numbers above are against the page.
- **Shipped gap noticed, not this round's:** aurora's white label on its accent fill measures
  3.94:1. The sheet's *Today* column draws it as shipped.

## Reduced motion

The round has one transition: `transform`, `background-color`, `box-shadow` and `color` over 150 ms
on a control taking focus. Nothing animates layout.

| Motion | With reduced motion |
|---|---|
| Chrome shows and hides | A cut |
| A panel opens, a tab changes, *More* goes one level in | A cut |
| The slot (Skip Intro, Next up) arrives | A cut |
| Paused card (A) or page (B) arrives | A cut |
| Focus moves | The fill or ring changes at once; no growth, no lift |
| Next-up countdown ring | Steps once a second with the number; never sweeps |
| The scrub tile follows the thumb | Unchanged — it is position, not animation |

The frames for the oldest television browsers have no transition at all.

## Controls with no visible label

| Control | Where | Key | en | da | fo |
|---|---|---|---|---|---|
| ▶ / pause | everywhere | `action.play` / `player.pause` | Play / Pause | Afspil / Pause | Spæl / Steðga |
| The bar | everywhere | `player.seek_state` | {position} of {duration} | {position} af {duration} | {position} av {duration} |
| The clock | everywhere | `player.clock` **new** | Time {clock} | Klokken {clock} | Klokkan {clock} |
| ⋯ on the phone (it carries the word *More* on TV and desktop) | phone | `player.more` **new** | More | Mere | Meira |
| Back | phone, desktop | `player.back` | Back | Tilbage | Aftur |
| Cast | phone | `screens.title` | Play on a TV | Spil på et tv | Spæl á einum sjónvarpi |
| −10 | phone, desktop | `player.skip_back_10` | Back 10 seconds | Tilbage 10 sekunder | Aftur 10 sekund |
| +30 | phone, desktop | `player.skip_forward_30` | Forward 30 seconds | Frem 30 sekunder | Fram 30 sekund |
| Lock | phone (in *More*; in C's tab strip) | `pl.lock` | Lock | Lås | Læs |
| Picture in picture | phone (the same) | `player.pip` | Picture in picture | Billede i billede | Mynd í mynd |
| Full screen | desktop | `desk.fullscreen` | Enter full screen | Fuld skærm | Fullur skermur |
| Volume | desktop | `cast.volume` | Volume | Lydstyrke | Ljóðstyrki |

−10 and +30 carry their amount in writing under the arrow, as shipped.

## Smallest text and smallest target, measured from the DOM

| | Smallest text read to act | Smallest caption or badge | Smallest target |
|---|---|---|---|
| **TV** | 24 px | 20 px — column heads, track badges, the *Normal* caption, key hints, chapter name | C's tabs, 84.8 × 49.2 px; the bar is 1728 × 38; rows 504 × 68 (A, B) and 825.6 × 60 (C) |
| **Phone** | 13 px | 13 px | 48 × 48 dp — every icon button; the bar's touch band is 827 × 48; rows 277 × 48; C's tabs 49.7 × 48 |
| **Desktop** | 13 px | 13 px | C's tabs, 51.3 × 41; icon buttons 44 × 44; the bar 1360 × 28 |

- The ✓ inside a selected radio is a glyph, not text: 15 px on the TV, 11 px elsewhere.
- **TV gutter:** every panel and every control in focus, ring and glow included, is inside the 96 px
  gutter on every frame.

## What a panel costs

**Presses from ▶ to a subtitle row, on the TV:**

| | Presses | Which |
|---|---|---|
| Today | 3 | Right, Right, OK |
| A and B, an episode | **4** | Right (*Next*), Right (*More*), OK, OK on *Audio & Subs* |
| A and B, a film | 3 | Right (*More*), OK, OK |
| C | **4** | Down (the strip), Right, Right, Down |

The brief expected C to cost one more press than today, and it does. **It did not expect A and B to
cost one more for an episode, and they do**, because *Next* sits between ▶ and *More*. Putting
*More* next to ▶ makes it three again — open decision 4.

**How much picture a panel covers:**

| | TV | Desktop | Phone |
|---|---|---|---|
| A and B | 22 % of the screen, right half only | 17 % | 61 % — a sheet on the right, full height |
| C | 35 %, full width | 34 % | 71 % |

## The oldest television browsers

One frame per direction (`…-tv-13-tizen-floor.png`), audio and subtitles open — the busiest state.

- No TV frame uses `backdrop-filter`, blur, `mask`, CSS grid or flex `gap`: layout is flex and
  margins, depth is shadows and gradients. So the floor gives up exactly one thing: the panel's
  see-through plate becomes a flat, opaque one.
- All three directions survive it unchanged otherwise — B's wash over the picture is a plain
  gradient and stays.
- **CSS custom properties do not exist on that engine.** The canvas uses them; the client there would
  set B's colour inline per element. That is a build note, not a design change.
- The countdown ring is an SVG `stroke-dasharray`, which that engine draws.

## Chapter ticks — do they read at three metres?

Drawn on the film, bar in focus, thumb at 58:00, tile reading *Chapter 6*. Eight ticks, 4 px wide,
on a bar that is 14 px tall in focus and 8 px at rest.

My judgement, not a measurement on a set: **in focus, yes; at rest, no.** 4 px on a 55-inch screen is
about 2.5 mm, roughly three minutes of arc at three metres — visible as a gap in a 14 px bar, lost in
an 8 px one. The frames draw them only where they read. **Chapter data is not on the wire** in any
direction; the frame's chapter times are canvas values.

## What the frames assume that the wire does not carry

- **B: one colour per title.** A hex value for a film and for a *series* (every episode of the
  series uses it). The frames assume it arrives already fit to use: light enough that the filled
  face is 3:1 against the dark chrome. The client picks the label's ink from the fill and falls back
  to the skin's accent when there is none.
- **Chapters:** start times, and optionally names (*Chapter 6* is the numbered fallback).
- **Next up:** the card and B's paused page show the next episode's length, synopsis and a picture,
  as the brief gives them. I did not check that the next-up wire carries all three; one look at the
  backend found a next-episode shape with a title and a kicker only. A question for the spec.
- **The series' synopsis** on the paused frames is the shared design corpus's line, not the brief's.

## Strings

Everything else on the screens is a string the apps already ship, Danish and Faroese included; a
shipped string wins. These are the round's drafts — **a native reader should check the Faroese**.

| Key | en | da | fo | Note |
|---|---|---|---|---|
| `player.ends_at` | Ends at {time} | Slutter {time} | Endar kl. {time} | |
| `player.clock` | Time {clock} | Klokken {clock} | Klokkan {clock} | The clock's spoken name; on screen it is digits only |
| `player.more` | More | Mere | Meira | da/fo as the shipped `music.more` |
| `player.tab_info` | Info | Info | Kunning | C only |
| `player.speed_normal` | Normal | Normal | Vanlig | The caption under 1× |
| `player.speed_now` | Playing at {x} | Afspilles ved {x} | Spælir við {x} | |
| `player.badge_sdh` | SDH | SDH | SDH | The row's short badge; the long explanation is the shipped `player.variant_sdh` |
| `player.next_episode` | Next episode | Næste afsnit | Næsti partur | |
| `player.season_episode` | S{s} · E{e} | S{s} · E{e} | S{s} · P{e} | fo to check |
| `player.up_next_short` | Up next | Næste | Næsti | The shipped `player.up_next` is "UP NEXT" with no da/fo |
| `player.episode_n` | Episode {n} | Afsnit {n} | Partur {n} | An episode with no title of its own |
| `player.now_playing` | Playing now | Afspilles nu | Spælir nú | The mark on the current episode |
| `player.panel_hint` | More below | Mere nedenfor | Meira niðanfyri | |

## Where the drawing departs from the brief

Each is a thing to accept or send back, not a decision made.

1. **C's tabs are reached with Down, not Up.** The brief says Up. The strip is drawn *under* the
   transport row, so Down is the direction the eye already goes; Up from ▶ is the bar, as in A and B.
2. **Desktop, A and B: more than three other controls.** The row carries volume, −10, +30, *Next*
   (an episode), *More* and full screen. A pointer needs volume and full screen in reach; the "at
   most three" holds on the TV and the phone.
3. **The phone has no *Next* button, in any direction.** Its row is −10 · ▶ · +30 · *More*. The next
   episode is reached through *Episodes* or the Next-up slot — open decision 5.
4. **The phone's Lock and Picture in picture moved into *More*** (A, B) or onto the tab strip (C).
   **Full screen and rotate are not drawn** on the phone: the frame is already sideways and full.
5. **B on noir loses the skin inside the player.** The title's blue replaces noir's amber on every
   control (`…-B-tv-12-noir.png`). Outside the player B falls back to the skin, as the sheet shows.
6. **C on the desktop has no *Next* button**; the next episode is in the *Episodes* tab.

## States drawn, and states skipped

**Drawn, per direction.** TV: 01 playing · 02 paused · 03 scrubbing · 04 audio and subtitles · 05 next
up · 05b skip intro · 06 focus on the bar · 07 focus on the control that opens audio and subtitles ·
08 *More* (A, B) or the *Episodes* tab (C) · 09 speed · 10 chapter ticks (the film) · 11 no logo ·
12 noir · 13 oldest television browsers. Phone: 01 · 02 · 03 · 04 · 05 · 05b, the series. Desktop:
01, 03, 04 on the film; 02, 05, 05b on the series.

**Not drawn:**

| | Why |
|---|---|
| The *Speakers* list | It is the speaker round's panel body, unchanged; only its row (A, B) and its tab (C) are drawn |
| *Episodes* in A and B | The same list as C's tab inside *More*; drawn once, in C |
| Midnight | Measured on every frame, not drawn — the brief asks for aurora and one noir |
| Lock engaged, picture in picture, buffering, an error, "still watching" | Round 2, for the picked direction |
| Phone upright, music, audiobooks, the cast receiver, radio | Outside this round by the brief |

C's episodes 3 to 6 have no picture and read *Episode n*: the brief names only two episodes and the
round invents no titles.

## Still open — the owner's

| # | Question | Lean |
|---|---|---|
| 0 | **A, B or C** | Bárður leans A. This round does not pick. |
| 1 | A visible Back on the TV? | Lean **no** — drawn without; the remote has the key |
| 2 | −10 / +30 buttons on the TV? | Lean **no** — drawn without; Left and Right on the bar do it. Kept on phone and desktop |
| 3 | Skip Intro and Next up in one slot? | Lean **yes** — drawn that way in every direction, bottom right, chrome down while it is up |
| 4 | **New:** *More* costs an episode one press (A, B) | Putting *More* next to ▶ makes subtitles three presses again and moves *Next* to the far end |
| 5 | **New:** the phone has no *Next* button | Say if it should have its own |

## What only the pictures and the measurement showed

Each was wrong in a render, found by looking or by `measure.mjs`, and fixed before this report.

- **B's resting controls were under 3:1 below their own focused face** — a tint of the title's colour
  resting, the full colour in focus. They now rest on a dark plate with a light tint.
- **The next-up countdown as a sweep across the button's face** muddied the label on every fill. It
  is now a small ring round the ▶ glyph inside the button.
- **Skip Intro was unreadable over white video** at rest. Its resting face is now a dark plate, and
  the slot sits on a stronger scrim.
- **C's ring stood 1 px outside the gutter** on the slot. The slot moved in by twice the ring.
- **B's paused page failed over white video** in three places — the large clock, the *Ends at* pill
  and the synopsis. The page now carries its own ground top right and a dark pill.
- **The logo's small upper line and the phone's episode line** were under 4.5:1 over white video.
  The bottom scrim is heavier (64 %; 80 % on the phone).
- **The phone's bar was 26 dp tall to the finger.** It now has a 48 dp touch band; the drawn bar did
  not change.
- **The noir chip in the sheet's *Today* column did not fill in focus** — the canvas's resting rule
  out-ranked its focused one. Fixed in the canvas.
- **A horizon line** showed across the stand-in picture where its layers met. Fixed in the canvas.
- **A warning for whoever reads the pictures small:** on a downscaled view B's dark label on blue
  looks white. It is `#0a0c13`; read colour from the full-size PNG.

## Files

| File | What it is |
|---|---|
| `Player - Directions.html` | The page to read: what is fixed, the directions, how they compare, every state, what is open, the strings |
| `frames.html` | Every frame, built by the kit. `?sf=tv`, `?sf=ph`, `?sf=dk` for one surface; `?sheet=1` for the focus sheet |
| `pd-data.js` | Every word and number: the two titles, the tracks, the speeds, the strings in three languages |
| `pd-kit.js` | Builds each frame and the focus sheet from the data |
| `pd-round.css` | The canvas, the stand-in pictures, and what the three directions add to the shipped CSS |
| `measure.mjs` | Text contrast over the worst pixel, focus contrast, text sizes, targets, the gutter, panel coverage |
| `png/` | The 79 pictures |

To render again, from the repository root, with `R=design/incoming/2026-12-21-player-directions`:

```
scripts/render-design.sh --html $R/frames.html --query '?sf=tv' --viewport 1920x1080 --all .pd-frame --prefix player-directions-
scripts/render-design.sh --html $R/frames.html --query '?sf=ph' --viewport 1000x600 --scale 2 --all .pd-frame --prefix player-directions-
scripts/render-design.sh --html $R/frames.html --query '?sf=dk' --viewport 1440x900 --all .pd-frame --prefix player-directions-
scripts/render-design.sh --html $R/frames.html --query '?sheet=1' --viewport 1920x1080 --all .fs-wrap --prefix player-directions-
```

`measure.mjs` runs in the same Playwright image the renderer uses, with `tv`, `ph`, `dk` or `sheet`
as its argument; its header says how.
