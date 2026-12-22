# The film and episode player — Calm, second pass: round report

Surfaces: the TV at 1920 × 1080 (D-pad only), the phone held sideways at 915 × 412, the desktop and
web window at 1440 × 900. Product design round; it lands under `design/incoming/`. The first round
(`../2026-12-21-player-directions/`) drew three directions. The owner picked **A · Calm** and wrote
notes on it; the product lead then wrote down what the notes do not carry — two decisions taken
after them and ten points to check the pass against. This round is A with every note drawn in, and
checked against those ten points. It links nothing from the first round's directory: its own data,
kit and stylesheet stand beside it.

- **49 stills** in `png/`, rendered with `scripts/render-design.sh` in Docker with no network — 35
  TV, 7 phone (at 2×), 4 desktop, and 3 of the new Settings row. **Every one was looked at**, one at
  a time, before this was written.
- **5 motion clips, and a sixth of one of them with reduced motion on**, because the notes are about
  how things move and a still cannot answer that. Each of the five is in `png/` as a strip of its key
  moments (`player-calm-motion-<clip>-steps.png`) and goes on the task as a moving picture. The clips
  themselves are not committed: `motion.html` plays them and `motion.mjs` photographs them again,
  frame for frame.
- `frames.html` and `motion.html` **link** `../../ravilo/ravilo.css`,
  `../../ravilo/ravilo-player.css` and `../../flags.css`. Nothing is copied.
- Every word, time and duration comes from `pd-data.js` — the frames, the clips, the directions page,
  its press table and the measurement all read it. The two titles, the tracks and the clock are the
  brief's stand-ins, unchanged; the pictures are gradients. Rows that exist only so a state can be
  drawn (seventeen more subtitle languages, a film with two versions) are marked CANVAS there.
- `Player - Calm, second pass.html` is the page to read: the owner's notes in his order, each with
  the frames that answer it, built from the same kit as the PNGs.
- Nothing in the round's inputs was a file that never lands under `design/`. Nothing was dropped.

File names: `player-calm-<tv|phone|desktop>-<nn>-<state>.png`, `player-calm-motion-<clip>-steps.png`.

## Decided after the notes

Two decisions were taken in the Decisions tab after the owner wrote his notes. This seat cannot read
that tab; both are drawn as the product lead reported them.

- **Focus is a white face with a dark label and no ring, on every screen.** Every control in this
  pass uses it, the Next-up button and Skip Intro included. The first round's "focus as a ring"
  comparison frames are gone.
- **On the phone, Next moves into More.** phone-05.

## What the owner said, and what the round does with it

| The note | What is drawn | Frames |
|---|---|---|
| A, but the time of day somewhere else — top right? Too many times in one place. | The bottom holds two times: `18:42` left of the bar, `−33:28 · Ends at 21:48` right of it. The clock stands alone, top right, over its own patch of shade, and comes and goes with the controls. On the phone and the desktop it is in the top strip. | tv-01, tv-02, phone-01, desktop-01 |
| Audio & Subs must not be behind *More*. | The TV has no *More*. The row is ▶ · *Audio & Subs* · *Episodes* · *Next*, by name. From ▶ it is Right, OK — two presses, where today's player takes three. The phone has *Audio & Subs* by name on the row, one tap, and a ⋯ for Episodes, Next, Lock and Picture in picture. | tv-01, tv-34, phone-01, phone-05 |
| Audio and Subtitles side by side: is the navigation right? | Two models in the same paint, on the same rows: the lists side by side under four rules, and today's tabbed panel restyled. Each is walked through the same nine errands, and the presses counted. | tv-07 … tv-13, tv-14 … tv-18, clip `tracks` |
| Paused: A, and after a short while it becomes B. A way to see the picture when you paused to read something. | Paused is A with the synopsis. After 5 s untouched it travels into the page. Back hides everything, the dim with it — it does today — and the paused row now says so: *Back · Hide controls*. The page never arrives after that. | tv-03 … tv-06, clips `pause`, `settle`, `clear` |
| Where does 12 s come from? Design changes only. | Nothing about *when*, *how long* or *what a key does* is changed. "12" was a stand-in number on the first round's drawing. The frames use the shipped rule: the viewer's own 4, 6 or 8 seconds (6 unless changed), drawn mid-count at 4. The controls are no longer hidden while the card shows — that was the first round's invention and is dropped. | tv-19 … tv-26 |
| The slot: B and C. Is B a whole new theme? | The button in focus is the white face. The card in the title's colour is the variant. B as a theme is A's layout with the title's colour switched on, drawn as four off / on pairs. | tv-22 / tv-30, and tv-01 / 27, tv-04 / 28, tv-07 / 29 |
| Speed is hardly ever used. | Gone. No frame draws it, on any surface, in *More* or anywhere else. Today's video player has none either. | — |
| Small animations matter; not bouncy, not too much. | Nineteen motions, two curves, no spring. Table below; five recordings. | clips |
| A user setting for a while; off by default. | One row in Settings › Playback, *New video player*, marked *Experimental*, off until turned on, kept on the device it was turned on — and the row says so. | tv-36, tv-37, phone-08 |

**One reading the owner should confirm.** "Let's go with B and C here" is still open with him. The
three slot frames of the first round differed only in the focused button and the card's tint, and he
picked white focus afterwards; so the pass draws the white button on every card and the tinted card
as the variant (tv-30). Either answer is on the table.

## Audio & Subs: two models, walked

Both are drawn with the same rows on the same titles: the English subtitles are one row, *English ·
2 versions ›*, as the app groups them today, and the film has two picture versions.

### Side by side (tv-07 … tv-13)

1. **It always opens in Subtitles, on the row that is on** — *Off* when subtitles are off. Not
   "where you were last": the same press always lands in the same place.
2. **One list is lit, the others are quiet.** The list the focus is in has its heading in full ink
   over a line. The others are at 70 % ink, and their chosen row is a quiet lifted fill — readable
   (lowest 5.93:1 on any skin, over white video), visibly not where a press goes.
3. **Left and Right change list and land on that list's chosen row**, never on the row at the same
   height. So it does not matter that one list has two rows and the other twenty: Right from any row
   of Audio lands on the subtitle that is on. Every list always has a chosen row. Left at the first
   list and Right at the last do nothing. Up and Down stay inside a list and stop at its ends.
4. **OK chooses, shows it, and closes.** The tick moves to the chosen row, the panel holds 240 ms so
   the tick is seen, then closes by itself with focus back on *Audio & Subs*. A row with › opens its
   versions in place, in its own list; Back returns to the list. Back from a list closes the panel
   without choosing.

*Sound plays on · This TV ›* is the foot row of the Audio list, where it is today (tv-12); it opens
the speaker list, which this round does not redraw. A film with more than one version gets *Picture*
as a third, narrow list (tv-13). A title with twenty subtitle rows shows seven; the list scrolls and
a thumb says where you are (tv-11).

### Today's panel, restyled (tv-14 … tv-18)

One list under the tabs *Audio · Subtitles · Picture*. It opens on the tab last used, at the row now
playing; Left and Right change tab; choosing a row closes the panel. Nothing about how it works is
changed — only its paint, and the white face.

### What each costs, in presses from ▶

Counted from the play button with the controls up, on the stand-in titles. *Today* is the shipped
player, where *Audio & Subs* is three presses from ▶ (Right, Right, OK). For the tabs the first
figure is when the panel last showed the tab wanted, the second when it last showed another; a third
figure is the tab two away. The table on the directions page is computed from `pd-data.js`; these
are its figures.

| To do this | Today | Tabs, restyled | Side by side | |
|---|---|---|---|---|
| Open the panel | 3 | 2 | **2** | |
| Subtitles on, from Off | 5 or 6 | 4 or 5 | **4** | |
| Another subtitle language, the next row | 5 or 6 | 4 or 5 | **4** | one more for each row further |
| Subtitles off | 5 or 6 | 4 or 5 | **4** | |
| Another audio language | 5 or 6 | 4 or 5 | **5** | |
| A language with several versions: English, Sound described | 7 or 8 | 6 or 7 | **6** | OK opens the versions, Down, OK |
| Sound plays on: open the row | 6 or 7 | 5 or 6 | **6** | choosing a speaker there is two more |
| Picture, on a film with two versions | 5, 6 or 7 | 4, 5 or 6 | **5** | |
| The last of twenty subtitle rows, from the second | 22 or 23 | 21 or 22 | **21** | nothing wraps, in either |

**What the ladder says.** For subtitles the two are the same, and side by side is never a press
longer than tabs on their worse day. For audio, the speaker row and Picture, tabs are one press
shorter when the panel happens to be on that tab already and the same when it is not. Side by side
costs the same every time, and shows what is heard and what is read before anything is pressed; with
tabs one of them is always behind the other. It takes more of the picture: 14 % of the screen (18 %
with a Picture list) against the tabs' 9 %. **I would build side by side**; both are drawn so the
choice is made on the pictures and the clip.

**The two questions asked of side by side.** *Where does focus land on open?* In Subtitles, on the
row that is on (tv-07). *Where does Right land when the lists differ in length?* On the other list's
chosen row, whatever its height — from the foot row of Audio, Right is still the subtitle that is on
(tv-12 to tv-07; tv-11 for the long list).

## Paused: the card at once, the page after a short while

- **0 s.** The controls come up as always; the dim deepens; the synopsis fades in under the title
  (tv-03).
- **5 s with nothing pressed.** The logo travels to the top left and grows by half, the episode line
  and synopsis with it; the clock grows where it stands; a dark wash comes in behind the words; the
  next episode fades in last (tv-04). The picture does not move, scale or blur. The bar and the row
  stay where they were, so nothing the viewer might reach for has moved. 5 s is this round's
  proposal, a number to tune on a set.
- **Any key** while the page is up acts as it would have before the page: arrows move focus, OK
  plays. Playing takes the same journey back in half the time.
- **Back** hides everything at once, the dim and the wash with it (tv-06). The frame is as bright as
  it was playing. **The page never arrives once the controls were hidden that way**, nor while a
  Next-up card is up. OK plays; an arrow brings the controls back, and with them the 5 s wait.
- The hint *Back · Hide controls* sits at the left end of the row only while paused. It is not a
  control and takes no focus.
- **After ten minutes** the page is the same page: only the clock and *Ends at* have moved — 21:24,
  ends at 21:58 (tv-05). Nothing else changes, dims or starts to drift. The app holds the screen on
  while paused; whether a set should be allowed to sleep under a still page is a behaviour question
  for the spec, not drawn here.
- **Phone:** a tap on the picture, the gesture it is today. **Desktop:** Esc. Neither draws a hint.

Back hiding the controls and their dim, and OK playing with the controls hidden, are what the player
does today. What is new is that the row says so, the synopsis, and the page.

## Skip Intro and Next up: looks only

Kept exactly, from the shipped player:

- **When.** Skip Intro inside the intro — for the viewer's countdown seconds by itself, after that
  whenever the controls are up. The card at the credits marker, or one second before the end where
  there is none.
- **How long.** The viewer's *Skip button countdown*: 4, 6 or 8 s, 6 unless changed. Only the
  next-episode card counts down; the others wait for a press.
- **The keys.** The card never hides the controls: any key brings them up, as today, and the card
  keeps Left, Right, OK and Back (tv-23). While it is up the controls under it show no focus.
- **What the card carries.** A small line, one title line, the next episode's picture with the ring
  on its corner, two buttons. No synopsis and no length for the next episode: they are not sent
  today, and are listed below as a separate ask.
- **The four modes**, with the shipped words: next episode — *UP NEXT* / *Play in 4s* / *Watch
  credits* (tv-22); a scene after the credits — *Credits* / *★ Post-credits scene* / *There's a
  scene after this* / *Skip to scene* (tv-24); nothing follows — *Credits* / *End of film* / *Skip
  credits* (tv-25); *Are you still watching?* / *Continue watching* / *Back*, over a paused picture
  (tv-26).
- **Skip Intro's ring** only where the viewer's setting is to skip by itself (tv-20); none where it
  asks (tv-19).

Drawn anew, and only this:

- Both sit in **one place**: bottom right, one gap above where the bar is, whether the controls are
  up or not. Today the card sits at the very bottom, over the row, and Skip Intro higher up; with
  one place the card does not cover the row when a key brings the controls up (tv-21, tv-23).
- The button in focus is the white face. The second button is an outline.
- The card rises 24 px as it fades in, instead of sliding up its whole height on a spring. The ring
  runs down smoothly instead of jumping once a second.
- Skip Intro stands on a tight shade of its own, so it reads over a bright sky.

## The title's colour, as a switch

A's layout with one colour that belongs to the title switched on. The bar, the chosen rows, the card
and a glow at the bottom edge take it; the control in focus stays the white face. Four pairs are the
same frame with the switch off and on: tv-01 / tv-27, tv-04 / tv-28, tv-07 / tv-29, tv-22 / tv-30.
It needs one colour per title from the server, which is not sent today; without it the theme is the
skin's own accent — the left-hand picture of each pair.

## Motion

Two curves. Arrivals and leavings ease out, `cubic-bezier(.22,.61,.36,1)`. Journeys across the
screen ease both ways, `cubic-bezier(.45,0,.2,1)`. No spring, no overshoot, nothing loops. Arrivals
rise a few pixels as they fade in; leavings only fade and are always quicker than the arrival. Only
`transform` and `opacity` animate, with two paint exceptions: the face colour of a control taking
focus, and the countdown ring's `stroke-dashoffset`.

| Motion | Is | Takes | Today | With reduced motion |
|---|---|---|---|---|
| Controls appear | Fade in, rising 12 px; the bar first, the row 40 ms later, the logo 80 ms later | 300 ms | Fade, 300 ms | becomes a cut |
| Controls leave | Fade out together; nothing travels | 200 ms | Fade, 200 ms | becomes a cut |
| Pause and play swap on the button | The old glyph fades as the new one grows from 80 % | 120 ms | A cut, with a flash in the middle of the picture | becomes a cut |
| Paused: the dim, the synopsis | The dim deepens; logo and episode line rise to make room; the synopsis fades in 80 ms later | 240 ms | The dim changes as a cut; no synopsis | becomes a cut |
| Paused for 5 s: the page | Logo to the top left, growing by half; the clock grows in place; the wash comes in | 700 ms | Nothing happens | becomes a cut |
| The page: next episode | Fades in, rising 12 px, once the logo has nearly arrived | 320 ms, after 420 ms | — | becomes a cut |
| Play from the page | The same journey back, in half the time | 360 ms | — | becomes a cut |
| Back while paused | Everything fades out together, dim and wash with it | 200 ms | Fade, 200 ms | becomes a cut |
| Focus moves | The face that loses focus fades to rest as the one that takes it fills and grows 5 % | 150 ms | Spring | jumps to its end value |
| A panel opens | Fades in, rising 12 px from the button that opened it | 200 ms | Fade, 200 ms | becomes a cut |
| A panel closes | Fades out; nothing travels | 160 ms | Fade, 200 ms | becomes a cut |
| Left or Right between the lists | The list that is left goes quiet as the other lights; the line under the heading goes with the focus | 150 ms | The tab changes as a cut | jumps to its end value |
| A track is chosen | The old tick fades, the new one grows from 60 %; 240 ms hold; the panel closes | 160 ms | The panel closes at once | jumps to its end value; the hold stays |
| Skip Intro arrives | Fades in, rising 12 px | 240 ms | Fade, 200 ms | becomes a cut |
| Skip Intro leaves | Fades out | 200 ms | Fade, 200 ms | becomes a cut |
| Next up arrives | Fades in, rising 24 px; it never moves again, the controls come and go under it | 340 ms | Slides up its whole height with a spring, fading over 340 ms | becomes a cut |
| Next up leaves | Fades out; nothing travels | 200 ms | Slides back down, 340 ms | becomes a cut |
| The countdown ring | Runs down smoothly; the number changes once a second | 1000 ms per second, linear | The ring jumps once a second | jumps to its end value: it steps once a second, as today |
| The bar takes focus | The bar thickens and the knob grows; the preview fades in over 120 ms | 150 ms | Spring | jumps to its end value |

**Reduced motion.** Today the player honours the device's setting only for the focus mark, the
preview over the bar and one fade on the phone; everything else in it moves regardless. In this
round every motion has a variant and none is *does not run*: with the setting on, each is a cut or
jumps to its end value, nothing slides, grows or fades, and no state is lost. The reduced variant of
`settle` was recorded too and is a cut at 5 s, as the table says.

The clips: `pause` (7.6 s — playing, OK, the controls and synopsis arrive, OK, they leave),
`settle` (9.4 s — paused, the page arrives at 5 s, OK plays from the page), `clear` (5.2 s — paused,
Back, the clean picture, OK), `tracks` (7.4 s — Right, OK, Left, Down, OK, the tick, the close),
`slot` (12.2 s — Skip Intro arrives and leaves; Next up arrives and counts; a key brings the
controls up under it), `settle-reduced` (the second of these with reduced motion on).

**How the clips were made, since it is not a screen recording.** `motion.html` pauses every CSS
transition the moment it starts; `motion.mjs` sets each one's clock itself, 25 times per second of
clip time, and photographs the page. A clip is therefore exact to the millisecond on any machine,
and the same twice. The durations it plays are the table's, from `pd-data.js`. What a recording made
this way cannot show is how a real set's panel and remote feel; "just about right" is finally
judged on a television.

## The setting

One new row in Settings › Playback under the two that are there: *New video player*, the badge
*Experimental*, off until turned on (tv-36, tv-37, phone-08). Its help line says it is for this
device only and that the viewer can switch back at any time. The row is drawn in today's Settings
paint, the shipped toggle row and pill, with today's focus ring on the TV: the white-face decision
restyles Settings with the rest of the app, not in a player round.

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
| TV, `−33:28 · Ends at` (24 px) — stand-in · white | 9.36 · 6.06 | 10.19 · 6.59 | 10.56 · 6.83 |
| TV, *Back · Hide controls* (24 px) — stand-in · white | 9.54 · 8.78 | 10.38 · 9.55 | 10.76 · 9.90 |
| TV, a quiet list's rows and chips (70 % ink) — stand-in · white | 6.13 · 5.98 | 6.33 · 6.17 | 6.08 · 5.93 |
| Phone — stand-in · white | 7.34 · 5.72 | not drawn | not drawn |
| Phone, the clock (14 px) — stand-in · white | 17.17 · 7.83 | | |
| Phone, `−33:28 · Ends at` (13 px) — stand-in · white | 9.14 · 6.42 | | |
| Desktop — stand-in · white | 7.41 · 4.79 | not drawn | not drawn |
| Desktop, the clock (17 px) — stand-in · white | 17.46 · 4.79 | | |
| Desktop, `−1:10:48 · Ends at` (15 px) — stand-in · white | 9.89 · 6.87 | | |

Midnight and noir were put on every TV frame for the measurement and are drawn only where the round
draws them (noir: tv-31, tv-32). The lowest over the stand-in picture is the small heading *Sound
plays on* in the title-colour frame tv-29, on every skin. The 5.17:1 is the small first line of the
film's stand-in logo over white video; it stands in for artwork and is not a string. The desktop's
4.79:1 is its clock over white video — the thinnest pass in the round.

**One figure under 4.5:1, and it is not this round's.** The *On* pill in Settings is 3.94:1 — white
`#ffffff` on the accent `#7b6ef0`. That is the shipped toggle row, drawn as it ships on the rows
above the new one, and the new row uses the same pill. It is flagged for whoever owns Settings, not
repainted here: one row with a different pill would be worse than three alike.

### Focus — the white face against the same control at rest · against the page beside it

| | aurora | midnight | noir |
|---|---|---|---|
| Calm, over the stand-in picture (29 focused controls) | 8.22 · 16.84 | 8.53 · 17.47 | 8.25 · 16.68 |
| Calm, over plain white video | 5.72 · 3.70 | 5.93 · 3.84 | 5.66 · 3.67 |
| The title's colour on, stand-in (4 controls) | 10.73 · 15.24 | 11.14 · 15.81 | 10.63 · 15.09 |
| The title's colour on, white video | 10.27 · 10.74 | 10.65 · 11.15 | 10.17 · 10.64 |

All pass 3:1. The thin one is Skip Intro alone over white video — a white button on a white sky —
at 3.67:1 against the shade it stands on. That shade is why it passes at all; it is worth a look on
a set before it is built. The dark label on the white face (`#0a0c13`) is 17.81:1 on aurora, 18.48:1 on midnight and 17.64:1 on noir.

## Controls with no visible label

| Control | Where | Key | en | da | fo |
|---|---|---|---|---|---|
| ▶ / pause | everywhere | `action.play` / `player.pause` | Play / Pause | Afspil / Pause | Spæl / Steðga |
| The bar | everywhere | `player.seek_state` | {position} of {duration} | {position} af {duration} | {position} av {duration} |
| The clock | everywhere | `player.clock` (round one's draft) | Time {clock} | Klokken {clock} | Klokkan {clock} |
| ⋯ | phone | `player.more` (round one's draft) | More | Mere | Meira |
| Back | phone, desktop | `player.back` | Back | Tilbage | Aftur |
| Cast | phone | `screens.title` | Play on a TV | Spil på et tv | Spæl á einum sjónvarpi |
| −10 | phone, desktop | `player.skip_back_10` | Back 10 seconds | Tilbage 10 sekunder | Aftur 10 sekund |
| +30 | phone, desktop | `player.skip_forward_30` | Forward 30 seconds | Frem 30 sekunder | Fram 30 sekund |
| Full screen | desktop | `desk.fullscreen` | Enter full screen | Fuld skærm | Fullur skermur |
| Volume | desktop | `cast.volume` | Volume | Lydstyrke | Ljóðstyrki |

On the TV the only control without a word is ▶ / pause. The countdown ring — on the next episode's
picture and on a self-skipping *Skip Intro* — is decoration beside a label and is hidden from a
screen reader; the label carries the seconds. The small clock glyph beside the time is decoration
too.

## Smallest text and smallest target, measured from the DOM

| | Smallest text | Smallest thing read to act | Smallest target |
|---|---|---|---|
| TV | 20 px — the *Surround 5.1* chips, *2 versions*, a version's one-line description, the card's small lines | 24 px | the bar 1728 × 38; a tab (the tabbed panel) 107 × 56; a card button 211 × 67; Skip Intro 213 × 68; *Audio & Subs* 252 × 64 |
| Phone | 12 dp — the Settings pill and badge, as shipped; 13 dp in the player | 13 dp | 48 × 48 everywhere; rows 262 × 48; *Audio & Subs* 160 × 48 |
| Desktop | 13 px — chips, the −10 / +30 amounts | 15 px | 44 × 44; the volume slider 124 × 22; the bar 1360 × 28; rows 275 × 50 |

The tick glyph is 15 px on the TV (11 on the others); it is a mark, not text. Every TV panel, the
title group, the clock, the slot and every focused control at its grown size is inside the 96 px
gutter. The panels: two lists 860 × 338 (14 % of the screen), three lists 1118 × 338 (18 %), tabs
550 × 339 (9 %); the phone's sheet 560 × 392 dp (58 %, a sheet as today); the desktop's three lists
780 × 220 (13 %).

## The oldest television browsers

One frame, tv-35: Audio & Subs open, the busiest state. No TV frame uses `backdrop-filter`, blur,
`mask`, grid or flex `gap`; the floor gives up the panel's see-through plate for a flat one and
nothing else. Every motion in the table is a `transform` or an `opacity` and has a cut as its
reduced variant, so a set that cannot afford them shows cuts and loses no state. CSS custom
properties do not exist on that engine — a build note, as before.

## What the frames assume that is not sent or kept today

- **A colour per title** — only if the title-colour theme is built. A hex value for a film and for
  a series, arriving fit to use. Additive; without it the theme is the skin's accent.
- **The synopsis while paused.** The player reads no synopsis today. The paused card and the page
  both draw the episode's.
- **The next episode on the paused page:** its picture and title — what the Next-up card already
  has. Not its synopsis or length.
- **The next episode's synopsis and length** are not sent and no frame draws them. A separate ask if
  the card or the page should ever carry them.
- **A clock and an end time.** The player shows neither today; both are computed on the device and
  need nothing from the server. *Ends at* is the wall clock plus what is left, rounded **up** to the
  whole minute — a film never ends before the screen said it would — and it moves on while paused.
- **The setting is kept on the device.** Playback settings today are the viewer's, on the server;
  this one is device-only by the product lead's reading of the note, like *Wi-Fi only* and the
  listening mode.

## Strings

New in this round — drafted in all three; a native speaker checks da and fo:

| Key | en | da | fo |
|---|---|---|---|
| `player.hide_controls` | Hide controls | Skjul knapper | Fjal knøttar |
| `settings.new_player` | New video player | Ny videoafspiller | Nýggjur filmsspælari |
| `settings.new_player_sub` | A new look for films and episodes, on this device only. It is still being tried out: switch back here at any time. | Et nyt udseende til film og afsnit, kun på denne enhed. Det er stadig på prøve: du kan altid skifte tilbage her. | Ein nýggj útsjónd til filmar og partar, bert á hesi eindini. Hon er enn á royndarstigi: tú kanst altíð skifta aftur her. |

Drafted in the first round and used unchanged:

| Key | en | da | fo |
|---|---|---|---|
| `player.ends_at` | Ends at {time} | Slutter {time} | Endar kl. {time} |
| `player.more` (the phone only, now) | More | Mere | Meira |
| `player.next_episode` | Next episode | Næste afsnit | Næsti partur |
| `player.season_episode` | S{s} · E{e} | S{s} · E{e} | S{s} · P{e} |
| `player.clock` | Time {clock} | Klokken {clock} | Klokkan {clock} |

The badge on the new row reads *Experimental* / *Eksperimentel* / *Royndarútgáva* — the shipped
words of `samsungtv.experimental`. The row wants its own key with the same words, so the Samsung row
can change later without taking this one with it.

Everything else on the frames is a shipped key with its shipped da and fo — the card's four modes,
the panel's tabs and rows, *Sound plays on*, *Skip Intro* — and `pd-data.js` lists each with its
key. Two of them, `player.still_watching` and `player.continue_watching`, are marked as drafts in da
and fo in the app today. The first round's *Up next* draft is replaced by the shipped
`player.up_next`; its speed strings are used by nothing.

## Where the drawing differs from the product lead's list, and why it is kept

1. **Audio & Subs is two presses on the TV because −10 s and +30 s are off the row** — as the list
   expected. Left and Right on the bar do it, as they do today, and the bar says so while it has
   focus (tv-33). The phone and the desktop keep both buttons.
2. **Episodes is a button on the TV row.** Today it is a chip under the row. On the row it is one
   press from *Audio & Subs* and the row is the only place a button can be.
3. **"One tap on the phone, where it has its own button":** the phone's own button today is
   *Subtitles*, on the right-hand rail, and it opens this same panel. The pass keeps one tap, on the
   row, under the full name. The phone has no ⋯ today; this round adds it, for Episodes, Next, Lock
   and Picture in picture.
4. **Side by side always opens in Subtitles**, not on the list last used. With both lists in view
   there is nothing to remember, and a press that always lands in the same place is the answer to
   "it feels weird".
5. **Picture is a third list**, not a row inside another list: it is a list of the same kind, and a
   row that opened a list inside a list was the first pass's weakest frame.
6. **The slot stands one gap above the bar**, not at the very bottom. The list says the controls are
   not hidden while the card shows; at the bottom the card would lie on the row they come up in.
7. **A card with no picture draws no picture box.** Today the two film modes show an empty dark
   rectangle where the next episode's picture would be.
8. ***Are you still watching?* is the card's big line, with the title under it.** Today the question
   is the small line and the title the big one. The question is what the viewer has to answer.
9. **The phone's card button is a lifted grey fill, not the white face.** White means "the remote is
   here"; a touch screen has no focus to show.
10. **A chosen track holds its tick 240 ms before the panel closes.** Today the panel closes at
    once and the viewer never sees that the choice took. A number to tune.
11. **The TV row's own *Speakers* button is not drawn.** *Sound plays on* is drawn where it is
    today, under the Audio list. If the row button stays it stands last in the row, right of *Next*,
    as today.

## The spec lines each change would amend

Paths are under `specs/ravilo/requirements/` unless written in full. Legacy files keep their names.

| Change | Lines |
|---|---|
| The clock, *Ends at*, what is left | No requirement exists for any of them. Touches `phase-R303-the-player-says-what-is-playing-top-right.md` FR-R303-1; `ravilo-on-a-samsung-tv-is-a-full-app.md` FR-28; `phase-R244-phone-player-chrome.md` FR-R244-1 |
| The TV row | `ravilo-on-a-samsung-tv-is-a-full-app.md` FR-28, FR-29, FR-54; `phase-R232-series-detail-nav-polish.md` FR-R232-1; `phase-R286-no-cast-glyph-on-a-tv.md` acceptance; `phase-R350-d-pad-first-class.md` FR-R350-7; `phase-R363-skip-intro-you-can-reach.md` FR-R363-1; `seek-previews-on-every-seek-and-every-client.md` FR-1; `phase-R372-several-sessions-move-to-play-here.md` FR-R372-6 and its amendment of 2026-12-14; `a-films-sound-plays-on-a-cast-speaker-in-sync.md` FR-1, FR-7, FR-8 |
| The Audio & Subs panel | `phase-R180-audio-subtitle-picker-overhaul.md` FR-RV-ASP1-6, -8, -9; `phase-R195-same-language-subtitle-picker.md` §D; `phase-R197-picker-close-on-version-select.md` FR-RV-PICK1-1; `specs/requirements/phase-314-a-file-every-device-can-play-directly.md` FR-314-5; `phase-R295-back-lands-where-you-left-and-the-phone-keeps-its-shape.md` FR-R295-2; `phase-R256-a-tv-is-never-a-handset.md` acceptance 1. No requirement says which tab the panel opens on |
| Paused | `phase-R350-d-pad-first-class.md` FR-R350-7 as amended 2026-10-25; `phase-R244-phone-player-chrome.md` FR-R244-3; `phase-R169-web-player-video-behind-chrome.md` FR-R169-1; `phase-R260-the-players-back-is-the-phones-back.md` FR-R260-1; `phase-R251-player-chrome-that-doesnt-eat-the-keypress.md` FR-R251-5; `ravilo-on-a-samsung-tv-is-a-full-app.md` FR-29. Back hiding the controls has no spec file of its own; no requirement covers a paused synopsis, a page, a hint or a fading dim |
| Skip Intro and Next up | `phase-R182-skip-intro-credits.md` FR-RV-SKIP1-1, -2, -3 and its amendment of 2026-11-08; `phase-R363-skip-intro-you-can-reach.md` FR-R363-5; `phase-R384-with-no-credits-marker-the-next-episode-waits-for-the-end.md` FR-R384-1, -2; `are-you-still-watching.md` FR-3; `phase-R244-phone-player-chrome.md` FR-R244-2, -12; `ravilo-on-a-samsung-tv-is-a-full-app.md` FR-47, FR-48. The card's slide is a constant in the code and in no spec |
| Focus as a white face | `focus-rings-and-loaded-content-fade-in.md` FR-1, FR-2, FR-7; the pruned player-focus spec's FR-R158-1 (reversed by the owner's decision); `ravilo-on-a-samsung-tv-is-a-full-app.md` FR-28 |
| Reduced motion | `focus-rings-and-loaded-content-fade-in.md` FR-4 as amended 2026-11-27; `readable-touchable-and-speakable.md` FR-7; `phase-R208-episode-rail-autohide.md` FR-RV-EPRAIL-2 |
| No speed control | `phase-R244-phone-player-chrome.md` decision 6 and non-goals — already so; nothing to amend |
| The phone's row and ⋯ | `phase-R244-phone-player-chrome.md` FR-R244-1, FR-R244-8; `phase-R260-the-players-back-is-the-phones-back.md` FR-R260-3; `phase-R376-ravilo-on-the-web-gets-a-real-video-player.md` FR-R376-8, build note ("the player has no ⋯ menu on any platform") |
| The setting | `the-still-watching-ask-is-a-viewer-setting.md` FR-5a; `continue-watching-progress-is-not-a-viewer-setting.md` FR-1 as amended 2026-12-14; `specs/ravilo/constitution.md` — per-user configuration is the server's, the device keeps only what is truly device-local; the device-only precedents are `phase-R321-a-listening-mode-on-the-phone.md` FR-R321-1 and `a-phone-downloads-titles-to-watch-offline.md` FR-17 |
| Desktop and web | `phase-R329-ravilo-on-the-mac-plays-films-and-music.md` FR-R329-4, -5, -6; `phase-R337-the-desktops-own-layout-sidebar-rail-and-the-phone.md` FR-R337-9; `phase-R376-ravilo-on-the-web-gets-a-real-video-player.md` FR-R376-1; `phase-R169-web-player-video-behind-chrome.md` FR-R169-1 |

## States drawn, and states skipped

**Drawn.** TV: 01 playing · 02 playing, the film · 03 paused · 04 the page · 05 the page ten
minutes on · 06 the clean picture · 07–13 Audio & Subs side by side (open, Left, Down, versions,
twenty rows, *Sound plays on*, Picture) · 14–18 the tabbed panel (Subtitles, Audio, versions, twenty
rows, Picture) · 19 Skip Intro · 20 Skip Intro that skips by itself · 21 Skip Intro with the
controls up · 22 Next up · 23 Next up with the controls up · 24 a scene after the credits · 25
nothing follows · 26 are you still watching · 27–30 the title's colour on · 31–32 noir · 33 the bar
in focus · 34 focus on *Audio & Subs* · 35 the oldest television browsers · 36–37 the setting.
Phone: 01 playing · 02 paused · 03 the page · 04 Audio & Subs · 05 More · 06 Skip Intro · 07 Next
up · 08 the setting. Desktop: 01 playing (the film) · 02 paused · 03 the page · 04 Audio & Subs
(the film, three lists).

**Not drawn:**

| | Why |
|---|---|
| The TV row's *Speakers* button, picture in picture and full screen on the TV row | Present on some sets today; unchanged, and they stand last in the row |
| The second level of *Sound plays on*, the *Episodes* list | Unchanged bodies; only their way in is drawn |
| The card's small line when the next episode is a shuffled one | The same card with another shipped word |
| The phone on a film with two versions; the phone's lock engaged | The desktop frame shows three lists; lock is unchanged |
| Buffering, an error | The next round's state set, once these notes are settled |
| Midnight | Measured on every TV frame, not drawn |
| The title's colour on the phone and the desktop | Four TV pairs answer "can it be a theme"; the rest waits for a yes |
| The phone held upright, music, the Chromecast screen | Outside this pass by the product lead's list |

## What only the pictures and the measurement showed

- The first times drawn for the intro and the credits did not add up at a glance — a clock, a time
  left and an *Ends at* that needed arithmetic to believe. The two moments were moved so they do:
  20:57 with 50:25 left, and 21:46 with 1:26 left, both ending 21:48.
- Skip Intro's first ground was a wide soft shade; over a bright sky it read as a smudge. It is a
  tight shade the shape of the button now, and the white face is 3.67:1 or better against it.
- A focused white face first measured 1.00:1 against the page: the photograph had been taken in the
  same instant as the scroll, before the grown control was painted. `measure.mjs` now waits two
  frames. It was the measuring, not the drawing.
- The phone's clock was 3.50:1 over white video on the first render: the top strip's shade faded out
  before it reached the digits. The strip is deeper on the phone now, 7.83:1.
- Both lists lit at once is what made the first round's panel uneasy. The quiet list is 70 % ink:
  dim enough to read as "not here", and still 5.93:1 at its worst.
- Reading the shipped code changed five things the first pass had wrong: the English subtitles are
  one row with two versions, not two rows; the card has four modes, not one; Skip Intro has a mode
  with a ring; the phone today has a *Subtitles* button and no ⋯; and the player today shows no
  clock and no end time at all.

## Files

| File | What it is |
|---|---|
| `Player - Calm, second pass.html` | The page to read: the notes in the owner's order, the frames that answer each, the press table, the motion table, the strings |
| `frames.html` | Every frame, built by the kit. `?sf=tv`, `?sf=ph`, `?sf=dk` for one surface; `?set=tv`, `?set=ph` for the Settings row |
| `motion.html` | The five clips, live: `?clip=pause`, `settle`, `clear`, `tracks`, `slot`; add `&reduced=1` for the reduced variant |
| `motion.mjs` | Photographs a clip frame by frame; its header says how, and how the frames become a moving picture |
| `pd-data.js` | Every word and number: the titles, the tracks, the shipped timings, the motion table, the strings in three languages |
| `pd-kit.js` | Builds each frame from the data |
| `pd-round.css` | The canvas, the stand-in pictures, the player's new parts and every transition |
| `measure.mjs` | Text contrast over the worst pixel, focus contrast, text sizes, targets, the gutter, panel area |
| `png/` | The 49 stills and the 5 strips |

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
