# The images are built once, the tested ones ship

Task: DEB-11600

> Owner's ask on DEB-11559 (2026-12-29): make the path from a push to `main` to prod faster. DEB-11596's plan, step S4.
> A green run took 120–141 min, and about half of it built the same backend image twice.

## Scope

Where the backend, `ravilo-web` and `ravilo-screen` images are built, and how the two that ship reach GHCR. It changes
`.github/workflows/ci.yml`, `.github/workflows/publish.yml`, `docker-compose.test.yml`, a composite action and two scripts.
It does not change what any image contains, a Dockerfile, a tag name, a job name the deploy kit reads, or when anything is
published:
- Phase 231 stands. FR-231-4: nothing reaches GHCR before every `ci / *` job is green. The built images are workflow artifacts
  with a one-day retention until `publish` pushes them.
- DEB-2460 stands: a started run finishes, a newer push never cancels it.
- Phase 224 stands: an image reports `BUILD_VERSION`, the release's number or the short sha, as `JELLYSTRUCTURE_VERSION` /
  `RAVILO_VERSION`.
- DEB-1490 stands: both images ship as one manifest list for `linux/amd64` and `linux/arm64`. Its FR-3 carries a dated
  amendment for where they are built.
- DEB-5992 FR-8 (the carried Gradle dependency set) stands. Its restore and save moved into the composite action.
- Phase 250's fence on shared cache-mount ids stands. Its saving, one toolchain download for three builds in one job, is gone,
  because the builds are now on separate runners. Each runs in parallel, so the wall-clock cost is the slowest build and not the sum.
- The A/V sync sidecar (`publish-avsync`) is out of scope. It stays its own job and builds in `publish`.

## What happens today (measured on `c8ea6ab0b`, DEB-11596 plan §1)

- `ci / e2e` builds `app` (26 min), `ravilo-web` (10.5) and `ravilo-screen` (4.5) with `docker compose build`, one after another,
  before Playwright starts. The image it tests says `BUILD_VERSION=dev`.
- `publish (jellystructure, …)` and `publish (ravilo-web, …)` then rebuild the same Dockerfiles from scratch for both platforms:
  35–52 min for the backend (wasm 10, the two Kotlin/Native links together on one 4-core runner, 14.7 and 26, push and cache 8).
- The Kotlin compile therefore runs twice per green run, and the image prod runs is not the image the tests ran.

## Requirements

**FR-1 — Each image is built once, at t=0, on a runner of its own.** `ci.yml` has no `needs` between the image jobs and
`checks`, `unit` or `android-release`:
- Job `image` builds `jellystructure`, `ravilo-web` and `ravilo-screen` for `linux/amd64`.
- Job `image-arm64` builds `jellystructure` and `ravilo-web` for `linux/arm64`. It does not run on a pull request, which never
  publishes. The arm64 build is a job of its own so that `ci / e2e` never waits for the slower arm64 link.
- Each leg is `docker/build-push-action` with `push: false`, `provenance: false`, `sbom: false` and `outputs:
  type=docker,dest=…`, so a registry sees nothing and the archive is a plain docker archive that `docker load` reads.
- The legs share one composite action, `.github/actions/build-image`, which also carries the Gradle dependency set (DEB-5992
  FR-8): restore on every leg, export and save on `main` from the backend amd64 leg only, and only on a key miss.

**FR-2 — The archive is the hand-over.** Each leg compresses its archive with `zstd` and uploads it as artifact
`image-<image>-<arch>` with `retention-days: 1`. The build logs the archive's config digest
(`scripts/image-archive-config.sh`, read from the archive's own `manifest.json`).

**FR-3 — `ci / e2e` runs those images and builds nothing.** The job `needs: image`, downloads `image-*-amd64`, loads them, and
runs `docker compose -f docker-compose.test.yml up --no-build`. The compose file names each built service's image
(`APP_IMAGE`, `RAVILO_WEB_IMAGE`, `RAVILO_SCREEN_IMAGE`, defaulting to `jellystructure-ci/<service>:local`), so `up --build`
still builds locally. `check-graceful-stop.sh` and the Tizen bundle checks run on the loaded images, as before. The test image
now reports the build's `BUILD_VERSION` instead of `dev`. No spec under `tests/e2e` asserts either value (checked 2026-12-29).

**FR-4 — `publish` pushes the images that were tested.** After every `ci / *` job is green, each `publish (…)` leg downloads that
image's archives, and `scripts/publish-tested-image.sh`, for each platform:
- loads the archive, pushes it as `<image>:<sha>-<arch>`, and fails the leg unless the manifest the registry now holds names the
  config digest the archive carries (the digest is the image's name in the classic and the containerd image store alike);
- joins the per-arch images with `docker buildx imagetools create` into every tag: `:<sha>` on a push to `main`, `:latest` and
  `:<MAJOR.MINOR>` on a release or a manual re-publish;
- prints the list's digest, which "Verify the manifest platforms" and the arm64 smoke read as before.

`publish` builds nothing, so it needs no cache, no seed and no Gradle.

**FR-5 — What the deploy kit reads is unchanged.** The job names `ci / checks`, `ci / unit`, `ci / e2e`, `ci / android-release`,
`publish (jellystructure, Dockerfile, linux/amd64,linux/arm64, 9505, /api/health)` and `publish (ravilo-web, …)` are the same.
The `:<sha>` tag is the one manifest list. The two per-arch tags `:<sha>-amd64` and `:<sha>-arm64` are new and stay in the
registry. The identity gate compares the kit's own local build with `ghcr.io/jeggy/<image>:<sha>` by the files in `/app`, the
binary's symbol set and the version env, which are the same: same Dockerfile, same `BUILD_VERSION`.

**FR-6 — Tests.**
- `scripts/test-publish-tested-image.sh` (a step of `ci / unit`) runs the push against a local registry with two archives of an
  empty image: the list holds both platforms, every tag names the same list, each child's config is the archive's, and a missing
  arm64 archive fails before anything is joined.
- `scripts/check-arm64-images.sh` and `scripts/test-gradle-dep-seed.sh` now read the new places: the `image-arm64` legs, the
  composite action and a `publish.yml` that builds none of the two images.
- Cannot be covered before it runs on `main`: the real runner's Docker image store loading a foreign-architecture archive, and
  the artifact transfer time. The first green `main` run is the check; the QA ticket reads it.

## Acceptance

1. One green `main` run where the `publish (jellystructure, …)` and `publish (ravilo-web, …)` legs take under 10 min.
2. The pushed `:<sha>` list's amd64 child has the config digest the `image (jellystructure amd64)` job logged, which is the image
   `ci / e2e` loaded.
3. The list holds `linux/amd64` and `linux/arm64`, and "Verify the manifest platforms" is green.
4. The deploy kit's `imgdelta-be.sh` and `imgdelta-web.sh` pass against that SHA (Viti, on DEB-11596's V1 row).
5. A release run (`workflow_dispatch` of Publish for an existing version, or the next release) publishes `:latest` and
   `:<version>` as the same list, and the image reports that version.
