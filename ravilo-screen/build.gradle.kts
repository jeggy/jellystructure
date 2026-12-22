import java.security.MessageDigest

// R264 — the receiver-only TV app: no navigation, one more media player driven entirely by the
// backend (236). Plain Kotlin/JS IR (no Compose, no wasmJs) — same reasoning R189 established: the
// target hardware's bundled WebKit/Chromium predates WasmGC (and, on 2016-2018 sets, even plain
// WebAssembly). Packaged as a Tizen .wgt first (config.xml at this module's root); webOS is the same
// bundle in an .ipk, a follow-on package once the Tizen one is verified on real hardware.
plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    js(IR) {
        binaries.executable()
        browser {
            commonWebpackConfig {
                outputFileName = "ravilo-screen.js"
            }
        }
        nodejs()   // DEB-9988 — the router's pure stack logic is tested under Node, no browser in CI
    }

    sourceSets {
        val jsTest by getting {
            dependencies { implementation(kotlin("test")) }
        }
        val jsMain by getting {
            dependencies {
                implementation(projects.shared)
                implementation(projects.raviloReceiverCore)
                implementation(libs.ktor.client.js)
                implementation(libs.ktor.client.websockets)
                implementation(libs.kotlinx.coroutines.core)
                implementation(libs.kotlinx.serialization.json)
                implementation(libs.kotlinx.datetime)   // DEB-8825 — the person page's born/died lines, as ravilo-ui's personFacts reads them
                // DEB-4674 FR-13: Babel runs in this module's webpack build, never in the widget.
                implementation(devNpm("babel-loader", "9.2.1"))
                implementation(devNpm("@babel/core", "7.29.6"))
                implementation(devNpm("@babel/preset-env", "7.28.5"))
            }
        }
    }
}

tasks.register<Copy>("syncScreenReceiver") {
    description = "Copy the production ravilo-screen bundle + web assets next to the .wgt project root"
    group = "application"
    dependsOn("jsBrowserProductionWebpack")
    from(layout.buildDirectory.dir("kotlin-webpack/js/productionExecutable")) { include("ravilo-screen.js") }
    // DEB-4893 (DEB-4889 FR-19) — the title page's language flags are ravilo-ui's flag_<cc>.png, packed as flags/<cc>.png from that
    // one source; no second set is committed. scripts/check-tizen-assets.sh --packed proves every flag the language table names is here.
    from(rootProject.layout.projectDirectory.dir("ravilo-ui/src/commonMain/composeResources/drawable")) {
        include("flag_*.png")
        rename("flag_(.*)", "$1")
        into("flags")
    }
    // DEB-5852 (FR-2) — Android TV's two faces, the variable fonts the admin and the design sheets already ship, packed as fonts/<name>.woff2
    // from that one source; no second copy is committed. scripts/check-tizen-assets.sh --packed proves both are here and under the 64 KB budget.
    from(rootProject.layout.projectDirectory.dir("design/app/fonts")) {
        include("sora.woff2", "space-grotesk.woff2")
        into("fonts")
    }
    into(rootProject.layout.projectDirectory.dir("ravilo-screen/wgt"))
}

// DEB-9214 (a-samsung-tv-takes-its-app-from-the-server FR-2, FR-3) — the lowest loader `api` this build runs under. The loader (`window.raviloLoader.api`,
// starting at 1) never downloads a build whose `loader_min` is above its own api; raise this when the build starts to need more than the loader gives.
val screenLoaderMin = 1

// DEB-9214 (FR-2) — the build the backend image serves at /screen/**: the packed build's five files (index.html, screen.css, ravilo-screen.js and
// the two shims) and a manifest.json holding each one's size and SHA-256 and `loader_min`. No packed asset (fonts, flags, mark, icon) is in it: those
// are only ever read from the package. `version` is not written here; the server adds its own at runtime (ScreenBuildRoutes.kt).
tasks.register("syncScreenServerBuild") {
    description = "Write the screen build the backend serves at /screen/** (the five build files and their manifest) to build/screen-server"
    group = "application"
    dependsOn("jsBrowserProductionWebpack")
    val wgt = layout.projectDirectory.dir("wgt")
    val bundle = layout.buildDirectory.file("kotlin-webpack/js/productionExecutable/ravilo-screen.js")
    val out = layout.buildDirectory.dir("screen-server")
    val loaderMin = screenLoaderMin
    inputs.dir(wgt)
    inputs.file(bundle)
    inputs.property("loaderMin", loaderMin)
    outputs.dir(out)
    doLast {
        val dir = out.get().asFile
        dir.deleteRecursively()
        dir.mkdirs()
        val files = listOf("index.html", "screen.css", "ravilo-screen.js", "abort-polyfill.js", "regexp-u-shim.js")
        val entries = files.map { name ->
            val source = if (name == "ravilo-screen.js") bundle.get().asFile else wgt.file(name).asFile
            check(source.isFile) { "$source is missing: the screen build cannot list $name" }
            val target = dir.resolve(name)
            source.copyTo(target)
            val sha = MessageDigest.getInstance("SHA-256").digest(target.readBytes()).joinToString("") { "%02x".format(it) }
            """{"path":"$name","size":${target.length()},"sha256":"$sha"}"""
        }
        dir.resolve("manifest.json").writeText("""{"loader_min":$loaderMin,"files":[${entries.joinToString(",")}]}""" + "\n")
    }
}
