# Ravilo → Layout's content rows fit a phone

Task: DEB-9724

> Owner, 2026-12-21, with a phone screenshot of the *Content rows* list: *"Lets make this more mobile friendly."*
> In the picture a filter row's title box has shrunk to an empty sliver, its rule summary runs down the screen one
> word per line, and *Edit filter* is drawn on top of that summary.

## Scope

Admin frontend only, at phone width (`max-width: 640px`, the admin's existing phone break). It touches
`RaviloConfig.kt` (`renderRows()` and, for the same row shapes inside a collection's editor, `chItemRowHtml()` and
the two system rows beside it), new `cr-*` rules in `design/app/wf.css`, and a Playwright test. There is no backend
change, no wire change, no migration and no Ravilo client change.

This is the hero-row fix of `the-layout-tabs-hero-rows-fit-a-phone.md` (DEB-8243) applied to the other list on the
same tab. The owner picked that layout on 2026-12-11 (*"on a phone, the row's controls move to a second line"*), so
this file reuses it and has no design round of its own. **Drawing of record:** DEB-8243's option A,
`design/incoming/2026-12-11-phone-overflows/png/hero-a-375.png`, `hero-a-412.png` and `hero-a-1280.png`. Where the
drawing and this file disagree, this file wins.

This file supersedes nothing. Every content row keeps its order, drag handle, badge, title, rule summary, *Edit
filter*, *show/hidden* toggle, ✕ and *Hide titles tagged* sub-row, with every behaviour they have today. It adds only
how a row lays out when the screen is narrow. DEB-8244 (`the-admin-is-sized-for-a-thumb-on-a-touch-screen.md`)
already sizes ✕ and the toggle for a thumb; this file assumes that and does not repeat it.

### Why DEB-8243 missed it

The DEB-8238 audit ran against the demo backend, which has only short rows (its own note: *"prod's longer lists and
names may push more pages over the edge"*). Prod's Home has filter rows whose rule summary is a long sentence.

### What is wrong today

Each content row is one `.cfg-row`, a flex line holding, in order:
- the drag handle ⠿;
- a badge (*system*, *for you*, *filter* or *genre*);
- the title column (`flex: 1; min-width: 0`): a title input (`max-width: 200px`, inline) or a bold name, with the
  rule summary (`.src`) under it;
- on a filter or genre row, *Edit filter* (`white-space: nowrap`, inline);
- the *show/hidden* word and the toggle, in a `<label>` with an inline `margin-left: auto`;
- ✕ on a filter, genre or *for you* row.

On a filter row at 412 px the fixed parts take almost the whole row, so the title column is a few pixels wide. The
title input shows as an empty sliver, the summary wraps after every word, and *Edit filter* shrinks below its own
text, which then spills over the summary. A system row fits, but its summary wraps into three short lines.

## Requirements

**FR-1 — A content row knows it is one.** Each row of Home's *Content rows* list (`renderRows()`: Live TV *On now*,
the system rows, *for you*, and every filter and genre row) carries the class `cr-row` on its `.cfg-row`. Its
controls, in today's order, sit in one `<div class="cr-ctl">`: *Edit filter* where the row has it, then the
*show/hidden* label with its toggle, then ✕ where the row has it. The *Hide titles tagged* mount (`.cw-cond`) stays
outside `.cr-ctl`, after it. The rows of a collection's own row list (the collection editor's Custom rows:
`chItemRowHtml()`, and its Continue Watching and Newly Added rows) get the same two classes, with whatever controls
each has. No other `.cfg-row` gets either class. Every new selector starts with `.cfg-row.cr-row`.

**FR-2 — The title column and the title box are classes.** Inline style beats any stylesheet rule, so:
- the title column's inline `flex:1;min-width:0` becomes the class `cr-main`;
- the title input's inline `width:100%;max-width:200px` (Home) and `width:100%;max-width:220px` (collection
  editor) become the class `cr-ttl`, `width: 100%; max-width: 220px`. Home's box is 20 px wider on desktop. That is
  the one desktop change in this file;
- the toggle label's inline `margin-left:auto` is dropped. `.cr-ctl` puts the controls at the row's right edge, and
  inside `.cr-ctl` that margin would pull *Edit filter* away from the other controls on a phone.

The input's other inline declarations (`padding`, `height`) stay as they are.

**FR-3 — Desktop is unchanged.** Above 640 px, `.cr-ctl` is `display: flex; align-items: center; gap: 12px; flex:
none`, so every row is still one line, with the controls at the right and centred on the row. Apart from FR-2's
20 px, the geometry is today's.

**FR-4 — On a phone the controls take a second line.** At `max-width: 640px`:
```css
.cfg-row.cr-row { flex-wrap: wrap; row-gap: 10px; }
.cfg-row.cr-row .cr-ctl { flex-basis: 100%; justify-content: flex-end; }
.cfg-row.cr-row .cr-ttl { max-width: none; }
.cfg-row.cr-row .src { overflow-wrap: anywhere; }
```
Line one holds the handle, the badge and the title column. The title box spans the column, and the summary wraps
under it at the column's full width. Line two holds `.cr-ctl`, aligned right. On the row that carries *Hide titles
tagged*, that sub-row comes third, as today. A switched-off or merged-out row keeps its fade.

**FR-5 — The list fits a phone.** At 375 × 667 and 412 × 915, with the stand-in rows below on
`#/ravilo?tab=layout`, Global scope:
- `document.documentElement.scrollWidth` equals the viewport width;
- no ✕ and no toggle reaches past its row's box;
- every `.cr-ctl` starts below its row's `.cr-main`, so *Edit filter* never covers the summary;
- the title column is at least 170 px wide at 375 and at least 200 px at 412.

Stand-in rows, in this order:
- *Continue Watching* (system), switched on, with one hidden tag, `example-tag`;
- *Newly Added* (system), merged, switched on;
- *For You* (*for you*);
- *Example Filter Row* (filter), whose rule is *Tag is any of* the thirteen words of `LONG_RULE` in
  `tests/e2e/hero-rows-on-a-phone.spec.ts`, *and not (Genre is any of "Horror")*, sorted newest release first;
- *Example Genre Row* (genre), one genre;
- *Example Hidden Row* (filter), switched off.

No stand-in is a title from the library.

**FR-6 — Tests.** Add a Playwright spec, `tests/e2e/content-rows-on-a-phone.spec.ts`. Like the hero-row spec, it
writes the stand-in rows through the admin config route, then puts the saved config back. It asserts:
- at 375 and 412: FR-5's four checks, on every row;
- at 1280: every row is one line, with `.cr-ctl` vertically inside `.cr-main`'s box. The *Hide titles tagged*
  sub-row is not part of that line.

## Out of scope

- The touch-target sizes: DEB-8244's spec.
- Reordering by drag on a touch screen. HTML drag does not work with a finger, today or after this.
- The *Collections* list above, which already wraps (DEB-8243 FR-5, `14ebad85a`), and the hero list (DEB-8243).
- The rest of the collection editor page (`openChannelEditorPage()`) on a phone. FR-1 gives its row list the
  classes; FR-6 measures Home's list only.
- The Requests tab's Discover feed rows, which the DEB-8238 audit found fine at phone width.
