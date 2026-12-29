# Phase R315 — Every glyph draws on the web

> Owner, 2026-09-26: *"The glyph icons in Ravilo web are not working and are just shown with some weird and
> super ugly icons, often with question marks in them."*

## Scope

Client (`ravilo-ui`, every platform for the drawn icons; the web for the fallback font) plus one check
script. Written and dev-reviewed 2026-09-26 against `main` `0e5e434f` (see *Dev review* at the end).
Amended 2026-11-30 (DEB-6524): emoji draw on the web too (see the amendment at the end).

## Why it happens, measured

Ravilo draws its UI glyphs as **text characters**: `✓` for watched, `✕` to close, `★` on the IMDb chip,
`︿`/`﹀` on dropdowns, `▲`/`▼` for sort direction, `⚙`, `✎`, `✉`, `🌐`, `⛶`, `◂ ▸`, and so on. On Android
that works because a character missing from the app's font is drawn from the phone's own system fonts.
**Compose on the web has no system fonts.** Skia draws text from the fonts the app bundles and nothing
else, and a character none of them contains becomes the replacement box: the "question marks" the owner
sees.

The app bundles two fonts, `sora.ttf` and `space_grotesk.ttf` (`composeResources/font/`), and registers
no fallback on the web (no `preload` of any font in `ravilo-ui/src/wasmJsMain` or `ravilo-web`). Their
coverage, read from their `cmap` tables on 2026-09-26, against every non-Latin character in
`ravilo-ui/src/commonMain` string literals and in `i18n/*.json`:

| | Characters the app draws | Sora has | Space Grotesk has | Neither has |
|---|---|---|---|---|
| UI glyphs in Kotlin literals | 25 | `› ‹ − ≤` | those + `→ ↔ ↓` | **18**, e.g. `✓ ✕ ★ ▲ ▼ ▷ ︿ ﹀ ⚙ ✎ ✉ 🌐 ⇧ ⛶ ◂ ▸ ▦ ○` |
| symbols inside translated strings | 12 | `•` | `→ ← ↑ •` | **8**: `▾ ▴ ＋ ◂ ▸ ↵ ✓ ⛶` |
| native language names (`LanguageIdentity.kt`) | 248 names | — | — | **35 names**: `Русский 日本語 한국어 中文 العربية हिन्दी Ελληνικά עברית ไทย` and 26 more |

A character one family has does not help text set in the other: Compose falls back only to registered
fallback families, so an arrow in Sora-set text is a box even though Space Grotesk has one.

So on the web the watched tick, every close button, the IMDb star, the dropdown chevrons, the sort arrows,
the settings gear, the *See all* arrow's neighbours, *＋ My List*, *▾ More*, the fullscreen button's
label, and the audio & subtitles picker's name for any Russian, Japanese, Korean, Chinese, Arabic, Hindi,
Greek or Hebrew track are all drawn as boxes. Library titles are not affected today: none of the 550
production titles contains a character Sora lacks.

## Requirements

**FR-R315-1 — A UI icon is drawn, not typed.** Every glyph used *as an icon* (on its own, not inside a
sentence) becomes a drawn glyph: a small `@Composable` in one shared file (for example
`components/Glyphs.kt`), drawn on a `Canvas` with strokes and paths. That is how `PlayPauseGlyph`,
`SkipGlyph`, `CastMarkGlyph` and the bottom bar's glyphs are already drawn. The set follows the table
above:

- check
- close
- star
- chevron up / down / left / right, which replaces `︿ ﹀ ◂ ▸ ‹ ›` used as icons
- sort up / down
- play outline
- gear
- pencil
- envelope
- globe
- share (iOS)
- fullscreen
- grid
- ring

Each glyph takes a tint and a size and sits on the text baseline where it stood before. This changes
Android too, on purpose: the same icon on every platform, instead of whatever each phone maker's
fallback font draws.

**FR-R315-2 — Text keeps its symbols, and the web can draw them.** Symbols that live inside translated
sentences stay text, because translators write them (`browse.see_all` *"See all →"*,
`player.rail_hint` *"← ↑ ↵"*, `detail.synopsis_more` *"▾"*, `profile.mylist_empty` *"＋"*,
`browse.maturity.hint` *"◂ ▸"*, `acq.in_library` *"✓"*, `web.fullscreen` *"⛶"*). For them, and for
FR-R315-3, the web registers **one bundled fallback font** as a fallback family through Compose's font
resolver (`LocalFontFamilyResolver.current.preload(...)`, the mechanism Compose documents for emoji on the
web) before the first frame, so a character Sora and Space Grotesk lack resolves from it. The fallback is
a **subset** of Noto (Noto Sans Symbols 2 and Noto Sans Math for the symbols). It contains exactly the
characters the app's strings use, so it costs kilobytes, not the megabytes of a full Noto family.
Android keeps its system fallback and does not load this font.

**FR-R315-3 — The language picker's native names draw on the web.** The same fallback font carries the
glyphs for all 248 names in `LanguageIdentity.kt`: subsets of the matching Noto families (Cyrillic,
Greek, Arabic, Hebrew, Devanagari and the other Indic scripts, Thai, Khmer, Myanmar, Tibetan, Georgian,
Armenian, Syriac, and CJK for the three CJK names). The subset keeps each script's shaping tables
(`GSUB`/`GPOS`) for these names, so Arabic joins and Devanagari conjuncts form correctly: Skia shapes
with HarfBuzz, but only from what the font carries.

**FR-R315-4 — The subset is generated, and so is its guard.** A committed script (for example
`scripts/build-web-fallback-font.py`) builds the fallback from the Noto sources and the character set it
scans for, and writes one file under `composeResources/font/`. Noto's OFL licence goes beside it, as
`ravilo-web`'s `vendor/NOTICE.md` does for the web app's other vendored files. A second check,
`scripts/check-web-glyphs.sh`, runs where the other string checks run. It scans every Kotlin string
literal in `ravilo-ui/src/commonMain`, every `i18n/*.json` value and `LanguageIdentity.kt`, and
**fails** on any character that none of the bundled fonts (Sora, Space Grotesk, the fallback) contains.
A new `✓` in a string, a new language name or a translator's arrow then fails the build with the
character named, instead of reaching the web as a box. The check reads the fonts' `cmap` tables itself,
so the build gains no dependency.

**FR-R315-5 — Nothing about a glyph's meaning changes.** Every drawn glyph sits where its character
stood, with the same size and colour, and keeps a content description where it is the only content of a
control (close, settings, language).

## Non-goals

- Emoji in general, and arbitrary text in scripts the app never uses. No production title needs it
  today, and the guard makes the app's own strings safe. A title in a new script would be a later,
  measured decision. *(Emoji: superseded by the 2026-11-30 amendment, FR-R315-6 to FR-R315-9. Other
  scripts stay a non-goal.)*
- Subtitles on the web: JASSUB has its own fallback font (`vendor/default.woff2`).
- The Tizen receiver and the Chromecast receiver, which are HTML pages drawing with the browser's own
  fonts.

## Acceptance

1. The web app in a desktop browser, with the cache cleared: a watched card's tick, every close button,
   the IMDb star, dropdown chevrons, sort arrows, the settings gear, *＋ My List*, *See all →* and the
   synopsis *▾ More* all draw as their glyphs. No replacement box anywhere on Home, a detail page,
   browse, Discover, the player or Settings.
2. The audio & subtitles picker on a title with Russian, Japanese, Korean and Arabic tracks shows
   *Русский*, *日本語*, *한국어* and a correctly joined *العربية*.
3. The Pixel 9 and the stue TV: every icon looks as it did, now drawn rather than typed.
4. `check-web-glyphs.sh` passes on the result, and fails when a `⚑` is added to a string.
5. The fallback font file is under 300 KB, and the web app's first load grows by no more than that.

## Dev review (2026-09-26, against `main` `0e5e434f`)

The cause is confirmed by the framework's own documentation, and the fix is the documented one. Six
items.

1. **Why the boxes: Compose Multiplatform 1.9.3.** JetBrains' web-resources documentation: *automatic*
   font fallback on web (Noto subsets downloaded on demand) starts with **Compose Multiplatform 1.12.0**.
   Before that, a character missing from the loaded fonts is drawn as tofu. This project is on
   `compose-multiplatform = "1.9.3"` (`gradle/libs.versions.toml:14`). The same page gives the control
   this spec uses: *"specify it manually with the `FontFamily.Resolver.preload()` method"*
   (the preload API arrived in 1.8.0). So FR-R315-2 is the supported route on 1.9.3, and it stays right
   after an upgrade: a preloaded font wins over the automatic download, which would otherwise fetch fonts
   from a third party at runtime (the admin self-hosts its fonts for the same reason, FR-167-3).
2. **Where to preload.** In the web entry (`ravilo-ui/src/wasmJsMain/.../RaviloRootActuals.kt`), before
   the first composition that draws text: `preloadFont(Res.font.fallback)` (Compose resources) and
   `LocalFontFamilyResolver.current.preload(FontFamily(fallback))` inside the root. Android does not call
   it.
3. **The glyph set (FR-R315-1)** follows the existing drawn glyphs' shape. `PlayPauseGlyph`
   (`components/Cast.kt:433`) and `SkipGlyph` (`PlayerHandsetChrome.kt:306`) are `Canvas`-based
   composables taking a tint and a size. Put the new set in one file (`components/Glyphs.kt`). The call
   sites are the literals the spec's table counts: `EpisodeCard.kt` and `MultiEpisodeCard.kt` (✓),
   `InstallCard.kt`, `ScreensSheet.kt`, `SeededBrowseScreen.kt` and `TrailerOverlay.kt` (✕, ▲, ▼, ◂, ▸),
   `ImdbChip.kt`, `PlayerScreen.kt` and `RequestScreen.kt` (★), `LibraryTypePill.kt` (︿ ﹀),
   `ProfilePickerScreen.kt` (⚙), `ProfileScreen.kt` (✎), `ServerMessageHost.kt` (✉) and
   `RequestLanguagePicker.kt` (🌐).
4. **The subset.** `pyftsubset` (fontTools), with `--layout-features='*'` so Arabic and Indic shaping
   survives, over Noto Sans Symbols 2, Noto Sans Math and one Noto family per script in
   `LanguageIdentity.kt`, merged into one file with `fontTools.merge`. CJK needs only the six ideographs
   and three Hangul syllables in the three names, so the CJK part is a few kilobytes. The build script is
   committed; fontTools is needed only to regenerate, never to build.
5. **The guard reads `cmap` itself.** `scripts/check-web-glyphs.sh` (a Python helper, like
   `check_i18n_spelling.py`) parses the `cmap` tables of the three `.ttf`s without fontTools: format 4
   and 12 subtables are a short reader. It runs beside `check-ravilo-strings.sh`.
6. **The size budget (acceptance 5) is realistic.** Symbols plus about 25 scripts' worth of 248 short
   names come to tens of kilobytes. 300 KB is a ceiling, not a target.

**Net effect.** One glyph file and about fifteen call-site swaps, one generated font plus its build script
and licence, one preload in the web entry, one check script. No change on Android beyond the drawn icons.

## Build notes (2026-09-27)

1. **Drawn glyphs** (`components/Glyphs.kt`): `CheckGlyph`, `CloseGlyph`, `StarGlyph`, `ChevronGlyph`,
   `TriangleGlyph` (▲ ▼ ◂ ▸), `PlayOutlineGlyph`, `RingGlyph`, `ArrowGlyph`, `GearGlyph`, `PencilGlyph`,
   `EnvelopeGlyph`, `GlobeGlyph`, `ShareGlyph`, `GridGlyph`, all `(tint, glyphSize, modifier, description)`
   on a `Canvas`. Every standalone icon character in `ravilo-ui/src/commonMain` was swapped: the ticks on
   tiles, episode cards, the multi-episode card, the season picker, the language, sort and facet lists,
   the request-language picker and the player's track picker; every ✕ (screens sheet, install card,
   trailer overlay, browse reset); the IMDb star; the chevrons (Library type pill, screens sheet); the
   sort triangles and the maturity stepper; ⚙ (profile picker; `ActionTile` now takes a glyph composable),
   ✎, ✉, 🌐, ⇧ (install card), ▦ (Home), ↓ (player), and the AirPlay mark. Close buttons whose only
   content is the glyph carry `action.close` as their description.
2. **Kept as text, drawn from the fallback on the web:** the symbols inside translated strings, and seven
   icon-plus-label strings built in Kotlin (*✓ Watched*, *▷ Trailer* twice, *✓ signed in*, *★ stinger*,
   the request meta line's *★7.5*, and the install card's *→*). Android draws them from its system fonts
   as before.
3. **The fallback font**: `scripts/build-web-fallback-font.py` subsets 23 Noto sources (Noto Sans, Symbols
   2, Math, one per script, Serif Tibetan, SC and KR instanced at weight 400) to the 169 characters the app
   uses that Sora and Space Grotesk do not **both** have (Compose never falls back from one family to the
   other), keeps every layout feature, drops the tables fontTools cannot merge (MATH, and BASE/STAT/meta/
   JSTF), merges them as *Ravilo Web Fallback*, and writes
   `ravilo-ui/src/wasmJsMain/composeResources/font/web_fallback.ttf`: **104 KB**. It is in the wasm source
   set's resources, so the Android APK does not carry it. The OFL text, with the list of sources, ships
   beside it (`composeResources/files/licenses/noto-OFL.txt`).
4. **Shaping checked** by rendering all 37 native names with only this font loaded (inlined as a data URL,
   since Chrome refuses a `file://` font from `about:blank`; the first attempt had silently shown the
   host's system fonts): Arabic joins, the Devanagari conjunct in *हिन्दी* forms, Tibetan stacks, and
   Telugu, Myanmar, Khmer and Korean (all boxes on this host without it) draw.
5. **Registration**: `WithWebFallbackFont` (ravilo-ui wasmJs) calls `preloadFont(Res.font.web_fallback)`
   and `LocalFontFamilyResolver.current.preload(FontFamily(font))`, then composes the app; ravilo-web's
   `main()` wraps `RaviloRoot()` in it. It waits at most 3 s, so a failed font load never stops the app.
6. **Guard**: `scripts/check-web-glyphs.sh` → `scripts/web_glyphs.py` (its own `cmap` reader for formats
   4 and 12, checked equal to fontTools on both bundled fonts) scans Kotlin string literals (comments
   skipped, `\u` escapes decoded, template expressions skipped) and `i18n/*.json`, and passes (211
   characters). A `⚑` added to `en.json` fails it, naming the character and the key. It runs in CI beside
   `check-ravilo-strings.sh`.

**Verified 2026-09-27:** the web app loads `web_fallback.ttf` (107 KB, served 200 by production's `ravilo-web`) before its first screen and runs with no page errors; the sort chip's triangle and the popover's tick draw on the soveværelse TV (debug) and on the web. The release APK on the stue TV passed ART verification (no rejected classes; the player's widest method at 236 registers).

## Amendment 2026-11-30 (DEB-6524) — emoji draw on the web

> Owner, 2026-11-30: *"Emojis don't work on Ravilo web."*

**What is true today** (read 2026-11-30, `main` `5c16c06c`):

- The non-goal above left emoji out. Since then, text that an admin types reaches Ravilo, and emoji in it are
  promised. [An admin names a season](an-admin-names-a-season.md) (DEB-5321) allows *"free text, emoji included"*.
  Its acceptance asks for an emoji name on Ravilo web's season picker. Its stand-in is *Danish dub 🇩🇰*, a flag.
  The Newly Added row's own title ([a-collections-newly-added-row-can-be-renamed.md](a-collections-newly-added-row-can-be-renamed.md),
  DEB-6513) is free text as well, and so are collection and profile names.
- On the web, every such emoji draws as a box. `web_fallback.ttf` holds only the characters of the app's own
  strings, and Compose 1.9.3 on the web has no system fonts.
- Android, the desktop app and macOS draw emoji from the system's fonts. The admin, the Tizen app and the
  Chromecast receiver are HTML pages, so they draw emoji with the browser's fonts. None of them changes.
- The emoji font, measured 2026-11-30 from `googlefonts/noto-emoji` `2D/fonts`:
  - `Noto-COLRv1.ttf`: every Unicode emoji, flags included, as vector colour glyphs. 5.0 MB, 2.9 MB gzipped.
  - `NotoColorEmoji.ttf`: the same set as bitmaps (CBDT). 10.7 MB, and bitmaps do not compress.
  - For comparison, the web app's two `.wasm` files are 6.2 MB gzipped together.
- `ttf` is in neither compressible list: `precompressWasmJsDistribution` (`ravilo-web/build.gradle.kts`) and
  `COMPRESSIBLE_EXTENSIONS` (`web-static-server`). So today's fallback font is served uncompressed, and an emoji
  font would be too.

**FR-R315-6 — Every emoji draws on the web.** The web app bundles Noto Color Emoji in its COLRv1 form
(`Noto-COLRv1.ttf`, unsubsetted) and registers it as a second fallback family. It is registered through the same
`FontFamily.Resolver.preload` as `web_fallback.ttf`. It is served from the app's own origin. It is never fetched
from a third party, and it is never the automatic download that Compose 1.12 adds. Any emoji in any string the app
draws, a flag, a skin tone or a ZWJ sequence, draws in colour instead of as a box.
A subset was considered and rejected. Admin-typed text is arbitrary, so a subset would leave the next emoji the
admin picks as a box.

**FR-R315-7 — The emoji font never delays the start.** The app still waits only for `web_fallback.ttf` (FR-R315-2,
at most 3 s). The emoji font is requested after the first screen has drawn. An emoji may draw as a box until the
font arrives. Then every emoji on screen redraws, with no reload. Scroll position, focus, an open sheet and a
playing video are all kept. A failed load leaves emoji as boxes, as before this amendment, and never stops the app.

**FR-R315-8 — The emoji font is downloaded once, compressed.** `ttf` joins both compressible lists, so both fonts
are served with gzip or br. The emoji font is revalidated like every other `composeResources` file: `no-cache`,
then a 304. A returning browser does not download it again until the file changes.

**FR-R315-9 — The guard knows the emoji font.** `check-web-glyphs.sh` reads the emoji font's `cmap` as a fourth
bundled font (format 12, which `web_glyphs.py` already reads). FR-R315-1 is unchanged: an icon in the app's own UI
is still drawn, never an emoji character.

**Not in scope.** No change on Android, the desktop app, macOS, the TV, Tizen or the Chromecast receiver. Text in
scripts the app never uses stays a non-goal. No admin-side check on which emoji may be typed.

**Settled in the dev review (DEB-6527, 2026-11-30, headless Chromium 127 on the production build, Compose 1.9.3):**
1. **Skia on the web draws COLRv1, flags included.** With only `Noto-COLRv1.ttf` registered, `🇩🇰 👍🏽 👨‍👩‍👧 ✨`
   all draw in colour: the flag as the flag, the skin tone as one glyph, the family as one glyph. The CBDT build is not
   needed, and its 10.7 MB is not paid.
2. **Text laid out before a late `preload` does not lay itself out again.** Measured: the font loaded, and a `Text`
   composed before it stayed boxes, while one composed after it drew the emoji. The registry belongs to one resolver
   and nothing observes it. The redraw is the spec's candidate: a fresh resolver (`createFontFamilyResolver()`), with
   **both** fallback fonts preloaded into it (a fresh resolver has no fallback of its own, so a swap with only the emoji
   font drew the app's symbols as boxes), provided through `LocalFontFamilyResolver` once its preloads finish. Every
   `Text` reads that local and measures again. Measured on the sign-in screen with the font held back 5 s: a flag typed
   into the Username field before the font arrived was a box, drew as the flag after the swap, and the same field kept its
   focus and its text. A changed provider value rebuilds no subtree, so a scroll position, a sheet and the playing
   `<video>` are kept the same way.
3. **The licence and the place.** OFL 1.1, as the spec said. The source line is in
   `composeResources/files/licenses/noto-OFL.txt` (Noto-COLRv1.ttf from `googlefonts/noto-emoji`, `2D/fonts`,
   version 2.057, copyright Google). The font is `ravilo-ui/src/wasmJsMain/composeResources/font/noto_color_emoji.ttf`, a
   wasm source-set resource, so the Android APK does not carry it. Its name is the lowercase-and-underscore form Compose
   resources require.

**Consequences found while building it (DEB-6527):**
- The emoji font is read with `Res.readBytes`, not `preloadFont`: a failed `preloadFont` throws inside the composition's
  own coroutine, and FR-R315-7 says a failed load never stops the app. A failed read leaves the provider on the app's own
  resolver, so emoji stay boxes.
- The service worker (FR-R263-5) precaches every file of the distribution, so it fetches this font once at install, from
  the same compressed sibling. No change to the worker.
- The backend's own `/tv/**` route compresses at request time (`GzipCompression.kt`), skipping only already-compressed
  media types, so it served the font compressed already and needs no list entry. Only the two build-time lists in
  FR-R315-8 were missing `ttf`. The same entry means `sora.ttf` and `space_grotesk.ttf` are now served compressed too.

**Acceptance (amendment):**
1. Ravilo web in desktop Chrome and Firefox, with the cache cleared. A season named *Danish dub 🇩🇰* on the stand-in
   series *The Lighthouse Club* shows the flag in the season picker. A Newly Added row titled *New ✨* shows the
   sparkle on Home. There is no box once the font has loaded.
2. The first screen draws no later than before. In the network panel, the emoji font is requested after the first
   frame.
3. The emoji font and `web_fallback.ttf` are served with `Content-Encoding: gzip` or `br`. A reload answers 304
   for both.
4. `check-web-glyphs.sh` passes. `web_fallback.ttf` and FR-R315-1's drawn glyphs are unchanged.
5. A phone in a mobile browser shows the same flag in the season picker.

## Amendment 2026-12-29 (DEB-11583) — the hero row's *Trailer* draws its ▷

**Finding.** On Ravilo Web the title page's hero row measured Play and More at 44 px and Trailer at about 58 px (1600×900,
headless Chromium, film and series page alike), so Trailer's bottom edge hung 14 px below its neighbours. The two *▷ Trailer*
labels are the "icon-plus-label strings built in Kotlin" that item 2 above kept as text; on the web the ▷ is drawn from the
bundled fallback font, whose line box is taller than Sora's, and the label's line height set the button's height.

**FR-R315-10.** The hero row's *Trailer* button (film page, series page) draws its ▷ with `PlayOutlineGlyph` as the button's
`leading` glyph, 16 dp, 8 dp before the word, exactly as *Shuffle* and *More* carry theirs. The label is the translated word
alone. A hero-row button is the same height as its neighbours on every platform: 44 dp on the web. This replaces "*▷ Trailer*
twice" in item 2's list of strings kept as text; the six others there are unchanged, as is the *▷ Trailer* row in the series
*More* menu (a list row, not a button).

**Acceptance (amendment).** Ravilo Web film page and series page, Play/Afspil, Trailer and More measure the same height.
