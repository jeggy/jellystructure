# Search also finds what you can request — where the Request group sits

Task: DEB-8443. Brief from Bárður; source `specs/ravilo/requirements/search-also-finds-what-you-can-request.md`
(`b7f4e3eb0`). A **product design round**: everything drawn is invented stand-in data and nothing
comes from the library.

Read `Search Also Finds What You Can Request - Directions.html` for the directions themselves. This
file is what a reader needs that the directions doc does not carry: how the round was built, what it
found that nobody asked it to look for, and what it is leaving open.

## Recommendation in one line

**Option C — the library's title grid stops at one row, with its own *See all titles* cell, and the
Request group sits under it.** It is the only direction that is both library-first and inside three
Down presses for every ordinary query. The brief's lean (A) is over three presses in three of seven
cases.

## How it is built

- `sr-data.js` — every title, year, genre, rating, badge, string, column count and option in one
  place. PROCESS.md's "derive every number in every picture from one array": the three directions
  differ in exactly two fields of `OPTIONS`, and both the press ladder and every frame read the
  same `titleGrid()` and `requestRow()`, so no two pictures in this round can disagree about what
  the page drew.
- `sr-kit.js` — the three surfaces' markup.
- `frames.html` — one parameterised document (`?s=`, `&opt=`, `&set=`, `&lang=`). The **surface is
  the parameter that matters**, because it selects the stylesheet: the TV and phone stylesheets
  declare the same token names with different values and both carry bare `html, body` and `:root`
  rules, so loading two at once would blend two systems. One surface per render run.
- `search-request.css` — canvas furniture and the `.sr-fail` block only; it always loads last.
- 29 PNGs, rendered with `scripts/render-design.sh` in Docker, every one looked at magnified.

**The brief's CSP instruction is stale and was not followed.** It says `ravilo.css`'s Google Fonts
`@import` breaks `render-design.sh` for TV frames unless `frames.html` carries a `file:`-only CSP.
That was true of the rounds before DEB-2922; the script now answers that `@import` from
`design/app/fonts/` itself, and PROCESS.md says so explicitly. This round carries **no CSP meta**,
and every render completed with no off-host request. PROCESS.md wins over the brief on the lane.

## What the round found that the brief did not ask for

### 1 · The lean does not hold FR-5, and the gap is not in the brief's own queries

The brief's queries ("lantern", "night") match no genre and no person, so they exercise only the
easiest case. The page's D-pad order is DEB-5842 FR-5's — field → genre chips → People row → the
title grid, one Down per group and **one Down per drawn row** of the grid. Put a genre chip row in
front and option A is at 4 presses with a three-row grid; put a People row in as well and it is at
5. The ladder (`search-request-press-ladder.png`) draws all seven combinations against all three
directions. Only **B** is inside three everywhere; **C** fails only when a query matches a genre
*and* a person *and* titles together.

This also separates two readings of FR-5 that the spec's wording runs together. "However many
library titles the search found" is an **invariance** claim, and C satisfies it exactly — one drawn
row is one press whether the library returned 3 titles or 14. "At most three Down presses" is an
**absolute** bound, and only B satisfies that in every combination. A satisfies neither.

### 2 · Option B's real cost is labelling, not order, and only the pictures show it

The library's count line ("3 results") has no heading of its own, because on today's page the titles
are the default content and only a named group gets a heading. Draw the Request group above the grid
and that count line ends up sitting directly on top of request tiles, with the library's own results
below it unlabelled. On the phone (`search-request-b-phone-lantern.png`) the viewer reads "3 results"
over three titles that are not in the library. In B's failed state
(`search-request-b-phone-failed.png`) it is three deep: the count, the failure line, then three
unnamed posters.

Fixable — the titles would need a heading when the Request group is above them — but that is a
change to DEB-5842's page, which this brief fences off. **Bárður's call, not this round's.**

### 3 · The failed state's heading argued with its own line — fixed

The first render drew *Available to request* directly above *Couldn't check what you can request.*
The heading asserts the thing the line below says it could not establish; at three metres they read
as one self-contradicting sentence. FR-4 asks for "one line in the group's place", and the group's
place includes its heading. **The failed state now draws no heading**, on all three surfaces.

Doing it exposed a second defect in the same edit: the phone's failure styling was keyed off
`.sr-ph-head + .sr-fail`, an adjacent-sibling selector that stops matching the moment the heading is
gone. Rescoped to `.sr-phone .sr-fail`.

### 4 · *Try again* was under the touch floor on the phone — fixed

The round measures that button out of its own rendered frame after layout and writes the figure into
the band, which is the only reason anyone saw it: at 9 px of vertical padding it rendered **35 dp**
tall, under the 46 dp floor. It now declares `min-height: 46px` and the band reads **102 × 46 dp —
clears the 46 dp touch floor**. A padding alone could not be trusted, because the line box moves with
the language.

### 5 · Two band notes were asserting numbers the pictures contradicted — both now derived

- The desktop band said "six fit at 1280" while the frame drew five cells. It now reads
  `SURFACE.desk.cols` out of the data.
- The strings study said "Danish is the longest in two of the four and English in one … 42
  characters". The Danish failure line is **43** characters, and **Faroese** — not English or Danish
  — is longest in the fourth string. The sentence had been written to make a point about the
  "Faroese always wins" assumption and then not checked against the data underneath it. The tally and
  the longest string are now counted in the frame.

  A further claim in the same note — that the longest string wraps the failure block to two rows at
  412 dp — was also wrong, and the Danish phone frame was rendered to check it rather than to
  illustrate it. The line fits on one line in all three languages; what puts the block on two rows is
  *Try again* wrapping below it.

## Assumptions, recorded rather than invented away

- **The *Fetching* badge's amount.** The brief names *Lanternfall 2* as "downloading", but the
  shipped badge is `acq.fetching` = "Fetching · {amount}" and the brief names no amount. **42 % is
  this round's assumption.** Nothing else in the round depends on the figure.
- **`rating` is carried as a string.** The shipped `requestSubline` interpolates a Kotlin `Double`,
  so 8.0 reaches the tile as "8.0"; JavaScript prints the same literal as "8". The first render put
  "★8" in a picture the Compose port would draw "★8.0".
- **One skin.** Aurora, the TV default. The placement question is a layout question and holds in all
  five.
- **No count on the Request group's *See all* cell.** `.tile.seeall`'s `.sa-n` means "this many
  more", which is right for the capped title grid; the Request group's *See all* opens the request
  search screen, whose length is whatever that service returns and never a number this page knows.
  The first render printed the group's own total there and it read as "4 more" beside four tiles that
  were all of them.

## Where the mockup and the shipped app disagree

`design/ravilo/ravilo.css`'s own request tile (`.rtile` / `.rstat`) puts the acquisition status in
the **subline**, with a pulsing dot and a spinner. The shipped Compose `RequestTile` puts it on the
**poster** as `episodeBadge`. The brief says the tile is `RequestTile`, so these pictures draw the
shipped form. **Reported, not fixed in either file** — a mockup that disagrees with the app is
information, and reconciling it is not this round's job.

## Nothing was dropped from the inputs

No `STATUS.md`, nothing under `specs/research-reports/`, nothing under `scripts/`, no `CLAUDE.md`
turned up in this round's inputs, so there was nothing to drop. No phase number and no task id
appears in any drawing. No library title, filename, host, address or key appears anywhere; every
title is the brief's invented stand-in and every poster is a CSS gradient, so the render makes no
network request and there is no image that could be mistaken for a real poster.

## Still open for Bárður

1. **Decision 1 is the owner's pick**, and the pictures go to him with C recommended. If "at most
   three, no exception" is the hard reading of FR-5, B is the only drawn direction that holds it, and
   its labelling defect comes with it.
2. **The genres + people + titles combination** is inside no library-first direction. Closing it
   means changing DEB-5842's page — out of this brief.
3. **Danish and Faroese are drafts** and need the review pass DEB-5836's got.
4. **The string keys** suggested in the directions doc are a suggestion; the keys are Sjúrður's.
