# A collection or row filter can use a Jellyfin collection: *Jellyfin collection is any of / is none of*

Task: DEB-7144

> Owner, 2026-12-02 (DEB-7144): *"Let's add support for jellyfin collections in our library filter. So I can build a
> content row based on the [a Jellyfin collection] jellyfin collection within the [a Ravilo collection] collection in
> jellystructure ravilo management."*

## Scope

Backend and admin. One new condition in the workbench query tree (phase 140), built the way DEB-2837 added
`franchise` and DEB-6223 added `media_item`. It is the piece that
[`jellyfin-collections-managed-from-jellystructure.md`](jellyfin-collections-managed-from-jellystructure.md)
(DEB-4032) left out in its *Not in this spec* list: *"a workbench condition on a Jellyfin collection, so that a Ravilo
row is built from one"*. Everything it reads already exists: the in-memory collections cache (DEB-4032 FR-3,
`JellyfinCollectionsSnapshot.boxSetsOf`), which is refreshed at start-up, every 5 minutes, after a scan and after each of
the admin's own writes.

The words follow DEB-4032's table: a **Ravilo collection** is an operator-built `ChannelConfig`; a **Jellyfin
collection** is a Jellyfin `BoxSet`.

**UX surface:** admin only, built from controls the workbench already has: the facet dropdown, the is any of / is
none of operator and the checklist picker that *Franchise* uses. The TV, phone and browser see an ordinary row. No
design round.

**Not in this spec:**
- a row whose title follows the Jellyfin collection's name (the operator names the row, as for every custom row);
- a row mode that serves one row per Jellyfin collection (DEB-2837 FR-6 does this for franchises; it can be asked for
  later);
- the row taking the Jellyfin collection's own order (the row's *Order* section applies, as for every custom row).

## Requirements

### FR-1 — Condition `jellyfin_collection`: is any of / is none of

`Condition(facet = "jellyfin_collection", op = "is_any_of" | "is_none_of", values = [id, …])`. The values are Jellyfin
collection ids, as the cache and `/api/jellyfin-collections` name them. Names are not stored, so a collection renamed in
the admin or in Jellyfin's dashboard still matches.

- `is_any_of` matches a title that is a **mapped member** (DEB-4032 FR-3) of at least one of the listed collections.
  `is_none_of` matches every other title.
- Ids are compared the way the cache keys Jellyfin ids (`JellyfinCollectionsSnapshot.jfKey`: dashes removed,
  lowercased), so a value written with or without dashes matches.
- It works for films, series and music videos alike, because those are the members the cache maps. A collection
  whose members are only episodes or seasons has no mapped members, so it matches nothing; the admin's *Jellyfin
  collections* page already says *Also holds N items jellystructure doesn't manage* for it.
- Live when `values` is non-empty, like every checklist facet (`QueryTree.isLive`).

### FR-2 — Every reader of the tree uses the same membership

The condition is evaluated by `ConditionEvaluator`, the one evaluator every reader uses. The evaluator does not reach
Jellyfin: it is given the current `JellyfinCollectionsSnapshot` (or a lookup over it) the way it is given `heroIds`,
and reads `boxSetsOf(item.id)`. Every call site passes it:

- the home feed's and a Ravilo collection's rows (`HomeFeedService`), including a `content_row` reference to a row that
  uses the condition, and a collection's own scope query;
- *See all* (`BrowseService`'s seeded browse), so a row's `seedQuery` opens exactly the row's titles on every installed
  app — the app carries the seed and sends it back, and the server evaluates it;
- the admin's preview, block counts and narrowed facets (`MediaStore`).

A reader takes the snapshot once per build and uses it for the whole build, so one feed never mixes two refreshes.

### FR-3 — Reads never wait, and a change shows on the next Home

- **Reads never wait on Jellyfin** (phase 205, DEB-4032 FR-3). Before the first refresh lands, the snapshot is empty, so
  an `is_any_of` row is briefly empty and is not served, as an empty custom row is not. A failed refresh keeps the last
  good copy, so a Jellyfin outage after start-up changes nothing.
- **Cache invalidation.** A refresh whose membership differs from the previous snapshot (a collection added or deleted,
  a member added or removed; a rename alone does not count, because rows store ids) counts as a card-relevant change: the home-feed, channel-rail and
  channel-content caches (phase 204, 206) treat it like a `feedVersion` bump. A refresh that changes nothing
  invalidates nothing. So a title added to a Jellyfin collection in the admin shows in its row on the next Home load,
  and one added in Jellyfin's dashboard within the 5-minute refresh.

### FR-4 — An id that is no longer a collection

A collection deleted in Jellyfin (or in the admin) matches nothing: `is_any_of [gone]` matches no title, and
`is_none_of [gone]` matches every title. The server never rewrites the list on the operator's behalf, the rule
FR-225-5 sets for a stale pin and DEB-6223 FR-2 for a removed title.

### FR-5 — The admin facets payload

`MetaFacets`, and the narrowed set, gain `jellyfin_collections`: one item per Jellyfin collection with at least one
mapped member in the set, `value` = its id, `label` = its name, counted and sorted by count, like `franchises`
(DEB-2837 FR-5). The field is new and additive on an admin-only payload.

### FR-6 — The editor

- The dropdown's **Metadata** group gains **Jellyfin collection**, after *Media item*. The operators are *is any of*
  and *is none of*.
- The values are a **checklist** built like *Franchise*'s, labelled by name and counted. Inside a Ravilo collection it
  lists the Jellyfin collections that hold at least one title in that collection's scope; outside one, every Jellyfin
  collection with a mapped member. Chosen values always show, even at a count of 0.
- A chosen id that FR-4 calls gone shows as a muted chip reading *A collection no longer in Jellyfin*, with its ✕.
- The condition summary and the row list name the collections: `Jellyfin collection "<name>"` (and
  `Jellyfin collection is none of "<name>"`), using the same summary rules as every other facet (`condSummary` /
  `groupSummary`). A gone id reads *a removed collection*. Ids never appear in the editor.
- The editor names it *Jellyfin collection* because the admin is the operator's tool and the admin page is already
  called *Jellyfin collections*. A viewer never sees the word (DEB-4032 FR-9).

### FR-7 — Compatibility

The facet name and its values are new strings in the stored query. Nothing that reads the config changes shape
(constitution: the wire is backwards compatible). The TV wire carries a row's `seedQuery` as an opaque `Condition` the
app sends back, so no installed app needs to know the facet.

A backend older than this spec reads an unknown facet as matching every title (`evalOne`'s `else -> true`). After a
rollback, a row built on *Jellyfin collection is any of X* therefore shows every title its other conditions and its
Ravilo collection allow. That is a visible but harmless widening, and the condition comes back with the release that
has it. The operator should not delete the row during a rollback.

## Acceptance

1. **Matching.** With Jellyfin collection *A* holding film *F1* and series *S1*: `is_any_of [A]` matches exactly *F1*
   and *S1*; `is_none_of [A]` matches every other title. An id written with dashes matches the same as without.
2. **Inside a Ravilo collection.** A row in Ravilo collection *R* with `is_any_of [A]` serves only the members of *A*
   that are inside *R*'s scope. Its *See all* opens the same titles.
3. **Gone.** After *A* is deleted, `is_any_of [A]` matches nothing and the row is not served; `is_none_of [A]` matches
   everything. The stored config still holds the id, and the editor shows the muted chip.
4. **Freshness.** Adding a title to *A* through `/api/jellyfin-collections/{id}/items` makes it appear in the row on the
   next feed request without waiting for the feed TTL. A refresh with no membership change leaves a cached feed in place.
5. **Admin.** The *Jellyfin collection* checklist inside *R* lists *A* with its count in *R*; the preview count and the
   served row agree; the row list reads `Jellyfin collection "A"`.
6. **Nothing moves.** A config with no `jellyfin_collection` condition serves the same feed, row for row. The existing
   `ConditionEvaluatorTest`, `HomeFeedService` and `RowOrderTest` suites pass unchanged, and the TV wire baseline does
   not change.
7. **No title in the repository.** Tests and fixtures use stand-in names (*Collection A*, *Film F1*).

## Build order

One build piece for one engineer: FR-1 to FR-6 together (the evaluator, its call sites and cache invalidation, the
facets field, and the editor's checklist). Then a browser check of the admin on the QA queue.
