// DEB-4745 — Robolectric fetched its android-all jar from Maven Central at test time and CI's runner lost that race
// (429, then FileNotFoundException on the .pom/.sha512). Gradle resolves and caches the jars with the other
// dependencies instead, and Robolectric reads them from a local directory in offline mode.
//
// DEB-6209 FR-9 — a cold Gradle home asked Central for ~419 MB of them and got the same 429. CI now carries the jars
// as plain files (ROBOLECTRIC_ANDROID_ALL_SET, restored before Gradle starts); a jar whose SHA-256 matches
// gradle/robolectric-android-all.txt is copied from there and Gradle asks no repository for it. A missing or
// mismatching jar falls back to the download below, so a missing set never fails a build by itself.
//
// Applied by :ravilo-ui and :ravilo-player. Each sets `extra["robolectricAndroidAllApis"]` to the API prefixes it
// runs ("14", "7.0.0_r1", …) before `apply(from = …)`; the versions and checksums are in the list file only.
// It registers `syncRobolectricAndroidAll`, which fills build/robolectric-android-all.
import java.security.MessageDigest
import java.util.concurrent.Callable

val apis = project.extra["robolectricAndroidAllApis"] as List<*>
val listFile = rootProject.file("gradle/robolectric-android-all.txt")
val declared: Map<String, String> = listFile.readLines()
    .filter { it.isNotBlank() && !it.startsWith("#") }
    .associate { line -> line.trim().split(Regex("\\s+")).let { it[0] to it[1] } }
val versions = apis.map { api -> declared.keys.single { it.substringBefore('-') == api } }

val carriedDir: File? = providers.environmentVariable("ROBOLECTRIC_ANDROID_ALL_SET").orNull?.let(::File)
// Set by CI when the exact key was restored: such a set holds every jar, so a download means FR-9 is broken.
val requireSet = providers.environmentVariable("ROBOLECTRIC_ANDROID_ALL_REQUIRE_SET").orNull == "true"

fun sha256(file: File): String =
    MessageDigest.getInstance("SHA-256").also { md ->
        file.inputStream().use { input ->
            val buf = ByteArray(1 shl 16)
            while (true) { val n = input.read(buf); if (n < 0) break; md.update(buf, 0, n) }
        }
    }.digest().joinToString("") { "%02x".format(it) }

/** The carried copy of [version], or null when there is none or it is not the jar the list names. */
fun carried(version: String): File? {
    val file = carriedDir?.resolve("android-all-instrumented-$version.jar")?.takeIf { it.isFile } ?: return null
    if (sha256(file) == declared.getValue(version)) return file
    logger.warn("robolectric android-all: ${file.name} in the carried set is not the jar gradle/robolectric-android-all.txt names; it is downloaded instead")
    return null
}

val configs = versions.associateWith { v ->
    // One configuration per jar: they are one module, and a single configuration would keep only the newest.
    configurations.create("robolectricAndroidAll_" + v.substringBefore('-')) {
        isCanBeConsumed = false
        isTransitive = false
        dependencies.add(project.dependencies.create("org.robolectric:android-all-instrumented:$v"))
    }
}

tasks.register<Sync>("syncRobolectricAndroidAll") {
    into(layout.buildDirectory.dir("robolectric-android-all"))
    // Callables: a configuration is resolved only for the jar the carried set did not give.
    versions.forEach { v ->
        from(Callable<Any> {
            carried(v) ?: run {
                if (requireSet) throw GradleException(
                    "robolectric android-all: $v is not in the restored set, but CI restored the exact key for gradle/robolectric-android-all.txt (DEB-6209 FR-9)"
                )
                configs.getValue(v)
            }
        })
    }
}
