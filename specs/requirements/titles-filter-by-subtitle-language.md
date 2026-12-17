# Titles filter by subtitle language

Task: DEB-8848

> Owner, 2026-12-16 (DEB-8848): *"Lets have a filter for subtitles as well"*

Every place that lets someone narrow titles by **audio** language today gains the same narrowing by **subtitle**
language beside it: the Ravilo browse page's facet bar (R187), and the admin's filter workbench (R32 / Phase 140),
which is also what the admin Library page filters through. Nothing anywhere filters by subtitle language today;
subtitle languages are only displayed (the detail pages' flag strip, R239 / Phase 200, and the focus-detail line).

## Scope

- **Backend:** a `subtitle_languages` list on each `BrowseCard`, and a `subtitle_language` condition in
  `ConditionEvaluator` with its values listed alongside the audio ones.
- **Wire:** one additive, defaulted field on `BrowseCard`. Nothing is removed or retyped.
- **Admin frontend:** a *Subtitle language* condition in the workbench, and the Library page's chips for it.
- **Ravilo:** a *Subtitles* facet on the browse page, in `ravilo-ui`, so the TV, phone, Mac, Linux and web apps all
  draw it. The Samsung app's `ScreenBrowse` has no facet bar, so it is not touched.
- **No design round.** The facet is the existing pill, and its popover uses the existing rows (flag, language name,
  count). Both are drawn exactly as the Audio facet draws them.
- **No schema change.** Subtitle tracks, embedded and sidecar, are already stored on each item and episode
  (`Track.kind == SUBTITLE`, `forced`, `sdh`, `external`).

Amends R187's facet list (FR-RV-BROWSE1-4). The amendment is dated inside that file.

## Requirements

### FR-1 — Which subtitles count

A title *has* a subtitle language when at least one of its subtitle tracks qualifies. For a series, any episode's
track counts. A track qualifies when **all** of the following hold:

- It carries a language tag. A track tagged `und` or blank is untagged and gives no language.
- It is not **forced**. A forced track only translates the odd foreign line. A viewer who asks for Danish subtitles
  wants the whole film in Danish, so a title whose only Danish track is forced does not match.
- If it is a sidecar file, the player offers it (`SubtitleVerdicts.isOffered`, Phase 273 FR-273-17). This is the same
  exclusion the flag strip already applies.

A track for the hard of hearing (SDH) counts like any other track.

### FR-2 — One value per language

The same language can arrive under two codes. Sidecar filenames give ISO 639-1 (`da`), while embedded tags usually
give ISO 639-2 (`dan` or `ger`/`deu`). Every language is therefore reduced to **one** value with
`LanguageResolver.normalize`: the two-letter code where one exists, otherwise the code as tagged, in lowercase.
A list never holds the same language twice, and a filter value matches every code for its language.

### FR-3 — The browse card carries the title's subtitle languages

`BrowseCard` gains `subtitle_languages: List<String>`, defaulting to empty. It holds the FR-1 languages in the
FR-2 form, distinct, in first-seen order: for a series, episode order, then track order. It is filled wherever
`audio_languages` is filled (`BrowseService`). It follows the `audio_languages` pattern: optional on the wire,
recorded in the wire baseline, never required.

- An installed client ignores the new field.
- A new client talking to an older server reads an empty list for every card (see FR-5).

### FR-4 — The workbench can filter by subtitle language

The admin workbench gains **Subtitle language** in a new **Subtitle track** group, placed after *Audio track*.

- **Operators:** *is any of* and *is none of*, like *Audio language*.
- **Matching:** a title matches *is any of* when it has (FR-1) one of the chosen languages, and *is none of* when it
  has none of them. A series is judged across **all** its episodes.
- **Value list:** the value picker lists every subtitle language found in the library, with its title count,
  served alongside the audio-language list.
- **Untagged:** as with audio, the list also offers an **Untagged** value. It matches a title that has a subtitle
  track with no language tag.
- **Where it applies:** the condition works wherever a workbench tree is evaluated. That covers the Library page's
  advanced filter, content rows and channels, so a row such as *films with Faroese subtitles* can be authored.

The Library page's active-filter chip for the condition reads **Subtitles** followed by the language name, in the
same way its audio chip reads *Language* followed by the name.

### FR-5 — The browse page has a Subtitles facet

The browse page's facet bar gains **Subtitles**, directly after **Audio**.

- **Behaviour:** it behaves exactly like Audio. It is a checklist popover. Each row shows the language's flag, its
  name in the app's language, and the live count. Rows are ordered by count, highest first. Selections within the
  facet are combined with OR, and the facet is combined with the other facets with AND.
- **Matching:** a card matches when its `subtitle_languages` contains any selected value, compared by FR-2
  identity.
- **Counts and reset:** the facet takes part in the live counts, *Reset filters*, the header count and the filter
  summary like every other facet.
- **Empty facet:** when no card in the seed set has a subtitle language, the facet is **not drawn**. This covers an
  older server that does not send the field, and a seed set with no subtitles at all. An empty popover is never
  shown.

Strings (en / da / fo): `browse.facet.subtitles`, which reads **Subtitles** / **Undertekster** / **Undirtekstir**.

### FR-6 — Proof

**Backend** (`:linuxX64Test`):
- A film with an embedded `dan` track and a sidecar `da` track gives one `da` value.
- A forced-only language is absent.
- An unoffered sidecar's language is absent.
- A series lists a language that only its third episode carries.
- The `subtitle_language` *is any of* and *is none of* conditions agree with `subtitle_languages` on the same items.
- The wire baseline records the new optional field.

**Ravilo** (`:ravilo-ui:desktopTest`):
- The Subtitles facet filters and counts cards.
- It sits after Audio.
- It is absent when every card's list is empty.


## Amendment 2026-12-17 (DEB-8848) — one value per language means the clients' language identity

Found by QA on DEB-8974: the workbench's Subtitle language list still holds some languages twice. These pairs were
listed separately:
- `per` beside `fa`;
- `scr` beside `hr`;
- `geo` with no `ka`, so *is any of* `ka` returns nothing;
- `arm` with no `hy`;
- `nb` beside `no`.

FR-2's outcome is right, but the function it named is not. `LanguageResolver.normalize` does not know those ISO 639-2/B
codes, and it keeps Bokmål apart from Norwegian. The clients already compare languages with `canonicalLanguage`
(`shared/src/commonMain/kotlin/dev/jellystructure/shared/tv/LanguageCodes.kt`, R247 FR-R247-2), which does merge
them. Ravilo's Subtitles facet therefore already shows one Norwegian, while the admin list shows two.

**FR-2a — the server reduces a language exactly as the clients do.** Every place this spec reduces a code (the card's
`subtitle_languages`, the condition's matching on both sides, and the value list) uses `LanguageResolver.normalize`
first, then `canonicalLanguage`. That order is required:
- `normalize` alone misses `per`, `geo`, `arm` and `scr`, and keeps `nb`/`nn` apart from `no`;
- `canonicalLanguage` alone misses some rare ISO 639-2/T codes (`amh`, `epo`, `hau` and others) that `normalize` maps.

The result:
- `per` and `fas` become `fa`;
- `geo` and `kat` become `ka`;
- `arm` and `hye` become `hy`;
- `scr` and `hrv` become `hr`;
- `nb`, `nob`, `nn`, `nno` and `nor` all become `no`;
- every FR-2 case still holds.

A saved condition holding an old code (`geo`, `nb`) still matches, because both sides are reduced. Nothing on the wire
changes: the field is the same list of strings. The only difference is that the server now sends `no` where it sent
`nb`, which installed clients already draw as Norwegian.

Proof (`:linuxX64Test`, in the existing `SubtitleLanguageTest`):
- `per` and `fa` give one value, `fa`;
- `geo` gives `ka`, and *is any of* `ka` matches a title tagged `geo`;
- `nb` and `no` give one value, `no`;
- `amh` gives `am`.

The same rule applies to the Audio language filter in DEB-8868's amendments to R187 and Phase 140.

## Acceptance

1. On the TV and on the phone, Movies shows a **Subtitles** pill after **Audio**. Its popover lists languages with
   flags and counts. Picking Danish leaves only titles that offer a full Danish subtitle in the player.
2. A title whose only Danish subtitle is forced does not appear under Danish.
3. In the admin, the workbench condition *Subtitle language is any of Faroese* yields the same titles as the
   browse page's Subtitles ▸ Faroese on an unrestricted account.
4. An installed Ravilo build from before this change still opens the browse page against the new server with no
   error, and shows no Subtitles facet.

## Non-goals

- **No "has no subtitles" value** on the Ravilo facet. *Is none of* in the workbench covers the admin case.
- **No change to the Audio facet's own values.** The browse Audio facet does not reduce its codes to one per
  language (`BrowseService.audioLanguages()`), and the workbench's `audio_language` reads only a series' first
  episode (`ConditionEvaluator.ItemFacets.of`). Both are noted on DEB-8848 as separate findings, and neither is
  changed here.
- **No filter on the Samsung app.** It has no facet bar.
- **No per-track detail** (forced, SDH, embedded or sidecar) in the facet. It is a filter by language, nothing more.
