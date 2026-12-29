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

**FR-1 — Up to four shards, each with its own full stack.** Job `e2e-shard` is a matrix over `shard` with `fail-fast: false`, named
`e2e (<n>/<N>)`, `needs: image`. `N` is the `workflow_dispatch` input `e2e_shards` (`1` or `4`, default `1`): `4` is `[1, 2, 3, 4]`, and
`1` (also what a `workflow_call` from `publish.yml` gets, having no input) is `[1]` and runs `--shard=1/1`, the whole suite in its old
sequence on one stack. The split is tried by dispatching `ci.yml` on `main` with `e2e_shards=4` (owner's rule, DEB-1173: no other branch is
pushed); the default moves to `4` once two such runs are green and a following `main` run finishes `ci / e2e` under 20 min after its images exist. Each shard downloads and loads the amd64 images, builds the fixtures, and runs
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

**FR-5 — Test.** `scripts/test-e2e-shards.sh`, listed in `scripts/checks.list`, fails if the matrix is not four shards named `e2e (n/4)` for `e2e_shards=4` and one for the default `1`, if
`PW_ARGS` does not carry `--shard=<n>/<N>` and the blob reporter, if the compose command does not read `PW_ARGS`, if `e2e` does not `need`
`e2e-shard` with `!cancelled()` and a failing step, if `fail-fast-e2e` does not wait for `e2e`, or if the merge does not use the `github`
reporter. Cannot be covered before it runs: whether any spec file leaned on an earlier file's state. That is what the dispatch runs and the
first `main` run show; a file that fails alone is fixed, not marked serial.

## Measured

`npx playwright test --list --shard=n/4` on the 1058-test suite: 272, 282, 249, 255 tests (36, 14, 28, 13 files), summing to 1058; the split is by
test count, not time, so shard times decide whether it needs rebalancing.
