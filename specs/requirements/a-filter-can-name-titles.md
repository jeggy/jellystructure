# A collection or row filter can name titles: *Media item is any of / is none of*

Task: DEB-6223

> Owner, 2026-11-29 (DEB-6223), after a series with Danish audio on every episode and Faroese audio on seven
> left a row whose filter excludes Faroese audio: *"I want to be able in there to select media item and then by
> titles to select [it]. So this would end with exclude "fao" and "media item" "is none of" "[it]"."*

## Scope

Backend and admin. One new condition in the workbench query tree (phase 140), built the way DEB-2837 added
`franchise`. Ravilo clients see rows and nothing new, and no installed build changes.

Why it is needed (measured on prod, 2026-11-29; no titles here, the repository is public): a series counts as
having an audio language when **any** of its episodes has a track in it (`ConditionEvaluator.ItemFacets`, the
series' own `tracks`). One series in a household collection got a Faroese track on 7 of its 153 episodes. It then
matched that collection's Faroese row and left its Danish row, whose filter is *Danish audio and not Faroese
audio*. Its hand-pick in the Danish row went stale (phase 225 FR-225-5). No facet today can make one named title
an exception to a filter. The only workaround is a hand tag on that title plus a *Tag is none of* condition.

**Not in this spec:** changing how a series' audio language is counted (for example, "only when most episodes
have it"). The owner chose a per-title exception instead.

**UX surface:** admin only, built from controls the workbench already has: the facet dropdown, the
is any of / is none of operator, and the searchable chip picker that *Cast or crew* and *Franchise* use. No design
round.

## Requirements

### FR-1 — Condition `media_item`: is any of / is none of

A condition with `facet = "media_item"` takes a list of title ids in `values`: the title's Jellyfin item id, the
same id a row's `pinned` list holds (phase 225). `is_any_of` matches a title whose `jellyfinId` **or** row `id` is
in the list. `is_none_of` matches every other title. The comparison is exact (ids are not lowercased into a
different spelling). It works for films, series and music videos alike.

The condition is live when `values` is non-empty, like every checklist facet (`QueryTree.isLive`).

### FR-2 — An id that is no longer in the library

An id whose title has been removed, or re-imported under a new id, matches nothing. `is_any_of [gone]` matches no
title, and `is_none_of [gone]` matches every title. The server never rewrites the list on the admin's behalf. This
is the same rule FR-225-5 sets for a stale pin.

### FR-3 — The editor: *Media item* in the facet dropdown, picked by title

- The dropdown's **Metadata** group gains **Media item**, after *Franchise*. The operators are *is any of* and
  *is none of*.
- The values are picked from a **search field over titles**, matching the title in any of its languages
  (`titlesByLang`). The chips show the title and its year. Chosen chips come first, then the matches for the
  search text. With no search text, only the chosen chips show: a library-sized chip wall is no use.
- **Where the picker searches.** It searches the titles in the owning collection's scope (its own query and
  *Include*), **not** the row's current matches. The usual reason to name a title is that the row's other
  conditions have just dropped it, as on DEB-6223, so a picker limited to the row's matches could never offer
  it. Outside a collection, the picker searches the whole library within the row's *Include*.
- A chosen id that FR-2 calls gone shows as a muted chip reading *A title no longer in the library*, with its ✕.

### FR-4 — The editor says it in words

The condition summary and the row list name the titles: `Media item is none of "<title>"`, using the same
summary rules as every other facet (`condSummary` / `groupSummary`). A gone id reads *a removed title*. The ids
themselves never appear in the editor.

### FR-5 — Compatibility

The facet name and its values are new strings in the stored query, so nothing that reads the config today changes
shape (constitution: the wire is backwards compatible). The TV wire does not carry queries.

A backend older than this spec reads an unknown facet as matching every title (`evalOne`'s `else -> true`). After
a rollback, `not (Faroese audio and Media item is none of X)` therefore excludes X again, which is exactly the
behaviour before this spec. Nothing breaks and nothing is lost: the condition comes back when the release that has
it does.

## Acceptance

1. `media_item is_any_of [id]` matches exactly that title, and `is_none_of [id]` matches every other title, for a
   film and for a series. The test also covers a title matched by its row `id` rather than its `jellyfinId`.
2. An unknown id: `is_any_of` matches nothing, `is_none_of` matches everything (FR-2).
3. The DEB-6223 case, on a copy of the prod config and DB. Change the collection's Danish row's *excludes* block to
   **and**, and add *Media item is none of [that series]* beside *Audio language is any of fao*. The series is
   served again in that row, in the hand-picked place it already holds (#2), with no other change to the row. The
   Faroese row still serves it too.
4. In the editor, the series can be found and chosen by typing part of its title while the row's current filter
   excludes it (FR-3), and the summary names it (FR-4).

## Build order

One piece: the evaluator branch and its test (`ConditionEvaluator.kt`, `ConditionEvaluatorTest`), then the editor
(`Workbench.kt`: `WB_GROUPS`, `opsFor`, the value picker, `condSummary`). The editor needs a way to look up titles
by search text and by id within a scope. Use the admin's existing paged media list if it can filter by text and
scope, and do not add an endpoint if it can.
