# The upcoming-episode badge names the day it airs, not "Soon"

Task: DEB-1478

> Owner, 2026-10-16 (DEB-1478), with a screenshot of the *Newly Added — Series* row, three tiles reading
> `Soon • S01E07`, `Soon • S01E04` and `Soon • S22E08`: *"Let's change this text. So instead of "Soon" it will say the
> day instead. So an example could be "Thu • S01E07". Remember it should work across all languages."*

## What the badge does today

R149 put a corner badge on the poster of a continuing series that has a next episode scheduled in Sonarr. R249 and
the corner table in `Tile.kt` (`resolveCornerBadges`) decide which corner it takes. R279 moved its text into the
string table as `tile.badge_soon`, which reads `Soon • {label}` in English, `Snart • {label}` in Danish and
`Skjótt • {label}` in Faroese.

The server knows the day. It does not send it.

- `SonarrEnrichService` picks the next monitored episode that has no file yet, airing today or later, and stores
  `MediaItem.sonarrNextAiringDate = airDateUtc.take(10)`. That is the **UTC calendar date**. The time of day is
  thrown away.
- `HomeFeedService`, `BrowseService` and `DetailService` build `MediaCard.upcomingEpisode` (`upcoming_episode` on
  the wire) as the bare code `S01E07`. No date travels with it.
- The tile's text is `str("tile.badge_soon", label)`. Every client that draws a poster tile gets it from the same
  `ravilo-ui` `Tile.kt`: Android TV, phone, web, Mac and Linux.

Two consequences shape this spec:

1. **The day has to be added to the wire next to the code, not merged into it.** An installed app that predates this
   change reads `upcoming_episode` and wraps it in its own `Soon • …`. If the server sent `Thu • S01E07` in that
   field, an old app would draw `Soon • Thu • S01E07`. The constitution and `CLAUDE.md` require wire changes to be
   additive.
2. **The day has to be worked out on the viewer's device, from the actual airing time.** The stored UTC date is the
   wrong day for anyone whose clock is not on UTC near midnight. An episode at 01:00 UTC on Friday airs on Thursday
   evening in New York. The server serves users outside the household, so it cannot assume one time zone.

## Prior art in this codebase

- **R270 (FR-R270-4)**, the Screens sheet's *"last seen {when}"*: a weekday inside the last seven days, a date
  beyond that. This spec uses the same rule, looking forward instead of back.
- **R279**: the three-letter weekdays `wd.abbr.mon`…`wd.abbr.sun` and months `month.jan`…`month.dec` are already
  translated into Danish and Faroese for the Coming Soon calendar (`UpcomingScreen.weekdayAbbrev` /
  `monthAbbrev`). This spec reuses them, so the change works in every language the string table has. A language
  added later inherits it by translating keys it would translate anyway.

## Scope

The poster tile's upcoming badge only, on every client that draws `Tile`. **Not in scope:** the series detail
page's *next airing* line (`SeriesDetail.nextAiring`), the Coming Soon calendar, and the corner rules from R249.
The Coming Soon calendar works out "today" in UTC (`UpcomingScreen.todayUtc()`), not in the device's time zone.
That is noted here as an observation only. It is a separate fix if the owner wants one.

## Requirements

**FR-1 — The server keeps the airing instant.** `MediaItem` gets `sonarrNextAiringUtc: String?`. It holds Sonarr's
`airDateUtc` for the episode that `SonarrEnrichService` already chooses, as Sonarr sends it (ISO-8601, UTC). It is
written and cleared together with `sonarrNextAiringDate`, including the `ended` branch that clears it.
`sonarrNextAiringDate` stays exactly as it is, because `FreshnessFilter` and `DetailService` read it. `MediaItem` is
stored as JSON, so this needs no migration. Rows written before this change have it as `null` until the next Sonarr
enrichment pass.

**FR-2 — The card carries it, additively.** `MediaCard` gets `@SerialName("upcoming_air_utc") val upcomingAirUtc:
String? = null`. It is set wherever `upcomingEpisode` is set (Home, Browse, Detail's related cards), under the same
condition, from FR-1's field. `upcoming_episode` keeps its current value, the bare `S01E07`. An app that predates
this ignores the new field and keeps drawing `Soon • S01E07`.

**FR-3 — The badge names the day, in the viewer's time zone.** The tile converts `upcomingAirUtc` to a local date in
the device's own time zone and compares it with today's local date:

| Air date (local) | Badge |
|---|---|
| today, or 1–6 days ahead | `{weekday} • {code}`, e.g. `Thu • S01E07` (`wd.abbr.*`, drawn as the table writes it, not upper-cased) |
| 7 or more days ahead | `{day} {month} • {code}`, e.g. `12 Nov • S03E01` (`month.*`) |
| before today, missing, or unparseable | `Soon • {code}`, unchanged (`tile.badge_soon`) |

The last row is the safety net. A row the enrichment pass has not refreshed yet, or a server that predates FR-2,
still gets today's badge and never shows a day that has already passed.

**FR-4 — Every word comes from the string table.** Add two keys to `i18n/en.json`, each with a `note`, and draft
Danish and Faroese values marked for review the way R279's drafts are:

- `tile.badge_upcoming`: `{when} • {label}`. `{when}` is FR-3's weekday or date, and `{label}` is the episode code.
  A language can reorder it.
- `date.day_month`: `{day} {month}`. `{day}` is a plain number and `{month}` is `month.*`. A language can reorder it
  or add punctuation (Danish `12. nov`).

No weekday or month name is written in Kotlin. A language that has not translated `tile.badge_upcoming` falls back
to the English template around its own translated weekday, which still reads correctly.

**FR-5 — The badge fits where `Soon` fitted.** The badge keeps R149's style and R249's corner rules, and keeps
ellipsizing as it does today. A three-letter weekday is no wider than `Soon`/`Snart`/`Skjótt`. A date is a few
characters wider, and the existing ellipsis already covers that.

## What the code makes cheap or expensive

Cheap overall. FR-1 is one field and one line in `SonarrEnrichService`. FR-2 is one field and three call sites,
each next to the existing `upcomingEpisode =`. FR-3 is one small pure function, roughly `upcomingWhen(airUtc,
now, zone): When?`, that `Tile.kt` calls before `str(...)`. `kotlinx-datetime` is already in `ravilo-ui`
`commonMain`. Putting the logic in a pure function makes FR-3's table unit-testable with a fixed clock and zone,
the same way `TileCornerBadgesTest` tests the corner rules.

The new field is filled by the next Sonarr enrichment pass after the backend deploy. Until then every badge keeps
saying `Soon`, so the deploy needs no backfill and has nothing to order.

## Acceptance

1. A unit test of FR-3's function, with a fixed `now` and zone, covers: same day; +1; +6; +7 (date, not weekday);
   yesterday (`Soon`); `null` and garbage (`Soon`); and an instant of `…T01:00:00Z` on a Friday, which is Thursday
   in `America/New_York` and Friday in `Atlantic/Faroe`.
2. A backend test shows `upcoming_air_utc` present exactly when `upcoming_episode` is, and `upcoming_episode`
   unchanged.
3. On a device, after a deploy and one Sonarr enrichment pass: a continuing series airing this week shows
   `<weekday> • SxxExx` in English, and in Danish or Faroese with that language's weekday (`Tor`/`Hós` for
   Thursday). An app built before this change, pointed at the new backend, still shows `Soon • SxxExx`.

## Amendment 2026-12-29 (DEB-11489): the badge is never cut off

> Owner, 2026-12-28 (DEB-11489), with a screenshot of *Newly Added — Series* on the TV where two posters that carry
> the watched ✓ read `• Ley • S01…`: *"…the label showing when next episode is coming is being cut out, which is
> very bad… let's fix it properly and include Rannvá in a fix here."*

FR-5's "the existing ellipsis already covers that" was wrong. The corner row (R295 FR-R295-6) gives the top-start
badge whatever the ✓ leaves: 109 dp on a TV poster, 81 dp on a TV at the Compact content size (the poster is scaled
by 0.82 and the badge is not), 92 dp on the computer layout, 70 dp on the phone grid. A Faroese or Danish date
(`22. Des • S38E14`, 112.5 dp at 11 sp) and a daily show whose Sonarr season is the year (`22. Des • S2026E145`,
135 dp) do not fit, and on the phone even a weekday does not fit beside the ✓. The owner's own screenshot is the
Compact TV case.

Rannvá drew four layouts in `design/incoming/2026-12-29-upcoming-badge-never-cut/` (DEB-11502, measurements in
`ub-widths-measured.png`). The owner picked **B · Two lines when needed** on 2026-12-29 (decision `98bb5ebb`), and
**yes** to dark ink on noir's badge (decision `fee17de5`).

**FR-5 (replaced) — The badge is never cut off.** On every client and in every language, the upcoming badge shows
its whole text: no ellipsis, no clipping, never under 11 sp on the TV or 10 sp elsewhere, and the episode code is
never broken across lines. Each badge picks one of two forms from the room its corner row leaves it, after the
content size is applied:

- **One line**, exactly as today, when the whole badge fits: the 5 dp dot, 4 dp, `tile.badge_upcoming`
  (`Ley • S01E01`), padding 6 × 3 dp.
- **Two lines** when it does not: the dot and `{when}` on the first line (`• 22. Des`), `{label}` on the second
  (`S38E14`), starting under the dot's left edge. There is no `•` separator in this form. The padding across is
  **4 dp** instead of 6, because at 6 dp the widest daily codes (`28. Des • S2026E366`, 72.5 dp) still do not fit
  the phone's 70 dp beside the ✓. At 4 dp the widest measured string takes 68.5 dp. When the safety-net
  `tile.badge_soon` text is the one shown, its two-line form is `• Skjótt` over `S12E104`, the same way.

The choice is made per badge, so one row can mix one-line and two-line badges. That is the owner's pick and is
expected. If a two-line badge still measures wider than its room, the corner row's 6 dp gap gives way first, down to
2 dp. The text is never ellipsized. The badge's height grows with the second line; the ✓ stays where it is, top-end,
aligned to the badge's top.

The order of the two lines comes from the layout (when above code), not from `tile.badge_upcoming`. That reads
correctly in en, da and fo. A language that needs the code first would need a sibling key; none does today.

**FR-5a — The Continue tile.** On a Continue tile the episode badge (`S17:E8`) keeps top-start at its own width, and
the upcoming badge sits top-end in the rest of the row, right-aligned, with the same one-line/two-line rule.

**FR-6 — The badge's ink is the theme's `onAccent`.** The dot and the text are drawn in `RaviloColors.onAccent`
instead of white. On noir that is `#08070A` on the amber accent (11.07 : 1, where white was 1.81 : 1). Midnight's
`onAccent` (`#04101A`, 10.49 : 1 on the teal, where white was 1.83 : 1) fixes the same defect there. Aurora, graphite
and the other themes keep white, because their `onAccent` is white.

**FR-7 — The Samsung draws the same badge.** `ravilo-screen` draws its own tile in `screen.css`. Today it still
shows `Soon • {code}` from `tile.badge_soon`, which means FR-3 never reached it. It gets FR-3's day (the shared
`upcomingWhen` rule, from `upcomingAirUtc`), FR-5's two forms, and FR-6's ink. `.tile-badge`'s `max-width: 70%`
and `text-overflow: ellipsis` come off the upcoming badge. Its room is the tile's width minus the two 16 px insets,
the 48 px ✓ and the gap when the ✓ is drawn. The form is chosen by measuring, as on Android: a pill that wraps in
CSS stays as wide as its box, so the two-line form is two block lines, not a wrapped one-line pill.

**Acceptance for this amendment.**

1. A desktop test of `Tile` puts each of these badges on a poster at each of the four rooms (TV 109 dp, TV Compact
   81 dp at 11 sp; computer 92 dp and phone 70 dp at 10 sp), with and without the ✓, and asserts that no badge
   text is ellipsized or clipped (its laid-out text has no visual overflow): `Ley • S01E01`, `Thu • S01E07`,
   `22. Des • S38E14`, `Skjótt • S12E104`, `22. Des • S2026E145`, `28. Des • S2026E366`. It also asserts that
   `Ley • S01E01` stays one line on the TV at 109 dp and goes two lines on the phone beside the ✓.
2. A test asserts that the badge's ink is `onAccent` in noir and midnight, and white in aurora.
3. On a device: the owner's case (a Faroese viewer, TV at Compact, a watched series whose next episode airs this
   week) shows the whole day and code. A phone grid shows a watched series with a date two lines high and nothing
   cut. The lab Samsung shows the day instead of `Soon`, and nothing is cut.
