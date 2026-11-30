# Phase R338 — Five themes, and a light one and a dark one that follow the system

> Owner, 2026-09-30: *"Let's instead of adding these as system only. Let's make them into a proper theme. And then we
> will add support for selecting two themes (inspired by JetBrains Intellij). Where the user selects which light theme
> and which dark theme to use. And then the app selects the correct theme based on the system current dark/light mode
> setting, and dynamically changes right away when the system changes."* — and: *"It should not be per device, but
> rather across devices."*

## Scope

Written 2026-09-30 (design-authored) from `design/ravilo/Desktop - D1.html` §T and the phone built in
`design/ravilo/Ravilo Mobile.html` (Settings ▸ Theme, every screen in Daylight). **Dev-reviewed 2026-09-30** (§Dev
review; the wire shape changes: item 1; the owner took item 8's lean the same day — the receivers are out of scope).
**Builds on** R161/R162 (the viewer's settings, server-owned, the behaviour overlay), R234 (the TV's Settings focus
chain), R304 (the phone's Settings row), R337 (the desktop).

## Decisions

| # | Question | Decision |
|---|---|---|
| D1 | The list | **Aurora · Midnight · Noir · Graphite · Daylight** (owner) — Graphite dark, Daylight Ravilo's first light theme |
| D2 | The setting | **Follow the system** + **a light pick** + **a dark pick**; off ⇒ **one pick** of all five (IntelliJ's *Sync with OS*) |
| D3 | Where it is kept | **On the viewer, across devices** (owner) — like `ui_language`. Only the light/dark *state* is each device's |
| D4 | When it changes | **Live**, the moment the system changes; nothing restarts, nothing that plays stops |
| D5 | Defaults | new install: follow **on**, light **Daylight**, dark **Aurora**. Existing viewer: follow **off**, one pick = their current `skin` |
| D6 | A device with no light/dark of its own (the TV, the web app in a desktop browser; the receivers are out of scope — dev review 8) | **It is a dark-mode-only device** (owner, 2026-09-30): it always shows **the dark pick** (`theme_dark`), whether follow is on or off, and it never shows a light theme. So one synced setting still means the same thing everywhere |

## Requirements

**FR-R338-1 — Two new themes, as tokens.** Each theme is the same token set as today's three (`ravilo.css`,
`RaviloTheme.kt`) plus two it now needs: **`fg`** (the ink colour as a triple, for every translucent fill that was
hard-coded white) and **`bgRgb`** (the page colour as a triple, for scrims). Each theme is marked **light** or **dark**.

| Token | Graphite (dark) | Daylight (light) |
|---|---|---|
| bg · bg-2 | `#1c1c1f` · `#242428` | `#fbfbfd` · `#f1f2f6` |
| ink · soft · dim | `#f2f2f4` · `#b4b4bb` · `#85858d` | `#15171f` · `#4a4f63` · `#6d7286` |
| line · line-2 | white 8 % · 14 % | `#10121e` 9 % · 16 % |
| card · card-2 | `#2a2a2e` · `#323237` | `#f1f2f6` · `#e8eaf0` |
| accent · accent-2 | `#4f8ef0` · `#6fb0f5` | `#5b4ee0` · `#0f73c2` |
| grad | the accent, flat | `120° #6a5cf0 → #1f8fdc` |
| chip | white 10 % | `#10121e` 7 % |
| ring · glow | as accent | `#5b4ee0` · 30 % |
| fg | `255,255,255` | `16,18,30` |

Contrast is checked for text on bg, bg-2 and card at 4.5 : 1 (ink-dim included on Daylight: `#6d7286` on `#fbfbfd`
is 4.8 : 1).

**FR-R338-2 — No white is hard-coded in the shared UI.** Every translucent white fill, border and track in
`ravilo-ui` (and the web app's CSS) becomes `fg` at the same alpha; every scrim that fades to the page uses
`bgRgb`. **Three surfaces keep dark tokens in a light theme**, because they sit on artwork or video: the hero card /
hero backdrop's text block, the film player and its sheets, and the receiver. The mockups show the rule
(`Ravilo Mobile.html`: `html[data-appearance="light"] .hcard, .mp`).

**FR-R338-3 — The setting, stored on the viewer.** R162's behaviour overlay gains three viewer-writable fields beside
`skin`: **`theme_follow`** (bool), **`theme_light`**, **`theme_dark`** (theme ids); `skin` stays the one pick used when
follow is off. They are written with the viewer writer tag, resolved viewer → admin → global exactly as `skin` is, and
**pushed live** to the viewer's other signed-in devices (R33/R141's push). `allowSkinOverride` gates all four as it
gates `skin` today. A light id in `theme_dark` (or the reverse) is refused by the API, never stored.

**FR-R338-4 — Which theme a device shows.** `resolveTheme(settings, deviceAppearance?)`, in `shared`, tested:
a **dark-only device** (D6) ⇒ always `theme_dark`; otherwise follow on and the device dark ⇒ `theme_dark`, light ⇒
`theme_light`; follow off ⇒ `skin`. The device's appearance comes from:

| Device | Source | Live |
|---|---|---|
| Android phone | `Configuration.uiMode` night bits | `onConfigurationChanged` |
| the iPhone web app / a phone browser | `prefers-color-scheme` | `matchMedia(...).change` |
| macOS | `NSApp.effectiveAppearance` (R328's native library) | KVO on `effectiveAppearance` |
| Linux | the Settings portal: `org.freedesktop.appearance` `color-scheme` (1 dark, 2 light, 0 no preference ⇒ light) | `SettingChanged` |
| TV, web on a desktop browser | none — **dark-only** (D6) | — |

A change recomposes with the new colours in place: no restart, no navigation, no pause.

**FR-R338-5 — Settings ▸ Theme.**

- **Phone** (R304's Settings screen, and the desktop's compact layout): a switch row **Match the phone's light and
  dark** with the sub-line *Switches the moment the phone does*; on ⇒ two groups **When the phone is light** (Daylight)
  and **When the phone is dark** (Aurora · Midnight · Noir · Graphite), each a row of chips with a small two-tone
  swatch, the group in use marked; off ⇒ one row of all five. The foot line: *Saved to your profile: every TV, phone
  and computer you sign in on uses these.*
- **macOS** (Settings ⌘, ▸ General): a checkbox *Match System Settings ▸ Appearance*, then a **Light** row and a
  **Dark** row of swatch cards, *in use now* under the row's label; off ⇒ one row of five. The same foot line.
- **GNOME** (Preferences ▸ Appearance, an `AdwPreferencesDialog`): a switch row *Follow the system style*, then two
  combo rows **Light style** / **Dark style** (the one in use says *In use now*); off ⇒ one combo row **Theme**.
- **TV and every other dark-only device** (R234's Settings): **one row of the four dark themes**, titled *Theme*, with the
  sub-line *This TV is always dark* (`theme.dark_only`), in the explicit D-pad chain. No follow switch and no light row —
  the device has no light to follow. A pick writes **`theme_dark`**, and also `skin` when the viewer's follow is off and
  `skin` is a dark theme, so a pick on the TV is what the viewer sees on every dark screen. Graphite joins the list;
  Daylight is never offered here. The synced foot line (`theme.synced`) is shown as on the phone.
- **The admin** (`app/ravilo-config.html` ▸ Behaviour): the default-skin choice gains Graphite and Daylight, and three
  rows for the new fields' global defaults (D5), each with R162's per-field state chips.

**FR-R338-6 — Migration.** On upgrade, a viewer with an overlay `skin` gets `theme_follow = false` (so nobody's Ravilo
turns white overnight) and `theme_light = daylight`, `theme_dark = skin` when `skin` is dark; a viewer with none follows
the new global defaults (D5).

**FR-R338-7 — Strings** × en · da · fo (da/fo drafts; the shipped table wins): `theme.graphite` *Graphite* ·
`theme.daylight` *Daylight* · `theme.follow` *Match the phone's light and dark* · `theme.follow_desk` *Match the system
appearance* · `theme.follow_sub` *Switches the moment the phone does* · `theme.when_light` *When the phone is light* ·
`theme.when_dark` *When the phone is dark* · `theme.light` *Light* · `theme.dark` *Dark* · `theme.in_use` *In use now*
· `theme.synced` *Saved to your profile: every TV, phone and computer you sign in on uses these.* · `theme.dark_only`
*This TV is always dark* (da *Dette tv er altid mørkt*, fo *Hetta sjónvarpið er altíð myrkt*).

## Out of scope

An accent colour taken from the system (macOS's accent, GNOME 47's accent portal, Material You) — the themes carry
their own · a per-device override of the synced setting · more light themes (the list is built to grow) · scheduling
(the system already has one) · **the receivers** (`ravilo-cast`, `ravilo-screen`), which keep their fixed look (owner,
2026-09-30 — dev review 8).

## Acceptance

1. A new phone follows: the phone in dark shows Aurora, flipping the system to light repaints in Daylight at once,
   with a film's audio or a song still going.
2. Pick Midnight as the dark theme on the phone → the Mac (dark) and the TV change to Midnight within a push.
3. On the Mac with Auto appearance, at the switch the window repaints; Settings' *in use now* moves rows.
4. On GNOME, Quick Settings ▸ Dark Style flips the Flatpak live.
5. Follow off with Daylight as the one pick on the phone → the TV shows the viewer's dark pick (Aurora by default);
   picking Noir on the TV → the phone and the Mac show Noir whenever they are dark; the admin editor shows *Set by viewer*.
6. No white or near-white translucent fill remains on any screen in Daylight (the design's screens in
   `Ravilo Mobile.html?skin=daylight` are the reference); the hero card and the film player stay dark.

## Open questions

1. ~~Daylight on a TV~~ — **answered 2026-09-30:** a device without light/dark is dark-only and shows the dark pick (D6).
2. The TV's `ravilo.css` / `RaviloTheme.kt` tokenisation (FR-R338-2) is the largest part of the work; the design has
   done the phone's stylesheets only.

## Dev review (2026-09-30, against `main` `c4258560`)

Read against `shared`'s models, the server's `RaviloConfigService`, `ravilo-ui`'s theme and Settings, the Android
manifest, `ravilo-desktop` and the Mac's Swift library. The design holds; the way it reaches the wire does not. Twelve
items. One is for the owner (item 8, lean given).

1. **No new `Skin` values on the wire.** Every installed app back to the wire floor (v1.23) decodes
   `Skin { AURORA, MIDNIGHT, NOIR }` strictly. R318's `coerceInputValues` protects only v1.41 and later, and
   `WireCompatTest` fails on a new value in `default_skin`, `viewer_skin_override` or `BehaviourOverlay.skin`. So the
   themes travel as new **string** fields that carry theme ids (`aurora · midnight · noir · graphite · daylight`; the list
   lives in `shared` as `RaviloThemes`, each with `isLight`):
   - the one pick: `theme`;
   - follow the system: `theme_follow`;
   - the pair: `theme_light` and `theme_dark`.

   They go on `BehaviourOverlay` (with `*_writer` tags), on `ViewerSettingsRequest`, and on `RaviloConfig`, resolved
   for the viewer on every read path as `viewerSkinOverride` already is. The global defaults are `default_theme`,
   `default_theme_follow`, `default_theme_light` and `default_theme_dark`.

   `skin` and `default_skin` stay, as a **mirror for older apps** that the server writes and a new app never sends:
   - the pick itself when it is one of the three;
   - Graphite → Midnight;
   - Daylight → the mirror of the dark pick.

   A new app that meets an id it does not know uses `skin`. A new app on an old server finds no `theme_follow` and shows
   today's three-skin picker. So FR-R338-3's "`skin` stays the one pick" is `theme` here, and `skin` becomes the mirror.
2. **Inside the app, a theme id replaces `Skin`.** `Colors.kt` and `RaviloTheme.kt` are keyed on `Skin`
   (`LocalRaviloSkin`, and 13 `Skin.X` branches in 10 files, mostly Noir's "no tint" rules). `ravilo-ui` gains
   `ThemeId` with `isLight`:
   - Noir stays the only no-tint theme;
   - Graphite takes Midnight's branches;
   - Daylight takes Aurora's.

   In Compose, FR-R338-1's `fg` and `bgRgb` are two more `Color`s on `RaviloColors` (the ink as a base for alpha
   fills, and the page colour for scrims). The number triples are the CSS form only.
3. **The hard-coded white, measured (FR-R338-2).** `ravilo-ui/commonMain` has 211 `Color.White` in 28 files. The film
   player has 107 of them (`PlayerScreen.kt` 73, `PlayerHandsetChrome.kt` 34), and those stay, as the spec exempts the
   player.
   **Not exempt:** the music Playing page and the book player (`MusicPlayerScreens` 5, `BookPlayerScreens` 22,
   `MusicCommon` 13). Their ground is built from the theme (`playingGround()`, `MusicPlayerScreens.kt:204`), so in
   Daylight they would be white on white.
   The rule for the build:
   - white **over artwork or video** stays: tile captions on posters (`Tile.kt`), the hero, the players, the cast
     remote's backdrop;
   - white **over a theme surface** becomes `colors.fg`.

   A grep fence in `scripts/` (any new `Color.White` outside an allowlist fails) keeps it that way.
4. **The TV's share of the work is small (open question 2 closes).** The TV app *is* `ravilo-ui`, so its "tokenisation"
   is the same Compose theme. The TV is dark-only (D6), and Graphite is dark, so the TV needs no white removed at all;
   it only needs the fifth token set and the fourth pill. `ravilo.css` is the mockup's stylesheet, a design task, not a
   product one. The only light screens in the product are the phone's and the desktop's.
5. **Where each device reads its appearance — corrections to FR-R338-4.**
   - **Android:** use `isSystemInDarkTheme()`. Both activities already list `uiMode` in `configChanges`
     (`AndroidManifest.xml:67/80`), so a flip recomposes the screen without recreating the activity, and nothing that
     plays stops. The status-bar and navigation-bar icons follow the **resolved** theme
     (`WindowInsetsControllerCompat.isAppearanceLightStatusBars`), not the system.
   - **Web (a phone browser, the iPhone app):** `matchMedia('(prefers-color-scheme: dark)')` and its `change` event;
     `<meta name="theme-color">` follows the theme.
   - **macOS: not `NSApp.effectiveAppearance`.** `Main.kt:66` pins the app to `NSAppearanceNameDarkAqua` (R328), so
     the app's effective appearance always says dark. Read the system's own instead:
     - a new C function in the Swift library, `ravilo_appearance_dark()`, which returns whether
       `UserDefaults.standard.string(forKey: "AppleInterfaceStyle") == "Dark"`;
     - a callback on `DistributedNotificationCenter`'s `AppleInterfaceThemeChangedNotification`;
     - an ABI bump.

     Then give each window its own appearance from the **resolved** theme
     (`rootPane.putClientProperty("apple.awt.windowAppearance", "NSAppearanceNameAqua" | "NSAppearanceNameDarkAqua")`),
     so the traffic lights, menus and the About window match Daylight.
   - **Linux:** the Settings portal's `Read("org.freedesktop.appearance", "color-scheme")` and its `SettingChanged`
     signal, over the one D-Bus client (R337 dev review 12). Portals need no finish-arg. `0` (no preference) reads as
     light, as the spec says (GNOME's *Default*). With no portal at all (a bare X session), the desktop is dark.
   - **Every platform reads its appearance before the first frame.** Android has it synchronously. Linux makes one
     blocking portal read, capped at 200 ms, before `application {}`. The Mac makes one call. R212's Home snapshot also
     stores the theme ids beside `skin`, so a cold start does not flash the wrong theme (the flash R212 fixed).
6. **Dark-only (D6) is the TV layout family (R337).** `resolveTheme(settings, appearance)` lives in `shared`, with
   `appearance == null` meaning "this device has no light or dark". It is `null` exactly where R337's family is `TV`:
   the TVs, and the web app when it is not a phone. One predicate, tested.
7. **The migration: the trap is the global default (FR-R338-6 / D5).** On an existing server most viewers have no
   `skin` of their own; they follow the global default. "A viewer with none follows the new global defaults" (D5:
   follow on) would therefore turn their phones white the next time the system went light, which is the thing the
   migration exists to prevent. So:
   - **The migration writes the global `default_theme_follow = false` on a server that already has a stored global
     config.** Only a fresh install starts at `true`.
   - No per-viewer rows are written. R162's rule "equal to the global ⇒ follow the global" would clear a per-viewer
     `false` anyway.
   - `default_theme` = today's `default_skin`; `default_theme_light` = `daylight`; `default_theme_dark` = today's
     `default_skin`.

   (The CLAUDE.md note "the one pick = the first device opened after the update" is not in the spec and is not needed.)
8. **The receivers — decided (owner, 2026-09-30): out of scope.** Neither `ravilo-cast` nor `ravilo-screen` reads a skin
   today; both draw a fixed Aurora look. "The receiver shows the dark pick" (D6's list) would need the theme in the
   cast load payload and a second token set in two Kotlin/JS apps. The receivers keep their look; D6's list,
   FR-R338-4's table and §Out of scope say so.
9. **The TV's Settings.** `SettingsScreen.kt:412–459` walks `Skin.entries`. It walks the four dark `ThemeId`s instead:
   Graphite is one more pill in a chain that is already list-based. The write follows D6: `PUT /tv/settings` with
   `theme_dark`, plus `theme` when follow is off and the current pick is dark.
10. **The admin editor** (`src/wasmJsMain/…/RaviloConfig.kt:2848`, `#beh-skin`): a default-theme select over the five
    ids, and three rows with R162's state chips. The server gains `setAdminTheme*`, shaped like `setAdminSkin`,
    including its refusal to overwrite a viewer's entry.
11. **Strings.** The keys match the table's dotted naming. Two gaps:
    - In the desktop's compact layout (the phone's Settings on a computer), the phone wording is false. Use
      `theme.follow_desk` there, and `theme.light` / `theme.dark` as the group labels; all three are already in the
      spec's list.
    - `theme.dark_only` (*This TV is always dark*) also shows in the web app in a desktop browser, which is not a TV.
      Add `theme.dark_only_web`, *Always dark here*.
12. **Wire, installed versions, build order.** The new fields are additive strings and booleans. With the mirror
    (item 1), every app from v1.23 on keeps a sane skin, and `WireCompatTest` has to pass. `PUT /tv/settings` refuses a
    light id in `theme_dark` (and the reverse) with a 400 that names the field. The push already exists:
    `saveBehaviourOverlay` → `notifyConfigChanged` (`RaviloConfigService.kt:218`). Build order:
    (a) the server: fields, resolution, the mirror, the migration;
    (b) `resolveTheme` in `shared`, with tests;
    (c) Graphite and Daylight token sets and the white sweep;
    (d) the Android and web phone;
    (e) the TV's Settings;
    (f) the desktop, after R337.

## Build notes (2026-09-30)

Built from the dev review. **Not deployed, not device-tested.** Compiled: server (linuxX64), admin (wasm), Ravilo for
Android, web and desktop. Tests: `ThemeConfigTest` (10, server), `ThemesTest` (5), `WireCompatTest` (7, every release
from v1.23 still decodes), `ravilo-ui` desktopTest (286).

**Wire (dev review 1).** `shared/tv/Themes.kt`: `RaviloThemes` (ids, `isLight`/`isDark`, `legacySkin`) and
`resolveTheme(follow, light, dark, single, deviceDark)`. New string/boolean fields on `RaviloConfig` (`default_theme*`
stored, `theme` · `theme_follow` · `theme_light` · `theme_dark` resolved per viewer), `BehaviourOverlay` (+ writers),
`ResolvedBehaviour` (defaulted), `ViewerSettingsRequest`. `Skin` is unchanged; `viewer_skin_override` is the mirror of the
viewer's dark pick, `default_skin` the mirror of `default_theme` (written in `normalize`).

**Server.**
- Resolution viewer → admin → global for the four fields. **A skin picked before R338 stands in** for the one pick and
  the dark pick until the viewer picks a theme; the first theme write from a new app turns it into the theme fields and
  drops it, so a later pick equal to the global default cannot bring the old skin back.
- **An old app writing `skin`** is treated as D6's TV pick: the dark pick, and the one pick when not following and the one
  pick is dark.
- `allowSkinOverride = false` gives every viewer the global theme settings.
- `PUT /tv/settings` and `PUT /tv/admin/behaviour` refuse a wrong id with a 400 naming the field (`themeFieldError`).
  The admin gets `setAdminTheme*`, and `DELETE …/behaviour?field=theme|theme_follow|theme_light|theme_dark` resets.
- **Migration** (`migrateThemeDefaults`, at boot, idempotent): a stored global config without the fields gets follow
  **off**, one pick and dark pick = the default skin, light = Daylight. A fresh install gets follow on.
- **Pre-existing bug fixed on the way:** `applyViewerSettings` rebuilt the overlay from five fields, so any Settings
  change on a TV erased the admin's per-viewer Skip Intro/Credits and request-language overrides. It now copies the
  stored overlay.

**App.**
- `ThemeId` (five, each with the family its "Noir or not" branches follow: Graphite → Midnight's side, Daylight →
  Aurora's, so none of the 13 branches changed). Graphite and Daylight token sets; `RaviloColors` gains `fg`, `isLight`,
  `gradientEnd` (Graphite's gradient is its one blue).
- `RaviloThemeState` holds the settings and the device's appearance and resolves the theme. The appearance is set
  before `RaviloTheme` reads it, so a cold start never draws a wrong-theme frame, and the Home snapshot carries the
  theme settings (R212).
- **Appearance** (`seams/ThemeAppearance.kt`):
  - Android: `isSystemInDarkTheme()` (no recreation — `uiMode` is in `configChanges`).
  - Web: `prefers-color-scheme`, read once a second.
  - Mac: `ravilo_appearance_dark()` — the system's `AppleInterfaceStyle` through a new Swift export, polled once a second.
    Added without an ABI bump and guarded, so an older library just means "unknown" (drawn dark).
  - **Linux:** `DesktopAppearance.set` is ready; the Settings-portal reader comes with R337's D-Bus client.
  - Only a phone layout or the desktop reads its appearance; the TV layout is dark-only (D6).
- `SystemBarsAppearance` follows the resolved theme: the phone's status and navigation bar icons, and the Mac window's
  own appearance (`apple.awt.windowAppearance`).
- **Stays dark** (`KeepDark`, Aurora's tokens in a light theme): the film player, the Live TV player, the cast remote
  (it draws the player's picker sheets) and the hero.
- **The white sweep:** 49 whites on theme surfaces became `colors.fg` (identical in every dark theme) — the music, book
  and profile sheets, the flag strip, the genre chips, the Playing page's scrubber knob, the sort sheet. `HandsetSheet`
  and the request-language panel take the theme's surface only when the theme is light. What stays white sits on
  artwork, an accent or brand fill, a badge, a toast or the cast mini bar (a fixed dark bar in every theme).
  **`scripts/check-theme-whites.sh`** (in CI) holds each file to its count.
- **Settings ▸ Appearance** (`ThemeSection`):
  - The TV layout: the four dark themes and *This TV is always dark* (*Always dark here* on the web). A pick is the dark
    pick, and also the one pick when not following and the one pick is dark.
  - Phone and desktop: the follow switch, then the light and dark rows (the one in use marked *In use now*), or all five.
    **Also:** a dark one pick is written as the dark pick too, so the TV shows what the phone picked.
  - An older server shows the three skins as before.
- Strings `theme.*` (16) × en/da/fo. The five names are the same in every language, as Aurora/Midnight/Noir always were.

**Admin** (`app/ravilo-config` in Kotlin): *Default theme*, *Follow the device's light and dark*, *Light theme*, *Dark
theme* in global scope; the same four as per-viewer rows with R162's state chips. **The global Save now carries the
theme defaults** — it rebuilds `RaviloConfig` field by field, and without them every admin Save would have dropped them.

**Deviations.**
- The desktop's settings are the phone's Theme section in the computer's words, not the Mac's General pane or GNOME's
  `AdwPreferencesDialog` (FR-R338-5). The content is the same; the platform shape is R337's to draw.
- The receivers are out of scope (owner, dev review 8).
- The web's `<meta name="theme-color">` is not updated.

**Addendum (2026-09-30, with R337):** Linux's light/dark source is in — `DesktopAppearance` reads the Settings portal's
`color-scheme` through `LinuxPortal` (GIO over JNA) before the first frame and follows `SettingChanged`. Still `⚠
Partial`: nothing of R338 has been seen on a screen (R337's verification run hit a host incident; see R337's build notes).

## Seen on the Mac (2026-09-30, after the backend was deployed)

The server half went to production with `v1.47-29` (11:12) and the Mac app showed it at once: the migration had set
*follow* off and kept Aurora. Picking Daylight repaints the whole window while it is looked at — sidebar, toolbar,
capsule, pages — and the selected sidebar row fills with the accent, as the mockup's T·a draws it; picking Aurora
returns it. With *Match the system appearance* on, the Mac (dark) shows the dark pick and *In use now* sits under
**Dark** (`ravilo_appearance_dark` reads the system). The desktop's Theme section is the mockup's swatches.

One fix: turning *follow* off used to fall back to the stored single pick, which could be the other family from the
one on screen; it now keeps the theme in use at that moment (T·g), on the desktop and on the phone.

Still unseen: the phone, the TVs' dark-only row, the admin's editor, and a live push from another device.

## Seen on the bedroom TV (2026-09-30, the debug build beside the released app)

The dark-only row is there — Aurora · Midnight · Noir · Graphite, *This TV is always dark*, the profile line — and a
pick repaints the TV at once. Two defects of this phase's own, both fixed:

- **Left from the second theme did nothing.** The first pill wears the section's entry requester on a TV, and its
  neighbours asked the requester it does not wear; a viewer on Midnight could not step back to Aurora with the D-pad.
- **The picked pill lost the focus.** Its focus ring was a modifier that came and went ahead of the focus target, so
  becoming the active pill re-created the target; no ring anywhere until the next key press. The ring is always a
  border now, clear when there is nothing to draw.


## Amendment (2026-10-03) — the bands under the system bars are the theme's colour

**Bug, seen on the Pixel 9 (Daylight).** The status bar band and the gesture band stayed near-black
while the page under them was light, and the system drew the clock, signal and battery in dark ink on that band —
the time and the notifications could hardly be read. Dark themes were fine only because the band happened to be dark
too. Cause: the root only
paints the theme's background *inside* the safe area, so the bands showed what lies behind the app: on Android the
window's fixed `ravilo_page` (`#0A0C13`, R259), on the web `index.html`'s fixed `#0d0d1a` (and its fixed `theme-color`).

**Amended requirement.** Every page that is not the player (film, live TV, cast remote — which already paints its own)
is drawn on the theme's page colour edge to edge, under the status bar and the gesture/navigation band; only its content
is padded by the safe area. In addition `SystemBarsAppearance` takes the resolved theme's background as well as light/dark. On the web
it sets the page's own background (`html`, `body`) and the `theme-color` meta to that colour, live, so whatever the
browser or the home-screen app shows around the canvas — the status bar band, the home-indicator band, an overscroll —
is the page's colour on every theme. The video keeps its own black (`background:#000` on the `<video>`), so the player
is unchanged. Android and the desktop take the colour and keep their behaviour.

## Triage (2026-10-09, against `main` `12bffb29`)

- **Code: nothing found missing.** **Owed:** the themes seen on the phone, the TVs and the admin editor.

## Live, 2026-10-09 (Pixel 9 Pro debug 1.50-119 + Soveværelse TV debug, dev stack v1.50-118)

- **Phone — passed:** Settings → Appearance showed *Match the phone's light and dark · On*, *When the phone is light:
  Daylight*, *When the phone is dark · In use now: Aurora · Midnight · Noir · Graphite*. Each dark pick re-skinned the
  whole app live (accent, chips, bars, the music session bar); `cmd uimode night no` switched the app to Daylight at
  once and moved *In use now* to the light row; night back on returned the dark pick.
- **TV — passed:** the TV lists only the four dark themes with *This TV is always dark*; the phone's Graphite pick
  showed on the TV (synced through the profile), and picking Aurora on the TV moved the phone's dark pick to Aurora
  live. Owner's settings restored (follow on · Daylight · Aurora, phone back in night mode).
- **Not checked:** the admin editor.

## Amendment (2026-11-30, DEB-5901) — on a phone in a light theme, the detail hero's text sits on the page, not the picture

**Reported** by the light-theme pass in the design round DEB-5859 (`design/incoming/2026-11-27-continue-remove-placement/REPORT.md`,
note 2b): on the phone in Daylight, the title page's text over the artwork is dark ink.

**Read against `main` `10a53ba29`. Not a restore.**
- FR-R338-2's list of surfaces that keep dark tokens is the Home hero, the players and the receiver. The build notes
  say the same, and `KeepDark`'s only callers are `HeroCarousel` and the players.
- The film and series pages were never on that list. R257 (FR-R257-4) draws their scrims "always in the page's own
  colour". So in Daylight the shipped phone does what the spec says: dark ink on a floor that fades to the light page.
- The phone mockup draws the same thing (`Ravilo Mobile.html`, the Daylight detail frames): the artwork fades out above
  the title block, and the block sits on the page. Dark ink there is right.
- The mockup's one unreadable item, the Play pill (1.09 : 1 in the stylesheet), is the app's Daylight primary button
  (1.29 : 1), and DEB-5838 FR-1 already covers it.

**What is wrong.** On a compact layout `DetailHeroScrims` draws the floor only
(`Transparent → page 55 % at 0.45 → page at 1.0`). The text block is anchored to the bottom, so its upper lines sit
where the floor is only about 70 % page. Over a dark backdrop, Daylight's `textSecondary` (`#4A4F63`) in the
year · runtime line then measures about **3.8 : 1**. The title in `text` is about 8.5 : 1 and is fine. The desktop
layout's side tint already puts more than 88 % page under its 60 % column.

**Amended requirement (FR-R338-2).** On a compact layout in a light theme:
- The detail hero's floor (film, series, and the post-film page that shares it) is at least **80 % page colour** from
  the top of the text block down. Where the block starts depends on the title, so the floor's top is measured from it,
  not fixed.
- Every line of the block (title, kicker, meta, genre chips, flags, synopsis) reads at **4.5 : 1 or more** in the
  theme's own ink when the backdrop under it is black.
- The picture above the block is unchanged, and so is anything in a dark theme or the desktop layout.
- This is not `KeepDark`: the text block stays in the light theme's ink, as the phone mockup draws it.

**Out of scope:** the mirror case (a dark theme's secondary ink over a near-white backdrop), and the Play pill
(DEB-5838 FR-1).

**Acceptance.**
7. A test composes the compact detail hero in Daylight over a black backdrop, at the shortest block (no genres, no
   flags, a one-line synopsis) and the tallest (genres, flags, a three-line synopsis, a text title). It reads the
   floor's alpha at the measured top of the text column and asserts it is 0.80 or more. It then asserts 4.5 : 1 for
   `textSecondary` and every other ink drawn in the block, composited over black at that alpha. On a Pixel in
   Daylight, a film with a dark backdrop shows its year · runtime line clearly. Rannvá gives her eye on the
   before/after screenshot on the task. That is a check, not a design round.
