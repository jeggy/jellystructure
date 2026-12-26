# The film and series page after the owner's notes — round 5

Product design. Five notes from the owner, after living with the tabs page from v1.85: fewer TV
presses to the episodes, the flags back in the hero, a new tab order, More Like This and Cast & Crew
going downwards, the tabs animated, and on the phone a sideways swipe between tabs. Three notes are
settled and drawn once (order, animation, grids). Two have open choices, drawn side by side: the TV
path to the episodes (A, B, A + B) and the phone's episodes once a swipe changes tabs (P1, P2). The
flag placement was left to my judgement, and both placements are drawn so the choice can be checked.

57 PNGs in `png/`, all prefixed `title-page-next-`. Aurora throughout, one noir frame.

## My recommendations

- **TV: A** (agreeing with the brief). It cuts Resume → UP NEXT to 1 press on every series and keeps
  the tabs as words: nothing in the tab row changes what it is. Second choice: **A + B**. It saves one
  more press on the way back up (2, not 3) and makes Details 3 presses, not 4, but the first tab then
  opens a list. In B's list-open frame that reads as a button sitting in a row of tabs, which FR-5 and
  FR-8 were written to prevent. **I would not take B alone.** It saves one press (3 → 2) and pays B's
  whole cost.
- **Phone: P1** (agreeing). In P2's zone frame the row covers most of what is under the tab row on
  Episodes. Nothing on screen tells the two swipes apart, so a viewer swiping on a card scrolls episodes
  when they meant to change tab. With P1, nothing on the page scrolls sideways except the swipe itself.
- **Flags: their own line, directly under the meta line** (drawn everywhere). Why:
  1. At the meta line's end, the phone wraps it. Cannery Lights at 412 dp leaves a hanging `·` at the
     end of line one and starts the flags on line two (`phone-flags-04`). So the strip becomes a line
     anyway, only a ragged one.
  2. The folded band (FR-11) is the logo plus the meta line. With the flags in the meta line, the band
     would either carry them or need an exception. On their own line, the band is unchanged.
  3. What you hear and read is a different kind of fact from the year, rating and runtime. As its own
     line it can be scanned on its own.

  The cost is one line in the hero: 36 px on the TV and 18 dp + 10 dp on the phone. Measured on the
  phone, it still fits (see §2).

## §1 The TV: fewer presses to the episodes

Each option is a sheet of press strips. Every step is a full 1920 × 1080 frame from the same builder,
scaled. The press counts are counted from the steps drawn and checked against the table after layout
(a mismatch paints the sheet red; none did).

| Sheet | What it holds |
|---|---|
| `tv-a-presses` | A: Nordvest to UP NEXT (1), Lundin og vinir (1), the way back up (3), to More Like This (6) |
| `tv-ab-presses` | A + B: 1, 1, 2, 5 |
| `tv-b-presses` | B: 2, 2, 2, changing season (OK on the tab), 4 |
| `tv-today-presses` | today with the new tab order: 3, 2, 3, 4 |
| `tv-presses-compared` | the table below |

| From → to | Today | A | A + B | B |
|---|---|---|---|---|
| Resume → UP NEXT, Nordvest (2+ seasons) | 3 | **1** | **1** | 2 |
| Resume → UP NEXT, Lundin og vinir (1 season) | 2 | **1** | **1** | 2 |
| UP NEXT → Resume | 3 | 3 | **2** | **2** |
| Resume → season list open | 3 | 3 | 3 | **2** |
| Resume → Details | **2** | 4 | 3 | **2** |
| Resume → Cast & Crew | **3** | 5 | 4 | **3** |
| Resume → More Like This | **4** | 6 | 5 | **4** |
| A film: Play → Details' first genre chip | 2 | **1** | **1** | 2 |

Full-size frames, each with its focus:

| Frame | Focus |
|---|---|
| `tv-01-opened` | Resume, hero unfolded, flags line, tabs in the new order (the start of every strip) |
| `tv-a-02-down-lands-on-up-next` | A: Down from Resume → the UP NEXT card S02E03, folded |
| `tv-a-03-up-to-the-season-line` | A: Up → Season 2 ▾ |
| `tv-a-04-up-to-the-tab-row` | A: Up → the Episodes tab |
| `tv-a-05-one-season-down-lands-on-up-next` | A on Lundin og vinir: Down → S01E06 |
| `tv-a-06-noir` | A's landing frame in noir (amber bar and ribbon) |
| `tv-b-01-opened` | B: Resume, with Season 2 ▾ as the first tab under the buttons |
| `tv-b-02-season-tab` | B: the Season 2 ▾ tab focused; the season line keeps only the count and Shuffle |
| `tv-b-03-season-tab-list-open` | B: OK on the tab, the list under it, focus on Season 2 |
| `tv-b-04-card-up-next` | B: Down from the tab → the UP NEXT card |
| `tv-b-05-tab-moved-to-details` | B: Right from the season tab, Details open: the tab reads Season 2 ▾ while another tab is open |
| `tv-ab-02-up-from-the-row-to-season-tab` | A + B: Up from the card → the Season 2 ▾ tab |

The row opens scrolled to the UP NEXT card (R350 FR-3) and keeps that scroll while focus is above it,
so the strips show the same row from step to step. The hero fold happens as soon as focus leaves the
buttons, in every option.

**What each option would amend:**
- **A:** FR-6 ("Down from any button focuses the open tab" becomes: on a series whose open tab is
  Episodes, Down from a button enters the row on the UP NEXT card, else its first card; on any other
  open tab, Down enters that tab's content, or reaches the tab when the content has no focus stop).
  FR-7's focus list (Up from a card reaches the season control, then Shuffle per DEB-10666, then the
  tab; the old "Down from the Episodes tab" stays for a viewer coming down from the tab row). FR-15's
  paths 1–4.
- **B:** FR-5 (the first tab of a 2+ season series reads Season n ▾ and opens a list, which reverses
  "tabs are words, never a second row of buttons"). FR-8 entirely ("It does not read as a tab" is
  reversed; the list is anchored under the tab). FR-7 item 1 (the season line loses its control). FR-17
  (the tab speaks *Season 2, episodes, opens a list of seasons*). FR-15.
- **A + B:** everything in both.

## §2 Audio and subtitle flags in the hero

| Frame | Case |
|---|---|
| `tv-flags-01-nordvest` | 2 audio (Faroese, English), the speech-box glyph, 3 subtitle languages (Faroese, Danish, English). English also has an SDH track: one flag per language; the badge is in Details |
| `tv-flags-02-cannery-lights-plus-n` | 3 audio, 14 subtitle languages: five flags, then **+9** |
| `tv-flags-03-one-audio-no-subtitles` | Lundin og vinir: one Faroese flag and nothing else, no glyph |
| `tv-flags-04-cannery-lights-at-meta-end` | the comparison: the same strip at the meta line's end |
| `tv-flags-05-subtitles-with-no-flag` | R239 FR-2: subtitles exist and none has a flag. The glyph and **+1**, never nothing |
| `tv-flags-06-details-keeps-the-names` | Details for Cannery Lights: every language with its name, Tamil with an outlined empty flag |
| `phone-flags-01…03` | the three cases at 412 dp |
| `phone-flags-04-cannery-lights-at-meta-end` | the comparison on the phone. It wraps, with a hanging separator |
| `phone-flags-05-cannery-lights-360` | 360 dp: the line still fits in one row |
| `phone-flags-06-nordvest-360-faroese` | 360 dp in Faroese, round 4's two-line button |
| `samsung-flags-01…03` | the three cases from `tn-floor.css` (no `gap`, `filter`, grid or `backdrop-filter`) |

**The rule as drawn (R239):** the cap is 4 audio flags and 5 subtitle flags. Inside the cap, a
language with no flag is passed over for the next one that has a flag. **+N counts every language not
drawn**, flagless ones included: Cannery Lights' twelfth language, Tamil, is inside the +9. A group whose
languages have no flag at all is its glyph and +N. An SDH track is a variant of a language, not a
language. The strip is not a focus stop. It speaks as one sentence, for example: *Audio: English,
Danish, Norwegian. Subtitles: English, Danish, Norwegian, Swedish, Finnish and 9 more.*

**The phone's first screen** (measured, 915 dp tall). With the flags line, the tab row sits at:

| Case | Tab row |
|---|---|
| Nordvest at 412 | 465–513 dp |
| Cannery Lights at 412 | 492–540 dp |
| Cannery Lights at 360 | 511–559 dp |

In every case the first item of the open tab starts by 577 dp. So the line pushes the tab row down
28 dp and nothing has to give: acceptance 13 (hero, primary line, tab row, season line, top of the
first card on the first screen) still holds.

**Would amend:** FR-1 ("Nothing else is in the hero. Genres, the audio and subtitle flags and the
watched count are in Details" becomes: flags under the meta line, genres and the count stay in Details);
FR-17 (the strip's sentence); FR-18 item 1 (the phone hero); FR-14 (the Samsung hero); R239 FR-6 (the
cap, decided: 4 + 5).

## §3 Tab order

Every frame draws **Episodes · Details · Cast & Crew · More Like This** on a series, and **Details ·
Cast & Crew · More Like This** on a film, which therefore opens on Details (`tv-flags-02`). This would
amend FR-5's two lists and its "a film its first drawn tab" (still true; the first tab is now Details).

## §4 More Like This and Cast & Crew as grids

| Frame | Focus |
|---|---|
| `tv-grid-01-more-like-this-second` | the second title, first row |
| `tv-grid-02-more-like-this-third-row` | the first title of the third row. The grid has scrolled inside the tab window, only as far as that row needs |
| `tv-grid-03-up-from-the-grid-to-the-tab` | Up from the first row → the More Like This tab |
| `tv-grid-04-cast-second` | the second face |
| `tv-grid-05-cast-third-row` | the first face of the third row, scrolled |
| `tv-grid-06-cast-row-end` | the last of a row: it grows from its right edge, so its face ends at 1824 px |
| `desktop-grid-more-like-this`, `desktop-grid-cast` | 1440 × 900, the page scrolled, nine across |
| `samsung-grid-more-like-this-third-row`, `samsung-grid-cast-second` | the same CSS. The grid is inline-blocks with margins, so FR-14 holds |
| `phone-grid-01-more-like-this` | posters three across, 116 × 174 dp, the title at 13 sp |
| `phone-grid-02-cast-crew-list` | Cast & Crew as a list (my call): a 48 dp face, the name at 15 sp, the role at 13 sp, a 64 dp row, a chevron |

- **Six across on the TV.** That is what keeps names at FR-12's 26 px: a 278 px tile, a 258 × 387
  poster, the name at 26 px with an ellipsis. Seven across would cut most names.
- **The grid scrolls only as far as it must.** The focused item comes whole into the window, 24 px
  clear of the foot: DEB-10671's rule, turned downwards. The window is the DEB-10668 window.
- **The first of a row grows from its left edge and the last from its right**, so focus never leaves
  the gutter. Measured: nothing outside 96…1824 px in any TV or Samsung frame.
- **Why a list for the phone's cast.** At three across, a 116 dp column cuts *Sunneva Ellefsen* and
  *Cinematographer*. The list keeps both whole and gives a bigger target.

**Would amend:** FR-10 (rows become grids; Down from the tab enters on the first item; Up from the
first row goes to the tab; Left from the first of a row and Right from the last stay put); the
DEB-10671 amendment ("Cast & Crew and More Like This are drawn by the same row" no longer holds); FR-13
(the computer's grid); FR-14 (the Samsung grid in inline-blocks); FR-18 item 5 (the phone); FR-15
(focus paths for the grids).

## §5 Animating between the tabs

| Frame | What |
|---|---|
| `tv-anim-strip` | Right from Details to Cast & Crew: before 0 ms, midway 110 ms, after 220 ms |
| `tv-anim-01-before`, `-02-midway`, `-03-after` | the same three at full size |
| `tv-anim-04-left-midway` | Left from Cast & Crew to Details, midway: the motion mirrored |
| `tv-anim-held-right` | holding Right: why nothing queues |
| `samsung-anim-midway` | the same midway frame from `tn-floor.css` (transform and opacity only) |
| `phone-anim-strip` | a tap on Cast & Crew, at 48 dp |

- **The motion, one formula (`K.motion`), 220 ms, `transform` and `opacity` only.**
  - The outgoing tab moves 48 px toward the side it lies on and fades out in the first 45 % (gone by
    100 ms).
  - The incoming tab starts at 25 % (55 ms) and comes in 120 px (48 dp on the phone) from the side
    *it* lies on, fading in, on an ease-out.
  - The bar under the tabs travels between the two words.

  I staggered the fades so the two pages are never drawn over each other at full strength. My first
  render faded both together, and the midway frame read as one muddled page.
- **Holding Right.** Each press moves focus and the bar at once. A press during a move cancels it and
  starts the next move from where the content is drawn now, so only one move is ever on screen, and the
  content lands 220 ms after the last press. A tab passed through in under 120 ms is never built; only
  its word lights up. That spares the box building a grid it will throw away 80 ms later.
- **Reduced motion:** a cut on every press. The resting frames are the same as the before and after
  frames, so no separate picture is needed.
- **Would amend:** FR-6 ("its content replaces the last one's as a cut, with no animation"); FR-20 (the
  phone's motion line); FR-14 (the Samsung app gets the same move, which Chromium 47 can do).

## §6 The phone: swipe between tabs

| Frame | What |
|---|---|
| `phone-p1-01-opened` | **P1**: the page as it opens. Hero, flags, primary line, tab row, the season line with Download season and Shuffle, then the list from S02E01 |
| `phone-p1-02-up-next-downloaded-downloading` | P1 scrolled, the tab row stuck: S02E02 downloaded (its mark and the light control), S02E03 UP NEXT with its progress, S02E04 downloading at 40 % |
| `phone-p1-03-list-end-coming` | P1 at the end: S02E05, S02E06, then **Coming 3 January · S03E01 · Heimferð**, which is text with no line under it |
| `phone-p2-swipe-zones` | **P2**: the page as seen, and the same page with its zones (amber scrolls the episodes, blue changes the tab) |
| `phone-swipe-01-details-half-to-cast` | the swipe: Details half-way onto Cast & Crew, following the finger 1 : 1 with no fade, the bar half-way between the two words |

**P1's row:**
- a 136 × 77 dp still, with the UP NEXT ribbon, the progress bar, ✓ and the downloaded mark;
- *S02E03 · Djúpið* at 15 sp; *58 min · 24 November 2024* at 13 sp;
- two lines of overview across the full width;
- FR-19's line under it across the full width: the toggle at the start, the 58 × 44 control at the end.

**Would amend:** FR-18 item 4 (the tab row: a sideways swipe on the tab's content moves to the next or
previous tab, the content follows the finger, the bar follows; past half the width or a fling it
settles with §5's move, otherwise it springs back); FR-18 item 5 (P1: Episodes is a vertical list;
P2: the row stays and the swipe is split by zone); FR-19 ("under each episode card … 320 × 48 dp"
becomes under each row, the list's full width).

## Measured from the DOM (`measure.mjs`)

| | Smallest text | Smallest target | Outside the gutter |
|---|---|---|---|
| TV and computer | 22 px (age badge, About labels, cast roles, *UP NEXT*); everything acted on ≥ 26 px except the 24 px season counts inside the list rows, which is round 2's | 206 × 56 (the Watched toggle) | nothing |
| Samsung | 22 px | 142 × 60 (a genre chip) | nothing |
| Phone | 13 sp | 77 × 36 dp drawn (a genre chip, hit area extended to 48 dp per FR-20) | n/a |

**Contrast** (the worst pixel under each run of text, per frame):
- **TV, small text:** 4.63 (a poster name on the grid) is the dimmest. *UP NEXT* is 4.96; the synopsis
  is 6.14.
- **Phone:** 4.96 is the dimmest (the primary's dark ink on the accent, and *UP NEXT*).
- **Focus faces:** 10.5–18.1 against their surround. The tab's focus face measures 3.59, because the
  sampler's band below it lands on the accent bar. It is the same face round 2 measured.
- **Read and dismissed:** the 1.0–1.7 figures are text the stuck top bar or the grid window covers
  (scrolled-off rows), and the episode still's big numeral is 60 px, decorative.

## Strings

| Key | en | da | fo | |
|---|---|---|---|---|
| `detail.languages_more_a11y` | and {n} more | og {n} mere | og {n} afturat | new, spoken only; +N on screen is a number and a plus |
| `detail.season_tab_a11y` (B only) | Season {n}, episodes, opens a list of seasons | Sæson {n}, afsnit, åbner en liste over sæsoner | Sesong {n}, partar, letur ein lista við sesongum upp | new |

Everything else drawn is shipped (`session.audio`, `browse.facet.subtitles`, `detail.coming_on`,
`fd.min_left` …). A native speaker checks the da and fo drafts.

## Departures and things noticed only in the PNGs

- **Nordvest has two seasons, not three.** The corpus holds two seasons in the library, with S03E01
  airing on 3 January. That is exactly what puts the brief's *Coming 3 January* row at the end of
  Season 2. Every press count is the same for any series of 2+ seasons.
- **Nordvest's subtitles.** The brief asks for 3 subtitle languages, and round 2's data had Danish,
  English and English SDH (two languages). I added Faroese, so Details reads Faroese, Danish, English,
  English *SDH*, and the hero shows three flags.
- **Language names follow R247** (the viewer's language: *Danish*). Round 2 had drawn endonyms
  (*Dansk*).
- **At 22 × 16 dp, the Faroese and Norwegian flags are close.** Both are a Nordic cross with a
  bordered red cross. They are distinct at the TV's 40 × 30. Worth a look on a real phone.
- **The Samsung frames draw Trailer and Shuffle.** The Samsung app has neither (FR-14's build note).
  As in round 2, the floor frames are about the CSS, not the button set.
- **The computer's grid is ragged on the right** (nine across in 2688 px). The page is a pointer page
  that scrolls, so I left it.
- **P1 opens at S02E01, not on the UP NEXT row.** A list in a page that scrolls as one column cannot
  open scrolled without hiding the hero, and the primary button already resumes S02E03. This is a real
  change from the row's `railOpeningIndex` and needs a decision (below).

Fixed before reporting, because the pictures showed them:
- The midway frame was muddled (both tabs at half strength), which led to the staggered fades.
- The row reset to card 1 whenever focus left it.
- B's and A + B's hero frames drew the old Episodes tab.
- On the phone, the stuck tab row scrolled away.
- The swipe zones drew as ovals: `.tab` collides with a shipped phone class.

## Open, for Bárður

1. The TV option (A recommended; A + B second).
2. The phone option (P1 recommended).
3. If P1: is opening the list at its first episode acceptable, or should the Episodes tab open
   scrolled to the UP NEXT row once the viewer taps into it?
4. In A, Down from **My List, Trailer or More** also lands on the card. That is how I read "any hero
   button", but it should be stated.
5. Confirm the cap at 4 audio and 5 subtitle flags (R239 FR-6 asked for this to be a deliberate
   choice).

## Files

- **New:**
  - `tn-kit.js` (round 2's `tp-kit.js` forked; the header lists the five changes)
  - `tn-data.js`, `tn-frames.js`, `tn-round.css`
  - `tn-phone.js`, `tn-phone.css`
  - `frames.html`, `frames-floor.html`, `frames-phone.html`, `strips.html`
  - `floor.py` (round 2's, re-pointed) → `tn-floor.css` (generated)
  - `measure.mjs`
  - `Title Page - Round 5.html` (the directions doc)
- **Restored unchanged** from `e7042b2bd` and `bf4e0c92b`, because rounds 2–4 were pruned at adoption:
  `tp-data.js`, `tp-round.css`, `tp-phone.css`, `dl-data.js`, `dl-phone.js`, `dl-phone.css`,
  `primary.js`, `primary.css`.
- **Linked, not copied:** `ravilo.css`, `ravilo-phone.css`, `flags.css`, `ravilo-data.js`.
- Nothing in this round's inputs was a `STATUS.md`, a spec, a script or a `CLAUDE.md`.
- **Render:**
  - `frames.html` and `frames-floor.html`: `--viewport 1920x1080 --all '#frames > .tp-frame'`
  - `strips.html`: `--viewport 5200x1400 --all '.tn-sheet'`
  - `frames-phone.html`: `--viewport 412x915 --scale 2 --all '#frames > *'`
  - all with `--prefix title-page-next-`

> **Pruned at adoption, 2026-12-26.** The owner picked round 5's settled notes and phone P1, and round 6's
> S1. They were promoted by hand into `design/ravilo/ravilo.css` and `design/ravilo/mobile/ravilo-phone.css`
> in `c82b48988`, under the page's own `d*` / `ep-*` names. Round 5's A and A + B, P2's zones, and
> round 6's S0 and S2 were not promoted. Every source file and PNG this report names was removed, as
> `PROCESS.md`'s *The archive and the prune at adoption* says. **Read any of them from commit `eb5ba25c2`.**
