# A failed `ci / *` job cancels its own run, so the queued Publish run starts

Task: DEB-11607

> Owner's ask on DEB-11559, 2026-12-29 (planned on DEB-11596, step S1): make the path from a push to `main` to prod faster.
> On 2026-12-29 `564eb0df7` failed `ci / checks` at +1 min, `cb284919a` at +1, `70b8e674a` at +2 and `182788e40` failed
> `ci / unit` at +22. Each held the single Publish slot (`cancel-in-progress: false`) until `ci / e2e` ended at about +77:
> about 280 min of slot time for runs that could no longer publish, while the next push waited.

## Scope

Touches `.github/workflows/ci.yml` (eight `fail-fast-<job>` sibling jobs at the end of the file), the `permissions` block of `ci.yml`, `publish.yml` and the four `deploy-*.yml` workflows that call `ci.yml` (a called
workflow cannot hold more than its caller: DEB-10252), the `publish.yml` concurrency comment and CLAUDE.md's DEB-2460 sentence.
No product code, no wire. The `macos` job (a reusable workflow, absent on a push to `main`) is not given the step.
Job names `ci / checks`, `ci / unit`, `ci / e2e`, `ci / android-release` and the publish legs are unchanged. The deploy kit and the CI
watch read the new meaning first (DEB-11606, DEB-11605).

## Requirements

**FR-1 — a failed job cancels the run, from a job of its own.** For each of the eight jobs (`checks`, `home-assistant`,
`autofetch-sandbox`, `unit`, `android-release`, `image`, `image-arm64`, `e2e`) a sibling job `fail-fast-<job>` has
`needs: <job>` and `if: failure() && github.event_name != 'pull_request'`. It writes one annotation,
`fail-fast: <job> failed — run cancelled so the queued run starts`, then runs `gh run cancel ${{ github.run_id }}` with
`GH_TOKEN: ${{ github.token }}`. On a pull request nothing is cancelled (a fork's token is read-only) and the run ends `failure`
as before. The failed job itself still reads `failure`.

*Amendment, 2026-12-29 (DEB-11607).* The first version put this as the last step of each job. On the first real failure
(`bb361e2a2`, e2e's housekeeping step) the step ran and the run was cancelled in 5 s, but the failed job's own conclusion became
`cancelled`. The deploy kit's `ci-red.sh` and the CI watch read a failed job by `failure`, so that run would have read as "a newer
push took the slot". A sibling job that needs the failed one runs after its conclusion is written, so it stays `failure`.

**FR-2 — `actions: write`, everywhere it is needed.** `ci.yml`, `publish.yml`, `deploy-linux.yml`, `deploy-macos.yml`,
`deploy-play-store.yml` and `deploy-tizen-tv.yml` declare `actions: write`; one that did not would be a `startup_failure`.

**FR-3 — DEB-2460 stands.** A newer push never cancels a started run. A run whose ci is green is never cancelled by this step,
because only a failing job runs it. A run that has a failed `ci / *` job could never publish (FR-231-4: nothing goes to GHCR before
CI is green), so nothing publishable is lost.

**FR-4 — the meaning of `cancelled` changes, and is said where it is read.** A cancelled run with a failed `ci / *` job is **red**.
`publish.yml`'s concurrency comment and CLAUDE.md say so.

**FR-5 — e2e still reports every failure.** No Playwright `maxFailures`: the cancel is of the run, not of the test list.

## Test

`scripts/test-ci-fail-fast.sh` (a check in `scripts/checks.list`) asserts that all eight jobs have their `fail-fast-<job>` sibling, with the `needs`, the condition,
the annotation text and the cancel command, that the six workflows declare `actions: write`, and that no `maxFailures` was added.
The behaviour itself — a planted `checks` failure cancels the run within about 3 min, a green run is unaffected, a pull request
ends `failure` — can only be seen on GitHub, so it is the first red push run after the commit and the QA ticket.
