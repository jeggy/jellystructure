# The title page, round 6 — option B, with a home for Shuffle

Product design, TV only. Round 5's B is kept as drawn: on a series with 2+ seasons the first tab reads
**Season 2 ▾** and OK opens the season list under it. This round gives Shuffle somewhere you can see and
reach without passing over a row. Three options are drawn: **S1** (Shuffle as a hero button), **S2**
(Shuffle at the end of the tab row) and **S0** (B exactly as round 5 drew it). All are on Nordvest
(2 seasons, 14 episodes, resuming S02E03), 1920 × 1080, aurora, with one noir frame.

28 PNGs in `png/`, all prefixed `title-page-shuffle-`.

## My recommendation: S1, as the brief proposed

- **Resume → Shuffle is 1 press.** In S0 it takes 3, and only because the row happens to open with the
  UP NEXT card as the card under Shuffle. In S2 it takes 5.
- **Under the hero there are two levels: the tabs, then the episodes.** The season line is gone on the
  TV. Up from the UP NEXT card reaches the tab, and Up again reaches Resume: 2 presses. In today's page
  and in S0 that way up passes through Shuffle, so it is 3.
- **No new string.** The button is `detail.shuffle` with the same glyph, like every TV button (FR-4).
- **The row fits in every language drawn.** The widest is the Faroese Surprise me page, which ends at
  1636 px. The gutter is at 1824.

**S2 is the one I would not take.** Walking to Shuffle opens Details, Cast & Crew and More Like This on
the way (FR-6). You land on Shuffle with More Like This open under it, which reads as if Shuffle belonged
to that tab. It also puts a button into the tab row, which FR-5 was written to prevent. B already bends
that rule once, with Season 2 ▾.

## Down from Shuffle (the brief's question)

Down from Shuffle lands on **Season 2 ▾**, the open tab (FR-6). I drew it in the `tv-s1-presses`
strip, "Down from Shuffle". **To me it does not read as a jump.** My reasons:

1. **It passes over nothing.** The tab row is the next row down.
2. **The hero folds on that press.** The whole page moves up, and Shuffle is not on screen afterwards.
   You see a new layout with one thing lit, not focus sliding sideways across a still page.
3. **Today's page already does the same from My List, Trailer and More.** Down from More (1114–1300 px)
   already lands on the first tab at 96 px. Shuffle (646–869 px) travels less far than that.
4. **What sits geometrically below Shuffle is Cast & Crew and More Like This** (measured: Shuffle
   646–869 px; Cast & Crew and More Like This span about 490–960 px). Landing on one of those would open
   that tab, and change the page under the viewer, just for pressing Down.

Up from the tab returns to the button last left (FR-6), so Shuffle → Down → Up is Shuffle again. It is
drawn as the third frame of that strip.

## Press counts (`tv-presses-compared`, `tv-presses-compared-frames`)

| From → to | Today | S0 | **S1** | S2 |
|---|---|---|---|---|
| Resume → the UP NEXT card | 3 | 2 | **2** | 2 |
| Resume → Shuffle | 3 | 3 | **1** | 5 |
| Resume → the season list open | 3 | 2 | **2** | 2 |
| Resume → Details | 2 | 2 | **2** | 2 |
| The UP NEXT card → Resume | 3 | 3 | **2** | 2 |

These counts come from the strips. A count that disagrees with its strip paints the sheet red, and none
did.

**A correction to round 5, found while drawing S0.** Round 5's table gave B's way up (UP NEXT → Resume) as 2. It is 3. At
the row's opening scroll the UP NEXT card (768–1408 px) is the last card fully on screen, so under
DEB-10666 it is the card Shuffle sits above. Up from it goes to Shuffle first, then to the tab, then to
Resume. Today's page does the same (`tv-today-presses`, last strip), and so does S0 (`tv-s0-02`).
Look at that frame: Up from S02E03 lands on Shuffle at 1617–1824 px, which sits over S02E04's
half-visible card, not over S02E03. Under the owner's new rule, that Up is a diagonal move to the far right. It passes
over no row, but it is not "directly above" either. S1 and S2 remove it, because neither has a season line.

## Frames

| Frame | Focus | Presses from Resume |
|---|---|---|
| `tv-s1-01-opened` | Resume; row *Resume · Shuffle · My List · Trailer · More*; tabs, then the row (no season line) | 0 |
| `tv-s1-02-right-to-shuffle` | Shuffle, hero unfolded | 1 (Right) |
| `tv-s1-03-down-to-the-season-tab` | Season 2 ▾, folded | 1 (Down) |
| `tv-s1-04-down-to-up-next` | the UP NEXT card S02E03, folded | 2 |
| `tv-s1-05-season-list-open` | the season list, Season 2 focused | 2 (Down, OK) |
| `tv-s1-06-details` | the Details tab; *10 of 14 episodes watched* (FR-9) carries the total | 2 (Down, Right) |
| `tv-s1-07-one-season-lundin` | Lundin og vinir (13 episodes): Shuffle focused in the row, the first tab reads *Episodes* | 1 |
| `tv-s1-08-one-season-lundin-episodes-tab` | the Episodes tab, the row right under it | 1 |
| `tv-s1-09-six-episodes-no-shuffle` | an invented 6-episode series: *Resume · S01E04 · 22 min left · My List · More*, no Shuffle | 0 |
| `tv-s1-10-surprise-trailer-in-more` | Surprise me: *Resume · Another one · Shuffle · My List · More*; Trailer has moved into More | 0 |
| `tv-s1-11-surprise-more-open` | More open: **Trailer** first, then *Remove from Continue Watching* | 5 (Right ×4, OK) |
| `tv-s1-12-surprise-six-buttons-not-this` | the six-button row this avoids: it ends at 1852 px, past the gutter (red rule at 1824) | 0 |
| `tv-s1-13-faroese` / `-14-danish` | Shuffle focused; the row ends at 1584 / 1591 px | 1 |
| `tv-s1-15-surprise-faroese` / `-16-surprise-danish` | the widest rows: 1636 / 1614 px | 0 |
| `tv-s1-17-noir` | Shuffle focused in noir (amber primary and tab bar) | 1 |
| `tv-s2-01-opened` | S2: *Season 2 ▾ · Details · Cast & Crew · More Like This \| Shuffle* | 0 |
| `tv-s2-02-season-tab` | Season 2 ▾, folded, the row right under the tabs | 1 |
| `tv-s2-03-shuffle-more-like-this-open` | Shuffle at the end of the walk, More Like This open under it | 5 |
| `tv-s0-01-opened` | S0 = round 5's `tv-b-01` | 0 |
| `tv-s0-02-up-from-up-next-to-shuffle` | Up from the UP NEXT card → Shuffle at the season line's far right | 3 |

Sheets: `tv-s1-presses` (7 strips, including Lundin og vinir), `tv-s0-presses`, `tv-s2-presses`,
`tv-today-presses`, and the two comparison sheets. The folded hero (FR-11) is drawn whenever focus is
below the buttons.

## The Surprise me page

With a trailer, the row would have six buttons. In English the six end at 1852 px, past the gutter
(`tv-s1-12`), so something has to give. **I agree with moving Trailer into More**, as the phone already
does (FR-18):
- it is the one button that appears only sometimes and does not play the title;
- More is already in the row on this page, because a Surprise me pick in Continue Watching has its
  Continue Watching item there.

On a Surprise me page **with no Continue Watching item**, More would hold Trailer alone. I would still
keep it as More rather than turn it into a Trailer button: the row is then five buttons, and its place
does not change between pages. That case is not drawn, so it is open below.

I would not drop **Another one** (it is why this page exists) or **My List** (FR-4: always a word).

## The spec lines S1 would amend

- **FR-4:** the buttons stay at most five, and their order becomes *the primary · Another one (Surprise
  me only) · **Shuffle** (R343 FR-5's condition: 9+ counted episodes, never newest-first) · My List ·
  Trailer · More*. Add: when Another one, Shuffle and a trailer are all present, Trailer moves into More
  as its first row (glyph and `action.trailer`), and More is then drawn even on a series with no
  Continue Watching item. The More panel follows the DEB-10680 amendment (it starts at More's left edge).
- **FR-7:** item 1 (the season line) is not drawn on the TV, so the tab's content is the episode row,
  then the toggles. The focus rules go: Down from the Episodes / Season 2 ▾ tab enters the row (UP NEXT
  card, else the first card), and Up from **any** card returns to the tab. The DEB-10666 amendment
  (Shuffle above the last card on screen) and the DEB-10700 amendment (Left from Shuffle) no longer apply
  on the TV. The phone keeps its line (FR-19), so FR-7 item 1 needs a TV/phone split.
- **FR-8:** the season control is the first tab (this is round 5's B amendment, and it carries over). Its
  list rows still show *{w} of {n} watched*, which is now the only place the TV shows the count for one season.
- **FR-15:** the paths become: primary → Right → Shuffle; primary → Down → Season 2 ▾ → Down → UP NEXT →
  Up → the tab → Up → primary; Shuffle → Down → the open tab → Up → Shuffle; a one-season series of 13:
  primary → Right → Shuffle, then Down → Episodes → Down → the row's entry card → Up → Episodes; a series
  of 6: no Shuffle in the row. The DEB-10666 paths are dropped.
- **R343 FR-5:** on the TV, Shuffle is a hero button with its glyph and word, second in the row (third on
  a Surprise me page), and no longer a pill on the season line. Its condition is unchanged. The phone keeps
  its season-line icon (FR-19), and the Samsung app still has no Shuffle (FR-14).
- Also touched: **FR-17**: Shuffle speaks as a button, *Shuffle*, as it does today.

B's own amendments from round 5 still apply under every option: FR-5, FR-8, FR-17's
`detail.season_tab_a11y`, and FR-15.

## Measured from the DOM (`measure.mjs`)

- **Smallest text:** 22 px (the age badge, IMDb, *UP NEXT*, Details labels), as in round 5. Everything you act on is 26 px or more, and the button labels are 28 px in all three languages.
- **Smallest target:** 206 × 56 (the Watched toggle).
- **Outside the gutter:** nothing focused and no panel. The six-button row is the comparison frame; it
  ends at 1852 px and is marked.
- **Contrast:** the primary's label on the accent is 4.96 : 1 and *UP NEXT* is 4.96 : 1 (both round 5's).
  Focus faces measure 11.7–17.8 : 1. A focused tab measures 3.59 : 1 because the sampler's band lands on
  the accent bar; this is the same face round 2 measured.

## Departures and things seen only in the PNGs

- **The More panel was drawn on the wrong edge.** Round 5's kit still anchored it to More's right edge,
  and my first render showed it hanging over the synopsis. That is the case the 2026-12-26 amendment
  (DEB-10680) fixed. This round places it from More's left edge, moved left only to stay in the gutter.
  On the Surprise me page that is 1236–1824 px.
- **S2 has no season line either**, so S1 and S2 differ only in where Shuffle is. S2's Shuffle sits right
  after the last tab, past a divider, not at the screen's far right edge. The press count is the same
  either way.
- **In the Danish and Faroese frames the synopsis stays in English.** It is metadata, not UI.
- The invented six-episode series is *Bátasmiðjan*. All its names are invented.

## Open, for Bárður

1. **The option.** I recommend S1.
2. **Down from Shuffle → the open tab.** My answer is above: it is not a jump. Confirm with the owner if
   he wants to see it.
3. **A Surprise me page with a trailer but no Continue Watching item:** More holding only Trailer, as I
   propose, or a Trailer button with no More?
4. **Round 5's table:** B's way up is 3 presses, not 2, at the row's opening scroll (see above). This
   matters if the owner already picked B partly on that number.

## Files

- **New:**
  - `ts-data.js` (the six-episode series)
  - `ts-round.css` (S1/S2 spacing, S2's divider, canvas)
  - `ts-frames.js` (frames, paths, table, the More panel placement)
  - `frames.html`, `strips.html`, `measure.mjs` (round 5's, re-pointed)
- **Forked:** `ts-kit.js` is round 5's `tn-kit.js`; its header lists the three R6 changes.
- **Copied unchanged** from round 5 (`eb5ba25c2`), so this round survives round 5's pruning:
  `tp-data.js`, `tp-round.css`, `tn-data.js`, `tn-round.css`.
- **Linked, not copied:** `ravilo.css`, `flags.css`, `ravilo-data.js`.
- Nothing in this round's inputs was a `STATUS.md`, a spec, a script or a `CLAUDE.md`.
- **Render:**
  - `frames.html`: `--viewport 1920x1080 --all '#frames > .tp-frame'`
  - `strips.html`: `--viewport 5200x1400 --all '.tn-sheet'`
  - both with `--prefix title-page-shuffle-`

> **Pruned at adoption, 2026-12-26.** The owner picked round 5's settled notes and phone P1, and round 6's
> S1. They were promoted by hand into `design/ravilo/ravilo.css` and `design/ravilo/mobile/ravilo-phone.css`
> in `c82b48988`, under the page's own `d*` / `ep-*` names. Round 5's A and A + B, P2's zones, and
> round 6's S0 and S2 were not promoted. Every source file and PNG this report names was removed, as
> `PROCESS.md`'s *The archive and the prune at adoption* says. **Read any of them from commit `1e1f81fd5`.**
