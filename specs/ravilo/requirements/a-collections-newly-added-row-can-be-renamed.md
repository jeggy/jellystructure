# A collection's Newly Added row can be renamed

Task: DEB-6513

> Owner, 2026-11-30 (DEB-6513, with a screenshot of a Custom collection's *Newly Added* system row): *"Let's add
> support for custom naming of this. So I could in the [one collection] rename this to "Nýtt" instead of "Newly
> Added". But this will not be the most common usecase. So current case where it's just "Newly Added" (or whatever
> language is selected) is the default one, but with an option to overwrite this text with something else in
> jellystructure."*

The collection's name is left out of the quote. This spec uses the stand-in collection **Collection A** and the stand-in
name **Nýtt**. Neither identifies anything in the library.

## Scope

On a collection whose rows are set to **Custom**, the admin can give the **Newly Added** system row its own name. That
name replaces the row title every viewer sees on that collection's page. An empty name keeps today's title. Most
collections never set one.

**Backend and admin only. No Ravilo client changes.** Every client already draws the `Row.title` string the server
sends (`HomeScreen`, `ChannelScreen` and the See-all page title in `RaviloApp`). An installed app shows the new name
as soon as the backend ships. The wire's `Row` DTO is unchanged.

**No design round.** The surface already exists. The collection's filter rows in the same list are named with an inline
`input.input` (`placeholder="Row title"`, `data-row-ch-title`). The system row gets that same input. No new CSS.

### What exists today (2026-11-30)

- `SystemNewly` (`shared/.../tv/Models.kt`) holds `show`, `merge` and `hide_tags`. It has **no title field**.
- `HomeFeedService.buildRows` calls `addNewlyAddedRows` for a Custom collection without a `titlePrefix`. So the section
  always reads **Newly Added** when merged, or **Movies — Newly Added** and **Series — Newly Added** when split.
- `addNewlyAddedRows` already takes a `titlePrefix`. Home's split path uses it to produce `T — Movies` and `T — Series`.
- **The default title is not translated today.** The server sends the English literal to every viewer, whatever their
  app language. `i18n` has `row.new_all` and friends, and no code reads them. R318 recorded this under *Observed, not
  changed*. Translating the default is a separate piece (see *Non-goals*). This spec leaves the default exactly as it is.

## Requirements

**FR-1 — The stored name.** `SystemNewly` gains `title: String? = null` (`@SerialName("title")`). Absent or `null`
means "use the default". This field is additive: a saved collection without it reads as `null`, and the config is
read with `ignoreUnknownKeys`.

**FR-2 — Tidied on save.** `RaviloConfigService.normalize` trims `rows.system.newly.title`. If the result is blank, it
stores `null`. Otherwise it stores the text as typed: any script, any case, no translation. Text longer than
**60 characters** is cut to 60. The admin input carries `maxlength="60"`, so this only catches a hand-written request.

**FR-3 — The feed uses it.** In a Custom collection, `CHANNEL_ORDER_NEWLY` passes `sys.newly.title` to
`addNewlyAddedRows` as its `titlePrefix`. With a name T:
- **merged** (`merge = true`): one row titled exactly **T**;
- **split** (`merge = false`): **T — Movies** and **T — Series**, the shape Home's split path already uses.

With no name, the titles are exactly today's: **Newly Added**, **Movies — Newly Added** and **Series — Newly Added**.

**FR-4 — Ids, order and contents do not move.** The row ids stay `newly-added`, `newly-added-movies` and
`newly-added-series`. The row's place in `order`, its show toggle, its merge, its `hide_tags` filter, its 30-title cap
and the collection-has-content check do not change. Renaming changes the title string and nothing else. See all, focus
memory and row order therefore keep working as they do. The See-all page heading is the row's title, so it shows T too.

**FR-5 — Literal for every viewer.** The name is shown as written to every viewer, whatever language their app is set to.
It is the admin's name for the row, like a filter row's title or the collection's own name.

**FR-6 — The admin editor.** In the collection editor's Rows list (Custom mode), the Newly Added system row's static name
(`<div class="nm">Newly Added</div>`) becomes the inline input the collection's filter rows use:
`<input class="input" … placeholder="Newly Added" maxlength="60">`. Its value is the stored `title`, or empty when there
is none.
- A `change` writes the field through `mutateSystem`, exactly as the merge toggle does. Clearing the input writes `null`.
- The editor keeps the stored title when the server's echo arrives, the same way it already carries the stored
  `hide_tags` (`RaviloConfig.kt`, the `echo.channels … rows?.system` copy).
- These stay as they are: the `system` badge, the show toggle, the grab handle, the description line (*Newest titles in
  this collection · combined / · Movies + Series*), the **Hide titles tagged** sub-row, and the merge switch and its
  label.
- Continue Watching's row is unchanged.

**FR-7 — Only here.** This covers only the Newly Added system row of a collection whose rows are set to Custom. These do
not change: a collection whose rows are set to *Inherit*, Home's Newly Added rows, a user's custom layout, and
Continue Watching.

## Non-goals

- **Translating the default title** (Newly Added, Continue Watching and the split titles) into the viewer's language.
  That is R318's open note. If the owner wants it, it gets its own task.
- Renaming **Continue Watching**, or **Home's** Newly Added. The same field could be added to `SystemContinue` later in
  one small piece. Nobody has asked for it.
- Translating the *— Movies* / *— Series* suffix of a split row. The suffix is English today on Home too.

## Tests

- `HomeFeedService`: a Custom Collection A with these cases:
  - `title = "Nýtt"` and merge on → one row `newly-added` titled `Nýtt`;
  - the same with merge off → `Nýtt — Movies` and `Nýtt — Series`;
  - `title = null` → today's three titles, unchanged;
  - an Inherit collection and Home ignore a stored title.

  Ids and card lists are equal in every case with and without a title.
- `RaviloConfigService.normalize`: `"  Nýtt  "` is stored as `Nýtt`, `"   "` as `null`, and a 70-character name is cut
  to 60.
- Wire: refresh `WireBaseline` for the additive config field. `WireCompatTest` passes.
- e2e (Playwright, on the existing collection-editor stack, next to `ravilo-newly-hide-tags.spec.ts`):
  - type *Nýtt* in the Newly Added row → save → reload → the input still reads *Nýtt*;
  - `/api/tv/channel/…` sends a row titled `Nýtt`;
  - clear the input → the row reads *Newly Added* again.

## Acceptance

On a Custom collection named Collection A, the admin types **Nýtt** into the Newly Added row and saves. On the next load
of that collection's page, every Ravilo client (TV, phone, web, Mac, Linux, Tizen) shows a row titled **Nýtt**, with the
same titles in the same place as before. Clearing the field brings back **Newly Added**. Every other collection and Home
are unchanged.
