# The film and episode player — Calm, second pass: round report

Surfaces: the TV at 1920 × 1080 (D-pad only), the phone held sideways at 915 × 412, the desktop and
web window at 1440 × 900. Product design round; it lands under `design/incoming/`. The first round
(`../2026-12-21-player-directions/`) drew three directions. The owner picked **A · Calm** and wrote
notes on it; this round is A with every note drawn in. It links nothing from the first round's
directory — its own data, kit and stylesheet stand beside it.

- **41 stills** in `png/`, rendered with `scripts/render-design.sh` in Docker with no network — 27
  TV, 7 phone (at 2×), 4 desktop, and 3 of the new Settings row. **Every one was looked at**, one at
  a time, before this was written.
- **5 motion clips**, because the owner's notes are about how things move and a still cannot answer
  that. Each is in `png/` as a strip of its key moments (`player-calm-motion-<clip>-steps.png`) and
  goes on the task as a moving picture. The clips themselves are not committed: `motion.html` plays
  them and `motion.mjs` photographs them again, frame for frame.
- `frames.html` and `motion.html` **link** `../../ravilo/ravilo.css`,
  `../../ravilo/ravilo-player.css` and `../../flags.css`. Nothing is copied.
- Every word, time and duration comes from `pd-data.js` — the frames, the clips, the directions page
  and the measurement all read it. The two titles, the tracks and the clock are the brief's
  stand-ins, unchanged; the pictures are gradients.
- `Player - Calm, second pass.html` is the page to read: the owner's notes in his order, each with
  the frames that answer it, built from the same kit as the PNGs.
- Nothing in the round's inputs was a file that never lands under `design/`. Nothing was dropped.

File names: `player-calm-<tv|phone|desktop>-<nn>-<state>.png`, `player-calm-motion-<clip>-steps.png`.

## What the owner said, and what the round does with it

| The note | What is drawn | Frames |
|---|---|---|
| A, but the time of day somewhere else — top right? Too many times in one place. | The bottom holds two times: `18:42` left of the bar, `−33:28 · Ends at 21:48` right of it. The clock stands alone, top right, on its own patch of shade, and comes and goes with the controls. On the phone and desktop it is in the top strip. | tv-01, phone-01, desktop-01 |
| Audio & Subs must not be behind *More*. | The TV has no *More*. The row is ▶ · *Audio & Subs* · *Episodes* · *Next*, by name. From ▶ it is Right, OK. The phone has *Audio & Subs* by name on the row and keeps ⋯ only for Episodes, Lock and Picture in picture. | tv-01, tv-23, phone-01, phone-05 |
| Audio and Subtitles side by side: is the navigation right? | Four rules, below, and a clip that walks them. The tabbed panel is drawn as the fallback in the same paint. | tv-06 … tv-12, clip `tracks` |
| Paused: A, and after a short while it becomes B. A way to see the picture when you paused to read something. | Paused is A with the synopsis. After 5 s untouched it travels into the page. Back hides everything, the dim with it, and the paused row says so: *Back · Hide controls*. | tv-03, tv-04, tv-05, clips `pause`, `settle`, `clear` |
| Where does 12 s come from? Keep the logic as it is. | Nothing about *when* or *how long* is changed. "12" was a stand-in number on the first round's drawing. The frames now use the shipped rule: the viewer's own 4, 6 or 8 seconds (6 unless changed), drawn mid-count at 4. | tv-13, tv-14, tv-29 |
| The slot: B and C. Is B a whole new theme? | C — a dark plate with one ring — is the slot on every skin. B is the same slot in the title's colour, and B as a theme is drawn on three frames. It needs one thing from the server, below. | tv-13 … tv-19 |
| Speed is hardly ever used. | Gone from the player. No frame draws it; nothing replaces it. | — |
| Small animations matter; not bouncy, not too much. | Nineteen motions, two curves, no spring. Table below, five clips. | clips |
| A user setting for a while; off by default. | One row in Settings › Playback, *New video player*, marked *Experimental*, off until turned on. | tv-27, tv-28, phone-08 |

**Two readings I made that the owner should confirm, not find out later.** "B and C" for the slot I
read as: C is how the slot looks in the new player, and B is what the slot looks like *if* the
title-colour theme is built. And "a full new theme" I read as a question, and answered it: yes, it
can be one, and it costs a colour per title from the server. Neither is a decision of mine; the
frames draw both so either answer is already on the table.

## Audio & Subs: the four rules

1. **One list is lit, the other is quiet.** The list the focus is in has its heading in full ink
   over a line, and its rows in full ink. The other list is dimmed — still readable (lowest 5.92:1 on any
   skin, over white video), visibly not where a press goes.
2. **It opens in Subtitles, on the subtitle that is on.**
3. **Left and Right change list and land on that list's chosen row**, not on the row at the same
   height. Up and Down stay inside a list and stop at its ends; they do not wrap and do not leave the
   panel.
4. **OK chooses, shows it, and closes.** The tick moves to the chosen row, the panel holds for
   240 ms so the tick is seen, then closes by itself with focus back on *Audio & Subs*. Back closes
   without choosing.

Turning the subtitles off from a playing picture: Right, OK, Up, OK.

A film with more than one version has *Picture* as the last row of the right-hand list; it opens in
place and Back returns to the list (tv-09, tv-10). *Sound plays on · This TV* is the last row of the
Audio list and opens the speaker round's list, which this round does not redraw.

**What it costs.** Two lists: 860 × 385 px, 16 % of the screen, and the picture stays visible
left of it and above it. Tabs: 550 × 413 px, 11 %. Phone: 560 × 392 dp, 58 % — it is a sheet, as
today. Desktop: 600 × 348, 16 %.

## Paused: what happens, and the way out

- **0 s.** The controls come up as always; the dim deepens; the synopsis fades in under the title.
- **5 s with nothing pressed.** The logo travels to the top left and grows by half, the episode line
  and synopsis with it; the clock grows where it stands; a dark wash comes in behind the words; the
  next episode fades in last. The picture does not move, scale or blur. The bar and the row stay
  where they were, so nothing the viewer might reach for has moved.
- **Any key** while the page is up acts as it would have before the page: arrows move focus, OK
  plays. Playing takes the same journey back in half the time.
- **Back** hides everything at once, the dim and the wash with it. The frame is as bright as it was
  playing. It stays that way: the 5 s clock does not start again while the controls are hidden. OK
  plays; an arrow brings the controls back, and with them the 5 s clock.
- The hint *Back · Hide controls* sits at the left end of the row only while paused. It is not a
  control and takes no focus.
- **Phone:** a tap on the picture, the gesture it is today. **Desktop:** Esc, which is Back there
  already. Neither draws a hint.

Back hiding the controls, and OK playing with the controls hidden, are what the player does today.
What is new is only that the paused dim leaves with the controls, and that the row says so.

## Skip Intro and Next up: what is kept

Kept exactly, from the shipped player:

- **Skip Intro** shows inside the intro, for the first seconds by itself and after that whenever the
  controls are up; never over a panel or Next up. Where the viewer's setting is *skip by itself*, the
  pill carries the countdown ring and the intro is skipped when it runs out (tv-29). Where it is
  *ask*, there is no ring (tv-13). Where it is *off*, there is no pill.
- **Next up** shows at the credits, or one second before the end where the credits are not known.
  The count is the viewer's 4, 6 or 8 seconds. Its two buttons are *Play in {secs}s* and *Watch
  credits*; which one has focus first follows the shipped rule (how the viewer got to the credits).

Changed, and only this: both sit in the same corner, bottom right, with the same inset; the ring on
*Play in 4s* runs down smoothly instead of jumping once a second; Next up rises 24 px as it fades in
instead of sliding up its whole height.

Not drawn: Skip Intro while the controls are up. It would sit above the row's right end; the spec
should say so or send it back.

## Motion

Two curves. Arrivals and leavings ease out, `cubic-bezier(.22,.61,.36,1)`. Journeys across the
screen ease both ways, `cubic-bezier(.45,0,.2,1)`. No spring, no overshoot, nothing loops. Only
`transform` and `opacity` animate, with two paint exceptions the first round already flagged: the
face colour of a control taking focus, and the countdown ring's `stroke-dashoffset`.

| Motion | Is | Takes | Today | With reduced motion |
|---|---|---|---|---|
| Controls appear | Fade in, rising 12 px; the bar first, the row 40 ms later, the logo 80 ms later | 300 ms | Fade, 300 ms | becomes a cut |
| Controls leave | Fade out together; nothing travels | 200 ms | Fade, 200 ms | becomes a cut |
| Pause and play swap on the button | The old glyph fades as the new one grows from 80 % | 120 ms | A cut, with a flash in the middle of the picture | becomes a cut |
| Paused: the dim, the synopsis | The dim deepens; logo and episode line rise to make room; the synopsis fades in 80 ms later | 240 ms | The dim changes as a cut; no synopsis | becomes a cut |
| Paused for 5 s: the page | Logo to the top left, growing by half; the clock grows in place; the wash comes in | 700 ms | Nothing happens | becomes a cut |
| The page: next episode | Fades in, rising 12 px, once the logo has nearly arrived | 320 ms, after 420 ms | — | becomes a cut |
| Play from the page | The same journey back, in half the time | 360 ms | — | becomes a cut |
| Back while paused | Everything fades out together, dim and wash with it | 200 ms | Fade, 200 ms; the dim stays | becomes a cut |
| Focus moves | The face that loses focus fades to rest as the one that takes it fills and grows 5 % | 150 ms | Spring | jumps to its end value |
| A panel opens | Fades in, rising 12 px from the button that opened it | 200 ms | Fade, 200 ms | becomes a cut |
| A panel closes | Fades out; nothing travels | 160 ms | Fade, 200 ms | becomes a cut |
| Left or Right between the lists | The list that is left goes quiet as the other lights; the line under the heading goes with the focus | 150 ms | The tab changes as a cut | jumps to its end value |
| A track is chosen | The old tick fades, the new one grows from 60 %; 240 ms hold; the panel closes | 160 ms | The panel closes at once | jumps to its end value; the hold stays |
| Skip Intro arrives | Fades in, rising 12 px | 240 ms | Fade, 200 ms | becomes a cut |
| Skip Intro leaves | Fades out | 200 ms | Fade, 200 ms | becomes a cut |
| Next up arrives | Fades in, rising 24 px | 340 ms | Slides up its whole height with a spring, fading over 340 ms | becomes a cut |
| Next up leaves | Fades out; nothing travels | 200 ms | Slides back down, 340 ms | becomes a cut |
| The countdown ring | Runs down smoothly; the number changes once a second | 1000 ms per second, linear | The ring jumps once a second | jumps to its end value: it steps once a second, as today |
| The bar takes focus | The bar thickens and the knob grows; the preview fades in over 120 ms | 150 ms | Spring | jumps to its end value |

Every motion has a variant, none *does not run*. The reduced variant of `settle` was photographed
too and is a cut at 5 s, as the table says.

The clips: `pause` (7.6 s — playing, OK, the controls and synopsis arrive, OK, they leave),
`settle` (9.4 s — paused, the page arrives at 5 s, OK plays from the page), `clear` (5.2 s — paused,
Back, the clean picture, OK), `tracks` (7.4 s — Right, OK, Left, Down, OK, the tick, the close),
`slot` (11.6 s — Skip Intro arrives and leaves; Next up arrives and counts).

**How the clips were made, since it is not a screen recording.** `motion.html` pauses every CSS
transition the moment it starts; `motion.mjs` sets each one's clock itself, 25 times per second of
clip time, and photographs the page. A clip is therefore exact to the millisecond on any machine,
and the same twice. The durations it plays are the table's, from `pd-data.js`.

## Contrast

Measured by `measure.mjs` from the laid-out frames: each run of text against the worst pixel under
it, once over the stand-in picture and once with the picture replaced by plain white video — the
hardest thing a film can put behind the chrome. 4.5:1 is needed; 3:1 for a focus mark.

### Text — lowest ratio on any frame

| | aurora | midnight | noir |
|---|---|---|---|
| TV, over the stand-in picture | 5.67:1 | 5.85:1 | 5.63:1 |
| TV, over plain white video | 5.17:1 | 5.17:1 | 5.17:1 |
| TV, the clock top right (28 px) — stand-in · white | 16.80 · 5.59 | 17.60 · 5.86 | 16.80 · 5.59 |
| TV, `−33:28 · Ends at` — stand-in · white | 9.36 · 6.06 | 10.19 · 6.59 | 10.56 · 6.83 |
| TV, *Back · Hide controls* — stand-in · white | 9.54 · 8.78 | 10.38 · 9.55 | 10.76 · 9.90 |
| TV, a quiet list's rows (70 % ink) — stand-in · white | 6.05 · 5.97 | 6.25 · 6.16 | 6.00 · 5.92 |
| TV, the dark label on the title's blue (theme frames) | 5.91 | 5.91 | 5.91 |
| Phone — stand-in · white | 7.34 · 6.19 | not drawn | not drawn |
| Phone, the clock (14 px) — stand-in · white | 17.17 · 7.83 | | |
| Desktop — stand-in · white | 7.41 · 4.79 | not drawn | not drawn |
| Desktop, the clock (17 px) — stand-in · white | 17.46 · 4.79 | | |

Midnight and noir were put on every TV frame for the measurement and are drawn only where the round
draws them (noir: tv-20, tv-21). The lowest over the stand-in picture is the small heading *Sound
plays on* in the theme frame tv-19, on every skin. The 5.17:1 is the small first line of the film's
stand-in logo over white video; it stands in for artwork and is not a string.

**One figure under 4.5:1, and it is not this round's.** The *On* pill in Settings is 3.94:1 — white
`#ffffff` on the accent `#7b6ef0`. That is the shipped toggle row, drawn as it ships on the two rows
above the new one, and the new row uses the same pill. It is flagged for whoever owns Settings, not
repainted here: one row with a different pill would be worse than three alike.

### Focus — the mark against the control at rest · against the page

| | aurora | midnight | noir |
|---|---|---|---|
| Calm (the filled face), stand-in | 13.28 · 18.46 | 13.78 · 19.15 | 13.16 · 18.28 |
| Calm, white video | 9.08 · 12.96 | 9.51 · 13.58 | 9.08 · 12.96 |
| The slot's ring, stand-in | 3.62 · 6.14 | 7.14 · 12.10 | 7.79 · 13.11 |
| The slot's ring, white video | 3.29 · 4.20 | 6.48 · 8.29 | 7.07 · 8.91 |
| Title colour `#5b8def`, stand-in | 3.70 · 5.24 | the same | the same |
| Title colour, white video | 3.49 · 3.65 | the same | the same |

All pass 3:1. The two thin ones are worth a look on a set before they are built: aurora's ring on
the slot (3.29:1 against the plate over white video) and the stand-in blue as a filled face
(3.49:1). The second is why a title's colour has to arrive already fit to use.

## Controls with no visible label

| Control | Where | Key | en | da | fo |
|---|---|---|---|---|---|
| ▶ / pause | everywhere | `action.play` / `player.pause` | Play / Pause | Afspil / Pause | Spæl / Steðga |
| The bar | everywhere | `player.seek_state` | {position} of {duration} | {position} af {duration} | {position} av {duration} |
| The clock | everywhere | `player.clock` (round one) | Time {clock} | Klokken {clock} | Klokkan {clock} |
| ⋯ | phone | `player.more` (round one) | More | Mere | Meira |
| Back | phone, desktop | `player.back` | Back | Tilbage | Aftur |
| Cast | phone | `screens.title` | Play on a TV | Spil på et tv | Spæl á einum sjónvarpi |
| −10 | phone, desktop | `player.skip_back_10` | Back 10 seconds | Tilbage 10 sekunder | Aftur 10 sekund |
| +30 | phone, desktop | `player.skip_forward_30` | Forward 30 seconds | Frem 30 sekunder | Fram 30 sekund |
| Full screen | desktop | `desk.fullscreen` | Enter full screen | Fuld skærm | Fullur skermur |
| Volume | desktop | `cast.volume` | Volume | Lydstyrke | Ljóðstyrki |

On the TV the only control without a word is ▶ / pause. The countdown ring on *Play in 4s* and on a
self-skipping *Skip Intro* is decoration beside a label and is hidden from a screen reader; the
label carries the seconds. The small clock glyph beside the time is decoration too.

## Smallest text and smallest target, measured from the DOM

| | Smallest text | Smallest thing read to act | Smallest target |
|---|---|---|---|
| TV | 20 px — the *Surround 5.1* / *SDH* badges, *Up next*, *52 min* | 24 px | list row 394 × 68; row button 252 × 64; Next-up button 222 × 67; the bar 1728 × 38; a tab (fallback panel) 107 × 56 |
| Phone | 12 dp — the Settings pill and badge, as shipped; 13 dp in the player | 13 dp | 48 × 48 everywhere; rows 262 × 48 |
| Desktop | 13 px — badges, the −10 / +30 amounts | 15 px | 44 × 44; the volume slider 124 × 22; the bar 1360 × 28 |

The tick glyph is 15 px on the TV (11 on the others); it is a mark, not text. Every TV panel, the
group, the clock, the slot and every focused control with its ring is inside the 96 px gutter.

The key caps in the TV hints (*Back*, ◀ ▶) were 20 px on the first render and are 24 px now: *Back*
is read to act.

## The oldest television browsers

One frame, tv-24: Audio & Subs open, the busiest state. As in the first round, no TV frame uses
`backdrop-filter`, blur, `mask`, grid or flex `gap`; the floor gives up the panel's see-through
plate for a flat one and nothing else. Every motion in the table is a `transform` or an `opacity`
and has a cut as its reduced variant, so a set that cannot afford them shows cuts and loses no state.
CSS custom properties do not exist on that engine — a build note, as before.

## What the frames assume that the wire does not carry

- **The title-colour theme: one colour per title.** A hex value for a film and for a series,
  arriving fit to use — light enough that a filled face is 3:1 against the dark chrome. Additive;
  without it the theme falls back to the skin's accent. Only needed if the theme is built.
- **The paused frames:** the episode's synopsis, and on the page the next episode's picture, title
  and length. I did not check that the player has all of these to hand when it pauses. A question for
  the spec; if the next episode is not there the page is drawn complete without it (desktop-03 on a
  film would be exactly that — the film frames have no next episode).
- **The setting.** The row is drawn; where the choice is kept — on this device, or on the viewer's
  profile across devices — is not a drawing question and is not answered here.

## Strings

New in this round — drafted in all three; a native speaker checks da and fo:

| Key | en | da | fo |
|---|---|---|---|
| `player.hide_controls` | Hide controls | Skjul knapper | Fjal knøttar |
| `settings.new_player` | New video player | Ny videoafspiller | Nýggjur filmsspælari |
| `settings.new_player_sub` | A new look for films and episodes. It is still being tried out: switch back here at any time. | Et nyt udseende til film og afsnit. Det er stadig på prøve: du kan altid skifte tilbage her. | Ein nýggj útsjónd til filmar og partar. Hon er enn á royndarstigi: tú kanst altíð skifta aftur her. |

The badge on the new row reads *Experimental* / *Eksperimentel* / *Royndarútgáva* — the shipped
words of `samsungtv.experimental`. The row wants its own key with the same words, so the Samsung
row can change later without taking this one with it.

Drafted in the first round and used unchanged: `player.ends_at`, `player.more` (now the phone only),
`player.badge_sdh`, `player.next_episode`, `player.season_episode`, `player.up_next_short`,
`player.clock`. The first round's `player.speed` and its values are no longer used by anything.

Everything else on the frames is a shipped key with its shipped da and fo; `pd-data.js` lists each.

## Where the drawing departs from today's player, beyond the notes

Each is a thing to accept or send back, not a decision made.

1. **The TV row has no −10 s and +30 s buttons.** Left and Right on the bar do it, and the bar says
   so while it has focus (tv-22). This was the first round's lean and is what makes *Audio & Subs*
   one press from ▶. The phone and desktop keep both buttons.
2. **The TV row has no *Speakers* button.** It is the last row of the Audio list: *Sound plays on ·
   This TV*. One press further than today for a thing set rarely.
3. **Up from ▶ is the bar; the panel opens above the button that opened it.** As in the first round.
4. **The phone has no *Next* button**; the next episode is under ⋯ › Episodes or in the Next-up
   corner. Unchanged from the first round, still open.
5. **OK on a track closes the panel after 240 ms** instead of at once.
6. **The paused dim leaves with the controls** when Back hides them.

## States drawn, and states skipped

**Drawn.** TV: 01 playing · 02 playing, the film · 03 paused · 04 the page · 05 the clean picture ·
06–08 Audio & Subs, the walk · 09–10 Picture · 11–12 the tabbed fallback · 13 Skip Intro · 14 Next up
· 15–16 the slot in the title colour · 17–19 the title-colour theme · 20–21 noir · 22 the bar in
focus · 23 focus on *Audio & Subs* · 24 oldest television browsers · 25–26 focus as a ring, for
comparison · 27–28 the setting · 29 Skip Intro that skips by itself. Phone: 01 playing · 02 paused ·
03 the page · 04 Audio & Subs · 05 More · 06 Skip Intro · 07 Next up · 08 the setting. Desktop:
01 playing (the film) · 02 paused · 03 the page · 04 Audio & Subs (the film).

**Not drawn:**

| | Why |
|---|---|
| Lock engaged, picture in picture, buffering, an error, "still watching" | The next round's state set, once these notes are settled |
| The *Episodes* list, the speaker list | Unchanged bodies; only their way in is drawn |
| Skip Intro while the controls are up | Said above; one line in the spec or one more frame |
| Midnight | Measured on every TV frame, not drawn |
| The title-colour theme on the phone and desktop | Three TV frames answer "can it be a theme"; the rest waits for a yes |
| Phone upright, music, audiobooks, the cast receiver, radio | Outside the round by the brief |

## What only the pictures and the measurement showed

- The phone's clock was 3.50:1 over white video on the first render: the top strip's shade faded
  out before it reached the digits. The strip is deeper on the phone now, 7.83:1.
- Both lists lit at once is what made the first round's panel uneasy. The quiet list is 70 % ink:
  dim enough to read as "not here", and still 5.92:1 at its worst.
- The first measurement named the wrong thing as "the quiet rows" — it had found the chosen row of
  the theme frame. `measure.mjs` now reports the two apart, and the player's own lowest apart from
  the shipped Settings pill.
- A caption in a clip has about 55 characters before it is cut off; two were rewritten.
- Skip Intro has a mode that skips by itself and shows a ring. The first round did not draw it and
  neither did this one until the shipped code was read; tv-29 is that frame.

## Files

| File | What it is |
|---|---|
| `Player - Calm, second pass.html` | The page to read: the notes in the owner's order, the frames that answer each, the motion table, the strings |
| `frames.html` | Every frame, built by the kit. `?sf=tv`, `?sf=ph`, `?sf=dk` for one surface; `?set=tv`, `?set=ph` for the Settings row |
| `motion.html` | The five clips, live: `?clip=pause`, `settle`, `clear`, `tracks`, `slot`; add `&reduced=1` for the reduced variant |
| `motion.mjs` | Photographs a clip frame by frame; its header says how, and how the frames become a moving picture |
| `pd-data.js` | Every word and number: the titles, the tracks, the shipped timings, the motion table, the strings in three languages |
| `pd-kit.js` | Builds each frame from the data |
| `pd-round.css` | The canvas, the stand-in pictures, the player's new parts and every transition |
| `measure.mjs` | Text contrast over the worst pixel, focus contrast, text sizes, targets, the gutter, panel area |
| `png/` | The 41 stills and the 5 strips |

To render again, from the repository root, with `R=design/incoming/2026-12-21-player-calm-second-pass`:

```
scripts/render-design.sh --html $R/frames.html --query '?sf=tv' --viewport 1920x1080 --all .pd-shot --prefix player-calm-
scripts/render-design.sh --html $R/frames.html --query '?sf=ph' --viewport 1000x600 --scale 2 --all .pd-shot --prefix player-calm-
scripts/render-design.sh --html $R/frames.html --query '?sf=dk' --viewport 1440x900 --all .pd-shot --prefix player-calm-
scripts/render-design.sh --html $R/frames.html --query '?set=tv' --viewport 1920x1080 --all .pd-shot --prefix player-calm-
scripts/render-design.sh --html $R/frames.html --query '?set=ph' --viewport 1000x600 --scale 2 --all .pd-shot --prefix player-calm-
```

`measure.mjs` and `motion.mjs` run in the same Playwright image the renderer uses; each header says
how.
