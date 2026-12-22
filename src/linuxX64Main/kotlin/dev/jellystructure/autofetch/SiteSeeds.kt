package dev.jellystructure.autofetch

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** DEB-9662 (DEB-8850, FR-17.15) — what a site reader's `seed.json` says besides its files. */
@Serializable
internal class SeedSpec(
    val files: List<String> = emptyList(),
    val hosts: List<String> = emptyList(),
    /** The listing part's command; `{url}` is the page's address, quoted. */
    val list: String = "",
    val media: String = "",
    val numbering: String = "source",
    /** A page-only fetcher has no TMDB to number against, so it takes this instead (`date` for a daily programme). */
    @SerialName("numbering_page_only") val numberingPageOnly: String = "",
    val tools: List<String> = emptyList(),
    /** DEB-10145 (FR-3.6, FR-17.15) — the host a viewer is signed in on, which auto-fetch cannot take; absent when the reader names none. */
    @SerialName("sign_in") val signIn: SeedSignIn? = null,
)

/** DEB-10145 (FR-17.15) — `"sign_in": {"host": "login.dr.dk"}`. DEB-9751's `cookies` list is no longer read (an old `seed.json` that still has one parses all the same). */
@Serializable
internal class SeedSignIn(val host: String = "")

/**
 * DEB-9662 (FR-17.15) — a **site reader** the team wrote for one registrable domain: a script recipe's files, hosts and commands, held under
 * `src/linuxX64Main/seeds/<domain>/` and tested in CI against a stand-in of the site's API (`scripts/check-site-seeds.sh`). It is the investigation's
 * starting point for that site, never a replacement for the agent: see [Investigator].
 */
internal class SiteSeed(val domain: String, private val spec: SeedSpec, val files: Map<String, String>) {
    /** The seed as the answer form the engine proves ([Investigator]'s `prove`): the commands name [pageUrl], quoted. */
    fun recipe(pageUrl: String, pageOnly: Boolean): MRecipe = MRecipe(
        list = MList(kind = "script", command = spec.list.replace("{url}", SiteSeeds.quote(pageUrl))),
        media = MMedia(kind = "script", command = spec.media),
        numbering = if (pageOnly && spec.numberingPageOnly.isNotBlank()) spec.numberingPageOnly else spec.numbering,
        script = MScript(files = spec.files, install = emptyList(), tools = spec.tools),
        hosts = spec.hosts,
    )

    /** DEB-10145 (FR-3.6) — the sign-in host the reader names, or null when it names none. */
    val signIn: SeedSignIn? get() = spec.signIn?.takeIf { it.host.isNotBlank() }

    /** The script files the seed's recipe names, by path. */
    val scripts: Map<String, String> get() = spec.files.associateWith { files.getValue(it) }

    /** Whether [script]'s files are this seed's own, byte for byte: a recipe that differs was mended by the agent. */
    fun isOwn(script: ScriptSpec?): Boolean = script != null && spec.files.all { f -> script.files.firstOrNull { it.path == f }?.text == files[f] }
}

internal object SiteSeeds {
    private val json = Json { ignoreUnknownKeys = true }

    /** The seeds this build carries, by registrable domain; a test may swap them. */
    var all: Map<String, SiteSeed> = SiteSeedFiles.files.mapNotNull { (domain, files) ->
        val spec = files["seed.json"]?.let { runCatching { json.decodeFromString(SeedSpec.serializer(), it) }.getOrNull() } ?: return@mapNotNull null
        if (spec.files.any { it !in files }) return@mapNotNull null
        domain to SiteSeed(domain, spec, files)
    }.toMap()

    fun forSite(site: String): SiteSeed? = all[site.lowercase()]

    /** DEB-10145 (FR-3.6, FR-12) — the sign-in host [site]'s reader names, which makes it a site whose sign-in auto-fetch cannot take; null otherwise. */
    fun signIn(site: String): SeedSignIn? = forSite(site)?.signIn

    fun quote(t: String) = "'" + t.replace("'", "'\\''") + "'"
}
