# Small rows on an admin title page hold together

Task: DEB-8271

> Rannvá, 2026-12-11, the admin title page round (DEB-8246, `design/incoming/2026-12-11-admin-title-page-phone/REPORT.md`
> §7): *"Seen at phone width, not fixed here. Each is real, each is outside this round's question, and none is
> touched."* DEB-8242's spec lists them as non-goals and says each one is triaged separately. This spec covers the
> four that can be fixed without a drawing.

## Scope

Admin frontend only. It covers:
- a series' Seasons & episodes tab, its episode rows and its Overview (`MediaDetail.kt`);
- the album page's header and Tracks table (`MusicAlbum.kt`);
- the album, artist and audiobook pages' back row.

The CSS goes into `design/app/wf.css`, `detail.css`, `app.css` and `music.css`, and the guard lines into
`scripts/check-mobile-css.sh`. No backend, no wire, no Ravilo client.

The page is assumed to be as DEB-8242 left it (`an-admin-title-page-on-a-phone-uses-the-whole-width.md`, built in
`c084df79e`). Its FR-6 (desktop does not move) and FR-7 (no page scrolls sideways) still hold.

**What triage decided for each item in §7** (Bárður, 2026-12-12):

| §7 item | Decision |
|---|---|
| The album header at 375 px is about 700 px tall | Design round DEB-8292, then FR-7 and FR-12 |
| The album's Tracks table scrolls sideways without any sign that it does | Design round DEB-8292, then FR-8, plus FR-9 and FR-10 for two shipped defects the round found in the table |
| An episode row at phone width | Design round DEB-8292, then FR-11. The §7 frame drew an invented `.ep-row`, not the shipped `.ep-toggle-row`. The round measured the shipped row: it cuts off 3–5 of its parts at 375 px. |
| The season picker's `›` wraps onto a line of its own | FR-1 |
| `.ts-row`'s `.ago` in the light theme | FR-2 |
| The Series-language summary ends on a dangling `·` | FR-3 |
| The album's `‹ Library` is centred against a two-line crumb | FR-4 |
| Two banner buttons wrap at 375 px | No change. DEB-8242 FR-3 allows it: *"at 375 px two buttons may take two lines"*. |

**Drawing of record for FR-7 to FR-12:** `design/incoming/2026-12-12-album-and-episode-rows/` (DEB-8292,
`722a54cea`). `round.css` is the proposed CSS, and its closing build brief lists every inline `style=` the Kotlin has
to lose. Where the drawing and this spec differ, the spec wins. One difference matters: the round's `SHIP AS` lines
drop its scope classes, which would land the rules on every `.mu-pb`, every `.mu-tbl` and the multi-episode row.
This spec scopes each rule to its own element with a new class (`al-pb`, `al-trk`, `ep-one`).

**Owner's picks, 2026-12-13 (Decisions tab, bundle `ed65650b`), each the recommended option:**
- the album header is **C**, a thumbnail and a *Details* fold (FR-7);
- the Tracks table is a **row per track** (FR-8);
- the episode row takes **two lines** (FR-11);
- the album at 375 × 667 with a banner showing is **accepted** as out of reach (FR-12).

## Requirements

**FR-1 — The season stepper never splits.** In the season head of a series' Seasons & episodes tab, the three
stepper parts are `‹` (`#sp-prev`), the picker (the `position:relative` span that holds `#sp-btn` and `#sp-menu`) and
`›` (`#sp-next`). They are wrapped, in that order, in one `<span class="sp-group">`. The group does not wrap:

```css
.sp-group { display: inline-flex; align-items: center; gap: 12px; flex: none; }
```

This rule goes in `wf.css`, beside `.season-head`. When the season head does not fit on one line, the heading
(`#season-title`), the group and *Expand all issues* may each take a line of their own, but `‹`, the picker and `›`
always stay together on one line. The 12 px gap is the season head's own, so above 640 px the three parts sit exactly
where they sit today. No element id changes. The single-season head (no picker) is unchanged.

**FR-2 — The relative time in a timestamp row reads in the light theme.** `.ts-v .ago` is the *"· 3 weeks ago"* half
of a `.ts-row`, on the Timestamps card and the Newest-episode card. In the light theme it draws in `--ink-soft`:

```css
[data-theme="light"] .ts-v .ago { color: var(--ink-soft); }
```

This rule goes in `detail.css` beside `.ts-v .ago`, with a comment naming DEB-2921. The reason: in the light theme
`--ink-dim` is `rgba(15,17,26,.25)`, which reads about 1.75:1 on the card. `--ink-soft` reads about 5.9:1. This is
the rule DEB-2921 gave `.ep-added` (`detail.css`, after `.ep-added`), applied one class over, and like that rule it
leaves the dark theme byte-identical. The absolute date beside it stays `--ink`, so the two halves still read as
two weights.

**FR-3 — The Series-language summary never ends on its separator.** When a series has an untagged track, the summary
line on the Series-language card reads *n episodes · m tracks total · [untagged — use Episodes tab]*. The `·` before
the badge and the badge are one unit. The Kotlin wraps them in `<span class="sl-untagged">`, and `detail.css` has:

```css
.sl-untagged { white-space: nowrap; }
```

When the line wraps, the `·` moves to the next line with the badge, so no line ends on a `·`. This holds at every
width. A series with no untagged track draws the line exactly as today.

**FR-4 — `‹ Library` lines up with the first line of the breadcrumb.** At ≤ 640 px, `.backrow` aligns its two children
on their first baseline:

```css
@media (max-width: 640px) { .backrow { align-items: baseline; } }
```

This rule goes in `app.css`, directly after the `.backrow` rule. The button's label then shares a line with the
breadcrumb's first line, so when the breadcrumb takes two lines the button no longer floats beside its midline.
`.backrow` is drawn on the album, artist, audiobook and audiobook-author pages, and the rule applies to all four.
Above 640 px `.backrow` stays `align-items: center`.

**FR-5 — The phone rules are guarded.** `scripts/check-mobile-css.sh` gets one `check` line for FR-1's `.sp-group`
rule (`$WF`) and one for FR-4's rule (`$APP`), each with a comment naming DEB-8271 and the FR, as DEB-8242's lines
do. FR-2 and FR-3 are not phone rules and get no guard line.

**FR-6 — An end-to-end test proves it.** A new Playwright spec, `tests/e2e/title-page-small-rows.spec.ts`, mocks its
data the way `tests/e2e/title-page-on-a-phone.spec.ts` does. It checks these at 375 × 667 and 412 × 915:
- a series with at least two seasons, on its Seasons & episodes tab: the tops of `#sp-prev`, `#sp-btn` and `#sp-next`
  are within 2 px of each other;
- a series with an untagged track, on its Overview tab: `.sl-untagged` exists, its text starts with `·`, and it is
  one line box (`getClientRects().length === 1`);
- in the light theme, the computed colour of `.ts-v .ago` equals the computed colour of `.ts-k`, which is
  `--ink-soft`;
- an album whose stand-in title is long enough that `.crumb` takes two lines at 375 px: the vertical centre of the
  `‹ Library` button is at least 4 px above the vertical centre of `.crumb`;
- on every page above, `document.documentElement.scrollWidth` equals the viewport width.

At 1280 × 800 it checks that:
- `#sp-prev`, `#sp-btn` and `#sp-next` are on one line;
- `.backrow`'s computed `align-items` is `center`;
- in the dark theme, `.ts-v .ago` still has the colour it had before.

**FR-7 — The album header on a phone is a thumbnail and a *Details* fold (C).** This applies to the album page only.
The Kotlin (`MusicAlbum.kt`, `alHead`) gives the header's `<div class="mu-pb">` a second class, `al-pb`. It wraps the
four trailing blocks (the official-album line, the single's line, the partial-album note and the library · folder
path) in one `<div class="mu-fold">`. After that wrapper it emits
`<button class="mu-foldb" aria-expanded="false">Details <span class="cv">▾</span></button>`. A click on the button
toggles the class `on` on both `.mu-fold` and `.mu-pb`, and flips `aria-expanded`. Every paint starts closed: the open
state is not remembered.

At ≤ 640 px, with every rule scoped to `.mu-pb.al-pb`:
- the cover is a **96 px** thumbnail beside the artist and the release line (`grid-template-columns: 96px
  minmax(0, 1fr); gap: 14px`). The cover's wordmark steps down to `.72rem`;
- **closed**:
  - the release line (`.mu-pbm`) is one line. Each part keeps its whole phrase (`flex: none; white-space:
    nowrap`), and the line fades over its last 28 px where it is cut;
  - the release line's *Convert…* button is not drawn;
  - the match chip's second line (`.mu-match .l2`, *release: …*) is not drawn;
  - `.mu-fold` is not drawn;
  - *Details* is drawn, at least 44 px tall;
- **open**: the release line wraps and *Convert…* is back. The match chip's second line and the fold's four blocks
  are drawn, as they are today.

Above 640 px `.mu-fold` is `display: contents` and *Details* is not drawn, so the header is exactly today's.

The rules go at the **end** of `design/app/music.css`. `music.css:217` already has a `max-width: 720px` rule on
`.mu-pb`, and the extra class is what lets the new rules beat it. Keeping them later in the file as well means no
source-order trap is left for the next edit. The artist page's and the audiobook page's `.mu-pb` do not carry
`al-pb` and do not change.

**FR-8 — The album's Tracks table is a row per track on a phone.** The Kotlin gives the album's Tracks table a
second class, `al-trk`, and the `.mu-scroll` around it a second class, `al-trkbox`. No other markup changes. At
≤ 640 px, with every rule scoped to those two classes:
- the box does not scroll, the table and its body are blocks, and the header row is not drawn;
- each `<tr>` is a flex row that wraps (`gap: 4px 8px; padding: 9px 2px`) with the row's bottom rule;
- **line 1**: `#` (34 px wide, so every title starts at the same x), the title (`flex: 1 1 50%; min-width: 0`), the
  length, the play control and the Files glyph;
- **line 2**: format, recording, lyrics and gain, in that order. The recording state (`.mu-mt`) and the lyrics state
  (`.mu-ly`) take a chip surface (`--fill-2`, a `--line-2` border, 6 px radius). *Match this track…* keeps its own
  button surface;
- the row washes for hover, `tr.off` and `tr.vr-on` are painted on the row, not on its cells, because the cells are
  sized to their content;
- a gap row (*not in library*) stays one line, keeps its `#` column, and keeps its 135° stripe on the row;
- an editions divider (`tr.ed-div`) and a disc header (FR-10) stay one line.

At 375 px a row whose line 2 does not fit takes a third line for the gain. The owner accepted this on the pictures.
Above 640 px the table is today's table. Every other `.mu-tbl` (the songs list, the audiobook tables, editions,
versions) has no `al-trk` and does not change.

**FR-9 — Every column of the Tracks table has a header cell.** The Tracks table writes a header cell for each of its
nine body columns. Today it writes eight: the blank eighth one sits over the play control, and the Files glyph column
has none. The fix is a ninth, empty `<th></th>` at the end of the header row (`MusicAlbum.kt`, the `<table
class="mu-tbl …">` line). This applies at every width.

**FR-10 — A disc header is not a gap.** Today a disc header row (*Disc 2*) is written as `<tr class="gap">`, so it
wears the striped *not in library* background, and an inline `style` undoes the gap's italic. It becomes
`<tr class="disc">` with no inline style. `music.css` styles `.mu-tbl tr.disc td` with weight 600 and `--ink-soft`,
with no stripe and no italic. This applies at every width. At ≤ 640 px a disc header is one line (FR-8).

**FR-11 — An episode row takes two lines on a phone.** This applies to the single-episode row
(`MediaDetail.kt`, the function that writes `.ep-toggle-row` and its body).

The Kotlin moves its inline styles into classes, exactly as the build brief at the end of `round.css` lists them:
- `.ep-toggle-row` loses its `style`, and gains the class `ep-one`;
- the still becomes `ep-still` / `ep-still nostill`;
- the code becomes `ep-code`;
- the title becomes `ep-title`;
- the language chip becomes `ep-lang`;
- the chips box becomes `ep-chips`;
- the chevron becomes `ep-chev`;
- the body becomes `ep-body2`. **Its `display:none` stays inline**, because the toggle reads and writes
  `body.style.display`;
- the action row becomes `ep-acts`;
- an edit row becomes `ep-trk`;
- the quick-language box becomes `ep-quick`;
- the file row becomes `row center ep-file`, with the filename `muted tiny ep-fn`.

The date, the language chip, the chips box and the badges are wrapped in one `<div class="ep-line2">`. In
`detail.css`, the classes carry the moved declarations unchanged, and `.ep-line2` is `display: contents`. Above
640 px the row is therefore pixel-identical to today.

At ≤ 640 px, with the row rules scoped to `.ep-toggle-row.ep-one`:
- **line 1** is the still, the code, the title and `›`. The title fills what line 1 has left and ends in its own
  ellipsis (`flex: 1 1 0; min-width: 0; max-width: none`). `›` ends the line and is a target at least 44 px tall;
- **line 2** is `.ep-line2`, a wrapping flex line holding *added {date}*, the language chip, the chips and the
  badges. Nothing on it shrinks to one word per line;
- in the open body, the filename takes a line of its own and breaks anywhere (`overflow-wrap: anywhere`), so every
  character of it is drawn. The action buttons wrap.

The multi-episode row (`buildMultiEpisodeRow`) keeps its inline styles, has no `ep-one`, and does not change at any
width.

**FR-12 — Where the album's tab strip lands.** With FR-7, the album's tab strip ends on the first screen:
- at 412 × 915 with the drift banner showing;
- at 375 × 667 with no banner showing.

At 375 × 667 *with* a banner it does not, and that is accepted (owner, 2026-12-13). The banner alone is 227 px of
the screen, and its height belongs to DEB-8242's FR-3, not to this spec.

**FR-13 — Desktop does not move.** At 1280 px, measured element by element against the previous build:
- no element changes width on the album page or on a series' Seasons & episodes tab;
- the album's only visible changes are FR-9's empty header cell and FR-10's disc header, which loses its stripe.

At 375 and 412 px, `document.documentElement.scrollWidth` equals the viewport width on both pages.

**FR-14 — The phone rules are guarded.** `scripts/check-mobile-css.sh` gets one `check` line each for:
- FR-7's thumbnail rule (`.mu-pb.al-pb`, music.css);
- FR-8's row rule (`.mu-tbl.al-trk tr`, music.css);
- FR-11's two-line rule (`.ep-toggle-row.ep-one`, detail.css).

Each line has a comment naming DEB-8271 and the FR.

**FR-15 — An end-to-end test proves FR-7 to FR-13.** A new Playwright spec,
`tests/e2e/album-and-episode-rows-on-a-phone.spec.ts`, mocks its data the way
`tests/e2e/title-page-on-a-phone.spec.ts` does. The data is an invented album with 11 of 13 tracks held (so it has a
gap row), one re-encoding track and two discs, and an invented series whose episodes include one with a 48-character
title, one with no still and one with two badges.

At 375 × 667 and 412 × 915 it checks these:
- **album header**:
  - the cover is 96 px wide and `.mu-pb.al-pb` is at most 240 px tall;
  - `.mu-fold` is not displayed, and *Details* has `aria-expanded="false"`;
  - after a click, `.mu-fold` is displayed, `aria-expanded` is `"true"`, and the folder path is visible;
- **Tracks**:
  - `.al-trkbox`'s `scrollWidth` equals its `clientWidth`;
  - every cell of every track row lies inside the box horizontally;
  - a gap row's `background-image` is a gradient on the `<tr>`;
  - a disc header row has no gradient;
- **episodes**:
  - every child of every `.ep-toggle-row.ep-one`, and every child of its `.ep-line2`, lies inside its card;
  - `›` is visible on every row;
  - in an open body, `.ep-fn`'s `scrollWidth` equals its `clientWidth`, and its text equals the stand-in filename;
- **tab strip**: FR-12, at the widths and banner states it names.

At 1280 × 800 it checks that:
- the album cover is 160 px wide;
- *Details* is not displayed;
- `.mu-fold` and `.ep-line2` are `display: contents`;
- the Tracks header row is displayed and has nine cells;
- every `.ep-toggle-row.ep-one` is one line, with all its children sharing a vertical centre within 2 px.

## Acceptance

A QA seat on the **Pixel 7** (Chrome, prod admin, portrait) opens a series with more than one season and an untagged
track, and an album whose breadcrumb wraps:
- on the series' Seasons & episodes tab, `‹`, the picker and `›` are on one line (FR-1);
- in the light theme, the *"· n days ago"* on the Timestamps card is readable at arm's length (FR-2);
- on the series' Overview tab, the Series-language summary does not end a line on `·` (FR-3);
- on the album, `‹ Library` sits level with the first line of the breadcrumb (FR-4).

The same seat opens an album with a partial tracklist and a two-disc album:
- the header is a thumbnail, and *Details* opens and closes the folder path and the release details (FR-7);
- with no banner showing, the tab strip is on the first screen (FR-12);
- on Tracks, every song shows its length, format, recording, lyrics and gain with no sideways swipe, and a disc
  header has no stripe (FR-8, FR-10).

On a series' Seasons & episodes tab, every episode row shows its date, language, chips and `›`, and an open episode
shows its whole filename (FR-11).

Finally, a desktop browser at 1280 px shows the album and the episodes tab laid out as before (FR-13).

## Non-goals

- The artist and audiobook headers (`.mu-pb` without `al-pb`). The fold's contents are the album's own blocks, so a
  fold on those pages would need a drawing per page.
- Every other `.mu-tbl` table, and a scroll hint for the `.mu-scroll` boxes FR-8 does not reach.
- The multi-episode row (`buildMultiEpisodeRow`). It is still cut off on a phone, and it would need its own drawing.
- The drift banner's height at 375 px (FR-12). It is DEB-8242's, and the owner did not ask for a round on it.
- The desktop episode row's *added {date}*, which already takes two or three lines at 1280 px in the 720 px card.
  Nothing is cut there.
- `.mu-selbar` wrapping its *✕ clear* onto a second line at 375 px. That is shipped behaviour.
- `--ink-dim` in the dark theme, which also misses 4.5:1 as text, and the token itself, which has about a hundred
  use sites. FR-2 follows DEB-2921 and changes the light theme only.
- The size of the stepper's `‹` / `›` as tap targets, which belongs to DEB-8244.
