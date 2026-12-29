# e2e builds its fixtures inside the image it tests, not from the runner's apt mirror

Task: DEB-11645

> Owner's ask on DEB-11559, 2026-12-29: "we can't keep things waiting this long for a deployment. Also for future, we need to make this faster."
> Four `main` runs in a row (`bb361e2a2`, `b41ff0023`, `4cbe68e7a`, `affcbe5eb`) went red in e2e's "Wait for the housekeeping" step, which did
> nothing but install ffmpeg and mkvtoolnix from the runner's Ubuntu mirror: the mirror 404ed `libsndfile1`, `libcaca0` and
> `libboost-filesystem1.83.0` and left dpkg half-configured. DEB-11600 (`333d5ca36`) made that install retry; it still depended on a
> third-party mirror serving the right versions on the day.

## Scope

Touches `.github/workflows/ci.yml` (the `e2e` job: the background apt step and its wait are removed, "Build test fixtures" runs in a container)
and adds `scripts/test-e2e-fixtures-in-image.sh`. No product code, no wire. Supersedes the apt install DEB-11602 moved into the background
and DEB-11600 hardened: the job-level commentary in `the-images-are-built-once-and-the-tested-ones-ship.md` FR-3 is unaffected (e2e still
builds no image). The `unit` job's own `apt-get install` of ffmpeg and mkvtoolnix (its Gradle tests call them on the host) and the
Playwright container's `apt-get install ffmpeg` in `docker-compose.test.yml` are not changed here.

## Requirements

**FR-1 — e2e installs nothing from apt on the runner.** The `e2e` job has no `apt-get` step and nothing waits for one; "Wait for the
housekeeping" waits for the disk cleanup only.

**FR-2 — the fixtures are built inside the app image.** "Build test fixtures" runs `scripts/build-fixtures.sh` with
`docker run --entrypoint bash` in `$APP_IMAGE` (`jellystructure-ci/app:amd64`, the image "Load the images" just loaded and the stack then
tests), as the runner's own uid/gid, with the script mounted read-only and `$FIXTURE_DIR` mounted at the same path. The image carries
ffmpeg 5.1 and mkvtoolnix, the versions prod runs. The fixture tree on the host is what `docker-compose.test.yml` mounted before.

**FR-3 — Test.** `scripts/test-e2e-fixtures-in-image.sh`, listed in `scripts/checks.list`, fails if the `e2e` job holds an `apt-get` or an
apt-install status file, or if "Build test fixtures" does not run the script in `$APP_IMAGE`.

## Measured

Locally, `build-fixtures.sh` in a prod image (`docker run --entrypoint bash`, 4 GB cap): 3.9 s, ffmpeg 5.1.9, mkvpropedit v74. The removed
step ran `apt-get update` plus the install of ffmpeg and mkvtoolnix in the background beside the artifact download (off the critical path
since DEB-11602, so the gain is reliability, not minutes) and, when the mirror was stale, three attempts plus a dpkg repair.

## Amendment 2026-12-29 (DEB-11604)

The `e2e` job this spec names is now the matrix job `e2e-shard` (four shards, each with these steps); `e2e` is the summary job
(`e2e-runs-on-four-runners-and-one-summary-keeps-its-name.md`). FR-1 to FR-3 hold for every shard, and `scripts/test-e2e-fixtures-in-image.sh` reads `e2e-shard`.
