@file:OptIn(org.jetbrains.kotlin.gradle.ExperimentalWasmDsl::class)

import java.net.InetSocketAddress
import java.net.ServerSocket

plugins {
    alias(libs.plugins.kotlin.multiplatform) apply false // R333 — applied below, unless this is the Flatpak's desktop-only build
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.sqldelight) apply false           // R333 — likewise
    // AGP declared here (apply=false) so its classes are on the shared classpath
    // before KGP's AgpWithBuiltInKotlinAppliedCheck fires in :ravilo-ui/:ravilo-android.
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.android.application) apply false
}


// R333 (FR-R333-2) — `:captureFlatpakSources` (the settings plugin in settings.gradle.kts puts its extension here).
// The task must run LAST: a compile classpath is resolved when its compile task runs, so a capture that ran first
// (Gradle's default order for two unrelated tasks) listed the plugins and nothing the app links against (R333 build
// notes: 477 of ~740 artefacts the first time). The Linux natives (Skiko) are named so a capture on another host
// would still list them. DEB-8278 (FR-1): each architecture's capture names its own — `-Pravilo.flatpakPlatform=linux-arm64`
// on the ARM runner — so the merged list can mark them `only-arches`.
extensions.findByType(org.meshtastic.flatpak.sources.FlatpakSourcesExtension::class.java)?.apply {
    mustRunAfterTasks.set(listOf(":ravilo-desktop:createDistributable"))
    targetPlatforms.set(setOf(providers.gradleProperty("ravilo.flatpakPlatform").getOrElse("linux-x64")))
    platformDependencies.set(setOf("org.jetbrains.compose.desktop:desktop-jvm-{platform}:${libs.versions.compose.multiplatform.get()}"))
}

// R333 (FR-R333-1) — the Flatpak's build (`-Pravilo.desktopOnly=true`, see settings.gradle.kts): the backend is not
// part of it, so this project declares no targets, no database and none of its tasks; only `buildVersion` and the
// version-catalogue plugins below are used by the desktop modules.
val desktopOnly: Boolean = providers.gradleProperty("ravilo.desktopOnly").orNull == "true"

if (!desktopOnly) {
    apply(plugin = libs.plugins.kotlin.multiplatform.get().pluginId)
    apply(plugin = libs.plugins.sqldelight.get().pluginId)
}

if (!desktopOnly) configure<app.cash.sqldelight.gradle.SqlDelightExtension> {
    databases {
        create("JellystructureDb") {
            packageName.set("dev.jellystructure.db")
        }
    }
}

if (!desktopOnly) configure<org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension> {
    // DEB-1490 FR-1 — both Linux targets, one set of options. The per-arch library directory is the only difference:
    // ld.lld doesn't search multiarch lib dirs, and the arm64 one is the builder's cross copy of libsqlite3-dev.
    listOf(linuxX64() to "x86_64-linux-gnu", linuxArm64() to "aarch64-linux-gnu").forEach { (target, libDir) ->
        target.apply {
            binaries {
                executable {
                    entryPoint = "dev.jellystructure.main"
                    baseName = "jellystructure"
                    // ld.lld doesn't search multiarch lib dirs; --allow-shlib-undefined lets libsqlite3.so's
                    // glibc symbol references (pow, dlclose) resolve at runtime via the system linker.
                    linkerOpts("-L/usr/lib/$libDir", "--allow-shlib-undefined")
                    // Runtime allocator override for experiments: -PnativeAllocator=std|custom
                    (project.findProperty("nativeAllocator") as String?)?.let { freeCompilerArgs += listOf("-Xallocator=$it") }
                }
            }
            // Phase 140 — the repo's first native tests (linuxX64Test) link the whole of linuxX64Main
            // (SQLDelight-generated code references sqlite3) but the auto-created test binary doesn't
            // inherit executable{}'s linkerOpts above; same fix needed here or `./gradlew linuxX64Test`
            // fails at the link step with "unable to find library -lsqlite3", not a compile error.
            binaries.getTest("DEBUG").linkerOpts("-L/usr/lib/$libDir", "--allow-shlib-undefined")
        }
    }

    wasmJs {
        browser {
            webpackTask {
                mainOutputFileName = "jellystructure.js"
            }
        }
        binaries.executable()
    }

// Phase 319 (FR-319-1/2) — the build's yarn lockfiles (`kotlin-js-store/yarn.lock`, `kotlin-js-store/wasm/yarn.lock`)
// carry no package inside an open advisory. Every package below is toolchain-only (webpack, its dev server, karma,
// mocha and their trees); the one advised package a production bundle holds is ws's browser stub. The remedy for a
// Dependabot alert here is this list plus `kotlinUpgradeYarnLock` / `kotlinWasmUpgradeYarnLock` — Dependabot itself
// cannot open a PR because Kotlin keeps no package.json beside the lockfile. Each line is the highest first-patched
// version across the open alerts on 2026-10-15; drop a line once a Kotlin upgrade's own toolchain is past it.
// A resolution for a package that is not in a root's tree still writes that package (and its whole tree) into the
// lockfile, so each root gets only what its own tree holds — the Wasm root's is `ws` and nothing else.
val advisoryResolutions: List<Pair<String, String>> = listOf(
    "proxy-addr" to "^2.0.8",
    "shell-quote" to "^1.11.0",
    // One by-name resolution for both majors: yarn v1 does not honour a `minimatch@<range>/brace-expansion` path for a
    // nested consumer (measured — the entries were written and nothing was remapped), so the 1.x line's one consumer,
    // minimatch 3, runs on the 2.x release. Its `require('brace-expansion')` call is the same CommonJS function.
    "brace-expansion" to "^2.1.7",
    "js-yaml" to "^4.3.2",
    "fast-uri" to "^3.1.9",           // 2026-10-25: GHSA-333x-w4r6-6crp, GHSA-wjr9-j795-jxcr, GHSA-xhq7-xmqj-769h, GHSA-w74x-v6f9-j3xg
    "ws" to "^8.23.0",                // Ktor's JS client pins ws exactly; 2026-12-04: GHSA alerts 66 and 70 (fixed in 8.23.0), both roots
    "socket.io-parser" to "^4.2.7",
    "engine.io" to "^6.6.12",         // 2026-12-04: alert 67 (fixed in 6.6.12)
    "compression" to "^1.8.2",
    "source-map-js" to "^1.2.2",
    "body-parser" to "^1.20.9",       // 2026-10-25: GHSA-27r3-jxmh-p828
    "webpack" to "^5.104.1",          // Kotlin pins webpack / webpack-dev-server exactly
    "webpack-dev-server" to "^5.2.6",
    "qs" to "^6.16.0",                // express asks for ~6.15, which this one has to cross
    "follow-redirects" to "^1.16.2",  // 2026-10-22: GHSA-8r9p-f939-6h3c, GHSA-q3jh-wrc6-jgq8 (1.16.0 via http-proxy); 2026-10-31: GHSA-mrwp-f3q8-3g9p
    // Major crossings — kept only while the FR-319-4 checks pass (FR-319-3).
    "serialize-javascript" to "^7.1.3", // 2026-10-25: GHSA-m5mm-p8h7-m29v
    "diff" to "^8.0.3",
    "uuid" to "^11.1.1",
    "**/mocha/glob" to "^14.0.6",       // 2026-10-31: GHSA-3g3m-2fjr-6pw4; 2026-12-04: alert 62 (fixed in 14.0.6); mocha's copy only, karma, karma-webpack and rimraf need glob 7
    "**/mocha/glob/minimatch" to "^11.0.8", // 2026-12-04: alerts 63, 64, 69 (fixed in 11.0.8); glob 14's own copy only, karma and glob 7 need minimatch 3
    // 2026-12-04: alerts 68, 71-77, 61, 65, 74 — each one a patch above what the lockfile holds, none crosses a major.
    "cross-spawn" to "^7.1.0",
    "websocket-driver" to "^0.8.1",
    "http-proxy-middleware" to "^2.0.12",
    "webpack-dev-middleware" to "^7.4.6",
    "terser" to "^5.51.3",
)

if (!desktopOnly) {
    // The yarn roots are created by whichever subproject first applies the JS / Wasm yarn plugin, after this script
    // has been evaluated; the env that reads the resolutions is produced lazily, at task execution.
    val root = rootProject
    gradle.projectsEvaluated {
        root.extensions.findByType<org.jetbrains.kotlin.gradle.targets.js.yarn.YarnRootExtension>()?.let { yarn ->
            advisoryResolutions.forEach { (path, range) -> yarn.resolution(path, range) }
        }
        root.extensions.findByType<org.jetbrains.kotlin.gradle.targets.wasm.yarn.WasmYarnRootExtension>()?.let { yarn ->
            advisoryResolutions.filter { (path, _) -> path == "ws" }.forEach { (path, range) -> yarn.resolution(path, range) }
        }
    }
}

tasks.register<Exec>("runBackend") {
    description = "Compile and run the backend server for local development"
    group = "application"
    dependsOn("linkDebugExecutableLinuxX64")

    val configDir = rootProject.layout.projectDirectory.dir("config").asFile
    val frontendDir = layout.buildDirectory.dir("dist/wasmJs/developmentExecutable")
    val binary = layout.buildDirectory.file("bin/linuxX64/debugExecutable/jellystructure.kexe")

    doFirst { configDir.mkdirs() }

    commandLine(binary.get().asFile.absolutePath)
    environment("CONFIG_FILE", configDir.resolve("config.toml").absolutePath)
    environment("SESSIONS_FILE", configDir.resolve("sessions.json").absolutePath)
    environment("FRONTEND_DIR", frontendDir.get().asFile.absolutePath)
    environment("SERVER_PORT", "9505")
}

tasks.register("runDev") {
    description = "Compile backend + frontend (incremental), then start API server (port 9505) + admin frontend dev server (port 8081) + Ravilo web dev server (port 8082)."
    group = "application"
    dependsOn("linkDebugExecutableLinuxX64", "syncDesignAssets", ":ravilo-web:wasmJsBrowserDevelopmentWebpack")

    // These are set from doLast and read by the buildFinished callback below.
    var backendProc: Process? = null
    var frontendProc: Process? = null
    var raviloWebProc: Process? = null

    // buildFinished fires when the Gradle build ends — including on Ctrl+C cancellation — even
    // when the Gradle daemon JVM stays alive. A JVM shutdown hook alone is not enough because the
    // daemon doesn't exit on Ctrl+C; it stays alive to serve the next build.
    @Suppress("DEPRECATION")
    project.gradle.buildFinished {
        backendProc?.destroyForcibly()
        frontendProc?.destroyForcibly()
        raviloWebProc?.destroyForcibly()
    }

    doLast {
        // Kill any leftover instances from previous runs before starting fresh.
        // Use SIGKILL so the socket is released immediately rather than waiting for graceful shutdown.
        ProcessBuilder("pkill", "-KILL", "-f", "jellystructure.kexe").inheritIO().start().waitFor()
        ProcessBuilder("pkill", "-KILL", "-f", "webpack-dev-server").inheritIO().start().waitFor()
        // Bug fix (2026-07-03): the bind-test below turned out to be an unreliable predictor —
        // SO_REUSEADDR only relaxes the bind it's set ON, and Ktor's own listening socket (built by
        // its Native CIO engine, no config knob for it — checked EngineConnectorBuilder's source)
        // never gets it, so this JVM's own reuseAddress-enabled test socket binding successfully says
        // nothing about whether the *actual* server's plain bind() will. A flat, unconditional grace
        // period is a cruder but honest backstop for the same OS-level socket-teardown lag, on top of
        // (not instead of) the bind-test and the retry loop below.
        Thread.sleep(400)
        // Poll until port 9505 is actually bindable (up to 5 s), not just "nothing answers".
        // A plain connect-test (ECONNREFUSED = free) is an insufficient proxy: the OS can still
        // refuse a fresh bind() for a brief window right after SIGKILL-ing the old listener even
        // though nothing is actively accepting connections on the port anymore. That gap crashed the
        // Kotlin/Native backend outright — EADDRINUSE from Ktor's embeddedServer(...).start() escapes
        // its internal engine coroutine uncaught (unlike appScope/rootScope's own launches, which do
        // have a CoroutineExceptionHandler) and aborts the whole process (SIGABRT/134). Testing an
        // actual bind (with SO_REUSEADDR, like a real server would use) is the only proxy that matches
        // what the real server needs to succeed at. A local fun, not a one-off block, because a crashed
        // attempt's own port hold can outlast its own exit just as easily as the original pkill target's
        // did — re-checked before every retry below, not just this first attempt.
        fun waitForPortBindable() {
            val deadline = System.currentTimeMillis() + 5_000
            while (System.currentTimeMillis() < deadline) {
                val bindable = try {
                    ServerSocket().use { s ->
                        s.reuseAddress = true
                        s.bind(InetSocketAddress("localhost", 9505))
                    }
                    true
                } catch (_: Exception) {
                    false
                }
                if (bindable) break
                Thread.sleep(200)
            }
        }
        waitForPortBindable()

        val configDir = rootProject.layout.projectDirectory.dir("config").asFile
        configDir.mkdirs()
        val frontendDir = layout.buildDirectory.dir("dist/wasmJs/developmentExecutable").get().asFile
        val binary = layout.buildDirectory.file("bin/linuxX64/debugExecutable/jellystructure.kexe").get().asFile

        // Locate node binary (newest version in ~/.gradle/nodejs/)
        val nodeHome = File(System.getProperty("user.home"), ".gradle/nodejs")
        val node = nodeHome.listFiles()
            ?.filter { it.isDirectory && it.name.startsWith("node-") }
            ?.maxByOrNull { it.lastModified() }
            ?.resolve("bin/node")
            ?: error("Node.js not found in ~/.gradle/nodejs")

        // Locate webpack-dev-server in Kotlin's yarn tooling (~/.kotlin/kotlin-npm-tooling/)
        val yarnTooling = File(System.getProperty("user.home"), ".kotlin/kotlin-npm-tooling/yarn")
        val toolingNodeModules = yarnTooling.listFiles()
            ?.filter { it.isDirectory }
            ?.firstNotNullOfOrNull { it.resolve("node_modules").takeIf { f -> f.isDirectory } }
            ?: error("Kotlin npm tooling not found in ~/.kotlin/kotlin-npm-tooling")
        val webpackDevServer = toolingNodeModules.resolve(".bin/webpack-dev-server")

        val webpackConfig = layout.buildDirectory.file("wasm/packages/jellystructure/webpack.config.js").get().asFile
        if (!webpackConfig.exists()) error("webpack.config.js not found at ${webpackConfig.absolutePath}")

        val raviloWebConfig = layout.buildDirectory.file("wasm/packages/jellystructure-ravilo-web/webpack.config.js").get().asFile
        if (!raviloWebConfig.exists()) error("ravilo-web webpack.config.js not found at ${raviloWebConfig.absolutePath}")

        println("[runDev] Starting admin frontend dev server on http://localhost:8081")
        println("[runDev] Starting Ravilo web dev server     on http://localhost:8082")
        println("[runDev] Starting backend API server        on http://localhost:9505")

        fun Process.pipeToGradle(prefix: String) {
            val out = System.out
            Thread {
                inputStream.bufferedReader().forEachLine { out.println("[$prefix] $it") }
            }.apply { isDaemon = true; start() }
            Thread {
                errorStream.bufferedReader().forEachLine { out.println("[$prefix] $it") }
            }.apply { isDaemon = true; start() }
        }

        val frontend = ProcessBuilder(node.absolutePath, webpackDevServer.absolutePath, "--config", webpackConfig.absolutePath)
            .directory(webpackConfig.parentFile)
            .apply {
                environment()["KOTLIN_TOOLING_DIR"] = toolingNodeModules.absolutePath
                environment()["NODE_PATH"] = toolingNodeModules.absolutePath
            }
            .start()
            .also { it.pipeToGradle("fe") }
        frontendProc = frontend

        val raviloWeb = ProcessBuilder(node.absolutePath, webpackDevServer.absolutePath, "--config", raviloWebConfig.absolutePath)
            .directory(raviloWebConfig.parentFile)
            .apply {
                environment()["KOTLIN_TOOLING_DIR"] = toolingNodeModules.absolutePath
                environment()["NODE_PATH"] = toolingNodeModules.absolutePath
            }
            .start()
            .also { it.pipeToGradle("ravilo-web") }
        raviloWebProc = raviloWeb

        // Fallback: if the Gradle daemon JVM ever does exit, clean up then too. Reads backendProc
        // (not a per-attempt local) so it always targets whichever attempt is currently running.
        Runtime.getRuntime().addShutdownHook(Thread {
            backendProc?.destroyForcibly()
            frontend.destroyForcibly()
            raviloWeb.destroyForcibly()
        })

        // The port-bind-test above shrinks the startup EADDRINUSE race (a fresh bind() can still be
        // refused for a brief window right after SIGKILL-ing the old listener) but doesn't eliminate
        // it — a Kotlin/Native process spawn (dynamic linking + runtime init) takes measurably longer
        // than this JVM's own quick test-bind-and-close, so conditions can still shift in between.
        // That race crashes the whole backend uncaught (EADDRINUSE escapes Ktor's internal engine
        // coroutine, which has no CoroutineExceptionHandler, unlike appScope/rootScope) rather than
        // failing gracefully, so it's cheaply worth retrying the spawn itself a few times: a crash
        // within the first few seconds looks nothing like a genuine runtime bug, which would surface
        // much later after real traffic/work.
        val maxAttempts = 3
        for (attempt in 1..maxAttempts) {
            // stdbuf -oL forces line-buffered stdout so every println flushes immediately.
            // Without it the C runtime switches to fully-buffered mode when stdout is piped,
            // causing logs to appear in large delayed bursts rather than in real time.
            val backend = ProcessBuilder("stdbuf", "-oL", binary.absolutePath)
                .apply {
                    environment()["CONFIG_FILE"] = configDir.resolve("config.toml").absolutePath
                    environment()["DB_FILE"] = configDir.resolve("jellystructure.db").absolutePath
                    environment()["FRONTEND_DIR"] = frontendDir.absolutePath
                    environment()["SERVER_PORT"] = "9505"
                }
                .start()
                .also { it.pipeToGradle("be") }
            backendProc = backend

            val startedAt = System.currentTimeMillis()
            try {
                val exitCode = backend.waitFor()
                if (exitCode == 0) break
                val ranMs = System.currentTimeMillis() - startedAt
                // 15 s, not 3 — the Kotlin/Native crash dump itself (100+ symbol-resolved coroutine
                // stack frames) takes real wall-clock time to format and print before the process
                // actually exits, on top of however long boot took to reach the race in the first
                // place. A genuine runtime crash (real traffic/work already served) is going to be
                // running for much longer than that either way, so this still can't mistake one for
                // a startup race.
                if (ranMs < 15_000 && attempt < maxAttempts) {
                    println("[runDev] Backend exited with code $exitCode after ${ranMs}ms (attempt $attempt/$maxAttempts) — likely the startup port race, retrying...")
                    waitForPortBindable()
                    continue
                }
                frontend.destroyForcibly()
                raviloWeb.destroyForcibly()
                error("Backend exited with code $exitCode — see output above")
            } catch (_: InterruptedException) {
                backend.destroyForcibly()
                frontend.destroyForcibly()
                raviloWeb.destroyForcibly()
                Thread.currentThread().interrupt()
                break
            }
        }
        frontend.destroyForcibly()
        raviloWeb.destroyForcibly()
    }
}

// Assemble the complete frontend dist that the backend serves at FRONTEND_DIR.
// Three sources feed into dist/wasmJs/developmentExecutable/:
//   1. app/          — wf.css and app.css (canonical design tokens)
//   2. kotlin-webpack — jellystructure.js + the content-hashed *.wasm bundle (webpack output)
//   3. wasm/packages/jellystructure/kotlin — index.html (Kotlin resource, processed by wasmJsProcessResources)
tasks.register<Copy>("syncDesignAssets") {
    description = "Assemble the complete frontend dist (CSS + JS bundle + index.html) after webpack"
    group = "application"
    from(rootProject.layout.projectDirectory.dir("design/app")) {
        include("wf.css", "app.css", "detail.css", "metadata.css", "seeding.css", "seeding.js", "segments.css", "music.css", "suggestions.css", "dashboard.css", "versions.css", "editions.css", "support.css", "processing.css", "ai.css")
        // FR-167-3 — self-hosted Space Grotesk/Sora/JetBrains Mono woff2 files wf.css now references
        // via relative @font-face url()s, replacing the old Google Fonts @import.
        include("fonts/**")
    }
    from(rootProject.layout.projectDirectory.dir("design")) {
        include("flags.css")
        include("flags/**")
    }
    from(layout.buildDirectory.dir("kotlin-webpack/wasmJs/developmentExecutable")) {
        include("jellystructure.js", "*.wasm")
    }
    from(layout.buildDirectory.dir("wasm/packages/jellystructure/kotlin")) {
        // Phase 264 (FR-264-3) — the icons beside index.html, or the dev server keeps answering 404 for them.
        include("index.html", "favicon.svg", "favicon.ico", "apple-touch-icon.png")
    }
    into(layout.buildDirectory.dir("dist/wasmJs/developmentExecutable"))
    dependsOn("wasmJsBrowserDevelopmentWebpack")
}

tasks.register("buildFrontend") {
    description = "Build the WASM frontend bundle (run once before runDev, or with --continuous for hot reload)."
    group = "application"
    dependsOn("syncDesignAssets")
}

// Mirror the design assets (CSS + flag sprites) into the production bundle so Docker builds
// pick them up. wasmJsBrowserDistribution produces productionExecutable; syncDesignAssets only
// covers developmentExecutable (used by runDev + the webpack dev server).
tasks.named("wasmJsBrowserDistribution") {
    doLast {
        copy {
            from(rootProject.layout.projectDirectory.dir("design/app")) {
                include("wf.css", "app.css", "detail.css", "metadata.css", "seeding.css", "seeding.js", "segments.css", "music.css", "suggestions.css", "dashboard.css", "versions.css", "editions.css", "support.css", "processing.css", "ai.css")
                // FR-167-3 — see syncDesignAssets above.
                include("fonts/**")
            }
            from(rootProject.layout.projectDirectory.dir("design")) {
                include("flags.css")
                include("flags/**")
            }
            into(layout.buildDirectory.dir("dist/wasmJs/productionExecutable"))
        }
    }
}

    sourceSets {
        val commonMain by getting {
            dependencies {
                implementation(libs.kotlinx.serialization.json)
            }
        }
        // Intermediate native source set — SQLDelight generates its DB types here so they are visible
        // to the Linux targets but NOT to wasmJsMain, avoiding the
        // "wasmJs can't resolve sqldelight:runtime" error. Requires applyDefaultHierarchyTemplate=false.
        val nativeMain by creating {
            dependsOn(commonMain)
            dependencies {
                implementation(libs.sqldelight.native.driver)
            }
        }
        // DEB-1490 FR-1 — the code both Linux targets compile. It still lives in src/linuxX64Main/kotlin (a srcDir, not a
        // 291-file move, so blame, the scripts/check-*.sh paths and in-flight work stay put); the two target source sets
        // below are empty and only hang off it.
        val linuxMain by creating {
            dependsOn(nativeMain)
            kotlin.srcDir("src/linuxX64Main/kotlin")
            dependencies {
                implementation(projects.shared)
                implementation(libs.ktor.server.core)
                implementation(libs.ktor.server.cio)
                implementation(libs.ktor.server.auto.head.response)
                implementation(libs.ktor.server.websockets)
                implementation(libs.ktor.server.content.negotiation)
                implementation(libs.ktor.server.cors)
                implementation(libs.ktor.server.status.pages)
                implementation(libs.ktor.serialization.kotlinx.json)
                implementation(libs.ktor.client.core)
                implementation(libs.ktor.client.curl)
                implementation(libs.ktor.client.content.negotiation)
                // Phase 110 — outbound WS client to Jellyfin's own /socket (session bridge), one per
                // connected Ravilo TV. Already used client-side by ravilo-ui/shared for /api/tv/events.
                implementation(libs.ktor.client.websockets)
                implementation(libs.kotlinx.coroutines.core)
                implementation(libs.kotlinx.serialization.json)
                implementation(libs.kotlinx.io.core)
                implementation(libs.kotlinx.datetime)   // DEB-4387 — the schedule evaluator's zones
                implementation(libs.ktoml.core)
            }
        }
        val linuxX64Main by getting {
            dependsOn(linuxMain)
            kotlin.setSrcDirs(emptyList<String>())   // linuxMain owns src/linuxX64Main/kotlin
        }
        val linuxArm64Main by getting {
            dependsOn(linuxMain)
        }
        val linuxX64Test by getting {
            dependencies {
                implementation(kotlin("test"))
                implementation(libs.ktor.server.test.host)
                implementation(libs.kotlinx.coroutines.test)   // DEB-5540 — the coalesced library refresh's 60 s, on virtual time
            }
        }
        val wasmJsMain by getting {
            dependencies {
                implementation(projects.shared)
                // R279 — the admin's Ravilo config editor lists the interface languages; it reads the
                // generated table rather than keeping its own copy of en/da/fo.
                implementation(projects.raviloI18n)
                implementation(libs.kotlinx.browser)
                implementation(libs.ktor.client.core)
                implementation(libs.ktor.client.js)
                implementation(libs.ktor.client.content.negotiation)
                implementation(libs.ktor.serialization.kotlinx.json)
                implementation(libs.kotlinx.serialization.json)
                implementation(libs.kotlinx.coroutines.core)
            }
        }
    }
}

// SQLDelight 2.0.2 generates code into commonMain and adds `app.cash.sqldelight:runtime` as a
// commonMain dependency. The wasmJs frontend has no SQLite code at all, but it inherits
// commonMain — so it would fail to resolve sqldelight:runtime (no wasmJs artifact exists).
// Fix: after the SQLDelight plugin has wired itself up, reroute its generated source directory
// and its runtime dependency from commonMain to linuxMain (the source set both Linux targets compile, DEB-1490).
if (!desktopOnly) afterEvaluate {
    val kotlin = extensions.getByType(org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension::class.java)
    val generatedDir = layout.buildDirectory
        .dir("generated/sqldelight/code/JellystructureDb/commonMain")
        .get().asFile

    val commonMain = kotlin.sourceSets.getByName("commonMain")
    val linuxMain = kotlin.sourceSets.getByName("linuxMain")

    // Move generated source directory: commonMain → linuxMain
    commonMain.kotlin.setSrcDirs(commonMain.kotlin.srcDirs.filter { it != generatedDir })
    // Bug fix: a plain `srcDir(File)` here loses the task dependency SQLDelight normally wires onto
    // commonMain automatically — compileKotlinLinuxX64 (and therefore link*ExecutableLinuxX64) had NO
    // Gradle dependency on generateCommonMainJellystructureDbInterface, so a build starting from a
    // clean/missing build/generated/sqldelight dir (fresh checkout, `clean`, cache eviction) failed with
    // a wall of "Unresolved reference" on *Queries/db columns — confirmed via `compileKotlinLinuxX64
    // --dry-run`, which showed the generation task absent from the task graph entirely. `files(...)
    // .builtBy(...)` is the correct Gradle idiom: it makes the directory a first-class task output, so
    // every consumer (this compile task, its test variant, IDE sync) gets the dependency automatically.
    linuxMain.kotlin.srcDir(files(generatedDir).builtBy(tasks.named("generateCommonMainJellystructureDbInterface")))

    // Move the sqldelight:runtime dependency: commonMainApi → linuxMainImplementation
    // (SQLDelight adds it to commonMainApi, not commonMainImplementation)
    val rtDeps = configurations.getByName("commonMainApi").dependencies
        .filter { it.group == "app.cash.sqldelight" && it.name == "runtime" }
    rtDeps.forEach { dep ->
        configurations.getByName("commonMainApi").dependencies.remove(dep)
        dependencies.add("linuxMainImplementation", dep)
    }
}

// ─── Phase 224 / R252 — one version string per build ────────────────────────────────────────────
// Resolved once, here, and shared with every module (:shared's BuildInfo for the clients,
// :ravilo-android's versionName, and this project's own BuildInfo for the backend). Precedence:
// -Pjellystructure.version, then -Pravilo.versionName (what deploy-play-store.yml already passes from
// the release tag), then `git describe --tags --always --dirty` with a leading "v" stripped, else "dev".
// A Docker build context has no .git (see .dockerignore), so the images resolve to "dev" here and take
// the real value at runtime from BUILD_VERSION instead (FR-224-6) — that keeps a release build of an
// already-pushed commit a full cache hit.
val buildVersion: String = run {
    val explicit = (findProperty("jellystructure.version") as String?)?.trim()?.ifBlank { null }
        ?: (findProperty("ravilo.versionName") as String?)?.trim()?.ifBlank { null }
    explicit ?: runCatching {
        providers.exec {
            commandLine("git", "describe", "--tags", "--always", "--dirty")
            isIgnoreExitValue = true
        }.standardOutput.asText.get().trim().removePrefix("v").ifBlank { null }
    }.getOrNull() ?: "dev"
}
extra["buildVersion"] = buildVersion

// dev.jellystructure.BuildInfo for the backend (and the admin wasm frontend — same commonMain). Wired as
// a srcDir PLUS an explicit dependency on every Kotlin compile task: the SQLDelight afterEvaluate above
// rewrites commonMain's srcDirs as plain files, which would silently drop a `builtBy` wiring exactly
// the way it once dropped SQLDelight's own (see that block's comment).
val buildInfoDir = layout.buildDirectory.dir("generated/buildinfo/commonMain/kotlin")
val generateBuildInfo by tasks.registering {
    val version = buildVersion
    val androidAppId = providers.gradleProperty("ravilo.applicationId").get()   // Phase 226
    val outDir = buildInfoDir
    inputs.property("version", version)
    inputs.property("androidAppId", androidAppId)
    outputs.dir(outDir)
    doLast {
        val file = outDir.get().file("dev/jellystructure/BuildInfo.kt").asFile
        file.parentFile.mkdirs()
        file.writeText(
            "// Generated by the generateBuildInfo task (phase 224) — do not edit, do not commit.\n" +
                "package dev.jellystructure\n\n" +
                "object BuildInfo {\n" +
                "    /** What this binary was built as: a release (\"1.18\"), a `git describe` string for a dev build, or \"dev\". */\n" +
                "    const val version: String = \"" + version.replace("\\", "\\\\").replace("\"", "\\\"") + "\"\n" +
                "    /** Phase 226 — the Ravilo Android sender's applicationId (gradle.properties `ravilo.applicationId`). */\n" +
                "    const val androidApplicationId: String = \"" + androidAppId + "\"\n" +
                "}\n",
        )
    }
}
if (!desktopOnly) the<org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension>().sourceSets.getByName("commonMain").kotlin.srcDir(generateBuildInfo.map { buildInfoDir.get() })
tasks.matching { it.name.startsWith("compile") && it.name.contains("Kotlin") }.configureEach { dependsOn(generateBuildInfo) }

// DEB-9662 (FR-17.15) — the site readers under src/linuxX64Main/seeds/<domain>/ are real files, tested by scripts/check-site-seeds.sh; the backend embeds
// them as strings (dev.jellystructure.autofetch.SiteSeedFiles), as the test files (test_*) are left out.
val siteSeedsDir = layout.buildDirectory.dir("generated/siteseeds/linuxMain/kotlin")
val generateSiteSeeds by tasks.registering {
    val src = layout.projectDirectory.dir("src/linuxX64Main/seeds")
    val outDir = siteSeedsDir
    inputs.dir(src)
    outputs.dir(outDir)
    doLast {
        fun lit(t: String) = "\"" + t.replace("\\", "\\\\").replace("\"", "\\\"").replace("$", "\\$").replace("\r", "\\r").replace("\n", "\\n").replace("\t", "\\t") + "\""
        val domains = src.asFile.listFiles { f -> f.isDirectory }.orEmpty().sortedBy { it.name }
        val body = domains.joinToString(",\n") { d ->
            val files = d.listFiles { f -> f.isFile && !f.name.startsWith("test_") && !f.name.startsWith(".") }.orEmpty().sortedBy { it.name }
            "        " + lit(d.name) + " to mapOf(\n" + files.joinToString(",\n") { "            " + lit(it.name) + " to " + lit(it.readText()) } + ",\n        )"
        }
        val file = outDir.get().file("dev/jellystructure/autofetch/SiteSeedFiles.kt").asFile
        file.parentFile.mkdirs()
        file.writeText(
            "// Generated by the generateSiteSeeds task (DEB-9662) — do not edit, do not commit.\n" +
                "package dev.jellystructure.autofetch\n\n" +
                "/** The files of each site reader under src/linuxX64Main/seeds/<domain>/, by registrable domain and file name. */\n" +
                "internal object SiteSeedFiles {\n    val files: Map<String, Map<String, String>> = mapOf(\n" + body + "\n    )\n}\n",
        )
    }
}
if (!desktopOnly) the<org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension>().sourceSets.getByName("linuxMain").kotlin.srcDir(generateSiteSeeds.map { siteSeedsDir.get() })
tasks.matching { it.name.startsWith("compile") && it.name.contains("Kotlin") }.configureEach { dependsOn(generateSiteSeeds) }

// DEB-3200 — a red JVM/Android unit test on CI used to end at `AssertionError` with no message. Every test task in every
// module now prints the failed test's full exception (message, cause, stack) and its stdout/stderr into the CI log.
subprojects {
    tasks.withType<Test>().configureEach {
        testLogging {
            events("failed")
            exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
            showExceptions = true
            showCauses = true
            showStackTraces = true
            showStandardStreams = false
        }
    }
}
