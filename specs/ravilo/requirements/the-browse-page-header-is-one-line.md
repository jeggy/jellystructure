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
*Scope*. The person page's role joins the same line. The page title stays the line's dominant element, in the app's
display face (R364 FR-R364-4); the breadcrumb and the count are quieter than it.

### FR-2 — The look is the owner's pick
How the line is drawn — the order of its parts, the separators, the sizes and weights, the alignment — is the
design round's to propose and the owner's to pick (see *Decisions*). The build draws the picked option and nothing
else.

### FR-3 — The space comes back to the grid
The lines the header no longer uses move the facet bar and the grid up. Nothing new fills the space: no added
padding, no taller bar.

### FR-4 — A long line gives way in a fixed order
When the line does not fit, the **count never truncates**. The breadcrumb gives way first (it ellipsises, then
drops), then the page title ellipsises. Nothing wraps to a second line on a TV, a Mac, Linux or Ravilo Web. On a
phone, the round proposes whether the title may wrap instead (see *Decisions*). When the line is full, the count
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

## Decisions

The round draws these; the owner picks on the round's pictures. The round is
`design/incoming/2026-12-04-browse-header/` (`REPORT.md`, `measurements.txt`): three directions — **C · Set**
(hairline rules between the parts, the count's numeral in the display face), **A · Lead-in** (`◂ Home › title`
then a quiet count), **B · Split** (title left, breadcrumb and count right-aligned over the sort pill). Every one
saves the same height on the 1080p TV: 37 dp on a row's page, 57 dp on a person page, 18 dp on a tab.

1. **The line's treatment.** Lean: the breadcrumb as a quiet lead-in, then the title, then the count as quiet
   trailing meta, all on the title's baseline.
2. **The phone with a long title.** Lean: one line here too, the title ellipsising (FR-4); the alternative is to
   let the title wrap on the phone only.

## i18n

No new strings unless decision 1's pick needs one (FR-6).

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

## Proof

- `:ravilo-ui:desktopTest` — on the seeded browse page, the breadcrumb, title and count nodes share one row (their
  vertical bounds overlap); with a 60-character title at TV width, the count's text is whole and the title is
  ellipsised; the loading skeleton and the loaded count have the same height.
- `tests/e2e/ravilo-screen-*.spec.ts` (Tizen) — the same three nodes on one line, on a row-seed page and a person
  page.
- On the TV, the look at 3 m goes to the QA queue: the TV's rendering of the picked option is not something CI sees.
