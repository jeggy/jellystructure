package dev.jellystructure.autofetch

import kotlinx.coroutines.withContext

/**
 * DEB-2476 (DEB-2474, FR-4.2, FR-15.8) — the listing read and the recipe's proof against the live site, without the model.
 * A recipe is accepted only when the engine, running it itself, gets an answer it can stand behind.
 */
sealed class ListingRead {
    /** [full] is true when every page read answered `2xx` and parsed (FR-16.5). [firstBody] is the source page's body for `series` fields. */
    data class Read(val items: List<ListedItem>, val full: Boolean, val firstBody: String, val pageUrl: String) : ListingRead()
    /** The lane refused or the site answered badly before any item was read. */
    data class Blocked(val outcome: LaneOutcome) : ListingRead()
}

object ListingFetcher {
    /** Reads the recipe's listing through [lane]: the first page, then `next` pages up to [MAX_PAGES], on the same hosts only. */
    suspend fun read(recipe: Recipe, lane: SiteLane, tools: MediaTools? = null, workspace: String = ""): ListingRead {
        if (recipe.list.kind == "ytdlp") return readYtDlp(recipe, lane, tools)
        if (recipe.list.kind == "script") return readScript(recipe, lane, tools, workspace)
        val hosts = RecipeValidator.lanes(recipe)
        var url: String? = if (recipe.list.kind == "json") recipe.list.url else recipe.source.url
        val expect = if (recipe.list.kind == "json") Expect.JSON else Expect.HTML
        val all = ArrayList<ListedItem>()
        val seen = HashSet<String>()
        var firstBody = ""
        var firstUrl = url.orEmpty()
        var full = true
        var pages = 0
        while (url != null && pages < MAX_PAGES && seen.add(url)) {
            val outcome = lane.page(url, expect, listing = true, hosts = hosts)
            if (outcome !is LaneOutcome.Ok) {
                if (pages == 0) return ListingRead.Blocked(outcome)
                full = false; break
            }
            val body = outcome.reply.body
            if (pages == 0) { firstBody = body; firstUrl = url }
            val base = outcome.reply.finalUrl ?: url // FR-2.7: relative links read against where the answer came from
            val page = if (recipe.list.kind == "json") ListingReader.readJson(recipe.list, body, base, recipe.media.manifestField) else ListingReader.readHtml(recipe.list, body, base, recipe.media.manifestField)
            if (page == null) { // an answer that is not JSON where JSON was expected
                if (pages == 0) return ListingRead.Blocked(LaneOutcome.Failed("the listing is not JSON"))
                full = false; break
            }
            page.items.forEach { all += it.copy(order = all.size) }
            pages++
            val next = page.nextUrl
            url = if (next != null && Urls.host(next) in hosts) next else { if (next != null) full = false; null }
        }
        if (url != null && pages >= MAX_PAGES) full = false // more pages than the cap: not read in full
        return ListingRead.Read(all, full, firstBody, firstUrl)
    }
}

/** DEB-8875 (FR-17.4) — the sandbox workspace a script recipe runs in: its fetcher's or its investigation's, else one named for the site. */
internal fun scriptWorkspace(recipe: Recipe, workspace: String): String =
    workspace.ifBlank { "site-" + (Urls.siteOf(recipe.source.url) ?: "unknown").filter { it.isLetterOrDigit() || it == '-' || it == '.' }.take(64) }

/**
 * DEB-8875 (FR-17.4) — a `script` listing: the recipe's listing part, run in the sandbox, prints one JSON object per item. The script's own requests go
 * through the sandbox's proxy and the site's lane (FR-17.3), so none is made or counted here. The source page is read through the lane when the recipe
 * has a `series` block, as for a yt-dlp listing, because that block's selectors read the page itself.
 */
private suspend fun readScript(recipe: Recipe, lane: SiteLane, tools: MediaTools?, workspace: String): ListingRead {
    val host = tools?.scripts ?: return ListingRead.Blocked(LaneOutcome.Failed(RecipeRefusal.NO_SANDBOX))
    val script = recipe.script ?: return ListingRead.Blocked(LaneOutcome.Failed("the recipe holds no script"))
    val ctx = ScriptRunContext.of(lane, RecipeValidator.lanes(recipe))
    val listed = when (val r = withContext(ctx) { host.list(scriptWorkspace(recipe, workspace), script, recipe.list.command, recipe.source.url) }) {
        is ScriptListing.Failed -> return ListingRead.Blocked(LaneOutcome.Failed(r.reason, scriptStderr = r.stderr))
        is ScriptListing.Items -> r.items
    }
    val body = if (recipe.series == null) "" else (lane.page(recipe.source.url, Expect.HTML, hosts = RecipeValidator.lanes(recipe)) as? LaneOutcome.Ok)?.reply?.body.orEmpty()
    return ListingRead.Read(listed.mapIndexed { i, it -> it.copy(order = i) }, true, body, recipe.source.url)
}

/**
 * DEB-2480 (FR-6.3, FR-4.1) — a `ytdlp` listing: yt-dlp's flat playlist of the source page, one paced request in the lane, read as JSON.
 * The source page is also read through the lane when the recipe has a `series` block, because that block's selectors read the page itself.
 */
private suspend fun readYtDlp(recipe: Recipe, lane: SiteLane, tools: MediaTools?): ListingRead {
    if (tools == null) return ListingRead.Blocked(LaneOutcome.Failed(YtDlpTexts.NOT_INSTALLED))
    val url = recipe.source.url
    val cookies = lane.cookiesFile(RecipeValidator.lanes(recipe))
    val out = when (val g = lane.pacedProgram(url, listing = true) { tools.ytdlpListing(url, cookies) }) {
        is Gated.Refused -> return ListingRead.Blocked(g.outcome)
        is Gated.Through -> g.value
    }
    if (!out.ok) return ListingRead.Blocked(lane.programFailure(out.message, out.status, out.needsLogin, cookies != null))
    lane.programSucceeded()
    val json = out.body.substring(out.body.indexOf('{').coerceAtLeast(0))
    val page0 = ListingReader.readJson(YtDlpListing.asJsonList(recipe.list), json, url, recipe.media.manifestField)
        ?: return ListingRead.Blocked(LaneOutcome.Failed("yt-dlp's listing is not JSON"))
    val page = page0.copy(items = YtDlpListing.fillDates(recipe.list, json, page0.items))
    val body = if (recipe.series == null) "" else (lane.page(url, Expect.HTML, hosts = RecipeValidator.lanes(recipe)) as? LaneOutcome.Ok)?.reply?.body.orEmpty()
    return ListingRead.Read(page.items.mapIndexed { i, it -> it.copy(order = i) }, page.items.size < YtDlpCommands.PLAYLIST_END, body, url)
}

/**
 * DEB-3407 (DEB-2474, FR-4.1) — an item a yt-dlp flat entry gives no date for is dated from its own answer: one paced lane request, the link
 * checked against the recorded hosts and `robots.txt` first, as for a download, asking for the date fields only.
 */
sealed class DateRead {
    /** yt-dlp answered; [date] is `yyyy-MM-dd`, or null for *no date* (which is an answer too). */
    data class Answered(val date: String?) : DateRead()
    /** The lane refused (stopped, backed off, robots.txt) or yt-dlp failed: nothing was learned, and nothing is stored. */
    data class Unread(val outcome: LaneOutcome) : DateRead()
    /** The item cannot be read at all: no link, or a host the recipe does not record. Not asked for. */
    object NotAsked : DateRead()
}

object ItemDates {
    /** At most this many new undated items are dated in one run (FR-4.1). */
    const val PER_RUN = 20
    /** …and this many in the proof. */
    const val IN_PROOF = 3

    fun undated(item: ListedItem): Boolean = Numbering.isoDate(item.published) == null

    suspend fun read(recipe: Recipe, item: ListedItem, lane: SiteLane, tools: MediaTools): DateRead {
        val link = item.link?.takeIf { it.isNotBlank() } ?: return DateRead.NotAsked
        if (Urls.host(link) !in RecipeValidator.lanes(recipe)) return DateRead.NotAsked
        val cookies = lane.cookiesFile(RecipeValidator.lanes(recipe))
        val out = when (val g = lane.pacedProgram(Urls.forYtDlp(link), listing = false) { tools.ytdlpDate(Urls.forYtDlp(link), cookies) }) {
            is Gated.Refused -> return DateRead.Unread(g.outcome)
            is Gated.Through -> g.value
        }
        if (!out.ok) return DateRead.Unread(lane.programFailure(out.message, out.status, out.needsLogin, cookies != null))
        lane.programSucceeded()
        return DateRead.Answered(YtDlpDate.parse(out.body))
    }
}

data class SeriesFacts(val name: String?, val description: String?, val image: String?)

data class ProofResult(
    val ok: Boolean,
    /** The failing check, in the admin's words (FR-4.2: *Not a series* with the failing check as its reason). */
    val failure: String? = null,
    val items: List<ListedItem> = emptyList(),
    val numbered: List<Pair<ListedItem, SeasonEpisode>> = emptyList(),
    val agreements: Int = 0,
    val tmdbChecked: Int = 0,
    val disagreements: List<String> = emptyList(),
    /** Q1: two agreements and none against. A page-only fetcher has nothing to decide, so it is not "proven" in this sense. */
    val proven: Boolean = false,
    val series: SeriesFacts? = null,
    val probe: ManifestFacts? = null,
    val blocked: LaneOutcome? = null,
    /** DEB-3592 (FR-10.7) — the lane refused a request of the proof for `robots.txt` (FR-2.2): what the failed state says the tick is for. */
    val robotsRefused: Boolean = false,
    /** DEB-3613 (FR-3.6) — the proof's own media read was refused for want of a sign-in (`401`/`403`, or yt-dlp asking for a login) and no session was sent. */
    val needsSignIn: Boolean = false,
    /** FR-4.3 — a `mapped` proposal: [numbered] holds only the rows that resolved to an item, and [whys] the model's reason for each, by item id. */
    val mapped: Boolean = false,
    val whys: Map<String, String> = emptyMap(),
    /** DEB-3407 (FR-4.1) — the items the proof dated from their own yt-dlp answer, by item id: the date, or null for *no date*. A save stores these. */
    val dated: Map<String, String?> = emptyMap(),
    /** DEB-4341 (FR-5.12) — the proof failed on the media: the manifest could not be read or probed. The listing and the numbering had held. */
    val onMedia: Boolean = false,
    /** DEB-8876 (FR-17.7) — [failure] is yt-dlp's own message; the investigation's failed state says this sentence instead. The model and the log read [failure]. */
    val sentence: String? = null,
    /** DEB-9474 (FR-17.13) — a script part of the recipe failed (it exited non-zero or stopped, or left no file): its stderr's last 4 kB, scrubbed. Null when none did. */
    val scriptStderr: String? = null,
)

/** The id an item is kept under: its `id` field, else its link (the same key the store and a run use). */
fun itemKeyOf(it: ListedItem): String = it.id?.takeIf { v -> v.isNotBlank() } ?: it.link.orEmpty()

/**
 * DEB-8046 (DEB-8045, FR-4.2, *The listing floor*) — how many listed items a series needs. Two, except for a TMDB fetcher whose series TMDB says is
 * still airing, where it is one. TMDB's own fact from `/tv/{id}`, never the model's or the page's; unreachable is two.
 */
object StillAiring {
    /** FR-4.2 — the failure for a lone item TMDB does not have or does not agree with; it ends on *Confirm this is a series*. */
    const val LONE_UNCONFIRMED = "the listing yields 1 item, and TMDB does not confirm it as an episode of this series"

    private val AIRING = setOf("returning series", "in production", "planned")

    fun of(inProduction: Boolean, status: String, hasNextEpisode: Boolean): Boolean =
        inProduction || status.trim().lowercase() in AIRING || hasNextEpisode

    suspend fun floor(world: AutofetchWorld, pageOnly: Boolean, tmdbId: Int?): Int =
        if (pageOnly || tmdbId == null) 2 else if (world.tmdbStillAiring(tmdbId) == true) 1 else 2
}

/** FR-4.2 — an item agrees with the TMDB episode its number names when it was published within 7 days of TMDB's air date, or carries the same name. */
internal object TmdbAgreement {
    fun agrees(item: ListedItem, t: TmdbEpisodeFact): Boolean =
        datesWithin(item.published, t.airDate, 7) || (item.title != null && item.title.trim().equals(t.name.trim(), ignoreCase = true))

    private fun datesWithin(a: String?, b: String?, days: Int): Boolean {
        val x = Numbering.isoDate(a)?.let { epochDay(it) } ?: return false
        val y = Numbering.isoDate(b)?.let { epochDay(it) } ?: return false
        return kotlin.math.abs(x - y) <= days
    }

    /** The number of days since 1970-01-01 for a `yyyy-MM-dd`. */
    private fun epochDay(iso: String): Long {
        val p = iso.split('-').map { it.toInt() }
        var y = p[0].toLong(); val m = p[1]; val d = p[2]
        if (m <= 2) y -= 1
        val era = (if (y >= 0) y else y - 399) / 400
        val yoe = y - era * 400
        val mp = (m + 9) % 12
        val doy = (153 * mp + 2) / 5 + d - 1
        val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
        return era * 146097 + doe - 719468
    }
}

/** DEB-8876 (FR-17.7) — what an anonymous read of one item's media came to. */
enum class AnonymousRead { PLAYED, REFUSED, UNKNOWN }

class RecipeProof(private val tools: MediaTools, private val world: AutofetchWorld) {

    /** [mapping] is the model's proposed table when the recipe's numbering is `mapped` (FR-4.3); nothing else reads it. */
    suspend fun prove(recipe: Recipe, pageOnly: Boolean, tmdbId: Int?, lane: SiteLane, mapping: List<MapRow> = emptyList(), onSignInRefused: () -> Unit = {}, workspace: String = ""): ProofResult {
        val read = ListingFetcher.read(recipe, lane, tools, workspace)
        if (read is ListingRead.Blocked && read.outcome.refusedForSignIn) onSignInRefused()
        if (read is ListingRead.Blocked) return fail(describe(read.outcome)).copy(blocked = read.outcome, robotsRefused = read.outcome is LaneOutcome.Forbidden, sentence = if (recipe.list.kind == "ytdlp") programSentence(read.outcome) else null, scriptStderr = (read.outcome as? LaneOutcome.Failed)?.scriptStderr)
        read as ListingRead.Read
        val listed = read.items
        val floor = if (listed.size >= 2) 2 else StillAiring.floor(world, pageOnly, tmdbId)
        if (listed.size < floor) return fail("the listing yields ${listed.size} item${if (listed.size == 1) "" else "s"}; a series needs at least ${if (floor == 1) "one" else "two"}", listed)
        // FR-4.2 (DEB-8045) — a lone item is a series only when TMDB confirms it as an episode of this one: the check comes before the media is touched.
        val lone = listed.size == 1
        for (it in listed) {
            if (it.link.isNullOrBlank()) return fail("an item has no link", listed)
            if (pageOnly) { if (it.title.isNullOrBlank() && Numbering.isoDate(it.published) == null) return fail("an item has neither a title nor a date", listed) }
            else if (it.title.isNullOrBlank()) return fail("an item has no title", listed)
        }
        // FR-4.5 (DEB-3567) — a yt-dlp listing's published value is a date with no time, so it cannot be numbered by date and time.
        if (recipe.list.kind == "ytdlp" && recipe.numbering.kind == "datetime" && recipe.numbering.whenPattern == null) return fail("yt-dlp gives these items no time, so they cannot be numbered by date and time", listed)
        // FR-4.1 — the first three items a yt-dlp flat entry gives no date are dated from their own answer, and no others. When the media is
        // yt-dlp's too, the probe's read of the first of them dates it (the probe prints the same three fields), so the proof makes four requests.
        val dated = LinkedHashMap<String, String?>()
        var items = listed
        var early: Probed? = null
        if (recipe.list.kind == "ytdlp") {
            val toDate = listed.filter { ItemDates.undated(it) }.take(ItemDates.IN_PROOF).toMutableList()
            val probeFirst = if (recipe.media.kind == "ytdlp" && recipe.numbering.kind != "mapped") toDate.firstOrNull() else null
            if (probeFirst != null) {
                val p = probeYtDlp(recipe, probeFirst, lane)
                if (p.signIn) onSignInRefused()
                p.failure?.let { return fail(it, listed).copy(blocked = p.blocked, robotsRefused = p.robotsRefused, needsSignIn = p.signIn, onMedia = true, sentence = p.sentence) }
                early = p
                if (p.dateRead) dated[itemKeyOf(probeFirst)] = p.date
                toDate.remove(probeFirst)
            }
            val readNow = HashMap<String, String?>(dated)
            for (it in toDate) {
                when (val r = ItemDates.read(recipe, it, lane, tools)) {
                    is DateRead.NotAsked -> {}
                    is DateRead.Unread -> {
                        if (r.outcome.refusedForSignIn) onSignInRefused()
                        if (r.outcome !is LaneOutcome.Failed)
                            return fail(describe(r.outcome), listed).copy(blocked = r.outcome.takeIf { o -> o is LaneOutcome.Stopped || o is LaneOutcome.BackOff }, robotsRefused = r.outcome is LaneOutcome.Forbidden)
                    }
                    is DateRead.Answered -> { dated[itemKeyOf(it)] = r.date; readNow[itemKeyOf(it)] = r.date }
                }
            }
            items = listed.map { it -> if (ItemDates.undated(it)) readNow[itemKeyOf(it)]?.let { d -> it.copy(published = d) } ?: it else it }
        }
        if (recipe.numbering.kind == "mapped") return proveMapped(recipe, pageOnly, tmdbId, lane, items, mapping, onSignInRefused, workspace).let { if (it.ok) it.copy(dated = dated) else it }
        val numbered = ArrayList<Pair<ListedItem, SeasonEpisode>>()
        // An item with no date is not held against *every item maps to exactly one identity*: it gets its number on the run that dates it.
        val byDate = recipe.list.kind == "ytdlp" && recipe.numbering.kind == "date"
        for (it in items) {
            if (byDate && ItemDates.undated(it)) continue
            val se = numberOf(recipe, it)
                ?: return fail(if (recipe.numbering.whenPattern != null) "the date pattern finds no date in '${PageDates.quote(recipe.numbering, it)}'"
                else "'${it.title ?: it.link}' maps to no season and episode", items)
            numbered += it to se
        }
        if (byDate && numbered.map { Numbering.isoDate(it.first.published) }.distinct().size < 2)
            return fail("yt-dlp gives these items no date, so they cannot be numbered by date", items, numbered)
        if (lone) loneConfirmed(tmdbId, numbered, items)?.let { return it }
        val shared = numbered.groupBy { it.second }.entries.filter { it.value.size > 1 }
        // DEB-3695 (FR-4.2) — under `date` and `datetime` a shared number is a re-upload or a double, not the numbering's fault: it fails the proof
        // only when three items share one number, or when more than a quarter of the numbered items share theirs. `source` and `mapped` keep any two.
        val tolerated = recipe.numbering.kind == "date" || recipe.numbering.kind == "datetime"
        val refusing = if (!tolerated) shared.firstOrNull()
            else shared.firstOrNull { it.value.size >= 3 } ?: shared.firstOrNull().takeIf { shared.sumOf { g -> g.value.size } * 4 > numbered.size }
        refusing?.let { (se, group) ->
            if (recipe.numbering.kind == "datetime") {
                val times = group.mapNotNull { PageDates.read(recipe.numbering, it.first)?.minute }.sorted().joinToString(", ") { Numbering.clock(it) }
                return fail("${group.size} items on ${PageDates.read(recipe.numbering, group[0].first)?.date} ($times) air too close together to get numbers of their own", items, numbered)
            }
            val what = if (recipe.numbering.kind == "date") "share the date ${PageDates.read(recipe.numbering, group[0].first)?.date}" else "both map to ${Numbering.code(se)}"
            return fail("${group.size} items $what; every item needs a number of its own", items, numbered)
        }
        val series = if (pageOnly) readSeries(recipe, read) else null
        if (pageOnly && series?.name.isNullOrBlank()) return fail("the page gives the programme no name", items, numbered)

        val probe = early ?: probeOne(recipe, numbered.first().first, lane, workspace) ?: return fail("no manifest could be probed", items, numbered).copy(onMedia = true)
        if (probe.signIn) onSignInRefused()
        probe.failure?.let { return fail(it, items, numbered).copy(blocked = probe.blocked, needsSignIn = probe.signIn, onMedia = true, sentence = probe.sentence, scriptStderr = probe.stderr) }
        val facts = probe.facts!!
        if (!facts.hasVideo || facts.durationSec == null || facts.durationSec <= 0.0) return fail("the manifest has no video variant ffprobe can read, with a duration", items, numbered).copy(onMedia = true)

        if (pageOnly || tmdbId == null) {
            return ProofResult(true, items = items, numbered = numbered, series = series, probe = facts, dated = dated)
        }
        val tmdb = world.tmdbEpisodes(tmdbId) ?: return fail("TMDB could not be reached to check the numbering", items, numbered)
        val byKey = tmdb.associateBy { it.season to it.episode }
        var agree = 0; var checked = 0
        val against = ArrayList<String>()
        for ((it, se) in numbered) {
            val t = byKey[se.season to se.episode] ?: continue
            checked++
            if (TmdbAgreement.agrees(it, t)) agree++ else against += "${Numbering.code(se)}: '${it.title ?: it.link}' against TMDB's '${t.name}' (${t.airDate ?: "no date"})"
        }
        if (against.isNotEmpty()) {
            return ProofResult(false, "the pattern disagrees with TMDB on ${against.size} of $checked episode${if (checked == 1) "" else "s"} TMDB has",
                items, numbered, agree, checked, against, false, null, facts)
        }
        return ProofResult(true, items = items, numbered = numbered, agreements = agree, tmdbChecked = checked, proven = agree >= 2, probe = facts, dated = dated)
    }

    /** DEB-8046 (FR-4.2, *The listing floor*) — the failure for a lone item TMDB does not have, or does not agree with; null when TMDB confirms it. */
    private suspend fun loneConfirmed(tmdbId: Int?, numbered: List<Pair<ListedItem, SeasonEpisode>>, items: List<ListedItem>): ProofResult? {
        val refusal = fail(StillAiring.LONE_UNCONFIRMED, items, numbered)
        val (item, se) = numbered.singleOrNull() ?: return refusal
        val t = world.tmdbEpisodes(tmdbId ?: return refusal)?.firstOrNull { it.season == se.season && it.episode == se.episode } ?: return refusal
        return if (TmdbAgreement.agrees(item, t)) null else refusal
    }

    /**
     * FR-4.3 — the model's proposed table, held against the listing and TMDB. A row may name an episode TMDB does not have yet (DEB-8645): it is kept,
     * badged in the review and filed under *Not on TMDB yet* once approved. The proof refuses only when two items share a number or no row
     * resolves to an item. It is never *proven*: the admin's tick on each row is what approves it, so nothing here
     * decides a number. A listing item the proposal leaves out is simply an item waiting for a number.
     */
    private suspend fun proveMapped(recipe: Recipe, pageOnly: Boolean, tmdbId: Int?, lane: SiteLane, items: List<ListedItem>, mapping: List<MapRow>, onSignInRefused: () -> Unit, workspace: String): ProofResult {
        if (pageOnly || tmdbId == null) return fail(RecipeRefusal.MAPPED_PAGE_ONLY, items)
        world.tmdbEpisodes(tmdbId) ?: return fail("TMDB could not be reached to check the numbering", items)
        val resolved = resolveMapping(recipe.source.url, items, mapping)
        val numbered = resolved.map { (item, row) -> item to SeasonEpisode(row.season, row.episode) }
        numbered.groupBy { it.second }.entries.firstOrNull { it.value.size > 1 }?.let { (se, group) ->
            return fail("${group.size} items both map to ${Numbering.code(se)}; every item needs a number of its own", items, numbered)
        }
        // FR-4.2 — the listing floor holds under `mapped` too: a lone item must be a row the proposal names, and an episode TMDB has and agrees with.
        if (items.size == 1) loneConfirmed(tmdbId, numbered, items)?.let { return it }
        if (numbered.isEmpty()) return fail("the proposal maps no item of the listing", items)
        val probe = probeOne(recipe, numbered.first().first, lane, workspace) ?: return fail("no manifest could be probed", items, numbered).copy(onMedia = true)
        if (probe.signIn) onSignInRefused()
        probe.failure?.let { return fail(it, items, numbered).copy(blocked = probe.blocked, needsSignIn = probe.signIn, onMedia = true, scriptStderr = probe.stderr) }
        val facts = probe.facts!!
        if (!facts.hasVideo || facts.durationSec == null || facts.durationSec <= 0.0) return fail("the manifest has no video variant ffprobe can read, with a duration", items, numbered).copy(onMedia = true)
        return ProofResult(true, items = items, numbered = numbered, proven = false, probe = facts, mapped = true, whys = resolved.associate { (item, row) -> itemKeyOf(item) to row.why })
    }

    /**
     * Each proposed row to the listing item it names: by link (read against the page, as the engine reads links), then by the item's `id`,
     * then by an exact title that only one item has. An item takes the first row that names it; a row that names no item is dropped.
     */
    internal fun resolveMapping(pageUrl: String, items: List<ListedItem>, mapping: List<MapRow>): List<Pair<ListedItem, MapRow>> {
        val out = ArrayList<Pair<ListedItem, MapRow>>()
        val used = HashSet<String>()
        for (row in mapping) {
            if (row.season < 0 || row.episode < 0) continue
            val link = row.link.trim()
            var hit: ListedItem? = null
            if (link.isNotEmpty()) {
                val abs = Urls.resolve(pageUrl, link) ?: link
                hit = items.firstOrNull { it.link == abs } ?: items.firstOrNull { it.id == link }
            }
            if (hit == null) {
                val t = row.title.trim().lowercase()
                if (t.isNotEmpty()) items.filter { it.title?.trim()?.lowercase() == t }.singleOrNull()?.let { hit = it }
            }
            val item = hit ?: continue
            if (used.add(itemKeyOf(item))) out += item to row
        }
        return out
    }

    private fun fail(why: String, items: List<ListedItem> = emptyList(), numbered: List<Pair<ListedItem, SeasonEpisode>> = emptyList()) =
        ProofResult(false, why, items, numbered)

    private fun describe(o: LaneOutcome): String = describeOutcome(o)

    internal fun numberOf(recipe: Recipe, item: ListedItem): SeasonEpisode? = when (recipe.numbering.kind) {
        "date" -> PageDates.read(recipe.numbering, item)?.let { Numbering.fromDate(it.date) }
        "datetime" -> PageDates.read(recipe.numbering, item)?.let { p -> p.minute?.let { m -> Numbering.fromDateTime(p.date, m) } }
        "source" -> Numbering.fromSource(recipe.pattern, item)
        else -> null
    }

    class Probed(
        val facts: ManifestFacts?, val failure: String?,
        /** DEB-3407 — the item's own date as the probe's yt-dlp answer gave it, when that answer was read ([dateRead]); null is *no date*. */
        val date: String? = null, val dateRead: Boolean = false,
        /** The lane's refusal that failed this probe, when it was one that stops the run. */
        val blocked: LaneOutcome? = null,
        val robotsRefused: Boolean = false,
        /** DEB-3613 (FR-3.6) — this probe's read was refused for want of a sign-in, with no session sent. */
        val signIn: Boolean = false,
        /** DEB-8876 (FR-17.7) — see [ProofResult.sentence]. */
        val sentence: String? = null,
        /** DEB-8876 (FR-17.7) — the read was answered with a `4xx`, or its reader found no playable format: what the anonymous read of a sign-in wall looks like. */
        val unplayable: Boolean = false,
        /** DEB-9474 (FR-17.13) — the media script's stderr tail when it is what failed this probe; see [ProofResult.scriptStderr]. */
        val stderr: String? = null,
    )

    /** FR-6.3 — an item yt-dlp is to download: its link is on a recorded host and robots.txt allows it, and yt-dlp's own metadata shows a video format, not all DRM. */
    private suspend fun probeYtDlp(recipe: Recipe, item: ListedItem, lane: SiteLane): Probed {
        val link = item.link ?: return Probed(null, "the item has no link")
        if (Urls.host(link) !in RecipeValidator.lanes(recipe)) return Probed(null, "the item's link is on ${Urls.host(link)}, which the recipe does not record")
        val cookies = lane.cookiesFile(RecipeValidator.lanes(recipe))
        val out = when (val g = lane.pacedProgram(Urls.forYtDlp(link), listing = false) { tools.ytdlpInfo(Urls.forYtDlp(link), cookies) }) {
            is Gated.Refused -> return Probed(null, describe(g.outcome), blocked = g.outcome.takeIf { it is LaneOutcome.Stopped || it is LaneOutcome.BackOff }, robotsRefused = g.outcome is LaneOutcome.Forbidden)
            is Gated.Through -> g.value
        }
        if (!out.ok) {
            if (out.drm) return Probed(null, RecipeRefusal.DRM)
            val o = lane.programFailure(out.message, out.status, out.needsLogin, cookies != null)
            val signIn = cookies == null && (out.needsLogin || out.status == 401 || out.status == 403)
            val unplayable = o.refusedWithClientError || YtDlpInfo.noFormat(out.message)
            return Probed(null, describe(o), blocked = o.takeIf { it is LaneOutcome.Stopped || it is LaneOutcome.BackOff }, signIn = signIn, sentence = programSentence(o), unplayable = unplayable)
        }
        lane.programSucceeded()
        if (YtDlpInfo.allDrm(out.body)) return Probed(null, RecipeRefusal.DRM)
        return YtDlpInfo.facts(out.body)?.let { Probed(it, null, YtDlpDate.parse(out.body), dateRead = true) } ?: Probed(null, "yt-dlp's answer for the item could not be read", unplayable = true)
    }

    /**
     * DEB-8875 (FR-17.4) — an item a script is to produce: the media part runs for it, and what it leaves is what the engine would check: a manifest read
     * through the lane and probed, or a file that is pulled out, read for encryption markers (FR-3.3) and probed by ffprobe, then removed.
     */
    private suspend fun probeScript(recipe: Recipe, item: ListedItem, lane: SiteLane, workspace: String): Probed {
        val host = tools.scripts ?: return Probed(null, RecipeRefusal.NO_SANDBOX)
        val script = recipe.script ?: return Probed(null, "the recipe holds no script")
        val dest = "${world.stillsDir()}/script-proof-${item.order}-${world.nowSec()}.media"
        return when (val m = withContext(ScriptRunContext.of(lane, RecipeValidator.lanes(recipe))) { host.media(scriptWorkspace(recipe, workspace), script, recipe.media.command, item, dest) }) {
            is ScriptMedia.Failed -> Probed(null, m.reason, stderr = m.stderr)
            is ScriptMedia.Manifest -> {
                if (Urls.host(m.url) !in RecipeValidator.lanes(recipe)) return Probed(null, "the media script printed a manifest on ${Urls.host(m.url)}, which the recipe does not record")
                val reply = lane.page(m.url, Expect.MANIFEST, player = true, hosts = RecipeValidator.lanes(recipe))
                if (reply !is LaneOutcome.Ok) return Probed(null, describe(reply), blocked = reply.takeIf { it is LaneOutcome.Stopped || it is LaneOutcome.BackOff })
                if (Manifests.hasDrm(reply.reply.body)) return Probed(null, RecipeRefusal.DRM)
                Probed(tools.probeManifest(reply.reply.finalUrl ?: m.url, reply.reply.body, ScriptManifest.kind(m.url, recipe), lane.ffmpegCookies(RecipeValidator.lanes(recipe))), null)
            }
            is ScriptMedia.File -> try {
                val facts = tools.inspect(m.path)
                if (facts == null) Probed(null, "ffprobe could not read the file the media script left")
                else Probed(ManifestFacts(hasVideo = facts.height != null, durationSec = facts.durationSec), null)
            } finally {
                runCatching { kotlinx.io.files.SystemFileSystem.delete(kotlinx.io.files.Path(m.path), mustExist = false) }
            }
        }
    }

    /**
     * DEB-8876 (FR-17.7) — the proof's media read of [item] through [lane], which is the anonymous view: did the site play it to someone signed out? [REFUSED][AnonymousRead.REFUSED]
     * is a `4xx` on the read, or a reader that found no playable format; a block, a slow-down, a `5xx` or a recipe that cannot say how to read it is [UNKNOWN][AnonymousRead.UNKNOWN],
     * which proves nothing either way.
     */
    suspend fun anonymousMedia(recipe: Recipe, item: ListedItem, lane: SiteLane, workspace: String = ""): AnonymousRead {
        val p = probeOne(recipe, item, lane, workspace) ?: return AnonymousRead.UNKNOWN
        if (p.failure == null) return if (p.facts == null || !p.facts.hasVideo) AnonymousRead.REFUSED else AnonymousRead.PLAYED
        return if (p.blocked == null && !p.robotsRefused && (p.signIn || p.unplayable)) AnonymousRead.REFUSED else AnonymousRead.UNKNOWN
    }

    private suspend fun probeOne(recipe: Recipe, item: ListedItem, lane: SiteLane, workspace: String = ""): Probed? {
        if (recipe.media.kind == "ytdlp") return probeYtDlp(recipe, item, lane)
        if (recipe.media.kind == "script") return probeScript(recipe, item, lane, workspace)
        val manifestUrl = ManifestResolver.resolveWithPage(recipe, item, lane) { _, _ -> }
        return when (manifestUrl) {
            is ManifestResolver.Resolved -> {
                val m = lane.page(manifestUrl.url, Expect.MANIFEST, player = true, hosts = RecipeValidator.lanes(recipe))
                if (m !is LaneOutcome.Ok) return Probed(null, describe(m), blocked = m.takeIf { it is LaneOutcome.Stopped || it is LaneOutcome.BackOff },
                    signIn = m is LaneOutcome.Failed && (m.status == 401 || m.status == 403), unplayable = m.refusedWithClientError)
                if (Manifests.hasDrm(m.reply.body)) return Probed(null, RecipeRefusal.DRM)
                Probed(tools.probeManifest(m.reply.finalUrl ?: manifestUrl.url, m.reply.body, recipe.media.kind, lane.ffmpegCookies(RecipeValidator.lanes(recipe))), null)
            }
            is ManifestResolver.Skipped -> Probed(null, manifestUrl.reason, blocked = manifestUrl.blocked, signIn = manifestUrl.signIn, unplayable = manifestUrl.clientError)
        }
    }

    private fun readSeries(recipe: Recipe, read: ListingRead.Read): SeriesFacts? {
        val s = recipe.series ?: return null
        return if (recipe.list.kind == "json") {
            val root = runCatching { kotlinx.serialization.json.Json.parseToJsonElement(read.firstBody) }.getOrNull() ?: return null
            SeriesFacts(JsonPaths.string(root, s.name.path), s.description?.let { JsonPaths.string(root, it.path) }, s.image?.let { JsonPaths.string(root, it.path) }?.let { Urls.resolve(read.pageUrl, it) ?: it })
        } else {
            val doc = Html.parse(read.firstBody)
            SeriesFacts(ListingReader.htmlField(doc, s.name), s.description?.let { ListingReader.htmlField(doc, it) },
                s.image?.let { ListingReader.htmlField(doc, it) }?.let { Urls.resolve(read.pageUrl, it) })
        }
    }

    internal fun seriesOf(recipe: Recipe, read: ListingRead.Read) = readSeries(recipe, read)
}

/** FR-4.1 — how an item becomes a manifest URL: a listing field, or a template with `{id}` and `{value}` (read from the item's own page). */
object ManifestResolver {
    sealed class Result
    data class Resolved(val url: String, val value: String? = null) : Result()
    /** [signIn]: the item's page answered `401`/`403` with no session sent (DEB-3613, FR-3.6). [blocked]: the lane's stop or back-off that ended it. */
    data class Skipped(val reason: String, val signIn: Boolean = false, val blocked: LaneOutcome? = null, val clientError: Boolean = false) : Result()

    /**
     * [onValue] is told the value read from the item's page, so the caller stores it. The item's page is requested through [lane]
     * (a page request, paced), only when the template needs `{value}` and [knownValue] is not already stored.
     */
    suspend fun resolveWithPage(recipe: Recipe, item: ListedItem, lane: SiteLane, knownValue: String? = null, onValue: (String, ListedItem) -> Unit): Result {
        val itemId = item.id ?: item.link ?: ""
        val tpl = recipe.media.manifest
        var value = knownValue
        if (recipe.media.itemPage != null && value == null) {
            val link = item.link ?: return Skipped("the item has no link")
            val hosts = RecipeValidator.lanes(recipe)
            if (Urls.host(link) !in hosts) return Skipped("the item's page is on ${Urls.host(link)}, which the recipe does not record")
            val page = lane.page(link, Expect.HTML, hosts = hosts)
            if (page !is LaneOutcome.Ok) return Skipped(when (page) {
                is LaneOutcome.Stopped -> "the site is stopped: ${page.reason}"
                is LaneOutcome.BackOff -> "the site asked us to slow down"
                is LaneOutcome.Forbidden -> page.reason
                is LaneOutcome.Failed -> page.reason
                is LaneOutcome.Ok -> ""
            }, signIn = page is LaneOutcome.Failed && (page.status == 401 || page.status == 403), blocked = page.takeIf { it is LaneOutcome.Stopped || it is LaneOutcome.BackOff }, clientError = page.refusedWithClientError)
            val ip = recipe.media.itemPage
            val raw = if (ip.pattern.isNotBlank()) Numbering.itemPageValue(ip.pattern, page.reply.body)
            else Html.parse(page.reply.body).selectFirst(ip.selector)?.let { n -> if (ip.attr.isBlank() || ip.attr == "text") n.text() else n.attr(ip.attr) }?.let { Numbering.validMediaValue(it) }
            value = raw ?: return Skipped("the item's page gives no media id that passes the character rule")
            onValue(value, item)
        }
        if (tpl.isNotBlank()) {
            var url = tpl
            if (url.contains("{id}")) url = url.replace("{id}", Numbering.validMediaValue(itemId) ?: return Skipped("the item id fails the character rule"))
            if (url.contains("{value}")) url = url.replace("{value}", value ?: return Skipped("no media id"))
            return Resolved(url, value)
        }
        if (recipe.media.manifestField == null) return Skipped("the recipe says nothing about the manifest")
        val raw = item.manifest ?: return Skipped("the listing has no manifest for this item")
        val abs = Urls.resolve(recipe.source.url, raw) ?: return Skipped("the manifest is not an http address")
        if (Urls.host(abs) !in RecipeValidator.lanes(recipe)) return Skipped("the manifest is on ${Urls.host(abs)}, which the recipe does not record")
        return Resolved(abs, value)
    }
}

/** The words for a lane outcome that ended a read; the proof's failure and a `needs_sign_in` refusal both use them. */
internal fun describeOutcome(o: LaneOutcome): String = when (o) {
    is LaneOutcome.Stopped -> "the site is stopped: ${o.reason}"
    is LaneOutcome.BackOff -> "the site asked us to slow down: ${o.reason}"
    is LaneOutcome.Forbidden -> o.reason
    is LaneOutcome.Failed -> o.reason
    is LaneOutcome.Ok -> "ok"
}

/**
 * DEB-8876 (FR-17.7) — the sentence the investigation's failed state says for a yt-dlp outcome, in place of yt-dlp's own message: the status the site gave when
 * there was one, else that yt-dlp could not read it. Null for an outcome the server worded itself (a stop, a back-off, `robots.txt`, *not installed*).
 */
internal fun programSentence(o: LaneOutcome): String? {
    val f = o as? LaneOutcome.Failed ?: return null
    if (f.reason == YtDlpTexts.NOT_INSTALLED || f.reason == YtDlpTexts.NO_EXTRACTOR) return null
    return f.status?.let { "the site answered $it" } ?: "yt-dlp could not read it"
}
