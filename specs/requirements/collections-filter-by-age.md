# Collections and content rows filter by a title's age, including an age set in jellystructure

Task: DEB-6616

> Owner, 2026-11-30 (DEB-6616): *"How do you suggest we get [a children's film series] into our [children's TV]
> collection? We have marked them with zero or close to zero age rating, but manually as they are not available on
> tmdb"*. On the decision that followed, the same evening, he chose **Spec the Age from–to condition** over
> hand-picking the titles into the collection.

## Scope

Backend and admin. A new condition in the workbench query tree (phase 140), beside *Year* and *Rating*
(DEB-2837). Rows and collections reach every Ravilo client as they do today, so no installed build changes.

Why it is needed (measured on prod, 2026-11-30; no titles here, the repository is public):

- The children's collection is filtered by `age_rating is any of [A, TV-Y, G, Btl, 7, Från 7 år, 9, TV-Y7, TV-G]`.
  The `age_rating` facet matches the title's **cascade-resolved certification code** (`ConditionEvaluator`,
  `ItemFacets.ageRating`), not its age.
- An age set in jellystructure (DEB-6297) has no code, so no code list can ever match it. Five titles hold one
  (ages 0–5). None of them is in the collection.
- The code list matches 131 titles. 117 of them resolve to an age of 9 or less through the age map. The other 14
  resolve to `TV-Y`, `G` or `TV-G`, which have **no row in prod's age map**. Under phase 155 they therefore count
  as 18 (FR-2 below).

**Not in this spec:**
- Changing the `age_rating` facet. It keeps matching codes, and every saved query keeps meaning what it means.
- Mapping the three unmapped codes, or switching the children's collection to the new condition. Both are the
  operator's, in the admin (see *Switching a collection over*).
- Any viewer gating. A viewer's fence is their library, collection and tag access. This is a filter for building
  a collection, nothing more.

**UX surface:** admin only, built from controls the workbench already has (the two number fields of *Year*). No
design round.

## Requirements

### FR-1 — Condition `age`: a from–to range over the title's age

`Condition(facet = "age", op = "between", values = [from, to])`. Each bound is a whole number 0–18 as a string, or
`""` for *no bound on this side*. Both bounds are inclusive. A title matches when its **age** (FR-2) is within the
bounds.

- `["", "7"]` = 7 and under. `["0", "0"]` = all ages. `["13", ""]` = 13 and over.
- The condition is **live** only when at least one bound is not blank. `isLive()` (`QueryTree.kt`) and the
  editor's `nodeLive` both learn it, as they did for `year`, so an unfilled range is skipped and `pruned()` drops
  it on save.
- A NOT block over a range means *outside the range*. Phase 140's block semantics need no special case.

### FR-2 — The age is the one every other reader uses

A title's age is `CertificationResolver.resolveAge(cascade, ageRatingMap, certifications, ageSetHere).age`: the
same function DEB-6297 FR-3 makes every age reader go through. That means:

- an age set in jellystructure counts, under DEB-6297 FR-2's precedence (TMDB takes over from an age that only
  filled a gap; an age that replaced TMDB's always wins);
- a title with no rating, and a title whose code has no row in the age map, counts as **18** (phase 155
  FR-AGE1-2). It therefore leaves a range that stops below 18, and mapping its code on *Metadata → Age ratings*
  is what brings it in.

The evaluator receives the age map alongside the cascade it already receives. Every caller of
`ConditionEvaluator.matches` passes the live config's map: the feed, browse, a collection's members, *See all*,
the counts and the editor's *Matches* preview. The preview and the served row can then never disagree.
After an age is set or cleared, the next feed reflects it, through the cache drop DEB-6297 FR-3 already does.

### FR-3 — The editor

Facet group *Metadata*, label **Age**, beside *Age rating*. Two number fields, *from* and *to* (min 0, max 18,
step 1), with *any* as the placeholder. Under them, the line, in the panel's muted style: *The age the title is
shown with: TMDB's mapped rating, or one set here. A title with no rating counts as 18.* Quick picks that fill
both fields: *All ages (0) · 7 and under · 12 and under · 15 and under*.

The summary reads *Age 0–7*, *Age 7 and under*, *Age 13 and over*, *Age 0* (both bounds equal).

The existing facet keeps its label *Age rating*, so the two read apart: one is a code, the other an age.

### FR-4 — Validation

`RaviloConfigService.validate()` answers 400 with a sentence naming the row or collection, as DEB-2837 FR-8 does,
when an `age` bound is neither blank nor a whole number from 0 to 18, or *from* is greater than *to*.

### FR-5 — The wire

`Condition` is unchanged. `age` is a new value of the existing `facet` string. A *See all* seed carrying it is
decoded and sent back by an installed app untouched, and evaluated only by the server, as `year` was (DEB-2837).
The admin's facet payload gains nothing.

### FR-6 — Tests

In `ConditionEvaluatorTest`, beside the `year` cases:

- `["", "7"]` matches a title whose code maps to 0 or 7, and not one that maps to 9 or one with an unmapped code.
- A title with no certification and an age set here of 0 (kind *until TMDB rates it*) matches `["", "7"]`.
  After TMDB gains a mapped rating of 12, it no longer matches. With the same age stored as kind *replaces TMDB*
  (what *Use mine instead* saves), it matches again.
- A title with no rating at all matches `["13", ""]` (it counts as 18) and not `["", "17"]`.
- `["", ""]` is not live, and a block holding only that matches everything.
- The validator rejects `["19", ""]`, `["a", ""]` and `["9", "7"]`.

## Switching a collection over (operator's, not built)

Before the children's collection is moved from its code list to *Age 0–9*, map `TV-Y`, `G` and `TV-G` on
*Metadata → Age ratings* (and `U` and `PG` if they ever show up). Otherwise the 14 titles holding those codes drop
out. The editor's *Matches* panel shows the membership before saving. The `non-kids` NOT block stays as it is.

## Acceptance

1. **Nothing moves.** A config with no `age` condition serves the same feed, row for row and tile for tile.
   `ConditionEvaluatorTest`, `HomeFeedService` and `RowOrderTest` pass unchanged.
2. A film with no TMDB certification and an age of 0 set here appears in a collection filtered *Age 0–9*, in its
   *Matches* preview, and on every client that opens the collection.
3. With `TV-Y` mapped to 0, a series certified `TV-Y` appears in the same collection. Unmapped, it does not.
