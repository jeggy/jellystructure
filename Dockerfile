# syntax=docker/dockerfile:1
# DEB-5992 FR-8 — the Gradle dependency set a recent build on `main` carried (scripts/seed-gradle-cache.sh). An empty stage
# by default, so a plain `docker build` downloads everything as before; CI replaces it with a named build context
# (`--build-context gradle-dep-seed=<dir>`, compose `additional_contexts`) holding that set's `modules-2`.
FROM scratch AS gradle-dep-seed

# DEB-1490 FR-2 — the builder always runs on the build host's own architecture (amd64): Kotlin/Native 2.3 ships no
# Linux arm64 compiler host, so the arm64 image's executable is CROSS-compiled here (linuxArm64) and only the runtime
# stage below is built per target. `docker build` with no --platform behaves exactly as before.
FROM --platform=$BUILDPLATFORM eclipse-temurin:21-jdk AS builder
WORKDIR /app

# Install Node.js (for Ravilo-web's own webpack build) plus two libraries the bare builder image
# is otherwise missing:
#   - libsqlite3-dev: the linuxX64 executable{} target links against -lsqlite3 (build.gradle.kts,
#     SQLDelight-generated code) via -L/usr/lib/x86_64-linux-gnu -- works on a dev machine that
#     already has sqlite3 installed, but ld.lld fails with "unable to find library -lsqlite3"
#     without it. Needs the -dev package specifically (not just the runtime -0 one) for the
#     unversioned libsqlite3.so symlink -lsqlite3 resolves against at link time.
#   - libatomic1: Gradle downloads its OWN Node.js (v25, separate from the apt-installed one below,
#     used for Kotlin/Wasm's yarn/npm tooling) which dynamically links libatomic.so.1 -- absent from
#     this minimal image, so kotlinWasmNpmInstall fails with "error while loading shared libraries".
#   - brotli (FR-235-2): ravilo-web's :precompressWasmJsDistribution task shells out to this CLI for
#     .br siblings when it's on PATH, silently skipping them otherwise — this Dockerfile also builds
#     (bare, unprefixed) wasmJsBrowserDistribution, which Gradle runs in every project that declares it,
#     ravilo-web included, whether or not this image's own COPY layer below ends up shipping that output.
RUN apt-get -o Acquire::Retries=5 update && apt-get -o Acquire::Retries=5 install -y --no-install-recommends curl ca-certificates libsqlite3-dev libatomic1 brotli && \
    curl -fsSL --retry 5 --retry-delay 10 --retry-all-errors https://deb.nodesource.com/setup_20.x | bash - && \
    apt-get -o Acquire::Retries=5 install -y --no-install-recommends nodejs && \
    rm -rf /var/lib/apt/lists/*

COPY gradlew ./
COPY gradle ./gradle
COPY build.gradle.kts settings.gradle.kts gradle.properties ./
# Use the committed Kotlin/JS and Wasm lockfiles before any Gradle task installs packages.
COPY kotlin-js-store ./kotlin-js-store
# settings.gradle.kts unconditionally includes :shared, :ravilo-ui, :ravilo-web, :ravilo-screen,
# :ravilo-receiver-core, and (FR-167-5) :web-static-server (the Android-only modules stay out since no
# Android SDK is present here) -- Gradle configures the WHOLE project graph before running any task, so
# every included module's directory has to exist before even a dependency-resolution pass, let alone the
# real build below. Without these, ./gradlew fails immediately with "Configuring project ':shared'
# without an existing directory".
COPY shared ./shared
COPY ravilo-ui ./ravilo-ui
COPY ravilo-web ./ravilo-web
COPY ravilo-screen ./ravilo-screen
COPY ravilo-receiver-core ./ravilo-receiver-core
# R279 — :ravilo-i18n is in that same unconditional list, and `i18n/` is its input: the whole Ravilo
# string table is generated from i18n/*.json at build time, so the module directory has to exist for
# Gradle to configure and the JSON has to exist for the generator to run. Missing them fails the
# build at configuration with "Configuring project ':ravilo-i18n' without an existing directory".
COPY ravilo-i18n ./ravilo-i18n
COPY i18n ./i18n
COPY ravilo-cast ./ravilo-cast
COPY cast-receiver ./cast-receiver
COPY web-static-server ./web-static-server
# R328/R330 — :ravilo-desktop (the Mac app) and :ravilo-castv2 (its Cast v2 sender) are in the same unconditional
# list, and ravilo-ui's desktop target depends on :ravilo-castv2: both directories must exist for Gradle to configure.
COPY ravilo-castv2 ./ravilo-castv2
COPY ravilo-desktop ./ravilo-desktop
# wasmJsBrowserDistribution's doLast block (build.gradle.kts) copies wf.css/app.css/detail.css/
# metadata.css/seeding.css/seeding.js + flags.css/flags/** from design/ into the production dist
# so the admin frontend ships styled -- Gradle's Copy task silently no-ops when its `from` source
# doesn't exist rather than failing the build, so without this the whole app renders completely
# unstyled (every settings-tab section visible at once, since the CSS that hides inactive tabs
# never loads) with no build-time error to point at the cause.
COPY design ./design
# FR-167-5 — explicit cache mount `id=`s (not just `target=`) so building this image and
# ravilo-web/Dockerfile concurrently doesn't collide on the same shared BuildKit cache storage: two
# Gradle processes writing the same unnamed /root/.gradle cache hit Gradle's own file lock
# (journal-1.lock) and one build fails outright. Confirmed live building both images at once.
# DEB-4106 FR-3 — every download the compile steps below would make happens HERE, retried on a transient upstream
# error and with its errors shown. The compile steps then find it all in the cache mounts and download nothing.
# DEB-5992 FR-8 — a warm build starts from the carried set and asks no repository for what it holds.
COPY scripts/retry-transient.sh scripts/fetch-dependencies.sh scripts/fetch-dependencies.init.gradle scripts/seed-gradle-cache.sh ./scripts/
RUN --mount=type=bind,from=gradle-dep-seed,target=/gradle-dep-seed \
    --mount=type=cache,id=gradle-shared,sharing=locked,target=/root/.gradle \
    --mount=type=cache,id=konan-shared,sharing=locked,target=/root/.konan \
    --mount=type=cache,id=npm-shared,sharing=locked,target=/root/.npm \
    ./scripts/seed-gradle-cache.sh /gradle-dep-seed && ./scripts/fetch-dependencies.sh

COPY src ./src
# R245 — the Chromecast receiver bundle (Kotlin/JS), dropped next to cast-receiver/index.html.
RUN --mount=type=cache,id=gradle-shared,sharing=locked,target=/root/.gradle \
    --mount=type=cache,id=konan-shared,sharing=locked,target=/root/.konan \
    --mount=type=cache,id=npm-shared,sharing=locked,target=/root/.npm \
    ./gradlew :ravilo-cast:syncCastReceiver --no-daemon
# DEB-9214 (a-samsung-tv-takes-its-app-from-the-server FR-2) — the Samsung screen build of this same commit, served at /screen/** with its manifest.
RUN --mount=type=cache,id=gradle-shared,sharing=locked,target=/root/.gradle \
    --mount=type=cache,id=konan-shared,sharing=locked,target=/root/.konan \
    --mount=type=cache,id=npm-shared,sharing=locked,target=/root/.npm \
    ./gradlew :ravilo-screen:syncScreenServerBuild --no-daemon
RUN --mount=type=cache,id=gradle-shared,sharing=locked,target=/root/.gradle \
    --mount=type=cache,id=konan-shared,sharing=locked,target=/root/.konan \
    --mount=type=cache,id=npm-shared,sharing=locked,target=/root/.npm \
    ./gradlew wasmJsBrowserDistribution --no-daemon
# DEB-1490 FR-2 — the arm64 cross link needs the arm64 libsqlite3.so (-L/usr/lib/aarch64-linux-gnu, build.gradle.kts).
# Ubuntu serves arm64 from ports.ubuntu.com, not archive.ubuntu.com, so the existing sources are pinned to amd64 and a
# ports source is added for arm64 only. A no-op on an amd64 build. Declared here, after every
# architecture-independent layer, because a declared ARG is part of the cache key of every RUN after it: earlier, the two
# platforms of a multi-platform build would each run the Gradle and wasm steps instead of sharing them.
ARG TARGETARCH
RUN if [ "$TARGETARCH" = "arm64" ]; then \
        . /etc/os-release && \
        dpkg --add-architecture arm64 && \
        sed -i 's/^Types: deb$/Types: deb\nArchitectures: amd64/' /etc/apt/sources.list.d/ubuntu.sources && \
        printf 'Types: deb\nURIs: http://ports.ubuntu.com/ubuntu-ports/\nSuites: %s %s-updates %s-security\nComponents: main universe\nArchitectures: arm64\nSigned-By: /usr/share/keyrings/ubuntu-archive-keyring.gpg\n' \
            "$VERSION_CODENAME" "$VERSION_CODENAME" "$VERSION_CODENAME" > /etc/apt/sources.list.d/ubuntu-ports.sources && \
        apt-get update && apt-get install -y --no-install-recommends libsqlite3-dev:arm64 && \
        rm -rf /var/lib/apt/lists/*; \
    fi

# DEB-1490 FR-2 — the executable LAST, for $TARGETARCH, copied to an architecture-neutral path. Everything above is the
# same for both architectures, so a two-platform build runs it once and only this step forks.
# DEB-2400 — the arm64 release link ran out of the 4 GB Gradle heap (Kotlin/Native runs inside that JVM) on one run in
# a few. DEB-2435 — the amd64 link did the same on aeb10080 once the Scan dialog slice (+1 494 lines) landed. The heap is
# raised for this one invocation, on both architectures, and gradle.properties' -Xmx4g still serves every other task. The two
# links never overlap (the locked gradle-shared mount serialises them), so one large heap is live at a time. The task is
# root-qualified so the link does not also build :web-static-server, which this image never copies.
# DEB-11115 — the amd64 link ran out of -Xmx6g in ci / e2e twice (Publish 52126898249 on ad3eb7bde, 52131758919 on 5298f92e2),
# after 62aa310ef linked clean; the binary grew past 6g somewhere in 62aa310ef..ad3eb7bde. Raised to -Xmx8g on both architectures,
# the ceiling the owner's seat approved (Tróndur, 2026-12-27): the 16 GB runner also holds Kotlin/Native's native LLVM memory
# outside the heap, so do not go higher here - split the link or take a larger runner instead.
RUN --mount=type=cache,id=gradle-shared,sharing=locked,target=/root/.gradle \
    --mount=type=cache,id=konan-shared,sharing=locked,target=/root/.konan \
    --mount=type=cache,id=npm-shared,sharing=locked,target=/root/.npm \
    case "$TARGETARCH" in \
        amd64) K=X64; D=linuxX64; J="-Xmx8g -XX:+UseParallelGC" ;; \
        arm64) K=Arm64; D=linuxArm64; J="-Xmx8g -XX:+UseParallelGC" ;; \
        *) echo "unsupported TARGETARCH '$TARGETARCH'" >&2; exit 1 ;; \
    esac && \
    ./gradlew :linkReleaseExecutableLinux$K -Dorg.gradle.jvmargs="$J" --no-daemon && \
    mkdir -p /out && cp build/bin/$D/releaseExecutable/jellystructure.kexe /out/jellystructure

# DEB-5992 FR-8 — the dependency set this build ends with, for the next one to start from: the whole `modules-2` of the
# Gradle home (the carried set the fetch step was seeded with, plus what that step downloaded on top of it), without its
# lock files. Built only on request (`--target gradle-dep-export --output type=local,dest=<dir>`, scripts/export-gradle-dep-seed.sh);
# no image the default build or publish.yml makes contains it. Empty when the cache mount holds nothing.
FROM builder AS gradle-dep-export-src
RUN --mount=type=cache,id=gradle-shared,sharing=locked,target=/root/.gradle \
    mkdir -p /out && \
    if [ -d /root/.gradle/caches/modules-2/files-2.1 ]; then \
        cp -a /root/.gradle/caches/modules-2 /out/ && rm -f /out/modules-2/*.lock /out/modules-2/gc.properties; \
    fi
FROM scratch AS gradle-dep-export
COPY --from=gradle-dep-export-src /out/ /

FROM debian:bookworm-slim
WORKDIR /app
ARG TARGETARCH

# libsqlite3-0 (runtime library, not the -dev package needed only at link time in the builder
# stage) -- the binary dynamically links libsqlite3.so.0 and fails to even start without it.
# libchromaprint-tools (fpcalc) -- FR-167-2. FfmpegRunner.computeFingerprint shells out to fpcalc for
# cross-episode intro/credits fingerprinting (Phase 150/159) and documents it as "must be present on
# PATH", but it was missing here. It fails closed (returns null, never throws), so without this the
# feature doesn't error -- it just silently stops detecting anything, with zero symptoms.
# python3-mutagen -- Phase 281 (FR-281-8): writes tags into audiobook parts in place when the admin turns tag
# writing on (off by default). A tagger, not an ffmpeg remux, so an M4B's chapter atoms survive. Without it the
# providers card says the switch has nothing to drive; nothing else depends on it.
# xz-utils -- Phase 313 (FR-313-11): our own encoder unpacks jellyfin-ffmpeg's portable build (a .tar.xz) into
# /config/encoder on first start when [encoder] is on. The build is not shipped in this public image (it contains
# libfdk_aac); it is downloaded and checked against its pinned SHA-256 on the operator's own machine.
RUN apt-get update && \
    apt-get install -y --no-install-recommends ffmpeg mkvtoolnix wget ca-certificates libsqlite3-0 libchromaprint-tools python3 python3-mutagen xz-utils && \
    rm -rf /var/lib/apt/lists/*

# dovi_tool -- Phase 314 kind C: converts a Dolby Vision profile 7 picture's RPU to profile 8.1 (the TVs decode 4/5/8,
# never 7) for a version file beside the film. A static musl binary, pinned by version and checksum; without it the
# card shows kind C as unavailable and nothing else changes.
# DEB-1490 FR-2 — one asset and one pinned checksum per architecture.
ARG DOVI_TOOL_VERSION=2.3.4
ARG DOVI_TOOL_SHA256_AMD64=1844258e13c26607b32224bf1fa82b595d3b35949f5467405fda560daad32b3f
ARG DOVI_TOOL_SHA256_ARM64=b4f22a7db56954efe4ed8d02276d0f991799e84602f3584711be6c9df950cb15
RUN case "$TARGETARCH" in \
        amd64) T=x86_64; SHA="$DOVI_TOOL_SHA256_AMD64" ;; \
        arm64) T=aarch64; SHA="$DOVI_TOOL_SHA256_ARM64" ;; \
        *) echo "unsupported TARGETARCH '$TARGETARCH'" >&2; exit 1 ;; \
    esac && \
    wget -q -O /tmp/dovi.tgz "https://github.com/quietvoid/dovi_tool/releases/download/${DOVI_TOOL_VERSION}/dovi_tool-${DOVI_TOOL_VERSION}-${T}-unknown-linux-musl.tar.gz" && \
    echo "${SHA}  /tmp/dovi.tgz" | sha256sum -c - && \
    tar -xzf /tmp/dovi.tgz -C /usr/local/bin ./dovi_tool && chmod 755 /usr/local/bin/dovi_tool && rm /tmp/dovi.tgz && \
    /usr/local/bin/dovi_tool --version

# yt-dlp -- DEB-2480 (DEB-2474, FR-6.3): the Auto-fetch reader for a site whose pages are built in the browser and that yt-dlp's own
# extractor understands. The release's Python zipapp (one file for amd64 and arm64; python3 is here already, for mutagen above),
# pinned to ONE release and checked against the SHA-256 that release publishes in its SHA2-256SUMS -- the build fails on a mismatch.
# Bump both ARGs together, from the release's own SHA2-256SUMS (scripts/check-ytdlp-pin.sh holds the shape). Backend image only: no Ravilo
# image carries it.
ARG YTDLP_VERSION=2026.10.26
ARG YTDLP_SHA256=e51e69e89489f199530f13d32a4342da3ddb2cf34842f364603a066db05afbf3
# DEB-3838 (DEB-3831, FR-6.3 "A patched yt-dlp"): release 2026.10.26's DR extractor answers 400 on every DR episode (upstream #17979). docker/ytdlp-patches/
# holds upstream's PR #17980 (the public diff, patch queue 0013); it is applied to the zipapp AFTER the SHA-256 check, `patch` is installed for the
# step only, and the build fails if a hunk does not apply. `--version` still reads the pin. When a release carries the fix: bump both ARGs and delete
# this step, the script and the directory.
COPY scripts/ytdlp-apply-patches.py /tmp/ytdlp-apply-patches.py
COPY docker/ytdlp-patches /tmp/ytdlp-patches
RUN wget -q -O /usr/local/bin/yt-dlp "https://github.com/yt-dlp/yt-dlp/releases/download/${YTDLP_VERSION}/yt-dlp" && \
    echo "${YTDLP_SHA256}  /usr/local/bin/yt-dlp" | sha256sum -c - && \
    apt-get update && apt-get install -y --no-install-recommends patch && \
    python3 -I /tmp/ytdlp-apply-patches.py /usr/local/bin/yt-dlp /tmp/ytdlp-patches && \
    apt-get purge -y --auto-remove patch && rm -rf /var/lib/apt/lists/* /tmp/ytdlp-apply-patches.py /tmp/ytdlp-patches && \
    python3 -I -c "import sys,zipfile; sys.exit(0 if 'season id' in zipfile.ZipFile('/usr/local/bin/yt-dlp').read('yt_dlp/extractor/drtv.py').decode() else 1)" && \
    chmod 755 /usr/local/bin/yt-dlp && \
    PYTHONDONTWRITEBYTECODE=1 /usr/local/bin/yt-dlp --version

RUN adduser --system --uid 1000 jellystructure

# --chmod/--chown on the COPY itself (FR-167-2) instead of a separate RUN chmod/chown layer -- the old
# form duplicated the whole copied content (33MB) into a second layer just to flip permissions.
COPY --from=builder --chmod=755 --chown=jellystructure /out/jellystructure /app/jellystructure
COPY --from=builder --chown=jellystructure /app/build/dist/wasmJs/productionExecutable/ /app/frontend/
# Phase 235 — ravilo-web's own bundle, so RAVILO_WEB_DIR (unset by default; opt-in for a
# single-container self-hoster, see the phase's open question 2) can point at it without needing a
# second image or a shared volume. The bare `wasmJsBrowserDistribution` run above already builds this
# as a side effect (Gradle runs it in every project that declares it); this just also ships it.
COPY --from=builder --chown=jellystructure /app/ravilo-web/build/dist/wasmJs/productionExecutable/ /app/ravilo-web-frontend/
# Phase 218 (FR-218-1) — the Chromecast receiver, served at /cast/ (a plain static directory). Taken from
# the BUILDER stage, not the build context: cast-receiver/ravilo-cast.js is gitignored (it is what
# :ravilo-cast:syncCastReceiver above writes), so a CI checkout's context holds only index.html and the
# published image would serve a receiver page with no bundle behind it.
COPY --from=builder --chown=jellystructure /app/cast-receiver/ /app/cast/
# DEB-9214 (FR-2) — the Samsung screen build and its manifest, served at /screen/**; written by :ravilo-screen:syncScreenServerBuild in the builder stage.
COPY --from=builder --chown=jellystructure /app/ravilo-screen/build/screen-server/ /app/screen/
# Phase 284 (FR-284-3) — the one tag reader/writer (python3 + mutagen, installed above): copy → save → verify → rename.
COPY --chown=jellystructure scripts/tagwrite.py /app/scripts/tagwrite.py

USER jellystructure
EXPOSE 9505

ENV FRONTEND_DIR=/app/frontend
ENV CAST_DIR=/app/cast
ENV SCREEN_DIR=/app/screen
ENV CONFIG_FILE=/config/config.toml
ENV SESSIONS_FILE=/config/sessions.json
# FR-167-2 — real bug found live-testing this image as its own non-root USER (the default; also what
# docker-compose.yml's `user: "${PUID:-1000}:${PGID:-1000}"` runs as): DB_FILE had no default here,
# so it fell back to Main.kt's "./data/jellystructure.db" -- relative to WORKDIR /app, which is owned
# by root and not writable by uid 1000. First boot crashed outright on `mkdir failed: Permission
# denied` before ever reaching the HTTP listener. docker-compose.test.yml never caught this because it
# runs the container as root (`user: "0:0"`). ACTIVITY_LOG_FILE derives its own default from DB_FILE's
# directory (Main.kt), so this one variable fixes both.
ENV DB_FILE=/config/jellystructure.db
ENV SERVER_PORT=9505
# Phase 318 (FR-318-1) — debian:bookworm-slim sets no locale, so every process this image spawns ran in
# the C locale, and every MKVToolNix tool converts its arguments through the locale's charset: mkvmerge
# -J on a non-ASCII path exits 2 with "could not be opened for reading", mkvpropedit refuses the same
# file as "not a Matroska file" without writing it, and a non-ASCII string in mkvmerge's own output is
# truncated at the first such byte with exit 0 and an empty stderr. 1 247 of 4 142 matroska files in the
# household library carry one. ffmpeg/ffprobe are immune (they open paths as raw bytes). LANG, not
# LC_ALL, so a call site can still override it; C.UTF-8 is in this base image already (`locale -a` →
# C.utf8), so no locales package and no size cost. docker-compose.yml repeats it so a RUNNING deployment
# can pick it up on a recreate, with no rebuild -- same value, they cannot disagree.
ENV LANG=C.UTF-8
# Phase 224 (FR-224-6) — the version this image was published as, from publish.yml's build-arg ("1.18"
# on a release, the short sha on a push), read at runtime by JellyfinClient's own header and /api/health.
# Declared HERE, after every compile layer, so a release build of an already-pushed commit stays a full
# cache hit — a compile-time value would recompile both images for the tag alone. Absent ⇒ "dev", which
# is also what the compiled-in BuildInfo says inside an image (no .git in the build context).
ARG BUILD_VERSION=dev
ENV JELLYSTRUCTURE_VERSION=$BUILD_VERSION

# /api/health is deliberately unauthenticated (a liveness probe for exactly this) -- see
# AuthPlugin.kt's exact-match carve-out.
HEALTHCHECK --interval=30s --timeout=5s --start-period=20s --retries=3 \
    CMD wget -qO- http://127.0.0.1:9505/api/health || exit 1

CMD ["/app/jellystructure"]
