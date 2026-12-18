# A Samsung TV takes its app from the server
Task: DEB-9203

> Owner, DEB-9203, 2026-12-18: *"Let's investigate how we can make our tizen clients update without a phone."* After
> the investigation (the task's `investigation` document) he picked option A in a comment (`ac9c86e1`): *"Yes let's go
> a A."* He asked one more question there: *"how about startup performance? Will it be possible to make it fast, if it
> needs to load the latest version from the server at every start?"* FR-5 is the answer. His summary of the deal
> (`ebf7debc`): *"someone at least once a year will be on the same network as the Samsung TV with an android phone
> with ravilo installed and install a new version from the phone there."*

## Scope

- **What it is.** The Samsung `.wgt` becomes a **loader**. It still packs a whole `ravilo-screen` build, but it runs
  the build that the server it is signed in to serves, and falls back to the packed one. A server deploy then
  reaches every TV on that server without a phone. The Chromecast receiver already works this way (`/cast/**`,
  Phase 218).
- **Why a TV can't install its own update.** `tizen.package.install()` needs
  `http://tizen.org/privilege/packagemanager.install`. Samsung keeps that privilege at the platform level, and our
  Samsung-issued certificate can't sign for it. Neither a Settings button nor an admin push could install a package.
  So neither is built.
- **What still needs the phone.** The first install of the loader on each TV. A change to the package: the loader
  itself, `config.xml` (a privilege), or a packed font, flag or image. A TV new to Ravilo. And possibly the
  certificate expiry (2027-09-18 author, 2027-11-29 distributor): FR-10's probe measures whether an installed app
  stops launching once its certificate has expired.
- **Clients and server.** `ravilo-screen` (loader and build), the backend (one public static route), the release
  workflow, and the phone's Samsung overview (an additive field). Amended in their own files, 2026-12-18:
  `samsung-tv-install-from-the-phone.md` (FR-10, FR-11), `samsung-tv-install-requests.md` (FR-2, FR-4) and
  `an-old-app-quietly-says-an-update-exists.md` (FR-11). `ravilo-on-a-samsung-tv-is-a-full-app.md` FR-15 (*same
  `.wgt`, `config.xml` gains nothing*) still holds: the loader needs no new privilege.
- **Not in scope.** No admin-page control: the admin's device list already shows each TV's version, and with this
  piece that is the version the TV runs. No `tizen.package` call. No change to Android TV, the phone app's other
  screens, Ravilo Web or the Mac.

## Requirements

**FR-1 · The package is a loader with a packed build inside.** The `.wgt` holds:
- a small loader script, `loader.js`, that runs on the oldest engine we support (Tizen 3.0). It is plain JS or a
  separate small Kotlin/JS bundle, under 40 KB, as Sjúrður chooses. It has no strings and no DTOs, so the constitution's Samsung exception (*no table of its own and no DTO of its own*) holds;
- the **packed build**: `index.html`, `screen.css`, `ravilo-screen.js` and the two shims, exactly as today;
- the **packed assets** (`fonts/`, `flags/`, `ravilo-mark.svg`, `icon.png`). These are only ever read from the package.

The packaged document is always the document. A build's markup, CSS and scripts are put into it. The app never
navigates to a remote page and never sets a remote `<content src>`. Samsung's forums report that a remote document
loses `tizen` and `webapis`, and AVPlay needs `webapis`. The app's origin stays the package's, so DEB-5129's
`Origin: null` handling is unchanged.

**FR-2 · The server serves its own screen build.** The backend image carries the `ravilo-screen` build of the same
commit. It is served at `GET /screen/{...}` the way `/cast/{...}` is (`Server.kt:979`): public, no device token, and
with a header `X-Ravilo-Screen: build` so a captive portal's 200 does not pass as ours.
- `GET /screen/manifest.json` (no-cache) answers
  `{"version": "<raviloVersion()>", "loader_min": <Int>, "files": [{"path": "ravilo-screen.js", "size": <Int>, "sha256": "<hex>"}, …]}`.
  `files` lists the built `index.html`, `screen.css`, `ravilo-screen.js` and the two shims, and nothing from the
  packed assets. The manifest is written at image build time.
- Every listed file is served under a path that names the version, `GET /screen/<version>/<path>`, with a long
  `max-age`. The server's existing gzip compression applies.
- An older server has no such route. Its 404 means *no server build* (FR-4).
- **Wire:** additive. A new public route and nothing changed on any existing route or DTO.

**FR-3 · `loader_min` and the loader's API.** The loader exposes one object, `window.raviloLoader`, and an integer
`api`, which starts at 1. A build declares the lowest `api` it runs under as `loader_min`, a constant in
`ravilo-screen`'s build. The contract:

| Member | What it does |
|---|---|
| `api` | The loader's API level. |
| `packageVersion` | The `.wgt`'s `config.xml` version (FR-9). |
| `booted()` | The build calls it once its first screen has drawn: setup, sign-in, the profile picker or Home's first frame. |
| `check()` | The build asks the loader to look for a new server build (FR-6). |
| `pending` | The version of a downloaded build waiting for the next start, or `null`. |
| `reload()` | Restarts into the pending build (FR-7). |

A build must run when `window.raviloLoader` is absent. That covers the CI test stack (`ravilo-screen` image, 247
FR-2) and any old package. A build that needs more than the loader gives raises `loader_min`. A loader never
downloads a build whose `loader_min` is above its `api`.

**FR-4 · Which build runs.** At launch the loader picks, without touching the network:
1. the **active cached build**, when there is one, it is not marked bad, and its `loader_min` ≤ `api`;
2. otherwise the **packed build**.

A pending build (FR-6) becomes active at this launch, before the choice. The cache lives in IndexedDB under the
version. A small `localStorage` record names the active and pending versions. A build is written whole before the
record names it, so a launch never reads half a build. FR-10's probe confirms IndexedDB on each engine. An engine
without it runs only the packed build.

**FR-5 · A launch never waits for the server.** *(The owner's startup question.)* Nothing in FR-4 is a network
request. Running a cached build costs one IndexedDB read of about 2 MB. Its budget:
- cold start to Home on `ravilo-tv-5` (Tizen 5.0 emulator) grows by **no more than 100 ms** against today's packed
  start, median of five cold starts, measured on the task;
- `ravilo-on-a-samsung-tv-is-a-full-app.md` FR-14's 5 s to Home on the owner's 2019 set still holds.

**FR-6 · The check runs after Home, never during a play.** The build calls `check()` once per app start, after Home
has drawn its first content, and again after every 24 h the app stays open. It never calls it while a player is open.
A call that falls due during a play waits until the player closes. The loader then:
- reads the stored server address (`ravilo.screen.serverUrl`). If it isn't `https://`, it stops. A plain-HTTP server
  never sends code to a TV;
- asks `GET <server>/screen/manifest.json` with a 10 s deadline;
- stops when the answer is not the FR-2 manifest (404, no `X-Ravilo-Screen`, malformed), when the version equals the
  active one, when that version is marked bad, or when `loader_min` > `api`;
- otherwise downloads each listed file. Each must match its `size`, and its `sha256` where the engine has
  `crypto.subtle`. It stores them as the pending build.

A different version counts, not only a newer one. A server rolled back is followed back. A failure leaves everything
as it was, logs one line and shows nothing. It is tried again on the next call.

**FR-7 · When a pending build starts.** At the next launch (FR-4). A Samsung keeps a backgrounded app suspended,
sometimes for days, so also on return. When the app becomes visible after **at least 30 minutes** hidden, a pending
build exists, and no player is open, the build calls `reload()`. The viewer lands on Home of the new build, signed
in as before: the device token, the profile and the settings live in `localStorage` and are untouched. A return
after less than 30 minutes, or with a player open, never reloads.

**FR-8 · A build that fails to start is never run twice.** When the running build throws before `booted()`, or hasn't
called it within 20 s of launch, the loader marks that version bad, drops it from the cache and restarts into the
packed build. A bad version is never downloaded again. The next different version is. The packed build is never
marked bad.

**FR-9 · The package carries its own version.** `config.xml`'s `version` stops being stamped from the release tag.
It is a **package version**, committed in `ravilo-screen/wgt/config.xml`. It starts at **`2.0.0`**, above every
`1.x` package installed today, so the loader installs over them as an update. It is raised by hand (minor) in the
commit that changes anything FR-1 packs other than the packed build: the loader, `config.xml`, or a packed asset.
It is also raised in a release signed with a renewed certificate, when FR-10's probe shows an expired certificate
stops the app. `deploy-tizen-tv.yml` keeps its `[0-255].[0-255].[0-65535]` ceiling check and its tag-named asset,
and drops the `sed` that stamps the version. `scripts/check-tizen-assets.sh` gains one check: a change under
`ravilo-screen/wgt/` outside the packed-build files without a version change fails.

**FR-10 · The probe comes first.** Before the loader is built, on the Tizen 3.0, 5.0 and 10 lab emulators, a
throwaway package proves:
1. a script fetched over HTTPS and run inside the packaged document runs, and sees `webapis.avplay` and `tizen`;
2. a build's markup and CSS put into the packaged document render as the packed build does;
3. IndexedDB holds a 3 MB build across an app restart and a TV restart;
4. the app is still installed and launches after the emulator's clock has moved past its certificate's expiry. This
   decides FR-9's certificate rule.

Each result is recorded on the probe's task. If (1) or (2) fails on an engine, the spec comes back to Bárður before
any loader code. There is no physical Samsung for QA (since 2026-11-30). The owner's own set is the last check, after
merge, when he chooses.

**FR-11 · Settings ▸ About.** About keeps *App version* (the running build's `raviloVersion()`) and *Server version*.
It adds one line, *Package*, with `raviloLoader.packageVersion` as `MAJOR.MINOR`, shown only when the loader is
present. New key `settings.package_version`: en *Package*, with da/fo drafts in the same commit. The Samsung update
line is `an-old-app-quietly-says-an-update-exists.md` FR-11 as amended on 2026-12-18.

**FR-12 · The phone's overview compares packages.** The FR-4 release check in `samsung-tv-install-requests.md`
already downloads the release `.wgt`. It now also reads `config.xml`'s `version` from it (that spec's FR-16). The viewer row gains
`package_version: String?` (`@SerialName("package_version")`, `MAJOR.MINOR.PATCH`), non-null only in Ready. The
phone's *Your Samsung TVs* card compares the TV's installed version (FR-11 of the phone spec, read from the TV) with
`package_version` when the row carries it:
- *Install on TV* when Ravilo isn't on it;
- *Update* when the TV's package is older;
- *Up to date* and *Reinstall* when they are equal.

Its *On the TV* and *Latest* lines read *Package 2.0*. A row without the field (an older server) keeps today's
comparison against `ready_from_release`. **Wire:** one additive field on the viewer row. An installed phone ignores
it and goes on comparing with the tag. Its TV then reads `2.0` against a `1.x` tag, which is never *older*, so an
old phone offers no update. That is right for every package up to the next package change.

## Verification

- **Probe:** FR-10 on the three emulators, on the probe's task.
- **`:ravilo-screen` tests:**
  - the FR-4 choice: no cache, active, pending promoted, bad, `loader_min` too high;
  - FR-6's stops and its download, with sizes and hashes;
  - FR-7's reload rule: 29 and 31 minutes hidden, a player open;
  - FR-8's watchdog: a throw, a 20 s silence, the packed build never marked.
  `ravilo-screen` has no test source set today (`src/jsMain` only). This piece adds `jsTest`. The loader's
  decisions (FR-4, FR-6 to FR-8) sit in one pure function that the test covers. The rest of `loader.js` is a thin
  shell around it.
- **`:linuxX64Test`:**
  - `/screen/manifest.json` answers the image's version and files;
  - `/screen/<version>/ravilo-screen.js` has the header and the long `max-age`;
  - the release check reads `package_version` from a fixture `.wgt`;
  - the viewer row carries it only in Ready.
- **`:ravilo-ui:desktopTest`:** the overview's three outcomes against `package_version`, and the old comparison
  without it.
- **CI:** `check-tizen-assets.sh` fails a packed-asset change with no version change.
- **QA on the emulators:**
  - install the 2.0.0 loader over a 1.x package and stay signed in;
  - deploy a test server with a newer build and see it arrive on the next launch, and after a 31-minute background;
  - serve a build that throws, and see the packed build start and the bad build never return;
  - cold start within FR-5's budget.

## Build order

1. **Probe** (FR-10). A throwaway package and its emulator runs. No production code.
2. **Server and CI:** FR-2, FR-9 and FR-12's server half. The route, the manifest, the image, the workflow, the
   asset check and `package_version`.
3. **The loader and the build's half:** FR-1, FR-3 to FR-8 and FR-11. It ships as the 2.0.0 package.
4. **The phone's overview:** FR-12's phone half.

Pieces 2 to 4 are blocked by 1. Piece 3 is blocked by 2. Piece 4 can follow 2.
