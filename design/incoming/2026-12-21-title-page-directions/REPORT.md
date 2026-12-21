# The film and series page on the TV — three directions

A pick-a-direction round. TV only, the 1920×1080 stage, aurora unless a frame says otherwise. The
picked direction gets every state and the phone in round 2.

- **44 PNGs** in `png/`, named `title-page-directions-<today|A|B|C>-<nn>-<state>.png`, rendered with
  `scripts/render-design.sh --all .tp-frame` in Docker with no network: 2 *today* frames, then 14 per
  direction (the brief's ten states, noir, the Samsung floor, and the title's colour for the series in
  state 1 and the film in state 5).
- **Sources:** `frames.html` (every frame), `tp-data.js` (every number and string), `tp-kit.js` (builds the
  frames), `tp-round.css` (the round's CSS; links `../../ravilo/ravilo.css` and `../../flags.css`, copies
  neither), `measure.mjs` (the measurements below), `Title Page - Directions.html` (the page to read).
- **The corpus is read, not copied.** `frames.html` loads `design/ravilo/ravilo-data.js` unchanged and
  takes Nordvest's seasons, episodes, overviews, air dates and progress, cast, About, IMDb and next
  episode from it. It pins `Date.now` to 2026-12-21 12:00 UTC first, because the corpus computes the next
  air date (3 January) and *In your library since* from "now".
- **Focus is the white face, no ring**, in one block of `tp-round.css` (`FOCUS`). A resting edge is
  always an inset shadow that block removes, so two strokes cannot be drawn. A different pick on
  DEB-9778 is an edit to that block and a re-render.
- Nothing in the inputs was dropped: no `STATUS.md`, nothing under `specs/` or `scripts/`.

## The three directions, in one line each

- **A · A lean hero** (Bárður's lean, and mine). The page keeps its shape and its D-pad paths. The hero
  carries the logo, one meta line, two lines of synopsis and at most four buttons (five on a Surprise
  page). Everything else moves into a *Details* block under the episodes. **Gives:** the calmest first
  screen, every path but two as short as today's. **Costs:** marking an episode watched becomes a held
  key; opening a genre is one press longer.
- **B · Tabs under the hero.** The same hero; under it *Episodes · More Like This · Cast & Crew ·
  Details*, one tab's content at a time. **Gives:** a page that never scrolls past a screen and a half,
  and the page's whole shape visible on the first screen. **Costs:** the most presses of the three for
  another season (7) and for a genre (6), and Cast and Details look empty on a short title.
- **C · Two columns.** The hero as a column on the left with the buttons as a vertical list; on a series
  the right side is the season control and a list of episodes. **Gives:** five episodes on the first
  screen, long titles that fit, and the shortest path of all to a next episode (3) and to mark one
  watched (3, no held key). **Costs:** a new focus map on the page with the worst focus history, and
  another season is 8 presses for *Nordvest* and grows with the resume episode's place in its season.

## The press ladder

Every key press from the page opening, the acting OK included; a held OK counts as one press. Focus
opens on the primary button. Entering the episode row from above lands on the *UP NEXT* card — I
assumed today does this; if today lands on the first card, today's *same season* and *mark watched*
grow by the resume episode's index. *Reach Cast* is the first cast member in focus. B's tabs switch
when focused (see *Behaviour this round adds*).

**Nordvest** (2 seasons, resume S2 E3, in Continue Watching):

| Task | Today | A | B | C |
|---|---|---|---|---|
| Resume | 1 | 1 | 1 | 1 |
| Another episode, same season (S2 E4) | 4 | 4 | 5 | **3** |
| An episode of another season (S1 E1) | 5 | 5 | 7 | 8 |
| Mark one episode watched (S2 E3) | 4 | 5 (held) | 6 (held) | **3** |
| Add to My List | 2 | 2 | 2 | 2 |
| Play the trailer | 3 | 3 | 3 | 3 |
| Reach Cast | 4 | 4 | 4 | 5 |
| Open a genre | **3** | 4 | 6 | 5 |

**A one-season series** (8 episodes, so no season pills and no Shuffle — `hasPillRow` in
`SeriesDetailScreen.kt`; in Continue Watching):

| Task | Today | A | B | C |
|---|---|---|---|---|
| Resume | 1 | 1 | 1 | 1 |
| Another episode, same season | 3 | 3 | 4 | 3 |
| Another season | — | — | — | — |
| Mark one episode watched | 3 | 4 (held) | 5 (held) | 3 |
| Add to My List | 2 | 2 | 2 | 2 |
| Play the trailer | 3 | 3 | 3 | 3 |
| Reach Cast | 3 | 3 | 4 | 5 |
| Open a genre | 3 | 3 | 6 | 5 |

The paths, so the counts can be checked: **A** — Down → season pills → Down → the row → Down → genre
chips → Down → Cast. **B** — Down → tabs → Down → *Season 2 ▾* (Episodes tab) → Down → the row; Right
along the tabs. **C** — Right from any button → the *UP NEXT* row; Up and Down along the list; Up from
the first row → the season pills; Right from a row → its ✓; Down from the last button → genre chips →
Cast. C's *another season* walks up the list to the pills: for an episode resumed at E10 of 13 it is 15.
In C, a series that is not in Continue Watching has no *More*, which takes one press off Cast and genre.

## What each direction draws, and the decisions in it

**Shared by A, B and C**

- **The resume is said once, on the button** (open decision 2): *Resume · S2 E3 · 32 min left* with a
  progress line inside the button. Today's line 7 is gone. The *UP NEXT* ribbon stays on the card or
  row, because that is a different place.
- **One meta line** (open decision 4): year · age · IMDb · *2 seasons* or *1 h 52 min* · *4K HDR* last.
  Each piece is its own box, so it wraps by pieces (R307).
- **Genres, audio and subtitle flags and the watched count leave the hero** (open decision 3), into
  *Details*, which also holds About (R325). Languages are drawn as flag **and** name, because a flag
  alone at 26 dp was today's smallest reading task. The genre chips stay focusable (R221).
- **Buttons:** primary · *Another one* (Surprise only) · *My List* · *Trailer* · *More*. *More* holds a
  film's *Mark Watched* and the Continue Watching item; a series not in Continue Watching has no *More*
  at all (frame 9). The film's second *✓ Watched* chip in the meta line is gone with the button.
- **The synopsis is not a focus stop**; Up from the buttons goes to the top bar. Two lines fit every
  corpus synopsis; a longer one would open *Details* with its full text (not drawn).
- **A finished series** says *✓ All 14 episodes watched* once, where today's line 7 was, with the
  next-episode line beside it, and the primary reads *Start over · S1 E1*.
- **The next episode that has not aired** is a card at the end of the last season's row
  (*Coming 3 January*, not focusable) in A and B; in the finished state it is in the hero, as above.
- **Newest-first series** (no frame, as the brief asks): the *Newest first* pill and the state pill go
  on the status line under the meta line, where a finished series says its status — in all three.

**A · A lean hero** — the page's order is unchanged: hero → Episodes header (with *Season 2 · 2 of 6
watched*) → season pills with Shuffle last → the row → Details (genres, languages, count, About) →
Cast & Crew → More Like This. A film: hero → Details → Cast → More Like This.

**B · Tabs under the hero** — the season control is **one button, *Season 2 ▾*, that opens a short
list** (frame 3), with the season's count beside it and Shuffle at the line's right end. It does not
read as a second tab row: the tabs are words on an underline, the control is a filled pill, and there
is only one of it. It costs two presses over pills (open, choose). The page is hero → tabs → the open
tab; the hero folds to a band of picture with the title over the tabs once focus goes down.

**C · Two columns** — on a series the right column is a panel in the page's own background at 86 %
(R255), not black; on a film the right side stays the picture and More Like This peeks at the bottom.
**Marking an episode watched needs no held key:** each row ends in a ✓ reached with Right, which says
*Mark Watched* in words while it has focus (frame 4). It is a second stop per episode, as today's toggle
was, but it sits beside the row, not under it, so Down never lands on it — the trap R296 was written for
cannot happen. The still no longer carries its own ✓, so watched is said once per row.

## Open decision 1 — where marking one episode watched goes

- **A and B draw the lean:** hold OK on a card opens a two-row menu over that card — *Start over* ·
  *Mark Watched*, headed with the episode — and the other cards step back (frame 4). The hint *Hold OK
  for Start over and Mark Watched* shows under the row whenever a card has focus (frame 2).
- **Does the hint read?** At 26 px with *Hold OK* drawn as a key, yes — it is the only line under the
  row and it is there exactly when it applies. What it cannot fix: a held key is invisible until the
  hint is read, and nothing else on the TV teaches it. *Start over* uses the shipped `detail.start_over`
  rather than the brief's *Play from the start*, because the string exists.
- **The better place, where the layout allows it, is C's:** a ✓ at the row's end reached with Right. It
  needs no held key and no hint. It does not transfer to A or B: in a horizontal row Right already means
  the next card.

## Contrast

Measured by `measure.mjs` against the **worst pixel under each run of text**, with the text not painted,
text-shadow never counted. The lightest backdrop drawn is Nordvest's fog (around `#45669a`), and it sits
behind the logo and the meta line in every series hero.

| | aurora | midnight (measured, not drawn) | noir |
|---|---|---|---|
| Logo over the lightest backdrop | 10.77 (A) · 11.10 (B) · 12.88 (C) | 10.57 · 10.77 · 12.88 | 11.18 · 11.48 · 12.88 |
| Meta line over the lightest backdrop | 15.01 · 14.54 · 16.64 | 15.07 · 14.72 · 16.94 | 15.46 · 15.09 · 17.09 |
| Dimmest text in a state-1 frame | 4.96 *UP NEXT* (dark on the accent), all three | 7.92 – 8.51 *Shuffle* | 8.82 – 9.35 *Shuffle* |
| Label on the resting primary (dark ink, per fill) | 4.96 | 10.68 | 10.76 |
| The white focus face against what is around it | 12.04 – 17.81 | 17.25 – 17.72 | 17.21 – 17.70 |
| Dark label on the white face | 17.81 | 18.48 | 17.64 |

- In the title-colour frames the primary takes the title colour with dark ink: 6.05 on `#5b8def`, 7.86 on
  `#2fb89a`. White on either would fail (3.23, 2.49).
- **One fix the measurement made:** the finished series' next-episode line was `--ink-soft` and measured
  3.33 – 3.97 over the fog; it is now `--ink` and measures 6.66 – 7.82.
- **Shipped gap, not this round's:** today's primary is white on aurora's `#7b6ef0`, 3.94 (frames
  `today-01`, `today-06`).
- **State is never colour alone:** a selected season pill and the open tab carry a bar under the word as
  well as a fill or ink; watched is a ✓; *UP NEXT* is a word.

## Smallest text and smallest target, from the DOM

The top bar is not this round's and is drawn as `ravilo.css` ships it (21 px items, 19 px clock); it is
left out of these figures.

| | Smallest text | Under 26 px (caption only) | Smallest target |
|---|---|---|---|
| Today | **18 px** — *GENRES*, *AUDIO*, *SUBTITLES* labels; 20 px *IMDb*, age badge, flag `+1`; 22 px *▾ more*, *SURPRISE* | — | — |
| A | 22 px — age badge, *IMDb*, *4K HDR*, *SDH*, *UP NEXT*, the Details labels, About labels, episode runtime · date, a cast member's role | 24 px: the meta line in the scrolled header, the season count, *SURPRISE*, the menu's episode head | 130 × 60 (a genre chip) |
| B | 22 px, the same set | the same set | 130 × 60 |
| C | 22 px, the same set | the same set, and the one-line overview | 130 × 60 |

The round's own floor leaves the 92.5 % screen-scale margin in: 22 px for a caption (→ 20.35) and 26 px
for anything read to act (→ 24.05). Every button, pill, tab, chip, menu row, card title and cast name is
26 – 28 px. **One fix the measurement made:** a cast member's name, the label of a target, was 24 px; it
is 26. No focused control and no panel leaves the 96 px gutter in any frame (`measure.mjs` checks every
focused element and every panel; the first card of a row grows from its left edge for that reason).

## The Samsung floor

No frame uses `backdrop-filter`, `filter`, `mask` or CSS grid, and no flex container uses `gap`
(Chromium 84+): margins only, and About is `flex-wrap` at 50 %. The floor frames (12) therefore differ
from state 1 by rendering noise only — at most 27/255 in one channel, mean 0.1, from gradient
rasterisation. **Nothing in any direction needs what the floor lacks.** Caveat: the round's CSS uses
custom properties, which Chromium 47 lacks (49+); `wgt/screen.css` writes values out, as it already does.

## The title's colour, and what the white face does to it

With the white face in focus, **the accent leaves the first screen**: focus opens on the primary
button, so the one coloured fill turns white, and what is left in colour is a season pill's bar and a
ribbon (frames 1 and 11). The title-colour frames (13, 14) therefore carry the colour where nothing is in
focus: the resting faces of the other buttons and pills, a glow under the hero (a tint, not a scrim; the
scrim stays the page's background, R255), and the C panel. This is worth knowing on DEB-9778: under the
colour-fill focus, the primary would open in colour.

## Spec lines each direction would amend

| Line | A | B | C |
|---|---|---|---|
| **R307** genre said once; meta wraps by pieces | holds (the genre is in Details, never in the meta) | holds | holds |
| **R325 FR-1** About after the synopsis (after Episodes on a series) | holds; About is inside *Details* | **amend:** About is in the *Details* tab | holds, below the fold |
| **R343 FR-2** *Start over · S01E01* | **amend** the code to *S1 E1* (the direction's one code format) | same | same |
| **R343 FR-5** Shuffle last in the pill row after a divider | holds | **amend:** Shuffle at the right end of the season line | holds (pills at the top of the list) |
| **R343 FR-9** hero → Episodes header → pills → rail | holds; the header carries the season's count | **amend:** hero → tabs → season control + Shuffle → row | **amend:** hero column ‖ pills + Shuffle → list; Details, Cast, More Like This below |
| **R296 FR-1** Up from a Watched toggle to the card | **retire:** no toggle; held-OK menu | **retire**, same | **retire:** the ✓ is beside the row, not under it |
| **Continue Watching FR-6** `⋯` last, panel on the row's upper edge | **amend:** `⋯` becomes *More* with a word, holds the film's Mark Watched too; panel as specified | same | **amend** as A, and the panel opens to the right of the vertical list |
| **Newest-first FR-11/12** | the two pills on the status line under the meta | same | same |
| **R221** genre chips lead to the genre | holds (in Details) | holds (Details tab) | holds (below the fold) |
| The hero lines today's spec set draws (watched count, line 7, genre and flag rows, synopsis *▾ more*) | **amend**, whichever spec owns each line — I did not find the synopsis *▾ more*'s FR | same | same |

## Behaviour this round adds

- **A, B:** a held OK on an episode card (a long-press on the TV remote's OK). Nothing on the TV uses it
  today, so it needs key-down/up timing in the focus engine.
- **B:** tabs switch content on focus; the season list opens on OK and chooses on OK.
- **C:** Right from a button enters the episode list at the *UP NEXT* row; Left returns to the button it
  came from.

## What carries to the phone

- **A — most of it, for free:** the hero, the one meta line, the resume on the button, *More*, and the
  Details block are phone-shaped already. **Needs drawing:** four labelled buttons do not fit 412 dp
  (icon buttons with words beneath, or a second row); the held OK becomes a long-press, which a phone
  has natively.
- **B — the tabs carry well** (a tab row is native on a phone) and so does the season dropdown.
  **Needs drawing:** a tab row that scrolls at 412 dp, and the folded hero band.
- **C — the list carries, the columns do not.** A vertical episode list with a ✓ at the end of the row is
  a phone pattern; two columns are not. On a phone C collapses into A with C's list.

## Assumed by a frame, and not on the wire

- **The title's colour** (frames 13, 14). The brief names it as not on the wire.
- **Nothing else.** The quality badge, seasons count, runtime, per-season watched counts, each episode's
  progress, the next air date and the per-episode runtime are all on the wire; *32 min left* is the
  episode's runtime × its progress, as *71 min left* already is for a film (`action.resume_mins_left`).
- No frame needs a tagline.

## Words

`tp-data.js` holds every string. **Shipped** strings are used as shipped, with their da/fo where the
files have them: `action.play`, `action.resume`, `action.resume_mins_left`, `detail.start_over`,
`detail.another`, `nav.my_list`, `action.trailer`, `action.more`, `action.mark_watched`,
`action.watched`, `action.continue_remove`, `detail.kicker_surprise`, `detail.genres`, `session.audio`,
`browse.facet.subtitles`, `detail.episodes_watched`, `detail.all_watched`, `sonarr.next_ep`,
`detail.episodes`, `detail.season`, `detail.shuffle`, `player.up_next`, `about.*`, `detail.cast`,
`section.related`, `migrate.timeHourMin`, `up.runtime_min`, `nav.*`.

**New** — drafts; a native speaker checks da and fo:

| Key | en | da | fo |
|---|---|---|---|
| `detail.resume_episode` | {resume} · {code} · {n} min left | {resume} · {code} · {n} min tilbage | {resume} · {code} · {n} min eftir |
| `detail.ep_code` | S{s} E{e} | S{s} E{e} | S{s} P{e} *(Sesong / Partur — check)* |
| `detail.n_seasons` | {n} seasons | {n} sæsoner | {n} sesongir |
| `detail.season_n` | Season {n} | Sæson {n} | Sesong {n} |
| `detail.season_watched` | {w} of {n} watched | {w} af {n} set | {w} av {n} sædd |
| `detail.details` | Details | Detaljer | Smálutir |
| `detail.hold_ok_hint` | Hold OK for Start over and Mark Watched | Hold OK nede for Start forfra og Marker som set | Halt OK niðri fyri Byrja av nýggjum og Merk sum sætt |
| `detail.hold_ok` | Hold OK | Hold OK | Halt OK |
| `action.mark_unwatched` | Mark Unwatched | Marker som ikke set | Merk sum ikki sætt |
| `detail.next_episode_line` | {label} · {code} · {title} · {date} | *(same)* | *(same)* |
| `detail.coming_on` | Coming {date} | Kommer {date} | Kemur {date} |
| `detail.in_my_list` | In My List | På min liste | Í mínum lista |
| `player.badge_sdh` | SDH | SDH | SDH *(the player round's draft, same key)* |
| `detail.imdb_mark` | IMDb | IMDb | IMDb *(a wordmark; listed so it has a key)* |

Shipped strings with no da/fo yet, which this page now leans on harder: `detail.start_over`,
`detail.shuffle`, `action.more`, `action.continue_remove`, `player.up_next`, every `about.*`.

**Names:** every control in the three directions carries a word, so none is icon-only except C's ✓,
which is a switch named *Mark Watched* / *Mark Unwatched* (`action.mark_watched`,
`action.mark_unwatched`) and speaks its state. The ✓ on a still is an image named *Watched*. The IMDb
chip keeps `imdb.a11y`. **Reading order** is the visual order: kicker, title, meta, status, synopsis,
buttons, then the sections top to bottom (C: the column, then the list).

**Motion and its reduced variant:** focus scale (1.04 – 1.05, `transform` 150 ms) jumps to its end
value; the More panel, the held-OK menu and B's season list appear as a cut; B's tab content swaps as a
cut; a page scroll and C's list scroll jump. No resting frame differs under reduced motion, so none is
rendered twice.

## States drawn and skipped

**Drawn:** today 1 and 6; per direction, the brief's states 1 – 10, noir, the Samsung floor, and the
title's colour (series state 1, film state 5). Midnight is measured, not drawn.

**Skipped:** B's *More* panel (identical to A's, frame A-08); the *Newest first* pills (placement above;
the brief asks for no frame); loading, empty, error and offline; Danish and Faroese in a frame (the
strings are in the table, not drawn); the longest Faroese string in a button (the sparse title's long
name is drawn, frame 10); a synopsis longer than two lines and where its full text goes.

## What only the pictures and the measurement showed

Found by looking at a render or by `measure.mjs`, and fixed before this report:

1. The held-OK menu sat over the next card's title and let its own card's words show through it; it now
   names its episode, covers only its own card, and the other cards step back.
2. A CSS reset outranked the round's own margins and weights, so the synopsis sat on the meta line and
   the section heads were regular weight.
3. Episode stills took the corpus' random gradient per title, green and magenta beside a blue fjord;
   they now come from the series' own scene.
4. C showed watched twice on every row (on the still and on the ✓).
5. C's busiest film page pushed *SURPRISE* into the top bar.
6. The title-colour frames showed no colour at all — see *The title's colour* above.
7. B's scrolled page left the bottom half empty under Cast and Details; the hero now folds to a band of
   picture above the tabs.
8. A tab with nothing in it (the sparse title's *Cast & Crew*) was drawn, and its Details drew an empty
   column.
9. A focused cast member on B's Cast tab left the gutter (78 px); measured, then fixed.
10. The finished series' next-episode line was 3.33 : 1 over the fog; a cast name was 24 px.

## Open, for Bárður

1. **Which direction** — the owner's pick. My recommendation is **A**, for the reason in the brief: the
   largest cut to the first screen with the D-pad paths left as they are. If the owner likes C's list,
   C's row-end ✓ is worth taking into A's round 2 for the finished-series and long-season cases only if a
   list replaces the row — it does not fit a row.
2. **Held OK** (A, B) is new on the TV. Whether the focus engine can time a held OK on every remote,
   including the Samsung app's, is an engineering question I cannot answer from here.
3. **R343 FR-2's code format** (*S01E01* vs *S1 E1*): this round uses one format everywhere; the spec
   says the other.
4. **The accent under the white face** (above) — information for DEB-9778, not a decision for this round.
