# An admin title page on a phone uses the whole width

Task: DEB-8242

> Mobile audit, 2026-12-11 (DEB-8238): *"the cards from the narrow side column keep their desktop width:
> Poster, Series language and Identity are about 218 px wide on a 412 px screen, leaving the right half
> empty."* The header wraps into an uneven cluster of four menus and two primaries, and the banner under it
> pushes the tab strip below the first screen.

## Scope

Admin frontend only, at phone width (`max-width: 640px`, the breakpoint DEB-2145 already uses on this page).
Three pages: a film and a series (`#/media/<id>`, `MediaDetail.kt`) and an album (`#/album/<id>`,
`MusicAlbum.kt`). The production CSS lands in `design/app/detail.css`, `wf.css` and `app.css`, with guard
lines in `scripts/check-mobile-css.sh`. No backend, no wire, no Ravilo client.

**Drawing of record:** `design/incoming/2026-12-11-admin-title-page-phone/` (DEB-8246, `a8e697de7`).
`round.css` is the proposed CSS, and §5 of its `REPORT.md` lists every inline `style=` in the Kotlin that
blocks a rule. Where the drawing and this spec differ, the spec wins.

**Owner's pick, 2026-12-11 (Decisions tab, `174f79e1`):** the header is **Option 1, "Title, chips, one action
row"**. Option 2 (a sticky action bar) is not built. FR-1..FR-4 were decided in the brief and drawn once.

This builds on DEB-2145 (2026-10-22, `1047c0830`), which stopped this page from scrolling sideways at
390 px. Its rules in `wf.css` stay as they are.

## Requirements

**FR-1 — Every card spans the content width.** At ≤ 640 px every card in a title page's side column
spans the content width, like the Metadata card below it. That covers Poster, Series language and Identity
on the Overview tab, and Language voting and Newest episode on a series' Seasons & episodes tab. Above
640 px the column stays 220 px. No element on these pages carries its width inline: the 220 px moves into a
class (`det-rail` in the drawing), because inline style beats any stylesheet rule.

**FR-2 — The poster stays a thumbnail.** At ≤ 640 px the Poster card is full width and the image inside it
is at most 150 px wide, left-aligned, with its aspect ratio kept. The album cover already has this shape.

**FR-3 — Banners stack.** Every banner on the three pages uses one shared banner class (`pnote` in the
drawing). That covers *not saved yet* / drift, missing from source, NFO permission and locked in Jellyfin
on a film or series, and the album's drift and locked notes. At ≤ 640 px a banner reads:
- row 1: the badge on the left, ✕ in the top-right corner;
- row 2: the sentence, full width;
- the buttons under the sentence, wrapping if they don't fit on one line (at 375 px two buttons may take
  two lines).

The album's existing `.mu-note` cards take the same phone layout. Above 640 px a banner looks as it does
today. The one exception is the album banner's gap, which goes from 13 px to the shared 12 px (1 px).

*Amendment 2026-12-12 (DEB-8270 build):* the Jellyfin-lock banner is the second exception. Its
*Re-check ↻* button and result line used to sit on the sentence's row. They now sit under the sentence at
every width, like every other banner, so on desktop that banner is 36 px taller when it shows. No width
changes. The round never drew this banner; the build found it and the unification was accepted.

**FR-4 — The tab strip is one line.** At ≤ 640 px `.tabs2` does not wrap. It scrolls sideways and shows no
scrollbar. Each edge fades only while there is more strip past that edge, and there is no
`scroll-snap-type`. When the page paints, the strip scrolls itself so the active tab is in view. That scroll
moves the strip only, never the page (`strip.scrollLeft`, not `scrollIntoView`). `.tabs2` is shared, so this
applies wherever the admin draws it. Settings draws its own chip strip, not `.tabs2`, and is specified in
`settings-saves-from-anywhere-and-never-loses-an-edit.md` FR-1 (DEB-8240). The two strips follow the same
fade and scroll rules.

**FR-5 — The header has one primary and one menu.** At ≤ 640 px a film's or series' header is four rows:
1. `‹ Library`;
2. the title and year, which may take two lines;
3. the chips (match badge, audio and subtitle flags, age rating, IMDb, size, seeding);
4. the action row: **Save & sync to Jellyfin ↻ ▾** (the split button, the page's only primary) followed by
   one `⋯` menu.

The `⋯` menu holds three labelled sections, in this order: *External links*, *Refresh* and *Re-pull*. They
contain exactly the items those three menus hold today, with the same sub-lines, the same actions and the
same disabled states (for example *From TMDB* greyed out with its 🔒 reason on a locked match). *Refresh*
is not a primary at this width. When *Save & sync* is disabled (NFO writing unavailable), it is still the
button in the row, disabled, with its reason.

The album's header takes the same rows. Its existing `⋯` keeps its items and takes *External links* and
*Re-pull* as sections. On both pages the `⋯` sits after the primary.

At this width the `⋯` menu is pinned to the viewport and scrolls when it is taller than the screen. Every
item is reachable and no sub-line runs off its edge. No element id appears twice in the document: if the
build renders the menu items in both places, it wires the copies by class or data attribute.

*Amendment 2026-12-14 (DEB-8583):* on a film's and a series' header, row 3 and row 4 change. The owner found
*From TMDB* buried as the last item of the `⋯` and picked a new header (Decisions tab, `db13763a`).
- Row 3 is the quiet facts line of `a-title-pages-two-main-actions-are-always-in-reach.md` FR-5.
- Row 4 is **Pull from TMDB**, then **Save & sync ↻ ▾** (still the only primary), then `⋯`.
- The `⋯`'s sections are now *External links*, *Re-pull* and *Refresh*, in that order. *Re-pull* holds only
  *From Jellyfin…*, because *From TMDB* became the row's button.
- That spec's FR-6 also changes this file's FR-6 for a film and a series: their desktop header moves.

The pinned menu, the id rule and the disabled-with-reason rule above all stand. The album's header is unchanged.

**FR-6 — Desktop does not move.** Above 640 px all three pages render as today. Measured element by element
at 1280 px against the previous build, no element changes width on a film or a series. On an album the only
change is FR-3's 1 px banner gap.

**FR-7 — No page scrolls sideways.** At 375 px and 412 px, on every tab of the three pages,
`document.documentElement.scrollWidth` equals the viewport width.

**FR-8 — The rules are guarded.** Each phone rule this spec adds (the rail, the poster cap, the banner
stack, the one-line `.tabs2`, the header rows and the `⋯` sections) gets a line in
`scripts/check-mobile-css.sh`, in the same way DEB-2145's rules have one.

## Acceptance

A QA seat on the **Pixel 7** (Chrome, prod admin, portrait) opens a film, a series and an album. On each:
- every side-column card is full width and the poster is a thumbnail (FR-1, FR-2);
- with a banner showing, the banner stacks (FR-3), the tab strip is one line, and the active tab is in view
  (FR-4);
- the title and *Save & sync* are on the first screen, and `⋯` holds External links, Refresh and Re-pull,
  each of which does what it does on desktop (FR-5);
- on a series, the Seasons & episodes tab's two cards are full width.

Then a desktop browser at 1280 px shows each of the three pages laid out as before (FR-6).

## Non-goals

- **The album's header block at 375 px.** The cover, artist, release line and folder path take about
  700 px, so the album's tab strip stays below the first screen at 375 × 667 under this spec. That needs a
  round of its own.
- The other phone defects in §7 of the round's report: the album's Tracks table columns, episode-row titles,
  the season picker's `›`, `.ago` in the light theme, the Series-language summary's trailing `·`, and the
  album breadcrumb's alignment. Each is triaged separately.
- Touch-target sizes, which belong to DEB-8244.
- Settings' tab picker and its Save button (DEB-8240).
- The Language-voting card keeps counting episodes. The round's *x/60* stand-in came from the brief, not
  from the code.
