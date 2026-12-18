# Phase R239 — the flag strip must not say "no subtitles" when it means "no flag for those subtitles"

> Companion to **Phase 200**, from the same 2026-09-06 question about sidecar subtitles. 200 fixes
> *what languages reach the payload*; this fixes *what the strip does with them once they arrive*.

## Scope
Ravilo's detail-page audio and subtitle flag strip on every client, and the language → flag table it
shares with the admin pagebar. FR-R239-3's flags were rasterised from the flag-icons SVGs vendored under
`design/flags/4x3` (`6c321d98b`). Tamil and Telugu stay without a flag permanently (closed 2026-09-13).
Catalan has its own flag, the Senyera (`ct`), by the 2026-09-13 amendment. Since DEB-4889 FR-19 the
table lives in `:shared` (`LanguageFlags.kt`), so the Samsung app draws the same flags. The 2026-12-19
amendment below (DEB-9246) adds Bosnian and moves the admin onto the same table.

## The finding

`AudioFlagStrip.kt:76-83`:

```kotlin
val mapped = audioLanguages.mapNotNull { lang -> LANG_CC[lang.lowercase()] }.distinct()
if (mapped.isEmpty()) return
val shown = mapped.take(FLAG_MAX)        // FLAG_MAX = 5
val extra = mapped.size - shown.size     // ← counts only the MAPPED leftovers
```

and `:129`:

```kotlin
private fun hasMappedFlag(languages: List<String>): Boolean =
    languages.any { LANG_CC.containsKey(it.lowercase()) }
```

Languages with no flag asset are dropped **before** anything is counted. Two consequences, both of
which make the strip assert something untrue rather than merely incomplete:

1. **A language with no flag is invisible and uncounted.** A title with 6 mapped and 15 unmapped
   subtitle languages renders five flags and `+1`. The viewer reads "six subtitle languages". There
   are twenty-one.
2. **A group with no mapped language disappears entirely.** `hasMappedFlag` false ⇒ `AudioSubtitleFlagLine`
   omits the whole SUBTITLES label (`:140`, `:150`). A title whose only subtitles are Indonesian and
   Serbian renders **identically to a title with no subtitles at all.** That is not an omission, it is
   a wrong answer to the one question the strip exists to answer.

### Coverage, measured

`LANG_CC` holds 73 codes (2- and 3-letter aliases of ~40 flags). The store holds **80 distinct
subtitle language codes**, of which **38 map to nothing**:

```
ind 268   may 229   bul 160   slv 136   tam 129   tel 129
est 125   lav 123   lit 122   srp  72   fil  71   cat  58   … (title counts)
```

**Serbian has no flag at all** — neither `sr` nor `srp` — while 211 movies carry a Serbian sidecar
subtitle. Bulgarian, Indonesian, Malay, the three Baltic languages and Slovenian are likewise absent.
Faroese, Danish and English are all mapped correctly; I checked those first, since they are the ones
this household actually reads.

Phase 200 makes this sharper: today many of those languages never reach the payload anyway. Once
sidecars are ingested and FR-200-4 unions the languages across a series' episodes, a typical series
detail goes from 1–9 languages to 15–25, most beyond `FLAG_MAX`, and the `+N` becomes the number the
viewer actually reads. It has to be true before it becomes load-bearing.

### The two tables are duplicated, and currently identical

`LANG_CC` exists twice — `AudioFlagStrip.kt` (Ravilo) and `MediaDetail.kt:3750` (admin). I diffed
them: **73 codes each, same keys, same flags, zero divergence.** That is luck, not structure. Any
language added to one must be added to the other, and nothing enforces it.

## Functional requirements

- **FR-R239-1 — `+N` counts every language, not every flag.** The overflow count is computed from the
  languages the item *has*, not from the subset that happens to have artwork. Five flags plus `+16` is
  honest; five flags plus `+1` is not.

- **FR-R239-2 — a group with subtitles always says so.** If `subtitleLanguages` is non-empty, the
  SUBTITLES label renders, even when nothing maps — as a bare count (`SUBTITLES +21`) with no flags.
  "Subtitles exist, we cannot draw them" and "there are no subtitles" must never look the same. Same
  rule for AUDIO.

- **FR-R239-3 — add the missing flags for what the library actually holds.** At minimum Serbian
  (`sr`/`srp`), Bulgarian, Indonesian, Malay, Slovenian, Estonian, Latvian, Lithuanian, Tamil, Telugu,
  Filipino and Catalan — the measured list above. Aliases in pairs (`sr` **and** `srp`): `srp` being
  absent while `sr` is present is exactly the kind of half-mapping that makes a language vanish for
  one title and appear for the next.

- **FR-R239-4 — one table, or a test that the two agree.** Either share `LANG_CC` between the admin
  and Ravilo, or add a check that fails when they diverge. They agree today by luck; FR-R239-3 doubles
  every edit and is precisely when luck runs out.

- **FR-R239-5 — where a subtitle file lives never crosses into Ravilo.** Phase 200 adds `external` to
  `Track`; it stays server-side. The viewer is asking "is there Danish", not "is it muxed in". No
  badge, no split row, no second strip — the same render-never-compute discipline as R222.

- **FR-R239-6 — revisit `FLAG_MAX` once 200 lands, deliberately.** Five was chosen when a series
  showed one episode's languages. With the union it will routinely overflow. Either 5 stays and the
  honest `+N` carries the weight, or the cap rises — a decision to make with the real post-200 numbers
  on screen, not now. Recorded so it is a choice rather than a leftover.

- **FR-R239-7 — phone and TV alike, and the mockups too.** The strip is shared; `Ravilo Mobile.html`
  and the design mockups get the same treatment, so the design files don't drift back on the next sync.

## Amendment 2026-12-19 — Bosnian has a flag, and the admin draws from the same table (DEB-9246)

**The owner's report.** A film whose only audio track is Bosnian (`bos`) showed a SUBTITLES strip in
the admin pagebar and no Audio strip at all. Two causes:

1. **No table maps Bosnian.** `bs`/`bos` is in none of the three hand-written language → flag tables:
   `:shared`'s `LANG_FLAG_CC`, the admin's `LANG_CC` (`MediaDetail.kt`) and the admin's `TRACK_LANG_CC`
   (`TrackEditor.kt`). No asset exists either: no `ba.svg`, no `.fi-ba` rule, no `flag_ba.png`.
2. **The admin hides a group when none of its languages has a flag.** `audioFlagsHtml`,
   `subtitleFlagsHtml` and `refreshPagebarAudioFlags` drop every unmapped language and then return
   nothing when none is left. That is the FR-R239-2 lie, still present in the admin: "this file's
   audio has no flag" looks the same as "this file has no tagged audio". Ravilo follows FR-R239-2 and
   shows the same film as `AUDIO +1`.

**The guard that should have caught the drift checks nothing.** `scripts/check-lang-cc-sync.sh`
(FR-R239-4) reads a `val LANG_CC = mapOf(` literal in `AudioFlagStrip.kt`. DEB-4893 (`d9ccef8c5`)
moved that literal into `:shared`, so the script now reads an empty Ravilo set and fails on every run.
Nothing runs it, so nobody saw it fail.

- **FR-R239-8 — Bosnian has a flag on every surface.** `bs` and `bos` map to the flag of Bosnia and
  Herzegovina (`ba`). This is the same rule FR-R239-3 applies to `sr`/`srp` → `rs` and `hr`/`hrv` → `hr`:
  a language the library holds gets its country's flag, with both aliases. ExoPlayer's `hbs-bos`
  reaches it through `canonicalLanguage` (R247). The flag shows wherever a language flag is drawn:
  the admin pagebar's Audio and Subtitles strips, including the Tracks editor's live refresh; Ravilo's
  detail strip and the player's Audio & Subtitles picker on Android TV, phone, Ravilo Web, macOS and
  Linux; and the Samsung app's title page, which packs the same PNG as `flags/ba.png`. The Chromecast
  receiver draws no language flags, so it does not change. The assets:
  - `design/flags/4x3/ba.svg`, copied verbatim from the vendored source (lipis/flag-icons, MIT);
  - a `.fi-ba` rule in `design/flags.css`;
  - `ravilo-ui`'s `flag_ba.png`, rasterised from that SVG at the size of the existing flags (72×54).

- **FR-R239-9 — one table (FR-R239-4 settled on its first option).** The admin's `LANG_CC` and
  `TRACK_LANG_CC` are deleted. The admin draws its flags from `:shared`'s `flagCountryFor` and
  `countFlagStrip`, the same functions Ravilo and the Samsung app use. A language added to
  `LANG_FLAG_CC` then reaches every surface in one edit. `check-lang-cc-sync.sh` is deleted: with one
  table there is nothing left to compare. `check-tizen-assets.sh` still checks that every country code
  in the table has its `flag_<cc>.png`.

- **FR-R239-10 — the admin pagebar counts honestly (FR-R239-1 and FR-R239-2 for the admin).** In the
  Audio strip, the Subtitles strip and the Tracks editor's live refresh:
  - a group that has any tagged language always renders its label;
  - a language with no flag counts in the `+N`;
  - a group whose languages all lack flags renders as a bare count (`Audio +1`);
  - the `+N` pill's tooltip names the languages it counts;
  - each flag's tooltip names its language with the admin's existing `langDisplay`
    (`LanguagePicker.kt`). Today the admin's own `langName` falls back to the raw code, so Serbian
    shows as `srp`.

  Unchanged: Phase 128's `?` when a file has no audio tracks at all, and a title with no subtitle
  tracks still renders no Subtitles strip.

## Non-goals

- **Ingest.** Phase 200 owns whether a language reaches the payload at all.
- **The picker.** R180/R195's two-level Audio & Subtitles picker reads live playback tracks, has its
  own text-fallback rule for unflagged languages, and is already correct. Untouched.
- **Per-track detail on the strip** — forced, SDH, counts per language. The strip is a glance; the
  picker is the detail. R195 settled that split.
- **Flag assets for languages the library does not hold.** FR-R239-3 is scoped to measured need, not
  to completing an atlas.

## Verification

`linuxX64Test`/`ravilo-ui` tests green. New cases: `+N` counts unmapped languages; a
wholly-unmapped non-empty list still renders its label; an empty list still renders nothing; alias
pairs resolve to the same flag. Visual check on a title with >5 subtitle languages and on one with
only unmapped languages — the second is the case that currently lies.

## Related

- **Phase 200** — the ingest half; the reason `+N` is about to matter.
- **R75 / R78 / R134** — the strip's origin and the merged one-line audio+subtitle layout.
- **R195** — the picker's own unflagged-language handling (text fallback, never a wrong flag); the
  precedent FR-R239-2 follows.
- **R222** — render-never-compute; the rule FR-R239-5 restates.
- **R221** — the last "+N on a capped strip" decision, for the `FLAG_MAX` discussion.
