# ci / e2e runs on four runners, each with its own stack, and a summary job keeps the name

Task: DEB-11604

> Owner's ask on DEB-11559 (2026-12-29): make the path from a push to `main` to prod faster. DEB-11596's plan, step S5.
> Playwright runs 1049–1058 tests on one worker in 32–37 min, the biggest single block on the critical path once the images are built once (DEB-11600).

## Scope

Touches `.github/workflows/ci.yml` (the `e2e` job becomes four shard jobs and a summary), `docker-compose.test.yml` (the Playwright
command takes its arguments from `PW_ARGS`), `scripts/test-e2e-fixtures-in-image.sh` (reads the shard job now) and adds
`scripts/test-e2e-shards.sh`. No product code, no wire, no test is edited or skipped.
- `tests/playwright.config.ts` stands: `workers: 1`, one backend per worker. A shard is a whole stack of its own, so the rule holds inside each shard.
- DEB-11600 stands: the shards load the images `image` built and build nothing. DEB-11645 stands: fixtures are built in the loaded app image.
- DEB-11607 stands: `fail-fast-e2e` waits for the summary job, which is the job the deploy kit reads as `failure`.
- DEB-2460 and FR-231-4 stand: nothing here publishes or cancels anything.

## Requirements

**FR-1 — Four shards, each with its own full stack.** Job `e2e-shard` is a matrix over `shard` with `fail-fast: false`, named
`e2e (<n>/<N>)`, `needs: image`. `N` is the `workflow_dispatch` input `e2e_shards` (`4` or `1`, default `4`): `4` is `[1, 2, 3, 4]`, and `1` is
`[1]` and runs `--shard=1/1`, the whole suite in its old sequence on one stack, for a dispatch that wants it. A push, a pull request and the
`workflow_call` from `publish.yml` carry no input and run `4`. Until 2027-01-01 the default was `1`, so the split could be tried by dispatching `ci.yml`
on `main` with `e2e_shards=4` without pushing another branch (owner's rule, DEB-1173); it moved to `4` once two such runs were clean: run
53104478601 (`df88847a4`: 1096 tests, 0 flaky, the three expected skips, `ci / e2e` 14.8 min after its images; its one failure was another row's) and run
53111339280 (`a4c682955`: 1096 tests, 1093 passed, 0 failed, 0 flaky, 3 skipped, 11.9 min). The first push run after the flip is the third check.
Each shard downloads and loads the amd64 images, builds the fixtures, and runs
`docker compose -f docker-compose.test.yml up --no-build` on its own runner: backend, SQLite, mocks, Ravilo web and screen. The Playwright
container runs `npx playwright test --shard=<n>/<N> --reporter=list,blob` (`PW_ARGS`), still with one worker. The steps keep the names
the deploy kit reads ("Wait for the housekeeping").

**FR-2 — The checks that are not about a shard run once.** `Check CSS scoping`, `check-graceful-stop.sh` and the three Tizen bundle checks
inspect the loaded images and the tree, not a test; they run on shard 1 only.

**FR-3 — One summary job named `e2e`.** Job `e2e` `needs: e2e-shard`, runs `if: ${{ !cancelled() && needs.e2e-shard.result != 'skipped' }}` (a run whose `image` failed skips the shards and is red there already) and fails unless the shards' result is
`success`. The check run is `ci / e2e`, the name the deploy kit's ci-gate and the CI watch read, and `ci / e2e (n/N)` are the shards, which
the kit matches by the prefix `ci / e2e`. A failed shard therefore reads `failure` on the shard and on `ci / e2e`.

**FR-4 — One merged report, and a public annotation per failed test.** Every shard uploads its blob report (`playwright-blob-<n>`, always) and,
on failure, its `test-results/` (`playwright-traces-<n>`). The summary downloads the blobs, runs
`npx playwright merge-reports --reporter=github,html,json`, uploads one `playwright-report`, and writes a notice with the merged count
(`expected + unexpected + flaky + skipped`) so a drop in the number of tests is visible without a log. The `github` reporter makes each failed
test an annotation (DEB-11114 parity with `ci / unit`). Each shard writes a notice with its own Playwright time.

**FR-5 — Test.** `scripts/test-e2e-shards.sh`, listed in `scripts/checks.list`, fails if the matrix is not four shards named `e2e (n/4)` by default and one for `e2e_shards=1`, if
`PW_ARGS` does not carry `--shard=<n>/<N>` and the blob reporter, if the compose command does not read `PW_ARGS`, if `e2e` does not `need`
`e2e-shard` with `!cancelled()` and a failing step, if `fail-fast-e2e` does not wait for `e2e`, or if the merge does not use the `github`
reporter. Cannot be covered before it runs: whether any spec file leaned on an earlier file's state. That is what the dispatch runs and the
first `main` run show; a file that fails alone is fixed, not marked serial.

**FR-6 — No spec file reads a library another file scanned, and none opens a screen before the screen has what it draws (amendment 2026-12-29,
from the dispatch runs of `5306f94bd`).** The first two four-shard runs skipped 12–13 tests where the single sequence skipped 3, and two tests
were flaky that no push run had flaked:
- `title-refresh.spec.ts` (5 tests) and `title-chips-on-a-phone.spec.ts` (4) skipped on "no film in the library yet": only
  `scan-fixture.spec.ts` scans, and it sits in shard 3 while those two sit in shard 4. Both now call `ensureScannedLibrary`
  (`tests/e2e/helpers/library.ts`) in `beforeAll`: when no film is listed it starts a scan (`POST /api/processing/scan`, a 409 is as good),
  waits for a film and for the scan to end, and **fails** when there is still none. The `test.skip` lines are gone: an empty library is a failure now.
- `ravilo-screen-cast.spec.ts:35` read an empty Home feed after Stop (no focusable tile): its own scan makes Sintel searchable at discovery,
  long before the run has built the feed. `scannedItemId` now waits for the scan it started to end, and the test's timeout is 300 s.
- `ravilo-screen-settings.spec.ts:261` mocked a config of 7 and read the default 10: the app adopts the viewer's config a moment after boot
  and Settings is drawn from what it holds when it opens (`Screen.adoptLanguageOfActiveUser`). `openSettings` now waits for the config
  fetch `withConfig` recorded. The product is unchanged: a person opens Settings seconds after boot, and a redraw on late config is not in scope.

The first dispatch after those fixes (`7e54839fd`, run 52550448819) read 4 skipped and the cast test flaky a third time, with the scan finished: the
failure is the same line, a Home feed with no tile to focus. Retry passes, which fits the stop's position reaching Continue Watching (a
`home_changed`) after the screen drew Home. The cast test now waits for the server's feed to hold a tile (its message names the rows when it does not),
then asserts focus with 15 s. The summary job also writes a notice `e2e skipped tests` listing the file, line and title of each skipped test, so the
fourth skip is named by the next run and a sharded run can be compared with a push run by name.

The next dispatch (run 52560826145, `049f21b02`) named the fourth skip and read two flakes (4 skipped, 2 flaky):
- `scan-dialog.spec.ts:200` skipped on "no library is mapped": it read `.lib-scan-btn` with `count()`, which does not wait, a moment after
  `#sect-scanning` drew and before the library cards did. The test stack maps two libraries, so the test now waits for the first card and a
  missing one is a failure.
- `ravilo-screen-cast.spec.ts:35` (five dispatch runs, never a push run). The fifth run failed at the focus line with Home holding tiles before
  the stop, and its failure screenshot (`gh run download 52572451245 -n playwright-report`) shows Home drawn with its hero and Newly Added row and the
  bar's Home tab highlighted, not a tile. The cause is where the spec boots the screen: it pairs the screen before anything has scanned the
  library, so the screen's first Home draw is empty, `refocus` falls to the first bar tab, and every later draw and the return from the player keep
  focus there (`ScreenFeedKeep.retarget`, FR-59). In the single sequence an earlier file has always scanned by then. Earlier theories in this list
  (the feed, a Continue Watching tile arriving late, waiting for the scan to end) were wrong or only part of it. The spec now logs in as the admin and
  calls `ensureScannedLibrary` before the screen boots, and asserts a focused tile after the stop without a branch. The screen is unchanged: a viewer
  who signs a TV in to an empty library keeps focus on the bar until they move it, which is the FR-59 rule, not a defect found here.
- `ravilo-screen-credits.spec.ts:313` (the count-0 test, `toTenthCard`): a jump to the credits can land before the next episode's player has
  taken over, and the card never shows. The jump is idempotent, so jump and card are retried together (`toPass`, 30 s).

The test is `scripts/test-e2e-shards.sh`: it fails if either title spec stops calling `ensureScannedLibrary` or brings back the
"no film in the library yet" skip. The skip count of a sharded run against the push run is the check that no other file leans on a scan: the
first `main` run with the default at 4 must report the same skipped count as a push run (3 on `a22c45e57`).

## Measured

`npx playwright test --list --shard=n/4` on the 1058-test suite: 272, 282, 249, 255 tests (36, 14, 28, 13 files), summing to 1058; the split is by
test count, not time, so shard times decide whether it needs rebalancing.
