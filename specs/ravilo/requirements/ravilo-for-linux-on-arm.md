# Ravilo for Linux on ARM — an aarch64 `.flatpak` beside the x86_64 one
Task: DEB-8278

> The owner asked on 2026-12-12 (DEB-13) for Ravilo to install on ARM Linux, first on the owner's MacBook M2 under
> Fedora Asahi. Until now `deploy-linux.yml` (R334) built `x86_64` only. Device QA is DEB-8279.

## Scope

Touches `.github/workflows/deploy-linux.yml`, `.github/workflows/release-info.yml`, the capture settings in
`build.gradle.kts`, a new `flatpak/merge-sources.py`, and the Flatpak section of `ravilo-desktop/README.md`. The
manifest template, `render.sh`, `verify-offline.sh` and the app's code are unchanged: the manifest's native modules
(libass, libplacebo, zimg, mpv, …) build from source on either architecture, and the app's JNA structs are LP64 on both.
Flathub stays out of scope (R334 §Flathub's AI policy).

## Requirements

**FR-1 · Each architecture captures its own sources, on its own hardware.** The `sources` job runs once on
`ubuntu-latest` (x86_64) and once on `ubuntu-24.04-arm` (aarch64), never under emulation. Each capture names its own
Compose/Skiko natives to the capture plugin (`-Pravilo.flatpakPlatform=linux-x64` or `linux-arm64`; `linux-x64` when
absent, so a local capture behaves as before), checks that its list holds `desktop-jvm-<platform>` and
`skiko-awt-runtime-<platform>`, and replays the build offline with `verify-offline.sh`, including `--self-test`.

**FR-2 · One manifest builds both architectures.** A `manifest` job merges the captured lists with
`flatpak/merge-sources.py`: an artefact both lists hold is kept once, as it was; an artefact only one list holds gets
`only-arches: [<arch>]`. Two lists that put different bytes (different `sha256`) at the same `dest`/`dest-filename`
fail the job. The merged `flatpak-sources.json` is rendered into the one `ravilo-flatpak-manifest` artifact, so the
x86_64 build fetches exactly what it fetched before.

**FR-3 · A bundle per architecture, each linted.** The `flatpak` job runs per architecture on that architecture's
runner in Flathub's own (multi-arch) image, lints the manifest before and the repository after, as R334 does.

| Architecture | Bundle | Run artifact |
| --- | --- | --- |
| x86_64 | `ravilo-linux-<N>.flatpak` (unchanged) | `ravilo-linux-flatpak` (unchanged) |
| aarch64 | `ravilo-linux-<N>-aarch64.flatpak` | `ravilo-linux-flatpak-aarch64` |

**FR-4 · An ARM failure never withholds the x86_64 bundle.** The matrix legs do not cancel each other. On a published
release, `attach` uploads every bundle that built; the run is still red when a leg failed, so the gap is visible.

**FR-5 · `latest.json` keeps `linux` as the x86_64 file.** The ARM file is listed under the new key `linux-aarch64`.
The `linux` key never points at the ARM file: without this rule both files map to `linux` and the last one wins. The
key is additive; a reader that knows only `linux` is unchanged.

**FR-6 · The bundle runs on a 16 KB-page kernel.** Asahi's kernel uses 16 KB pages, so every prebuilt ELF in the
bundle must align its `LOAD` segments to at least 16 KB. Measured 2026-12-12: Skiko 0.9.22.2's `libskiko-linux-arm64.so`
and JNA 5.19.1's `linux-aarch64/libjnidispatch.so` both align to 64 KB (`0x10000`). Everything else in the bundle is
built from source by the SDK's aarch64 toolchain. DEB-8279 proves it on the device.

## Out of scope

- A download button for the ARM file on jellystructure.jebster.net. The site reads `latest.json`, and its source is
  not in this repository. FR-5 gives it the key to read.
- Flathub. Unchanged: nothing here submits anything there.

## Acceptance

1. A `workflow_dispatch` run of `deploy-linux.yml` produces both run artifacts, each passing `flatpak-builder-lint`.
2. The x86_64 bundle has the same name and artifact as before. (Superseded by the 2026-12-14 amendment below: from
   v1.80 on it is `ravilo-linux-x86_64-<N>.flatpak`.)
3. DEB-8279 installs the aarch64 bundle on the MacBook M2 under Fedora Asahi, and it starts and plays.

## Amendment 2026-12-14 — the architecture comes before the version (DEB-8673)

The owner asked, on DEB-8673, that both Linux files say their architecture and that the version is always the last
part of the name before the extension. The FR-3 table becomes:

| Architecture | Bundle | Run artifact |
| --- | --- | --- |
| x86_64 | `ravilo-linux-x86_64-<N>.flatpak` | `ravilo-linux-flatpak` (unchanged) |
| aarch64 | `ravilo-linux-aarch64-<N>.flatpak` | `ravilo-linux-flatpak-aarch64` (unchanged) |

- **A-1 · Forward only.** The names apply to every release cut after this commit. Files already attached to a release
  (`ravilo-linux-1.79.flatpak`, `ravilo-linux-1.79-aarch64.flatpak` and older) are never renamed or re-uploaded.
- **A-2 · `latest.json` reads both shapes.** FR-5's keys are unchanged: `linux` is the x86_64 file and `linux-aarch64`
  the ARM file, whichever naming the latest release used. A Linux file whose name carries neither `x86_64` nor
  `aarch64` is the x86_64 one, as it was before DEB-8278.
- **A-3 · The site offers the ARM file.** The "Out of scope" line about jellystructure.jebster.net no longer holds: the
  owner asked for it here. The site's source is still not in this repository (`~/jellystructure/site` on the server);
  its Ravilo page gets a Linux ARM card reading `linux-aarch64`, beside the x86_64 one reading `linux`.

The other platforms' names (`ravilo-<platform>-<N>.<ext>`, owner 2026-09-30) are unchanged; each ships one
architecture.
