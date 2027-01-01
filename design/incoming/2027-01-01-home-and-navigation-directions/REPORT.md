# Home and the navigation on the TV — three directions

A pick-a-direction round. TV only, the 1920×1080 stage (960×540 dp, 1 dp = 2 px), aurora unless a frame
says otherwise. The picked direction gets every Home state, the phone and the desktop in round 2; the other
pages get round 3.

- **42 PNGs** in `png/`, named `home-and-navigation-directions-<today|A|B|C>-<nn>-<state>.png`: the two
  *today* frames, then 13 per direction (the brief's ten states, noir, the Samsung floor, Screen scale
  85 %), and one more for C (`C-14-backdrop-loading`, the state the brief asked C to say).
- **Sources:** `frames.html` (every frame), `hn-data.js` (every number and string), `hn-kit.js` (builds the
  frames; Home is a list of bands laid out from the server's order and scrolled to the focused band, so
  *how many rows fit* is measured, not drawn), `hn-round.css` (links `../../ravilo/ravilo.css`, copies
  nothing), `measure.mjs` (the numbers below), `Home and Navigation - Directions.html` (the page to read).
- **Render:** `scripts/render-design.sh --html …/frames.html --viewport 1920x1080 --all .fr --prefix
  home-and-navigation-directions-`, twice: `--query '?skip=scale-85'`, then `--query
  '?has=scale-85&ts=1.088'` (the 85 % frames zoom the layout to 0.85 and raise the root text size so text
  lands at 0.925).
- **The corpus is read, not copied.** `frames.html` loads `ravilo-data.js` and `ravilo-livetv-data.js`
  unchanged, with `Date.now` pinned to 2027-01-01 20:00 UTC: the five first hero picks, Continue Watching,
  the rows, the channels rail (`studios`), `config.livetv` (On now after Continue Watching) and the On now
  programmes. Coming Soon takes only the `upcoming` entries whose titles are already in those sets. The
  now-playing pill says *Now playing* without a track: the brief named no music stand-in, so none was
  invented.
- **Focus is the decided look** (FR-1, FR-13), in one block at the foot of `hn-round.css`: a control fills
  with the theme's `focusRing` (aurora `#8e82ff`, noir `#ffcf6b`), label `#0a0c13`, ×1.05; rows and menu
  rows fill without growth; a picture takes one 6 px (3 dp) `focusRing` line flush inside and grows ×1.10;
  a primary rests on the dim accent, a secondary on text at 14 %, no edge at rest. Checked at 4× on a tile
  and a rail row: one edge, never two.
- **Dropped from the inputs:** nothing. No `STATUS.md`, nothing under `specs/` or `scripts/`.
- **Annotations** are yellow mono boxes with *NOTE* in them. They are design notes on the frame, not UI. The
  brief asked a direction that hides the header to say so on its own frame: B does, on `B-01`.

## The three directions, in one line each

- **A · A calmer top bar** (Bárður's lean, and mine). The bar keeps its place and loses its weight: the
  mark without the wordmark, Search as an icon *before* Home, five tabs (*Home · Movies · Series · My List
  · Discover*) in one weight, the clock and the avatar. The hero is the title page's lean hero plus *Play /
  Resume · More Info*. Rows stay rows, with the title page's card captions. **Gives:** Search 3 presses from
  opening (today 6), My List 5 (today 9), play the hero 1 (today 2); every other path as today; the
  smallest build; Samsung follows. **Costs:** the least new; a sixth item in the bar.
- **B · A side rail.** A 72 dp icon rail on the left that opens to 300 dp with words when focus enters it;
  Search, My List and the profile live in it, the clock stands alone top-right, the hero runs to the top.
  **Gives:** the same short paths as A, a shape the desktop's 84 dp rail already has. **Costs:** the
  navigation's words show only while focus is in the rail — *this hides the header while browsing*, which
  the owner did not pick on DEB-3964 (said on `B-01`); Left at the start of every row on every TV page now
  opens the rail (`right-at-the-end-of-a-row-stays.md` and R350's paths change); the hero can no longer page
  back with Left; Samsung needs the rail built in its own DOM; a five-column grid keeps only 82 px of right
  gutter.
- **C · The picture follows focus.** No carousel. The top of Home is always the focused title — its
  backdrop full-bleed, its logo, one meta line (with the resume line on a Continue Watching tile) and two
  lines of synopsis — after the 170 ms settle. The rows sit below, pictures only. A's bar, Slim, on every
  screen. The hero picks become the first row, *Featured*, and the first pick is the picture on opening.
  **Gives:** the calmest Home; a tile says what it is without opening it. **Costs:** about one row on
  screen (today ≈ 1.7; said on `C-01`); a backdrop load on every settled focus move; the carousel's advance
  is gone; playing the hero is 2 presses, as today; one new string; two wire additions (below).

**My recommendation: A.** It is the only direction that is cheaper on every path the brief counted and costs
nothing the owner has already declined. B's shortest paths are A's paths, bought with a hidden header and a
new focus map on every page. C is the most beautiful still frame, but it is also the Home that shows the
least when you *do not know what to watch*, which is the owner's test (DEB-3964). C's idea is not lost with
A: today's `rowOpen` focus detail is the same picture made optional, and it stays an admin setting.

No fourth direction: I tried none that beat these.

## What each frame shows

| # | State | Today | A | B | C |
|---|---|---|---|---|---|
| 1 | Home just opened | T1: the hero, no focus mark (R374), the dots' countdown | focus on *Resume* (the hero pick is in Continue Watching) | the same, rail collapsed | focus on the first *Featured* tile; the top is that pick |
| 2 | 2nd Continue Watching tile | — | Slim bar, the title-page card caption (*S1 E4 · 22 min left*) | the same, under the clock | the top shows *Nordvest* with its resume line; no captions |
| 3 | 2nd tile of the 4th row | T2 is the 3rd row (On now) | ≈ 1.6 rows | ≈ 1.6 rows, no bar | exactly one poster row |
| 4 | Focus on *Movies* | — | Back → Up → Right | Left → Left (rail opens on Home) → Down | Back → Up → Right |
| 5 | Movies grid, 2nd row | — | Slim bar, *Movies* current | rail collapsed, *Movies* current; 5 columns at a 24 px gap | A's |
| 6 | Discover · Coming Soon | — | bar (Standard) → segment chips → cards | chips at the top beside the clock | Slim bar → chips → cards |
| 7 | The profile place | — | avatar menu: *Switch profile · Settings · Sign out* | rail open, a menu beside the profile row | A's |
| 8 | Music playing | — | *Now playing* pill before the clock | an equaliser item above the profile in the rail | A's |
| 9 | A new viewer | — | hero says *Play*, then Newly Added Movies | the same | *Featured* then Newly Added Movies |
| 10 | Back from the 4th row | — | see *Back* below | see *Back* | see *Back* |
| 11–13 | noir · Samsung floor · 85 % | — | drawn | drawn | drawn |

The fourth row is *Newly Added Movies* in every direction: the server's order is channels, Continue Watching,
On now (`after-continue`), then the poster rows. C puts *Featured* above the channels, so it is C's fifth band;
the counts below start from C's opening focus on *Featured*.

## The press ladder

Every press from Home just opened, the acting OK included. Today and C open with focus on the hero or the first
tile; A and B on *Play/Resume*.

| Task | Today | A | B | C |
|---|---|---|---|---|
| Search | 6 | **3** | **3** | **3** |
| My List | 9 | **5** | **5** | **5** |
| Movies | 3 | 3 | 3 | 3 |
| Settings | 10 | 9 | 9 | 9 |
| The 2nd tile of the 4th row | 5 | 5 | 5 | 5 |
| Back to the top (from there) | 1 | 1 | 1 | 1 |
| Play the hero | 2 | **1** | **1** | 2 |

The paths, so the counts can be checked:

- **Today** — Up from the hero lands on the *Home* tab (I assumed the current tab, as the bar's focus
  restorer suggests); Right walks *Movies · Series · Discover · Search · avatar*. The avatar menu opens on
  *Switch profile*; My List is one Down, Settings two. Down from the hero walks the bands one at a time and
  lands on a row's first tile. OK on the hero opens the title page, whose focus opens on *Play*.
- **A** — Up from either hero button lands on *Home*; Left is *Search*; Right walks *Movies · Series · My
  List · Discover · avatar* (the clock is not a stop; the now-playing pill joins between Discover and the
  clock while music plays). The menu loses My List, so Settings is one Down. On the hero, Left/Right move
  between *Play* and *More Info*; Right past *More Info* pages the carousel forward, Left past *Play* pages it
  back. Down from either button goes to the first band.
- **B** — Left from *Play*, or from the first tile of any row, opens the rail with focus on the current page;
  Up/Down walk *Search · Home · Movies · Series · My List · Discover*, then the profile at the foot. Right or
  Back closes it where it was. The profile row opens its menu beside it, on *Switch profile*.
- **C** — Up from the first row reaches the bar on *Home*, then as A. OK on a tile opens the title page.

## Back

- **Today** (`HomeScreen.kt`, `backToTopOnBack`, R55): a scrolled Home animates to the top and focuses the
  hero (the bar when there is no hero); at the top Back falls through to `RaviloApp`'s pop/exit.
- **A:** the same, focus on *Play*. A second Back leaves Home, as today.
- **B:** the first Back goes to the top, focus on *Play*; a second opens the rail on *Home*; a third leaves
  Home. One more press to leave, and a harder accidental exit.
- **C:** the first Back glides the rows back to *Featured*, focus on its first tile, the top on that pick; a
  second leaves Home.

## What carries to the phone and the desktop (round 2)

- **A.** Free: the lean hero with *Play · More Info* (the phone's hero card and the desktop's hero take the
  same words and the same two buttons), the row title, the card caption and the Continue Watching card
  (shared `ravilo-ui` tiles). Needs its own drawing: the phone's bottom bar has *Library*, not *My List*, so
  *My List as a tab* is a TV answer that the phone would have to ask again; the desktop sidebar already has My
  List and keeps its shape.
- **B.** Free on the desktop: it is the desktop's 84 dp rail (R337) brought to the TV, so the two could share
  one drawing. Needs its own drawing: the phone keeps its bottom bar; nothing of the rail carries there.
- **C.** Needs its own drawing on both. A phone has no focus to follow, so its top would have to be the first
  pick or a carousel again; the desktop's hover is not reliable enough to drive the picture. Only the
  *Featured* row and the caption-free rows carry.

## What is not on the wire

- **A, B:** nothing new. The hero item is a `MediaCard`, which already carries `progress_pct` (Resume versus
  Play), `rating`, `year`, `genre` and `quality_badge`; the hero carries `logo_url` and `synopsis`. My List is
  an existing page.
- **C:** two additions, both additive. (1) **`logo_url` and `logo_ink` on `MediaCard`** (or on
  `FocusDetailFacts`): a row tile has no logo today, and C's top draws one. Without it the top sets the title
  as text, as today's hero does when it has no logo (every logo in these frames is a typographic stand-in). (2) **`focus_detail` on every Home
  tile whatever the admin's *Focus detail* setting**: C's top reads `overview`, `genres` and the rating badge
  from it. A server behaviour change, no retyped field. The hero picks as a row need nothing new: the same
  `Hero` list drawn as tiles.

## Motion

All on `transform` and `opacity`, never `transition: all`; nothing springs.

| What moves | How | Reduced motion |
|---|---|---|
| A focus move (every direction) | the face fills in 150 ms on cubic-bezier(.2,.7,.2,1), the label switches at 75 ms, growth 1.05 / 1.10 in the same 150 ms | jumps to its end value (the fill and the growth stay) |
| A row scroll, Back to the top | 320 ms ease-out | a cut |
| A's bar, Standard → Slim | 220 ms: the items scale to 0.87 and the page colour fades in behind them over 180 ms; back at the top the reverse | a cut |
| A/B hero advance | every 7 s: a 600 ms crossfade of the picture, the words fade out in 150 ms and in over 250 ms; the 1.0 → 1.05 drift runs linearly across the 7 s; the current dot fills as a countdown | the hero holds: no advance, no drift, a change is a cut |
| B rail opens / closes | 200 ms: the words slide 24 px and fade in from 50 ms; the page scrim fades in 200 ms. Closing 160 ms | a cut |
| C's top | after the 170 ms settle the words crossfade in 180 ms; the picture crossfades in 400 ms once it has loaded | both are cuts |
| C, backdrop still loading (`C-14`) | the words change at once; the last picture dims to 45 % over 200 ms and holds until the new one arrives; after 1.2 s with nothing the page's own background, lit faintly in the accent, stands in | a cut to the dimmed picture |

C's backdrop cost: the TV's title-page push already drew at half rate (DEB-9899). C asks for one decode per
settled focus move; prefetching the two neighbours of the focused tile hides most of it while walking a row,
and none of it when jumping rows.

## The Samsung floor (frames 12)

Every frame uses flex with margins (no `gap`), linear gradients and `transform`; no CSS grid, no blur, no
`mask`, no `backdrop-filter`. The pictures' stand-in silhouettes use `clip-path`, which is artwork in the
mockup, not UI. Samsung has no Discover, so each direction's floor frame draws Samsung's own set: A is *Search ·
Home · Movies · Series · My List*, the clock (new on Samsung) and the avatar; B's rail has the same items; C is A's
bar. B's rail opens as a width change with no animation on Samsung, and it is a new piece of the Tizen DOM.

## Accessibility

**Contrast** (`measure.mjs`, worst pixel under each run of text, text unpainted, the notes skipped):

| Frame | Dimmest UI text | Ratio |
|---|---|---|
| today T1 | the clock, 22 px `ink-soft` on the bright top of the backdrop | **1.60 : 1 — shipped gap** |
| today T1 | the kicker, 22 px accent | **2.24 : 1 — shipped gap** |
| A-01 | the clock, 26 px | 4.55 : 1 |
| A-01 | the synopsis, 28 px | 5.58 : 1 |
| A-11 noir | the clock | 5.32 : 1 |
| B-01 | the synopsis | 5.50 : 1 |
| B-04 | *Movies* on the face | 6.31 : 1 |
| C-01 | the synopsis | 6.59 : 1 |
| C-02 | On now's channel plate *KVF Sport* | 7.73 : 1 |
| C-14 | the clock | 9.27 : 1 |
| all | the avatar's initials, now `#0a0c13` | 5.51–5.64 : 1 (white was 2.50 : 1 on the gradient's light end — a shipped gap) |

The titles printed inside the stand-in posters (4.0–4.8 : 1) are the artwork, not UI. The first render failed
here — the clock at 1.65 and A's tabs at 2.5 over the bright top of the picture, B's synopsis at 2.8 — and the
top and left scrims were deepened until every run cleared 4.5.

Focus (token maths): the label on the face 6.31 : 1 aurora, 13.39 noir; the face against the page 6.31 / 13.73;
the face against the dim accent a *selected* item rests on (*Home* in B's rail, *Coming Soon*) 3.54 / 4.30;
white on the dim accent 10.94 / 6.28.

**Sizes** (DOM, at 100 %): the smallest text is 20 px — the *4K* badge and the *New Season* ribbon, badges at
the floor; captions are 22 px; everything read to act is 24 px or more (Slim tabs 24, tabs 26, buttons and
menus 28). At 85 % the smallest is 18.5 px (the ribbon), which is the setting working. Smallest targets: A's
Search 60 px (52 Slim), B's rail items 76 px, chips 60 px. *Today's* caption subtitle is 28 px in `ink-dim` —
a shipped gap the round does not copy.

**Names:** Search `nav.search` *Search / Søg / Leita*; the avatar `nav.profile` *Profile / Profil / Vangi*, with
the viewer's name; B's rail items take their tab names (`nav.*`); the now-playing pill `tvmusic.now_playing`
*Now playing*; the brand mark is decorative and not a stop. **Reading order:** A and C — bar left to right,
hero (logo, meta, synopsis, buttons), then each row title and its tiles; B — the rail top to bottom, the
clock, then as A.

## Words

One new string, C only:

| Key | en | da | fo |
|---|---|---|---|
| `home.featured` (new) | Featured | Udvalgt | Úrval |

Everything else is shipped: `nav.my_list` *My List / Min liste / Mín listi* (as a tab), `action.more_info`
*More Info / Mere info / Meira kunning*, `action.resume`, `action.play`, `pm.*`, `seg.*`, `row.continue`,
`livetv.on_now`, `tvmusic.now_playing`. The brief wrote *More info*; the shipped string is *More Info* and wins.
The longest hero button label is Faroese *Meira kunning*; not drawn (skipped, below).

## States drawn and skipped

Drawn: the brief's ten per direction, noir, the Samsung floor, 85 %, and C's backdrop-loading. **Skipped:**
Danish and Faroese frames (strings listed above); midnight; loading and error for Home as a whole; offline; the
hero's reduced-motion rest (it is state 1 without the countdown pill); a hero with no logo; a long title in the
bar. Round 2 carries them for the picked direction.

## Open decisions (Bárður's leans, recorded; the pictures decide)

1. The direction — Bárður leans A; I recommend A.
2. My List as a tab on the TV — lean yes; A, B and C all draw it.
3. Buttons on the TV hero (*Play · More Info*) — lean yes; A and B draw them, C has no hero to put them on.
4. Ship the new Home behind a per-device *Experimental* setting first — lean yes. Not a picture question.

Noticed on the way, for Bárður: the brief lists *Cast* in the TV bar; `CastButton()` renders nothing on a TV (no
sender), and the house rule is that a TV never casts, so no frame draws it.
