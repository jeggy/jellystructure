# Phase R333 — Ravilo as a Flatpak

> Owner, 2026-09-29: *"Let's start making the ravilo flatpak app."* — after the research
> (`research-reports/ravilo-linux-flatpak-2026-09-29.md`) and two decisions the same evening: the app id is
> **`net.jebster.Ravilo`**, and *"I want to do all changes outside this repo manually unless I tell you specifically."*

## Scope

Written 2026-09-29 (dev-authored) from the research report's §2–§4.

**First of two:** **R333** (this — the Flatpak, built offline the way Flathub builds) → **R334** (the `.flatpak` on
every GitHub release, and Flathub). The Linux **player** is a later phase of its own (the report's mpv lean); until it
lands the Flatpak browses, signs in and casts, and plays nothing — R328's Linux state, packaged. **Builds on** R328
(the desktop app runs on Linux; `DesktopPaths` follows XDG), R330 (JmDNS discovery on Linux), R331 (the release
artefact pattern), phase 231 (nothing publishes before CI passes).

## Decisions

| # | Question | Decision |
|---|---|---|
| D1 | The app id | **`net.jebster.Ravilo`** (owner, 2026-09-29) — the household's own domain, Flathub-verifiable; the Mac bundle and the Android package stay `dev.jellystructure.ravilo`, nothing links them. The domain came off the de-anonymisation fence the same day |
| D2 | Runtime | **`org.freedesktop.Platform` 26.08** (released 2026-09-01, supported to 2028-09-01); the JDK from `org.freedesktop.Sdk.Extension.openjdk21` at build time only — the app ships the jlinked runtime `createDistributable` already makes |
| D3 | How the build stays offline | **the Gradle distribution and every Maven artefact as manifest sources**, listed by `:captureFlatpakSources` (the `org.meshtastic.flatpak.sources.settings` plugin, 0.2.2) and consumed through one init script that makes every repository the one offline directory |
| D4 | What Gradle configures in the sandbox | **only the desktop modules** — `-Pravilo.desktopOnly=true` (FR-R333-1); the alternative, teaching the sandbox Android, Kotlin/Native and Node, is not a build Flathub can run |
| D5 | Windowing | **X11** (`--socket=x11 --share=ipc`): OpenJDK 21 has no Wayland toolkit; XWayland serves a Wayland desktop. Revisit when Compose Desktop runs on a Wayland-capable runtime |
| D6 | Where the app's files live | unchanged — `DesktopPaths` reads `$XDG_DATA_HOME`, which the sandbox sets to `~/.var/app/net.jebster.Ravilo/data`; tokens stay the `0600` file (R328 D5's Linux fallback) |
| D7 | Architectures | **x86_64** in round 1; aarch64 is one more `targetPlatforms` entry and a builder later |
| D8 | Everything outside this repository | **the owner's, by hand** (owner, 2026-09-29): the Flathub submission, its repository, the domain's verification file, any secret. This phase and R334 list those steps; they perform none |

## Requirements

**FR-R333-1 — `ravilo.desktopOnly`.** A Gradle property, read in `settings.gradle.kts` and the four build scripts it
touches, under which the build configures nothing Flathub's sandbox cannot: settings includes only `:shared`,
`:ravilo-i18n`, `:ravilo-ui`, `:ravilo-castv2` and `:ravilo-desktop`; the root project applies neither the Kotlin
Multiplatform nor the SQLDelight plugin and declares no targets, database or backend task (it still resolves
`buildVersion` and generates nothing the desktop needs); the three libraries apply the Android plugin only outside this
mode (`apply false` in `plugins {}`, `apply(plugin = …)` + `configure<LibraryExtension>` otherwise) and declare only
`jvm("desktop")`. Every other build — every task the repo runs today — is unchanged by the property's absence.
`ci.yml` compiles `:ravilo-desktop` in both modes on every push, so the switch cannot rot unnoticed.

**FR-R333-2 — The sources file, and the offline build.** `settings.gradle.kts` applies the capture plugin; the root
script orders `:captureFlatpakSources` after `:ravilo-desktop:createDistributable` (a compile classpath is resolved when
its compile task runs — captured first, the file lists the plugins and nothing the app links against) and names the
Linux natives (`desktop-jvm-linux-x64`) so a capture on another host would still list them. The capture is always
made from an **empty Gradle home** (`-Dgradle.user.home=$(mktemp -d)`), because the plugin records downloads and a
warm cache downloads nothing. The result, `build/flatpak-sources.json`, is a list of `type: file` sources in Maven
layout under `offline-repository/`; it is **generated per release by CI and never edited by hand** (R334).
`flatpak/gradle-offline.init.gradle.kts` replaces every repository — the settings' plugin repositories before and
after `settings.gradle.kts` runs, the projects' buildscript and dependency repositories — with that directory, and the
manifest's build runs `gradle --offline` with it. The Gradle distribution itself (the wrapper would download it) is an
`archive` source with its checksum.

**FR-R333-3 — The manifest, a template.** `flatpak/net.jebster.Ravilo.yml` carries `@VERSION@`, `@COMMIT@` and
`@DATE@`; `flatpak/render.sh <out> <version> <commit>` fills them for a release (a `git` source pinned to the tag
*and* the commit, an `x-checker-data` block so Flathub's bot can at least notice a new tag) and copies the sources file
beside it, and `render.sh <out> --local` renders the working tree as a `dir` source for a local `flatpak-builder` run.
One module: run Gradle (`--offline`, `--no-daemon`, the Kotlin compiler in-process — the builders are small), copy
`createDistributable`'s app image to `/app/ravilo`, install the launcher, the desktop file, the metainfo (with this
build's release row filled in) and the icon. `finish-args` are exactly the six the report justified: `x11`, `ipc`,
`network`, `dri`, `pulseaudio` — nothing else, and the audio socket is there so the player phase adds no permission.

**FR-R333-4 — What the desktop shows.** `ravilo-desktop/linux/net.jebster.Ravilo.desktop` (`Exec=ravilo`,
`Icon=net.jebster.Ravilo`, `Categories=AudioVideo;Video;Audio;Player;`, `StartupWMClass` = what AWT names the window,
`dev-jellystructure-ravilo-desktop-MainKt`, measured) and `net.jebster.Ravilo.metainfo.xml`: id, name, a summary
without a full stop, `CC0-1.0` metadata licence, `GPL-3.0-only`, `developer id="net.jebster"`, a description that
says in its first sentence that Ravilo is the viewer for a household's jellystructure server, the launchable, homepage
/ bugtracker / vcs-browser at the GitHub repository (never the household's domain as a URL), one screenshot at a
tag-pinned raw GitHub URL, the release row as `%VERSION%`/`%DATE%` placeholders the manifest fills, OARS 1.1 with
nothing to declare, the brand's colours, categories, keywords, `requires` keyboard + pointer + a 768 px display,
`supports internet=always`. The icon is the existing 512×512 PNG (Flathub accepts ≥ 256; an SVG from
`design/ravilo/assets/brand/ravilo-mark.svg` is a later nicety).

**FR-R333-5 — Proof without the sandbox.** `flatpak/verify-offline.sh` fills an `offline-repository` from the sources
file (the capture's own cache by SHA-256, else a fetch), unpacks the very Gradle the manifest names, and runs the
manifest's build command with an empty Gradle home and `--offline`, then the built launcher's `--self-test`. It is
what this host can prove today (no `flatpak-builder` here), and what R334's CI runs before it spends a
`flatpak-builder` run.

**FR-R333-6 — The launcher.** `/app/bin/ravilo` execs jpackage's own `bin/Ravilo`, which reads `lib/app/Ravilo.cfg`
beside the jlinked runtime — the app image works from `/app/ravilo` unchanged.

## Out of scope

The Linux player (mpv, the report's §5 — its own phase) · MPRIS and the Inhibit portal (with the player) · the
`.flatpak` on the release and the Flathub submission (R334) · aarch64 · Wayland · AppImage, `.deb`, `.rpm`, Snap ·
an SVG icon · more screenshots than the one (the owner's, from a real session with stand-in data, before the Flathub
submission) · any change to the Mac app.

## Acceptance

1. `./gradlew -Pravilo.desktopOnly=true :ravilo-desktop:createDistributable` builds the Linux app image on a machine
   with no Android SDK and no Kotlin/Native toolchain (an empty Gradle home is the test); the plain build is unchanged.
2. A capture from an empty Gradle home lists every artefact the desktop build resolves — Compose, Skiko's Linux runtime,
   OkHttp, Coil, JNA, JmDNS, the Kotlin compiler and the plugins — and `flatpak/verify-offline.sh` rebuilds the app
   image from that list alone, offline, and its `--self-test` passes.
3. `flatpak-builder` builds the rendered manifest (`--local` here once installed; a tag in CI, R334), and
   `flatpak run net.jebster.Ravilo` opens the server screen, signs in and browses, its files under
   `~/.var/app/net.jebster.Ravilo/data/ravilo/`.
4. `flatpak-builder-lint manifest` and `… appstream` pass on the rendered manifest and the built metainfo.
5. `ci.yml` fails a commit that breaks the desktop-only configuration.

## Open questions

1. **HiDPI under X11.** Java 2D reads `GDK_SCALE`/`GDK_DPI_SCALE`; whether the sandbox forwards them from a scaled
   desktop is unverified here (no HiDPI display). If not, the launcher can derive `-Dsun.java2d.uiScale` from Xft.dpi.
   **Closed 2026-12-12 by FR-R333-8** (the amendment below, DEB-8300).
2. **The window class.** `StartupWMClass` names AWT's default (the main class); giving the window the app id would
   need `--add-opens java.desktop/sun.awt.X11` and a reflective write, which a Mac build would warn about. Lean: leave
   it — the desktop file's field exists for exactly this mapping.
3. **Builder memory.** Gradle runs with `-Xmx4g` (`gradle.properties`) plus the in-process Kotlin compiler; Flathub's
   builders are modest. If the first Flathub build dies for memory, `org.gradle.jvmargs` is overridable per invocation.

## Build notes (2026-09-29)

Built on Debian. The owner does not want Flatpak on the host, so the sandbox build ran in **a Fedora 44 desktop
container the owner asked for the same evening** (`~/fedora`, outside the repo: XFCE on TigerVNC, sshd, noVNC,
`flatpak` + `flatpak-builder`, the checkout bind-mounted) — acceptance 3 passed there, 4 all but the screenshot.

1. **FR-R333-1 works, and cost one surprise.** With the Kotlin Multiplatform plugin applied to the root but no target
   declared, KGP prints an *error*-level diagnostic (*No Kotlin Targets Declared*) even though the build passes; the
   root now applies KGP and SQLDelight only outside desktop-only mode (`apply false` + `apply(plugin = …)`, the
   `kotlin {}` block became `configure<KotlinMultiplatformExtension> {}`). `settings.gradle.kts` had to be reordered:
   Gradle requires `pluginManagement {}` first and the capture plugin's `plugins {}` block second. The normal build:
   `:linkDebugExecutableLinuxX64 --dry-run` resolves, and the desktop tests pass in both modes.
2. **The desktop-only app image:** 172 MB (`bin/Ravilo`, `lib/app/*.jar`, `lib/runtime`), built in 2 m 43 s from an
   empty home. `--self-test` prints *Ravilo 1.46-… · no library (not a Mac) · data … writable · OK*. Under Xvfb the
   window opens (Skia falls back from GL to software there — Xvfb has no GL; a real desktop has `dri`), renders the
   server screen, and AWT names it `dev-jellystructure-ravilo-desktop-MainKt`; that is the desktop file's
   `StartupWMClass`, and the 1280×800 window is the metainfo's screenshot.
3. **The capture's first run listed 477 artefacts and none the app links against** — `:captureFlatpakSources` ran
   before the compile tasks. Ordered after `createDistributable` it lists **834** (`repo.maven.apache.org` 419,
   `plugins.gradle.org` 267, `dl.google.com` 148 — the Android plugin's jars are on the classpath through the
   catalogue's `apply false` and come along; ≈250 MB in all). The plugin's extension lives on the root *project*, not
   on settings, which is where it is configured.
4. **FR-R333-5, the offline replay passed:** `verify-offline.sh` filled the offline repository from the capture's cache
   (834 copied, 0 fetched, 253 MB), unpacked Gradle 9.2.1 from the manifest's own archive, and with an empty Gradle home
   and `--offline` built the app image in 2 m 10 s; `--self-test` printed *Ravilo 1.46 · no library (not a Mac) · … · OK*.
   Every plugin — Kotlin, Compose, serialization, the capture plugin itself — resolved from the directory, which is the
   part that had to be seen to be believed.
5. **`jpackage`'s version:** `ravilo.macPackageVersion` (R331's property, `MAJOR.MINOR.0`) serves Linux too; the name
   is the Mac's and was not changed, since `deploy-macos.yml` passes it.

6. **Acceptance 3, in the Fedora container:** `render.sh --local`, then `flatpak-builder --user --install
   --install-deps-from=flathub --force-clean --disable-rofiles-fuse --state-dir ~/.flatpak-builder --repo ~/repo`:
   every one of the 834 sources downloaded, Gradle ran offline inside the sandbox (*BUILD SUCCESSFUL in 2m*), the app
   exported and installed (162 MB); `flatpak run net.jebster.Ravilo` opened the server screen on the VNC desktop in
   three seconds, WM_CLASS as the desktop file names it, files under `~/.var/app/net.jebster.Ravilo/data/ravilo/`.
   Two things the container taught: Fedora's `flatpak-builder` unpacks a zip with **`bsdunzip`** (its own package),
   and without `/dev/dri` the sandbox has no GL, so Skia draws in software there (a real desktop has `dri`).
7. **Acceptance 4:** `flatpak-builder-lint manifest` — clean. `appstream` and `repo` — one finding each, the same one:
   the screenshot URL (now the commit's, not the tag's — `%COMMIT%`) is unreachable until that commit is pushed, so
   the catalogue mirrors no screenshot (`appstream-missing-screenshots`, `appstream-screenshots-not-mirrored-in-ostree`).
   The `control` relations moved from `requires` to `recommends` on the linter's advice. Both pass once pushed;
   R334's CI lints only pushed commits.
8. **The metainfo's placeholders are `%VERSION%`/`%DATE%`/`%COMMIT%`, not `@…@`:** the manifest's own `sed` that fills them is
   itself rendered, and `s/@VERSION@/@VERSION@/` would have become `s/1.46/1.46/`.

## Triage (2026-10-09, against `main` `12bffb29`)

- **Code: nothing left.** **Owed:** the two lint findings are the screenshot URL of a commit not yet pushed — they
  clear once `main` is pushed (the owner's call); HiDPI on a real display.

## `main` pushed (2026-10-12) — the lint gate is cleared

The owner answered the DEB-668 card with **push now, cut v1.52 after the QA device sweep**, and `main` was pushed to
`origin` the same day (`d37f1a7a..6c386d6a`, 8 commits). The triage note above said the two lint findings *"are the
screenshot URL of a commit not yet pushed — they clear once `main` is pushed"*. That condition is now met, so the
findings are expected to clear on the next lint run; **they have not yet been re-run**, and this amendment records the
precondition falling rather than the result.

**Still owed:** the lint re-run showing both findings gone, and HiDPI on a real display (a device test — no device on
the board has a HiDPI Linux display, so that half may stand as a limitation rather than an owed test; decide it when
the lint re-run lands).

## Amendment 2026-11-22 — the icon at every size a desktop looks for (DEB-5246)

> Owner, DEB-5246, 2026-11-22: after installing the Flatpak, no Ravilo icon showed *"on the launcher in the task bar
> etc"*. Asked where: *everywhere — app menu and taskbar*, on **KDE Plasma**, *"but make it work both in gnome and
> kde"*.

**What was measured** (v1.71's release `ravilo-linux-1.71.flatpak`, imported into a throwaway Fedora 42 container;
nothing was installed on a device):

- The bundle exports what FR-R333-4 promises and nothing more. It has the desktop file (`Icon=net.jebster.Ravilo`,
  `StartupWMClass=dev-jellystructure-ravilo-desktop-MainKt`), the metainfo, and **one** theme icon,
  `hicolor/512x512/apps/net.jebster.Ravilo.png`. `flatpak-builder` adds appstream icons at 64 and 128 px, but those are
  for software centres; no desktop shell reads them.
- Run from the bundle under Xvfb with a window manager, the window is one taskbar client. Its WM_CLASS is the desktop
  file's `StartupWMClass`, and it sets `_NET_WM_ICON` (96×96). The second top-level window, class `Ravilo`, is GDK's
  leader window, which is never mapped. Open question 2's lean still holds.
- With the export directory on `XDG_DATA_DIRS`, KDE's `kiconfinder6` and GTK 3's icon theme both resolve
  `net.jebster.Ravilo` to the 512 px file at every size asked. Without it, neither finds anything.

So the 512-only icon resolves in a clean session, but not on the owner's Plasma, and the cause on that machine is not
measurable from here. Every Flathub app ships its icon at the common sizes as well, and nearly all of them ship an SVG.
That puts the icon in directories that every icon cache and theme index already lists, so no desktop has to fall back
across sizes to find it. FR-R333-4's *"the icon is the existing 512×512 PNG"* and §Out of scope's *"an SVG icon"*
are superseded by:

**FR-R333-7 — The icon is installed at every common size, and as an SVG.** The Flatpak installs
`net.jebster.Ravilo` into `hicolor` as a PNG at **32, 48, 64, 128, 256 and 512 px**
(`/app/share/icons/hicolor/<n>x<n>/apps/net.jebster.Ravilo.png`), plus
`/app/share/icons/hicolor/scalable/apps/net.jebster.Ravilo.svg`.
- Every size is R341's Mac/Linux icon (FR-R341-1/2), the same drawing as today's 512: the about-66 % mark with its
  glow on the flat `#000B25` tile. The Linux icon keeps its tile at every size (owner, R341). The bare small jellyfish
  of FR-R341-3 is the web tab's, not this.
- `scripts/render-brand-icons.sh` renders each PNG from the same SVG document it already renders `ravilo.png` from, and
  writes that document as the scalable SVG. The files are committed under `ravilo-desktop/linux/icons/`. The 512 stays
  byte-identical to `ravilo-desktop/icons/ravilo.png`.
- The manifest installs each file with its own line. The desktop file's `Icon=` is unchanged. Nothing outside the
  Flatpak changes: not the Mac's `.icns`, not the window icon.

**Acceptance (FR-R333-7):**
1. The built bundle's `/export/share/icons/hicolor/` holds all six PNG sizes and `scalable/apps/…svg`, each the size
   its directory names (`ostree ls` after `flatpak build-import-bundle`, as measured above).
2. `flatpak-builder-lint` stays clean on the manifest and the appstream.
3. In a clean container with the bundle's export on `XDG_DATA_DIRS`, `kiconfinder6` and GTK's icon theme each resolve
   `net.jebster.Ravilo` to the scalable SVG or a PNG that is not the 512.
4. The owner installs the next release's `.flatpak` on the KDE Plasma machine. The app menu entry and the running
   window's taskbar entry both show the Ravilo icon. No QA device runs KDE Plasma or GNOME (this host has no desktop
   session), so that test is the owner's, and GNOME's proof is acceptance 3.

If acceptance 4 still shows no icon, the cause is that session's icon cache or `XDG_DATA_DIRS`, not the package.
That goes back to DEB-5246 as a note to the owner, not as more code.

## Amendment 2026-12-12 — the window comes up at the desktop's scale (DEB-8300)

> Found on DEB-8279, the aarch64 Flatpak on a MacBook under Fedora Asahi (KDE Plasma 6 on Wayland). Tróndur on
> DEB-8300, 2026-12-12: *"do it, next in the Ravilo queue."* This closes **Open question 1** with a promise.

**What was measured.** The built-in display runs at **1.7×** (`kscreen-doctor`: physical 3024×1890, logical
1779×1112). KWin is set to let X11 apps scale themselves (`kwinrc [Xwayland] Scale=1.7`), and it publishes that as
`Xft.dpi: 163` (163 ÷ 96 ≈ 1.70). Ravilo runs on XWayland, because the manifest grants `x11` and not `wayland` (D5). Its
TestDriver `info` reads `window=1280x800 … scale=1.0`. So the window is 1280×800 *physical* pixels, about 60 % of the
size of every other app on that screen; Brave, beside it in the DEB-8279 screenshot, is at full size. Nothing in the app
or the launcher (`flatpak/ravilo`) reads `Xft.dpi`, `GDK_SCALE` or `sun.java2d.uiScale` today. The JDK's own detection
reads `GDK_SCALE` (integers only) and GNOME's `scaling-factor` setting, and on this KDE session it found neither. This
answers the half of Open question 1 that was unverified. A Wayland desktop does not forward its scale to X11 apps
through those variables. It forwards it through `Xft.dpi`, and only when it wants the app to draw at that scale. When the
compositor scales the window itself (KDE's *Scaled by the system*, GNOME's default for X11 apps), `Xft.dpi` stays at 96.

Nothing here is aarch64's. Any KDE Wayland session with fractional scaling shows it, and so does an X11 Plasma or GNOME
session whose only scale signal is `Xft.dpi`.

**FR-R333-8 — On Linux, the window comes up at the scale the desktop asks X11 apps to draw at.** At start-up the app
takes **one** scale from the first of these that is set and valid, in this order, and uses it for the whole session:

1. **The user's explicit override, which always wins.** That is `sun.java2d.uiScale` given to the JVM. The Flatpak way to
   set it, for example `flatpak override --user --env=JAVA_TOOL_OPTIONS=-Dsun.java2d.uiScale=1.25 net.jebster.Ravilo`
   or a variable the engineer names, is written in the Flatpak section of `ravilo-desktop/README.md`. A value the
   user sets is used as given, even below 1.
2. **`GDK_SCALE`** in the environment, when it is a whole number of 1 or more. That is the JDK's own variable, and
   Plasma's and GNOME's X11 sessions set it to agree with `Xft.dpi`.
3. **`Xft.dpi` ÷ 96.** The value comes from the X server's resource database (the root window's `RESOURCE_MANAGER`), or
   from XSETTINGS `Xft/DPI` when the resource is absent. A result below 1.0 is taken as 1.0, and a result above 4.0 as
   4.0.
4. Otherwise **1.0**, which is today's behaviour.

**A fractional scale stays fractional.** 163 dpi draws at 1.70 (±0.05). It is not rounded to 1 or 2. Ravilo has no
separate text size, so a desktop's text-only enlargement that raises `Xft.dpi` (GNOME's *Large text*) enlarges Ravilo as
a whole. Chromium-based browsers do the same on X11.

**Two sources are never multiplied.** One scale is chosen, and the JDK's own detection must not apply on top of it. On a
session where the compositor already scales the X11 window, `Xft.dpi` is 96 and Ravilo draws at 1.0. The window ends up
the size of the desktop's other apps either way, never twice that size.

**The window fits the screen.** The default window stays **1280×800 logical** (`WindowBounds`). At 1.7 that is
2176×1360 physical pixels. A saved size from FR-R328-5 is also logical, and it may have been saved at 1.0 when the
window was maximised. Whichever size the window opens at is shrunk to fit the work area of the screen it opens on,
at the new scale. The 360×600 minimum (FR-R337-11) still holds, and a saved position that is still on a display is
kept.

The scale is read once, at start-up. Moving the window to a monitor with a different scale, or changing the desktop's
scale while Ravilo runs, applies on the next start. X11 has one `Xft.dpi` for all monitors, so a mixed-scale
multi-monitor desktop gets one scale for all of them. That is a limitation, not a defect.

**How it is built is the engineer's choice.** Either the app's start-up decides the scale before AWT initialises (Java 2D
reads `sun.java2d.uiScale` once), or the launcher (`flatpak/ravilo`) passes it in. Running natively on Wayland would also
meet this FR. That path is not closed, but it is not cheap: the Flatpak jlinks the runtime's stock OpenJDK 21 (D2), which
has no Wayland toolkit (D5). It would mean shipping the JetBrains Runtime as a build source and running Compose on its
Wayland toolkit, and the manifest's `--socket=x11` would become `--socket=wayland` plus `--socket=fallback-x11`. If that
path is taken, it amends D2 and D5 here first. Whichever path is taken, no `finish-args` permission is added for this
FR. **The Mac app is unchanged.** macOS gives AWT the Retina scale itself, and none of these sources exists there.

**Acceptance (FR-R333-8):**
1. A desktop JVM test of the choice, written as a pure function of (override, `GDK_SCALE`, `Xft.dpi`). It checks:
   - each source wins over the ones below it;
   - 163 → 1.70 ±0.05, 96 → 1.0, 72 → 1.0, 480 → 4.0;
   - empty, zero, negative and malformed values fall through to the next source;
   - an override of 0.9 is kept as 0.9.

   A second test covers the window. A saved 3024×1890 at 1.7 on a 1779×1112-logical work area opens inside that work
   area, and the minimum holds.
2. On `lab-kde` with the display above 1× and *Apply scaling themselves*, the Flatpak from the fix's commit reports
   `scale=` equal to `Xft.dpi` ÷ 96 (±0.05). With no saved bounds, a first start opens the window at 1280×800
   logical, and text in a screenshot is the same height as a Qt or Chromium app beside it. If the lab cannot run
   KDE on Wayland with a scale, an X11 Plasma session with `Xft.dpi` set to 163 exercises the same path, and the verdict
   says which one ran.
3. On the same session set to *Scaled by the system*, Ravilo reports `scale=1.0` and the window is the size of the other
   apps there, not twice that size.
4. A GNOME control: at 1× it reports `scale=1.0`. At 2× on Wayland with GNOME's defaults, the window is the logical size
   of GNOME's own apps, not double. The verdict records the `scale=` it read and `Xft.dpi`.
5. With the override from the README set to 1.25 on the KDE session from step 2, Ravilo reports `scale=1.25`.
6. A window that was maximised at 1.0, then started on a session at 1.7, opens inside the work area.
7. On the MacBook from DEB-8279, if the board ticks it: the window opens at the desktop's scale, compared beside Brave
   as in the DEB-8279 screenshot. This is the original report. If the device is not ticked, steps 2 to 6 stand for it
   and the verdict says so.

Open question 1 is closed by this amendment. The 2026-10-12 *"HiDPI on a real display"* owed test is the same thing,
and acceptance 2 to 7 now covers it.

**Build note (DEB-8302, 2026-12-12) — how it is built.** The start-up path was taken, but not through
`sun.java2d.uiScale`. OpenJDK 21's X11 toolkit (the Flatpak's, and `eclipse-temurin:21` here) **truncates** that
property to a whole number: under Xvfb `1.7` and `1.25` both gave a JDK scale of 1.0, and only `2` took. So `Main.kt`
(`UiScale.applyAtStartup`, before anything starts AWT) chooses the scale as above, **pins the JDK at 1**
(`sun.java2d.uiScale=1`, which also stops its own `GDK_SCALE` / `Xft.dpi` reading from applying on top), and Compose
draws every window's content at `density × scale` (`UiScale.Scaled`). A window's size is in AWT units, which are then
device pixels, so it is the logical size times the scale; `WindowBounds` keeps a saved size logical and shrinks it to the
work area. `Xft.dpi` is read through `libX11` and JNA (`X11Scale`), so no `finish-args` permission and no new
artefact. Checked under Xvfb with `Xft.dpi: 163`: `scale=1.698`, a 1280×800-logical window of 2173×1358, and a saved
3024×1890 opening at the 3024×1890 screen's work area.

## Amendment 2026-12-12 — opening Ravilo leaves no crash report (DEB-8301)

> Found on DEB-8279, the aarch64 Flatpak on a MacBook under Fedora Asahi (KDE Plasma 6). Tróndur on DEB-8301,
> 2026-12-12. This amends **FR-R333-6**'s launcher by one line and keeps its promise: `/app/bin/ravilo` still execs
> jpackage's own `bin/Ravilo`.

**What was measured** (the x86_64 v1.78 bundle in the Fedora 44 QA container; `strace -f -k`). jpackage's launcher
(`bin/Ravilo`, `LinuxLauncher.c`) forks at the top of `main`. The child `dlopen`s `libapplauncher.so`, asks `rpm -qf` and
`dpkg -S` which package owns the launcher, writes the answer to a pipe and returns from `main`. The parent reads it and
starts the JVM. The child's `exit()` runs the library's finalisers, which call `__cxa_pure_virtual`, and the child dies
by `SIGABRT` about 30 ms into every launch (`pure virtual method called`, `terminate called without an active
exception`). The app carries on, because the parent never notices. The Flatpak's launcher links `libstdc++` dynamically
and so the library stays mapped after `dlclose`; the JetBrains Runtime's launcher on this host and in the Debian
container links it statically and does not abort. The fault is in the JDK's launcher, in a child process, and nothing in
this repository's code runs there.

**Why that is a defect on a real desktop.** The kernel hands every `SIGABRT` to the desktop's core handler. On Fedora
KDE `systemd-coredump` stores a core and starts DrKonqi (`drkonqi-coredump-launcher@`). On GNOME ABRT raises its
problem report. The viewer is told that Ravilo crashed each time it opens.

**FR-R333-9 — Opening Ravilo produces no crashed process that a desktop reports.** `flatpak/ravilo` sets the **soft**
core-size limit to 0 (`ulimit -S -c 0`) before it execs `bin/Ravilo`, so the launcher's child, and the app, are started
with core dumps off. `systemd-coredump` reads that limit from the kernel's `%c` and then stores nothing and logs no dump;
without a core there is no DrKonqi or ABRT prompt. The hard limit is left alone, so a user can raise the soft limit
again for the app's own debugging. The launcher still execs `bin/Ravilo` with every argument it was given, and the app
starts as it did.

It deliberately does not remove the abort: the child is in the JDK's launcher and is invisible to the user. Removing
the launcher (running the JVM from `Ravilo.cfg` directly, or shipping the JetBrains Runtime's launcher) changes FR-R333-6
and D2, and is a decision of its own if `pure virtual method called` ever matters beyond a stderr line. A JVM crash of
the app itself still writes `hs_err_pid*.log`; it just leaves no core.

**Acceptance (FR-R333-9):**
1. `scripts/test-flatpak-launcher.sh`, run in CI's first job: with the launcher's target swapped for a stub, the stub
   sees a soft core limit of 0, the hard limit unchanged, and every argument as given.
2. On `lab-kde` (and the aarch64 bundle on Fedora Asahi, as DEB-8279 did), with the Flatpak from the fix's commit: start
   it three times, wait 5 s each, and `coredumpctl list` shows no `Ravilo` row and no `drkonqi-coredump-launcher@`
   unit starts (`systemctl --user list-units 'drkonqi*'`). The window opens and signs in as before.

## Amendment 2026-12-18 — the launcher starts the JVM itself, so nothing aborts (DEB-9164)

> QA failed DEB-8301's fix (DEB-8304, 2026-12-12, the aarch64 bundle on Fedora Asahi 45, KDE Plasma 6); the finding is
> DEB-9164. This **amends FR-R333-6 and replaces the mechanism of FR-R333-9**; the promise of FR-R333-9, that opening
> Ravilo leaves no crashed process a desktop reports, stands. The decision the 2026-12-12 amendment left open ("running the
> JVM from `Ravilo.cfg` directly … is a decision of its own") is taken here, on the evidence below.

**What QA measured.** With `ulimit -S -c 0` in the launcher no core was stored, yet every launch still added a
`coredumpctl` row, started a `drkonqi-coredump-launcher@` unit, wrote a DrKonqi record and raised the tray notification
*Application Crash* about 1.5 s after launch (a D-Bus monitor on `org.freedesktop.Notifications` `Notify` saw it for the
unfixed control and for both fixed runs). The core limit decides whether a core is *stored*; it does not stop the kernel
handing the `SIGABRT` to the desktop's handler, and the handler's own reporting does not depend on the stored core. The
abort itself has to go.

**FR-R333-6 (amended) — The launcher.** `/app/bin/ravilo` no longer execs jpackage's `bin/Ravilo`. It execs the
jlinked runtime's own `java` (`/app/ravilo/lib/runtime/bin/java`) with what jpackage wrote to `lib/app/Ravilo.cfg`: the
`java-options=` lines, then `-cp` with the `app.classpath=` lines joined by `:`, then `app.mainclass=`, then every argument
the launcher was given, as given (`$APPDIR` and `$ROOTDIR` are substituted, as jpackage does). `bin/Ravilo` and
`libapplauncher.so` stay in the app image, unused: the image layout and the way the Mac builds it are unchanged.
Compose's runtime has no `bin/java` (jlink strips the native commands), so the manifest installs the build JDK's `java`
there. It is the JDK that jlinked that runtime, so they match by construction.

**FR-R333-9 (amended) — Opening Ravilo produces no crashed process that a desktop reports.** The abort was in the child
that jpackage's launcher forks at start-up. With that launcher not run there is no such child, and the app's own process
is the only one. The launcher **no longer sets a core limit**: a real crash of the JVM now reaches the desktop's crash
handler like any other app's, which is what a viewer reporting a crash needs; `hs_err_pid*.log` is written as before.

**Not changed.** The window class, the app id, the `.desktop` file and the icon are as before (AWT names the window from
the main class, not from the executable). The process is now called `java` in `ps` and in a task manager's process list.

**Acceptance (FR-R333-9, replacing the 2026-12-12 list):**
1. `scripts/test-flatpak-launcher.sh`, run in CI's first job: with the runtime's `java` swapped for a stub and a sample
   `Ravilo.cfg`, the stub gets the options, the classpath, the main class and then the viewer's arguments, in that
   order and unsplit; jpackage's launcher is not run; the core limit is what the session had; and the manifest installs
   `java` where the launcher execs it.
2. On `macbook-personal-fedora` (aarch64 Fedora Asahi, KDE Plasma 6), with the Flatpak built from the fix's commit, and
   a D-Bus monitor on `org.freedesktop.Notifications` `Notify` started **before** launch and kept for 45 s, with
   screenshots from launch (DEB-8304's method): there is no `Notify` from the Crash Reporting System, no new `Ravilo` row
   in `coredumpctl list`, and no new `drkonqi-coredump-launcher@` unit, on three launches. The window opens, signs in,
   and plays a film with sound (libmpv is found as it was).
