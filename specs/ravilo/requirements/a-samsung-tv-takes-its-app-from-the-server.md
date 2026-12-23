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

## Amendment 2026-12-19 (DEB-9213) — what the probe showed

FR-10's probe ran on the lab's Tizen 3.0 and 5.0 emulators (QA row DEB-9253). 10.0 did not run, because it takes
only a Samsung-signed package and the seat that ran the row could not sign it.

| FR-10 | 3.0 (Chromium 47) | 5.0 | 10.0 |
|---|---|---|---|
| (1) code run inside the packaged document sees `tizen` and `webapis.avplay` | yes, all four ways | yes, all four ways, and code fetched over HTTPS runs | open |
| (2) a build's markup and CSS put into it render as the packed build | yes, 144 elements equal | yes | open |
| (3) IndexedDB keeps 3 MB across an app restart, a kill and a TV power-off | yes, read in 125–190 ms | yes, 40–55 ms | open |
| (4) still installed and launches with the clock past the certificate's `notAfter` | yes | yes | open |

**FR-1 holds.** The probe ran code by `script.text`, `new Function`, indirect `eval` and `script.src`. In each case
the code saw `tizen`, `webapis` and `webapis.avplay`, including after the document had been swapped. Which of the four
the loader uses is Sjúrður's choice. The build's `ravilo-screen.js` parses on both engines. On 5.0 an ES2015 bundle
(the receiver's, not the screen build) threw a `SyntaxError` when run as text, and ran when loaded by `script.src`.
**The CSS goes in as `<style>` text, never as a `<link>` to a fetched file,** so that `url(fonts/…)` still resolves
against the package. That is the form the probe rendered, and FR-1 now says so.

**Tizen 3.0 can't reach the server, and fixing that is not this spec's job.** Every HTTPS request from the 3.0 emulator failed, XHR and
`script.src` alike, so it is not CORS. It is the known gap in `ravilo-on-a-samsung-tv-is-a-full-app.md` (the
DEB-6206 and DEB-6502 amendments). The emulator's 2017 trust store lacks ISRG Root X1, which the prod chain needs, so
the packed build can't reach prod from that emulator either. On a set without that root, FR-6's check fails
quietly and FR-4 runs the packed build. The loader changes nothing for a TV that the server already cannot reach. No
QA row measures the cause again, and this spec changes no certificate. A server-side certificate change stays the
owner's question, raised only on a viewer's report, as the DEB-6502 amendment says.

**FR-9's certificate rule waits on 10.0.** Neither emulator stopped the app on an expired certificate. The lab
author certificate's `notAfter` (2027-01-01) was passed, and the distributor certificate had already expired in 2022
when the package was installed. So on 3.0 and 5.0 a renewed certificate is no reason to raise the package version.
10.0 runs the real Samsung chain (2027-09-18 author, 2027-11-29 distributor) and decides it:
- if the app still launches past both dates, FR-9's sentence on renewed certificates is void;
- if it stops, the sentence stands.

A physical set's own answer can't be read in the lab. Per DEB-6502 the check closes on what the lab showed, and a
viewer's report reopens it.

**FR-2, amended: `/screen/**` admits the package's origin.** The shared CORS policy (`CorsPolicy.kt`) admits
`Origin: null` and `file://` only under `/api/tv` and `/api/remote`. Prod answers `Origin: null` on `/cast/` with 403.
A packaged widget's request carries `null` (5.0, measured on DEB-4721) or `file://`. In the probe, 5.0's XHR to
`/cast/` answered 200, so what each engine sends is not settled, and admitting both covers either case:
- `/screen/**` admits both origins, for `GET` only and without credentials;
- this is safe because the route is public, read-only and reads no cookie, the same reasoning that already admits
  `null` over `/api/remote`;
- `:linuxX64Test` gains one case: `GET /screen/manifest.json` with `Origin: null`, and with `Origin: file://`,
  answers 200 with the allow header.

**Wire:** nothing beyond FR-2's new route.

**Build order, amended.** Nothing in piece 2 (server and CI) depends on an engine, so it no longer waits for the
probe. Piece 4 follows piece 2 only. Piece 3 (the loader) still waits for the probe's task, which closes when 10.0
has answered (1) and (2). If either fails on 10.0, the spec comes back to Bárður, as FR-10 says.

## Amendment 2026-12-19 (DEB-9264) — 10.0 is answered without signing a probe

Tizen 10.0 installs only a Samsung-signed package. Signing the probe needs the certificate password from Proton Pass,
and none of the seats that could build or run it holds that grant (QA row DEB-9264, handed back twice). A credential
grant for one throwaway package costs more than the risk it removes. So 10.0's four answers come from packages that
are already signed.
- **(4), the certificate rule: from the released `.wgt`.** The latest GitHub release's `ravilo-tizen-*.wgt` is
  signed by CI with the real Samsung certificate. QA installs it on 10.0 as it is and moves the clock past each
  `notAfter` it carries. Then it records whether the app is still installed and still launches. That decides FR-9's
  sentence on renewed certificates, as the amendment above says. If 10.0 refuses that package, the leg closes on that
  fact. The sentence then stands, because it is the cautious side.
- **(1) to (3): on the loader itself.** The loader ships CI-signed (FR-9). Its QA on 10.0 is now the check that 10.0
  runs fetched code in the packaged document, renders the injected markup and CSS, and keeps the build in IndexedDB.
  The risk is low: 10.0's engine is far newer than 3.0 and 5.0, which passed all three, and every mechanism FR-1 needs
  is older than either. If 10.0 fails any of them, the watchdog (FR-8) runs the packed build, so a viewer is never left
  without the app. The spec comes back to Bárður before the loader is merged.

**Build order, amended again.** The probe's task (DEB-9213) closes on 3.0 and 5.0. Piece 3 (the loader) waits only for
piece 2. Its QA plan gains the 10.0 legs for (1) to (3).

## Amendment 2026-12-19 (DEB-9264) — an expired certificate does not stop the app

QA ran the released v1.83 `.wgt` (CI-signed, unmodified) on the Tizen 10.0 lab emulator (`lab-tv-10`, DEB-9264). The
package's certificates expire on 2027-09-18 (author, `author-signature.xml`) and **2027-12-18** (distributor,
`signature1.xml`, the `Ravilo-5` profile). The guest clock was set a day past each date, with the net offline and the
disk kept. Each time, the app was still installed, it launched and drew Home, and no dialog appeared. 3.0 and 5.0
had already shown the same.

**FR-9's sentence on renewed certificates is void.** A release signed with a renewed certificate is no reason to raise
the package version. The package version rises only for a change FR-9 lists: the loader, `config.xml`, or a packed
asset. So an installed TV does **not** need a phone visit when a certificate expires. The phone is needed for:
- the first install of the loader;
- a package change;
- a TV new to Ravilo, which needs a package signed with a current certificate that carries its DUID.

**Limits.** This is the lab's answer. An emulator checks the clock and the certificate as its image does, and a real
set may differ. Per DEB-6502 the check closes on what the lab showed, and a viewer's report reopens it. Two things
are not measured:
- what an expired certificate does once the app reaches a server, because the legs ran offline;
- whether a package signed with a **renewed author** certificate installs over one signed with the old certificate.
  The next certificate renewal measures that on the lab before it is released.

**Wire:** none.

## Amendment 2026-12-19 (DEB-9214) — how piece 2 serves it

Three details FR-2 left to the build, fixed while building it. None changes the wire FR-2 states.
- **`version` is added at runtime.** The image build writes `manifest.json` with `loader_min` and each file's `path`, `size`
  and `sha256` (`:ravilo-screen:syncScreenServerBuild`, in the builder stage). The server adds `version` itself
  (`ServerVersion.current`, the same value `/api/health` reports). The image's version is known only at runtime:
  publish.yml declares `BUILD_VERSION` after every compile layer so that a release build of a pushed commit stays a cache hit,
  and a compile-time version would rebuild the image for the tag alone. A server whose files do not match its manifest
  (a file missing or a different size) serves no build: every `/screen/**` answers 404, as an older server's missing route does.
- **`loader_min` is a constant in `ravilo-screen/build.gradle.kts`** (`screenLoaderMin`, 1 until the build needs more than the
  loader gives).
- **The header is exposed to CORS.** A cross-origin script reads a response header only when `Access-Control-Expose-Headers`
  names it, and FR-6's "no `X-Ravilo-Screen`, stop" is exactly that read. `/screen/**` exposes `X-Ravilo-Screen`. Every
  answer carries it, 404s included.

`/screen/<version>/<path>` answers only a path the manifest lists, under the manifest's own version: any other version, an
unlisted file or a path outside the directory is a 404. Its `Cache-Control` is `public, max-age=31536000, immutable`.
The route is `SCREEN_DIR` (the image sets `/app/screen`; a dev checkout reads `ravilo-screen/build/screen-server`).

**Wire:** none beyond FR-2's route. `package_version` is `samsung-tv-install-requests.md` FR-16, built in the same piece.

## Amendment 2026-12-19 (DEB-9215) — how piece 3 builds the loader

Details FR-1 and FR-3 to FR-8 left to the build, fixed while building it. None changes the wire or what a viewer sees.
- **The packaged document is `loader.html`.** `config.xml`'s `<content src>` is `loader.html` (a black page and one `<script src="loader.js">`).
  The packed build keeps its own page, `index.html`, which is the file the server serves too, so one file is the packed build and the
  server's build. The loader reads that page and puts its body markup, its stylesheet (as `<style>` text) and its scripts, in document
  order, into `loader.html`. The CI test stack still opens `index.html` directly, which is the *no `window.raviloLoader`* case FR-3 asks
  a build to run in. `scripts/check-tizen-loader.sh` fails a `<content src>` that is remote or is not `loader.html`.
- **Scripts run as an inline `<script>` (`script.text`, the probe's way), or as an indirect `eval` where the page forbids inline scripts.**
  The loader tries one tiny inline script first and falls back when it did not run. A packaged widget has no CSP, so a TV takes the
  first path. The CI test stack's static server sends `script-src 'self' 'unsafe-eval'` and takes the second, so the e2e spec runs the same loader
  there. `ravilo-screen-loader.spec.ts` proved it: the first push of this piece failed every test in CI for this reason alone.
- **One path for both builds.** The packed build is read by XHR from the package and run as text, exactly as a cached one is read from
  IndexedDB. FR-5's +100 ms budget is measured on that path, on the QA row.
- **`window.raviloLoader` has one member beyond FR-3's table, `reloadDue(hiddenMs, playerOpen)`**, FR-7's rule (30 minutes, a build
  pending, no player), so the build's glue (`ScreenLoader.kt`) carries no rule of its own. `api` stays 1: a build that does not call it
  loses nothing.
- **The loader's decisions are plain functions in `loader.js`** (`core`), covered by `ravilo-screen/test/loader.test.js` under node, run
  by `scripts/check-tizen-loader.sh` in CI. The spec said `jsTest`: `ravilo-screen` has no Kotlin test source set, the loader is
  not Kotlin, and the repository's Tizen guards already run `ravilo-screen/test/*.test.js` this way. The shell around them (XHR,
  IndexedDB, the DOM) is `tests/e2e/ravilo-screen-loader.spec.ts`, which drives the real packed build behind a made-up
  `https://tv.example`.
- **Where the build calls the loader.** `booted()` when the first screen has drawn (setup, sign-in, the picker, or Home's skeleton or
  saved feed). `check()` once Home has drawn content, again after 24 h, and when a player closes if a call fell due during it. The 30-minute
  rule on the app becoming visible.
- **The package version** is read from `tizen.application.getCurrentApplication().appInfo.version`, or from `config.xml` by XHR when
  that answers nothing. About shows it as `MAJOR.MINOR` once it is known.
- **The first package that ships is 2.1.0.** The loader changed after the commit that introduced it (the CSP fallback above), and FR-9's check
  asks for a raised version in any commit that changes `loader.js`. 2.0.0 was never released, so no TV holds it; 2.1.0 is still above every 1.x.
- **FR-9's check.** `check-tizen-assets.sh --version-bump` lets the commit that introduces `loader.js` ship as `2.0.0`, since `2.0.0` is
  the loader's first version; every later change to the package raises it as FR-9 says.
- **The Samsung update line** (`an-old-app-quietly-says-an-update-exists.md` FR-11, amended 2026-12-18) shows when there is no loader,
  or when the loader is present and Settings finds the server cannot give this TV a build (not `https://`, no `/screen/manifest.json` of the
  server's own, or a `loader_min` above `api`). Settings asks for the manifest itself, once, only when an update would be named.

**Wire:** none.

## Amendment 2026-12-19 (DEB-9378) — the package must build and the packed build must run inside loader.html

Found by QA on DEB-9377 against `4e34b418f`. Restores FR-1 and FR-3 (the packed build runs, in the loader's document, on every set); no new promise.
- **`config.xml` is well-formed XML.** A `--` inside its comment (the words `--version-bump`) made the Tizen packager fail with
  `The string "--" is not permitted within comments`, so no package could be built or signed. `scripts/check-tizen-loader.sh` now runs
  `xmllint --noout` on it and its selftest plants a `--` comment.
- **The bundle names its public path.** webpack's automatic public path reads `document.currentScript.src` or the last `<script src>`, and the
  loader runs the bundle as inline text, so Tizen 3.0 and 5.0 threw `Automatic publicPath is not supported in this browser` and stayed on the
  splash. `webpack.config.d/chromium-47.js` sets `output.publicPath = ''`, and `scripts/check-tizen-bundle.sh` fails a bundle that still carries
  the automatic detection. CI's Chromium never hit it; the retest is DEB-9377 leg 1 on 3.0 and 5.0.
- Not measured: the `ravilo-loader: the packed build could not be read` line QA saw once on 3.0.

**Wire:** none.

## Amendment 2026-12-23 (DEB-10369) — the server's build reports the server's version

Found by DEB-10147 on prod: a Samsung TV running the server-served build showed `dev` in the admin device list (`app_version: "dev"`, `1.84` then `dev` in its
`versions` history, which reads as a downgrade). Restores the Scope's promise that the admin shows the version the TV runs; no new promise to the wire.
- **Cause.** `raviloVersion()` is `BuildInfo.version`, generated at compile time. The image build has no `.git` (so it resolves to `dev`) and keeps the compile layers
  free of `BUILD_VERSION` so a release stays a cache hit; the web client gets its version at runtime from `window.__RAVILO_VERSION__` (224 FR-224-6), the screen
  bundle had no such path. The packed build is built in CI with `-Pravilo.versionName`, which is why it reported `1.84`.
- **The server writes its version into the bundle it serves.** `ScreenBuild.load` prefixes `ravilo-screen.js` with `window.__RAVILO_VERSION__="<version>";` and the
  manifest lists that file's size and `sha256` as served, so the loader's checks (FR-6) pass unchanged. The version is the manifest's own `version`: the server's
  `JELLYSTRUCTURE_VERSION`. Nothing in the loader or the package changes, so a TV already holding a loader gets it on its next check.
- **The JS target reads it.** `runtimeVersionOverride()` on `js` reads `window.__RAVILO_VERSION__`, as the wasm one does; `null` where nothing sets it, so the packed
  build, the cast receiver and every other JS caller still report `BuildInfo.version`.
- **Tests.** `ScreenBuildRoutesTest` (the served bundle begins with the assignment, the manifest's size and sha256 are the served bytes', every other file is untouched).
  Not covered by CI: a Samsung TV's admin row after a second launch; that is the QA row's retest.

**Wire:** none. `app_version` is the same field with the right value.

