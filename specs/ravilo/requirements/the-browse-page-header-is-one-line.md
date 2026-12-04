# The browse page's header is one line

Task: DEB-7398

## The ask

The owner, 2026-12-04, on a screenshot of a row's *See all* page: *"This is taking too much space (especially on
TVs). So let's restructure it a bit. I would like the [breadcrumb], [page title] and [title count] all to be on a
single line, and please get a designer on this as well. I would like it to look very good."*

## Scope

The browse page's header on every client that draws one: `SeededBrowseScreen` (Android TV, phone, Mac, Linux,
Ravilo Web) and `ScreenBrowse` (Tizen). Every seed that page carries is in: a row's *See all*, a Discover wall's
value (Studios · Networks · Genres), a cast face's person page, and the Movies / Series / Library tabs. The facet
bar, the grid and their focus rules are not in scope. Discover's frame header (`DiscoverScreen.kt`) and the other
page headings (My List, Settings) are not in scope.

Supersedes, for the header's layout only: R187 FR-RV-BROWSE1-3's *"A live title count sits right of the header"*
(the code never did — it drew the count as a third line), and R190 FR-RV-PPL1-3's *"the role/department as a meta
line under it"*. What those FRs say about the seed — never a removable chip, Back leaves the page — stands.
R365 FR-R365-7 stands: when a breadcrumb is shown, nothing else repeats where the page came from.

## Today

Three stacked lines over the facet bar, and the header does not scroll away with the grid:

| Line | Compose (`SeededBrowseScreen.kt:595-612`) | Tizen (`screen.css:472-478`) |
|---|---|---|
| Breadcrumb (seeded pages) | 14 sp, `textSecondary`, Sora | 28 px, `#AEB4CB` |
| Page title | `PageTitle`: 30 sp desktop / 28 sp elsewhere, Bold, Space Grotesk | `h1.browse-heading` |
| Role (person page only) | 14 sp, `textSecondary` | 28 px |
| Count — `{count} titles` / `1 title` | 14 sp, `textSecondary` | 28 px |

The Tizen row-seed page has no breadcrumb today (FR-55); its person page has all four lines (FR-49).

## Requirements

### FR-1 — One line
The breadcrumb (when the page has one), the page title and the title count sit on **one line**, on every client in
*Scope*, except a long title on a phone (FR-8). The person page's role joins the same line. The page title stays
the line's dominant element, in the app's display face (R364 FR-R364-4); the breadcrumb and the count are quieter than it.

### FR-2 — B · Split: the title left, one quiet cluster right
The owner's pick, 2026-12-04 (decision `e95a617e`, option *B · Split*), drawn as `.bh-b` in the
round's `bh-header.css` (`design/incoming/2026-12-04-browse-header/`, commit `f0e6bceed`; read it from that commit
once the round is pruned). On one baseline:

- **Left:** the page title at its shipped size and face (`PageTitle`, 28 sp on the TV, Bold, Space Grotesk), left at
  `raviloHPad`.
- **Right:** one cluster, right-aligned to the page's right padding (`raviloHPad`), so its right edge sits above the
  Sort pill's: `◂ <breadcrumb> · <count>`, and on the person page `◂ <breadcrumb> · <role> · <count>`. Sora 13 sp
  (Tizen 26 px), Medium, `textSecondary` (`--ink-soft`, `#AEB4CB` on Tizen), 6 dp (12 px) either side of each `·`.
  The `◂` and the `·` are glyphs. A page with no breadcrumb (Movies, Series, Library) shows only the count. The
  breadcrumb is capped at 210 dp (420 px) and ellipsises at the cap: that is FR-4's first step.
- **Between them:** free space, never less than 12 dp (24 px). The title's ellipsis gives way before that gap does.
- The header's foot to the facet bar stays the shipped 16 dp (32 px). The header still starts at the app bar's height
  plus 24 dp. Its height on the TV is one line: 51.5 dp (103 px) from its top to the facet bar, as the round measured.

The cluster's right edge does not move between pages, so the loading skeleton sits exactly where the count lands.
That is why FR-4's 12 dp trailing clearance does not apply to B: its count is on the page's right edge by design.

### FR-3 — The space comes back to the grid
The lines the header no longer uses move the facet bar and the grid up. Nothing new fills the space: no added
padding, no taller bar.

### FR-4 — A long line gives way in a fixed order
When the line does not fit, the **count never truncates**. The breadcrumb gives way first (it ellipsises, then
drops), then the page title ellipsises. Nothing wraps to a second line on a TV, a Mac, Linux or Ravilo Web. The
phone is the one exception (FR-8). The spacing around a `·` stays even when the breadcrumb beside it ellipsises: an
ellipsised breadcrumb ends at its `…`, with no gap left inside its box. When the line is full, the count
ends **12 dp (Tizen 24 px) inside the page's right padding**, not on it: a count flush with `raviloHPad` has no
optical room against a TV's overscan (round of 2026-12-04, measured on the 1080p frame). A count that sits at
the page's right edge by design keeps that edge.

### FR-5 — Loading does not move the grid
While the page loads, the count's place on the line holds its skeleton (DEB-5837 FR-2/FR-3, as DEB-6709 drew it);
the line's height does not change when the count lands, so the facet bar and the grid do not move.

### FR-6 — Every language
The line holds in English, Danish and Faroese with the existing strings `browse.titles` / `browse.title_one`
(*{count} titles* / *{count} titler* / *{count} heitir*). A separator drawn between the parts is a glyph, not a new
string. If the picked option needs a new string, it is added in all three languages.

### FR-7 — Tizen matches
`ScreenBrowse` draws the same line from `screen.css`, in the same order and at the same proportions as Android TV.

*Note, 2026-12-04 (DEB-7508).* On Tizen the `◂` is a drawn triangle (12 × 16 px at the 26 px line, 8 px before the
breadcrumb), not the U+25C2 glyph: Sora has no such glyph, and Tizen 5.0's fallback face drew it a third of the
line's size, touching the breadcrumb. An ellipsised breadcrumb is cut in script to the longest prefix whose `…` fits
its cap, so its box ends at the `…` (FR-4), not a character's width after it.

### FR-8 — On the phone, a long title wraps
The owner's pick, 2026-12-04 (decision `9d5a49f7`, *Title wraps, phone only*), drawn as `.bh.is-phone.is-wrap`.
On a handset (`LocalHandset`), and on Ravilo Web in a phone-width window, which draws the handset layout:

- **The title fits beside the cluster:** one line, as FR-2, with the title at 20 sp and the cluster at 12.5 sp, with
  18 dp side padding and 12 dp under the header.
- **It does not fit:** the header becomes two rows. Row 1 is the cluster alone, right-aligned. Row 2 is the whole
  title, wrapping to **at most two lines**, then ellipsising, with a line height of 1.18. Nothing is dropped: the breadcrumb
  stays whole in the cluster unless the cluster alone is wider than the screen, and then FR-4's order applies to it.
- **Which layout** is decided from the title, the breadcrumb and the role, with the count measured at its loading
  skeleton's width (FR-5). A count that lands never flips the layout.

## Decisions

Taken by the owner on 2026-12-04 in the Decisions tab (bundle `20489c53`), on the round
`design/incoming/2026-12-04-browse-header/` (`REPORT.md`, `measurements.txt`):

1. **The line's look: B · Split** (FR-2). The round also drew *C · Set* (hairline rules, the count's numeral in the
   display face; the designer's and Bárður's recommendation) and *A · Lead-in* (`◂ Home › title`, then the count).
   All three save the same height on the 1080p TV: 37 dp on a row's page, 57 dp on a person page, 18 dp on a tab.
2. **A long title on the phone: it wraps** (FR-8). One line with the title cut short was recommended, and was not picked.

## i18n

No new strings: B draws only glyphs between existing strings (FR-6). The role is the server's, as today.

## Non-goals

- A header that scrolls away or collapses with the grid. Not asked; a separate ask if one line is not enough.
- The facet bar's chips, the grid's columns, the tile.
- No wire change.

## Acceptance

1. Home → a row's *See all* on Android TV: breadcrumb, title and count on one line; the facet bar sits that many
   lines higher than before.
2. A cast face → the person page: name, role and count on one line, with the breadcrumb.
3. Movies tab (no breadcrumb): title and count on one line.
4. A title of ~60 characters on a 1080p TV: the count is whole, the breadcrumb and title ellipsise in FR-4's order.
5. The same on Tizen.
6. Faroese and Danish: the same, with *heitir* / *titler*.
7. While loading: the count's skeleton is on the line, and the grid does not move when it lands.
8. On the TV, the count's right edge sits above the Sort pill's right edge on a row's page, a person page and Movies.
9. Phone: *Nordic Noir* is one line. A 63-character title moves the cluster to a row of its own, and the title
   wraps to two lines with nothing dropped.

## Proof

- `:ravilo-ui:desktopTest` — on the seeded browse page, the breadcrumb, title and count nodes share one row (their
  vertical bounds overlap); with a 60-character title at TV width, the count's text is whole and the title is
  ellipsised; the loading skeleton and the loaded count have the same height; the count's right edge is at the
  page's right padding. Handset: a short title gives one row; a 63-character title gives the cluster row above a
  title of two lines or fewer; the layout is the same before and after the count lands.
- `tests/e2e/ravilo-screen-*.spec.ts` (Tizen) — the same three nodes on one line, on a row-seed page and a person
  page.
- On the TV, the look at 3 m goes to the QA queue: the TV's rendering of the picked option is not something CI sees.
