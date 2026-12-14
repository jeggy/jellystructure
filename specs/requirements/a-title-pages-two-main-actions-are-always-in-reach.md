# A title page's two main actions are always in reach

Task: DEB-8583

> Owner, 2026-12-14 (DEB-8583): *"This is very cluttered and on mobile the 'pull from tmdb' button is hidden very
> well. The pull from tmdb and save and sync with jellyfin are the two main features we use manually."*

## Scope

Admin frontend only: a film's and a series' header (`#/media/<id>`, the `.pagebar` block in `MediaDetail.kt`)
at every width. The production CSS is the `.pb-*` block in `design/app/app.css`, and its guard lines go in
`scripts/check-mobile-css.sh`. There is no backend change and no wire change. The album page (`MusicAlbum.kt`)
is not touched, and its `pb-desk` ⋯ keeps its behaviour.

**Drawing of record:** `design/incoming/2026-12-14-admin-title-header/` (DEB-8586). `round.css` is the proposed
CSS; the `body.o1` scope is the picked option, and `o2`/`o3` are dropped. §5 of its `REPORT.md` is the DOM
change in the Kotlin. Where the drawing and this spec differ, the spec wins. The drawing's known difference: in
the no-match frames it draws *Save & sync* live, but the page disables it (FR-3).

**Owner's picks, 2026-12-14 (Decisions tab):**
- the layout is **Option 1, "Two named actions + ⋯, and a facts line"** (`db13763a`);
- a title with no TMDB match shows **Pull from TMDB, disabled with its reason** (`1d18a40c`). The recommended
  *Find TMDB match…* was not picked.

This amends `an-admin-title-page-on-a-phone-uses-the-whole-width.md` FR-5 (DEB-8242) and
`processing-runs-as-nine-features.md` FR-10.1 (DEB-1664). Each carries a dated amendment that points here.

## Requirements

**FR-1 — Two named actions, one primary, one ⋯, at every width.** A film's or series' header holds exactly
three controls:
1. **⟲ Pull from TMDB**, a plain `.btn` (never `.btn.primary`);
2. **Save & sync to Jellyfin ↻ ▾**, the split button and the page's only primary;
3. one **⋯** menu.

*External links ▾*, *Refresh ▾* and *Re-pull ▾* are no longer in the header at any width; their items live in
the ⋯ (FR-4). At ≤ 640 px *Save & sync* reads **Save & sync ↻**. The Kotlin emits both labels and CSS shows
one, because CSS cannot change text. *Pull from TMDB* keeps its full label at every width. At ≤ 400 px its ⟲
glyph is dropped so the row fits on one line at 375 px.

**FR-2 — Pull from TMDB runs what Re-pull → From TMDB runs today.** It is the same call
(`POST /api/media/{id}/repull`) and the same handler (`handleRepull`, wired by the `repull-tmdb` class). That is
processing FR-10.2's single-title run of Metadata & artwork, with the same result and failure messages. While
it runs, the button reads *Pulling…* and is disabled. The `repull-btn` id moves to the button, and no element id
appears twice in the document.

**FR-3 — A disabled action is shown, disabled, with its reason** (processing FR-11):
- **Locked match:** *Pull from TMDB* is disabled with *"The match is locked, so a pull would change nothing —
  use Find / fix match… to re-enable it."* The facts line gains a **🔒 Match locked** fact (FR-5).
- **No TMDB match:** *Pull from TMDB* keeps its label and is disabled with *"There is no TMDB match to pull from
  yet — use Find / fix match… first."* *Save & sync* is disabled too, as it is today (no match means no NFO). The
  one reason line says why **both** are disabled. It does not draw two sentences.
- **NFO writing unavailable** (language mix with no primary language): *Save & sync* is disabled with its
  existing reason, still in its place as the primary.
- The reason shows on hover, focus **and** tap. At ≤ 640 px it opens as a line directly under the action row
  (`.pb-why`, a block paragraph and not a flex row), not as a popover. *Find / fix match…* inside the sentence is
  a link that opens the existing dialog.
- A disabled button in the header **looks** disabled: reduced opacity, no glow, no hover lift, and a
  `not-allowed` cursor. The same gap admin-wide is DEB-8601. If DEB-8601 lands first, the header uses its rule
  rather than a scoped copy.

**FR-4 — The ⋯ holds everything else, in three labelled sections, at every width.** The order is:
1. **External links** — today's items (Open in Jellyfin, Open in Ravilo, View on TMDB, View on IMDb, View on
   TheTVDB for a series);
2. **Re-pull** — *From Jellyfin…*, unchanged;
3. **Refresh** — processing FR-10.1's whole list, unchanged: a series still chooses the whole series or one
   season, and the line under the list still says what is not there.

Items, sub-lines, actions and disabled states are today's. *From TMDB* is no longer an item: FR-1's button is
its one door. Re-pull sits above Refresh so that *From Jellyfin…* needs no scroll at 1280×800.

`pfx`/`pf-menu` go on the Refresh **section** and never on the ⋯ menu itself (the ⚠ in `app.css`). Above
640 px the ⋯ opens under its button, between 320 and 360 px wide, capped at `calc(100vh - 170px)`, and scrolls.
At ≤ 640 px it stays pinned to the viewport as DEB-8242 FR-5 says. The code that fits the old Refresh menu by
measuring `#refresh-menu-body`'s parent (`MediaDetail.kt` ≈ 3431–3437) goes.

**FR-5 — The facts line.** The seven facts are one container under the title row, full width:
- match state, audio flags, subtitle flags, age rating, IMDb, size and seeding;
- in that order;
- with their *AUDIO* and *SUBTITLES* labels.

They are **quieter, not fewer**. A fact that is not a warning loses its pill: no fill, no border, no side
padding, `--ink-soft` ink, and *TMDB matched* becomes a ✓ and the words. Colour stays on:
- *No TMDB match*;
- *🔒 Match locked*;
- the seeding pill;
- the age-rating `.cert` chip, whose tier colour is a guarded signal (DEB-6461);
- the IMDb wordmark. The IMDb pill stays a link to imdb.com.

Nothing visible today moves behind a tap or a hover, with **one exception**: at ≤ 640 px the seeding pill drops
its tracker count (`· 2 trackers`). The Seeding tab still shows it. The line is one row at 1280 px with the
drawing's stand-in data. At ≤ 640 px it may take three rows; two is not reachable with every fact visible
(round §4).

**FR-6 — The header is two rows on a computer.** Above 640 px:
- row 1: *‹ Library*, the title and year, then FR-1's three controls, right-aligned;
- row 2: the facts line.

The three controls are one group (`.pb-acts`). When a long title leaves them no room they wrap **together** onto a
line of their own, still right-aligned, above the facts line. They never split across two lines.

At ≤ 640 px DEB-8242 FR-5's rows hold:
1. *‹ Library*;
2. the title;
3. the facts line;
4. the action row: *Pull from TMDB*, *Save & sync ↻ ▾* and ⋯, in that order, sharing one line at 375 px and at
   412 px. The primary takes the width that is left.

**FR-7 — Nothing else moves.** At 375 px and 412 px, in every state of FR-3 and with the ⋯ open,
`document.documentElement.scrollWidth` equals the viewport width. Every `.pagebar` rule this spec adds is keyed
to a title page's header (`.pb-acts`, `.pb-facts`, `.pb-why`, or `:has(.pb-more)`), never a bare `.pagebar`, so
the Dashboard, Library, Activity, Settings and album headers do not change. Each new rule gets a guard line in
`scripts/check-mobile-css.sh`, and the FR-5 guard lines that are re-keyed under `.pb-acts` are updated, not
dropped.

## Acceptance

**CI (Playwright, the admin e2e suite):** with a stubbed film and series:
- *Pull from TMDB* and *Save & sync* are visible without opening anything at 1280, 412 and 375 px. A click on
  *Pull from TMDB* posts `/api/media/{id}/repull` and the button shows *Pulling…*;
- the ⋯ lists External links, Re-pull and Refresh in that order, and holds no *From TMDB*;
- a locked match and a no-match title each draw the disabled button, and the reason line is visible after a tap
  at 412;
- no id appears twice;
- `scrollWidth` equals the viewport at 375 and 412;
- the Dashboard's header is unchanged at 412.

**QA:** on a computer browser at 1280 px and on a phone (Chrome, portrait), against prod's admin, a QA seat opens
a film and a series. On each, *Pull from TMDB* refreshes the title as *Re-pull → From TMDB* did, *Save & sync*
saves and syncs, and every ⋯ item does what it did. The header reads as the round's `opt1` pictures, in both
themes.

## Non-goals

- The album page's header. It shares the `.pb-*` vocabulary but pulls from MusicBrainz, and gets its own ask if
  the owner wants one.
- *Find TMDB match…* in the button. It was offered and not picked; *Find / fix match…* stays in the Identity card
  and is linked from the reason sentence.
- The tab strip and the cards under the header.
- `.imdb-votes` contrast in the light theme, and the title `h2`'s unowned size above 640 px (round §9). Each is
  triaged separately.
