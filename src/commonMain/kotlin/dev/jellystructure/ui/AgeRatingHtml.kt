package dev.jellystructure.ui

import dev.jellystructure.model.AgeRatingAnswer
import dev.jellystructure.model.NoRatingRow
import dev.jellystructure.model.SetHereRow
import dev.jellystructure.resolver.CertificationCatalog
import dev.jellystructure.resolver.CertificationResolver

/*
 * DEB-6462 (FR-5, FR-8, FR-9) — the Age rating card on a title page and the two views on Metadata → Age ratings, as markup.
 * In `commonMain` for the reason `SeasonNameHtml.kt` gives: the markup is the requirement and nothing here may touch the
 * DOM. The classes are the promoted ones (detail.css `.ar-*`, metadata.css `.ar-*`); the structure is the round's
 * `agerating-kit.js` (7c0393dfa), whose strings are copied here word for word. The admin has no i18n layer: English only.
 *
 * Nothing here decides which age a title has or where it came from — that is FR-2's table, evaluated by the server and
 * sent as [AgeRatingAnswer] (FR-6). The builders draw that answer.
 */

/** What a save or a clear is doing: the card draws it pending, or says it failed (FR-5, "Pending and failed"). */
enum class AgeCardPhase { IDLE, SAVING, ERROR }

/** The card's own interface state — the open stepper's draft age (null = closed), the phase, and the cleared toast. Never the age itself. */
data class AgeCardUi(val stepperAge: Int? = null, val phase: AgeCardPhase = AgeCardPhase.IDLE, val cleared: Boolean = false)

/** How an age reads in Ravilo. 0 is the only one with a name of its own. */
internal fun ageLabel(age: Int): String = if (age == 0) "all ages" else "$age and over"

private val MONTHS = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

/** `29 Nov 2026` from epoch seconds (UTC): the date the card and the lists state a save by. */
internal fun ageDay(epochSec: Long): String {
    // Howard Hinnant's civil-from-days; no platform date API, so it runs the same in a test as in the browser.
    val z = epochSec.floorDiv(86_400L) + 719_468L
    val era = z.floorDiv(146_097L)
    val doe = z - era * 146_097L
    val yoe = (doe - doe / 1_460 + doe / 36_524 - doe / 146_096) / 365
    val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
    val mp = (5 * doy + 2) / 153
    val day = doy - (153 * mp + 2) / 5 + 1
    val month = if (mp < 10) mp + 3 else mp - 9
    val year = yoe + era * 400 + (if (month <= 2) 1 else 0)
    return "$day ${MONTHS[(month - 1).toInt()]} $year"
}

private fun setBy(by: String?, at: Long) = "Set by ${(by ?: "admin").esc()} · ${ageDay(at)}"

/** The shipped certification chip, coloured by the production tier function. */
private fun certChip(region: String, code: String) =
    """<span class="cert lvl-${CertificationResolver.tierFor(code)}"><span class="cert-rg">${region.esc()}</span><span class="cert-code">${code.esc()}</span></span>"""

private fun alsoHasLine(certifications: Map<String, String>, cascade: List<String>): String {
    val outside = certifications.filterKeys { k -> cascade.none { it.equals(k, ignoreCase = true) } }.filterValues { it.isNotBlank() }.entries.sortedBy { it.key }
    if (outside.isEmpty()) return ""
    val list = outside.joinToString(" · ") { (r, c) -> "${r.uppercase().esc()} ${c.esc()}" }
    return """<div class="tiny muted" style="margin-top:8px;">TMDB also has: $list — add a region to your cascade to use one.</div>"""
}

private fun traceBoxHtml(cascade: List<String>, certifications: Map<String, String>): String {
    val rows = CertificationResolver.trace(cascade, certifications).joinToString("") { step ->
        val region = CertificationCatalog.BY_CODE[step.region]
        val label = region?.let { "${it.name} · ${it.system}" } ?: step.region
        when (step.outcome) {
            dev.jellystructure.resolver.CascadeStepOutcome.USED -> {
                val c = step.certification!!
                """<div class="rc-tr use"><span class="rc-cc">${step.region.esc()}</span><span class="rc-tn">${label.esc()}</span>${certChip(c.region, c.code)}</div>"""
            }
            dev.jellystructure.resolver.CascadeStepOutcome.SKIPPED ->
                """<div class="rc-tr skip"><span class="rc-cc">${step.region.esc()}</span><span class="rc-tn">${label.esc()}</span><span class="rc-tv">no certification</span></div>"""
            dev.jellystructure.resolver.CascadeStepOutcome.NOT_REACHED ->
                """<div class="rc-tr rest"><span class="rc-cc">${step.region.esc()}</span><span class="rc-tn">${label.esc()}</span><span class="rc-tv">not reached</span></div>"""
        }
    }
    return """<div class="box flat" style="margin-top:10px;background:var(--bg-2);"><div class="rc-trace">$rows</div></div>"""
}

private fun walkedHtml(cascade: List<String>): String {
    if (cascade.isEmpty()) return ""
    val n = cascade.size
    return """<div class="ar-hd">Cascade walked · no certification in ${if (n == 1) "its 1 region" else "any of its $n regions"}</div>""" +
        """<div class="ar-walk">${cascade.joinToString("") { """<span class="rc-cc">${it.esc()}</span>""" }}</div>"""
}

/**
 * The stepper (FR-5): − / + over 0–18, the age it will mean in Ravilo, and one line saying what will happen — the kind the
 * server would decide if it saved now. Used by the card's popover and the tab's bulk panel. [bulk] is the number of ticked
 * titles, [panel] draws the tab's panel variant. [replacedTmdb] is TMDB's `(code, age)` on a single title that has a rating.
 */
internal fun ageStepperHtml(age: Int, replacedTmdb: Pair<String, Int>?, bulk: Int = 0, panel: Boolean = false, phase: AgeCardPhase = AgeCardPhase.IDLE): String {
    val will = when {
        bulk > 0 -> "None of the $bulk has a TMDB rating, so each is used until TMDB rates it."
        replacedTmdb != null -> "Replaces TMDB&rsquo;s ${replacedTmdb.first.esc()} (${replacedTmdb.second}) on this title, always"
        else -> "Used until TMDB rates this title"
    }
    val replaces = bulk == 0 && replacedTmdb != null
    val busy = phase == AgeCardPhase.SAVING
    val save = if (bulk > 0) "Apply to $bulk titles" else "Save"
    return """<div class="ar-menu open${if (panel) " ar-panel" else ""}" data-ar-stepper>""" +
        """<div class="ar-mhd"><b>${if (bulk > 0) "Set age rating for $bulk titles" else "Set age rating"}</b></div>""" +
        """<div class="ar-msec"><div class="ar-hd">Age</div><div class="ar-steprow">""" +
        """<span class="age-step ar-step"><span class="st-btn${if (age <= 0) " off" else ""}" data-ar="minus">−</span>""" +
        """<span class="st-val" data-ar-val>$age</span>""" +
        """<span class="st-btn${if (age >= 18) " off" else ""}" data-ar="plus">+</span></span>""" +
        """<span class="ar-stepv"><b>In Ravilo</b><span class="tiny">${ageLabel(age)}</span></span></div>""" +
        """<div class="ar-note ${if (replaces) "warn" else "info"}" style="margin-top:11px;"><span class="ar-ic">${if (replaces) "▲" else "i"}</span><span>$will</span></div></div>""" +
        """<div class="ar-mft"><span class="btn sm primary${if (busy) " off" else ""}" data-ar="save" data-age="$age"${if (busy) """ style="opacity:.55;"""" else ""}>${if (busy) "Saving…" else save}</span>""" +
        """<span class="btn sm ghost" data-ar="cancel">Cancel</span></div></div>"""
}

private fun comparisonRow(label: String, badge: Pair<String, String>?, chip: Pair<String, String>?, age: Int, sub: String?, inUse: Boolean) =
    """<div class="ar-cmp-r${if (inUse) " use" else ""}"><div class="ar-cmp-top"><span class="ar-src">$label</span>""" +
        (badge?.let { """<span class="badge ${it.first}">${it.second}</span>""" } ?: "") + "</div>" +
        """<div class="ar-cmp-bot">${chip?.let { certChip(it.first, it.second) + """<span class="ar-arrow">→</span>""" } ?: ""}""" +
        """<span class="ar-to">$age</span><span class="tiny">${ageLabel(age)}</span></div>""" +
        (sub?.let { """<div class="ar-cmp-sub">$it</div>""" } ?: "") + "</div>"

private fun comparison(a: String, b: String) = """<div class="ar-cmp">$a$b</div>"""

private fun note(kind: String, icon: String, text: String) = """<div class="ar-note $kind"><span class="ar-ic">$icon</span><span>$text</span></div>"""

private fun button(label: String, data: String, classes: String = "btn sm fill", busy: Boolean = false) =
    """<span class="$classes" data-ar="$data" style="justify-content:center;${if (busy) "opacity:.55;" else ""}">$label</span>"""

private const val NFO_LINE = """<div class="tiny muted" style="margin-top:9px;">The title&rsquo;s NFO is not changed: Jellyfin keeps whatever rating TMDB gives it. Ravilo reads the age from jellystructure.</div>"""

/**
 * FR-5 — the card, in whatever state [state] (the server's [AgeRatingAnswer]) describes. [certifications] and [cascade] only
 * feed the cascade trace and the *TMDB also has* line, which are about what TMDB sent, not about which age wins.
 */
fun ageRatingCardHtml(state: AgeRatingAnswer, certifications: Map<String, String>, cascade: List<String>, series: Boolean, ui: AgeCardUi = AgeCardUi()): String {
    val set = state.setHere
    val tmdbChip = if (state.tmdbRegion != null && state.tmdbCode != null) state.tmdbRegion to state.tmdbCode else null
    val busy = ui.phase == AgeCardPhase.SAVING
    // The stepper hangs off the button that opened it, so it appears under the control that was pressed.
    val pick = ui.stepperAge?.let { ageStepperHtml(it, if (state.tmdbAge != null && tmdbChip != null) tmdbChip.second to state.tmdbAge!! else null, phase = ui.phase) } ?: ""
    val out = StringBuilder()

    val variant: String
    val badge: String
    when {
        set != null && state.source == "set_here" -> { variant = " ar-set"; badge = """<span class="badge ok">set here</span>""" }
        state.source == "tmdb" -> { variant = if (state.tmdbTookOver) " ar-took" else ""; badge = """<span class="badge info">${if (state.tmdbTookOver) "TMDB" else "region cascade"}</span>""" }
        else -> { variant = " ar-none"; badge = """<span class="badge warn">no rating</span>""" }
    }
    out.append("""<div class="row center"><h4 style="margin:0;">Age rating</h4><span class="spacer"></span>$badge</div>""")

    val seriesNote = if (series) """<div class="tiny muted" style="margin-top:8px;">Applies to the whole series. Episodes keep the series&rsquo; rating.</div>""" else ""
    val failed = if (ui.phase == AgeCardPhase.ERROR) note("bad", "●", "Couldn&rsquo;t save — <b>nothing changed</b>.") else ""

    if (set != null && state.tmdbTookOver && tmdbChip != null) {
        // TMDB took over: the comparison the other way round.
        out.append(comparison(
            comparisonRow("In use", "info" to "TMDB", tmdbChip, state.age, null, inUse = true),
            comparisonRow("Set here, not used", null, null, set.age, setBy(set.setBy, set.setAt), inUse = false),
        ))
        out.append(note("warn", "▲", "TMDB has rated this title since. Its rating is used."))
        out.append(seriesNote).append(alsoHasLine(certifications, cascade)).append(failed)
        out.append("""<div class="pill-row ar-wrap" style="margin-top:11px;">${button("Use mine instead", "use-mine", busy = busy)}</div>""")
        out.append("""<div class="pill-row" style="margin-top:6px;">${button("Remove mine", "clear", "btn sm ghost fill", busy)}</div>""")
        out.append(NFO_LINE)
    } else if (set != null) {
        val replaces = set.kind == "replaces_tmdb"
        if (replaces && tmdbChip != null) {
            out.append(comparison(
                comparisonRow("In use", "ok" to "set here", null, set.age, setBy(set.setBy, set.setAt), inUse = true),
                comparisonRow("From TMDB", null, tmdbChip, state.tmdbAge ?: 0, null, inUse = false),
            ))
            out.append(note("info", "i", "Always used, whatever TMDB says."))
        } else {
            out.append("""<div class="ar-band set"><span class="ar-age">${set.age}</span><span class="ar-bt"><b>${ageLabel(set.age)}</b><span class="tiny">${setBy(set.setBy, set.setAt)}</span></span></div>""")
            out.append(note("info", "i", if (replaces) "Always used, whatever TMDB says." else "Used until TMDB has a rating for this title."))
            out.append("""<div class="ar-hd">TMDB has</div><div class="tiny muted">no rating for this title</div>""")
        }
        out.append("""<div class="tiny" style="margin-top:9px;">Set in jellystructure. Re-scans, TMDB pulls and Jellyfin imports never overwrite it.</div>""")
        out.append(seriesNote).append(alsoHasLine(certifications, cascade)).append(failed)
        out.append("""<div class="pill-row ar-wrap" style="margin-top:11px;">${button("Change…", "open", busy = busy)}$pick</div>""")
        out.append("""<div class="pill-row" style="margin-top:6px;">${button("Clear", "clear", "btn sm ghost fill", busy)}</div>""")
        out.append(NFO_LINE)
    } else if (state.source == "none") {
        // Unrated and nothing set. Never a bare 18 as the rating, never `18+` (phase 155 FR-AGE1-2).
        out.append("""<div class="ar-band none"><span class="ar-ic">▲</span><span class="ar-bt"><b>Treated as 18</b><span class="tiny">hidden from kids profiles</span></span></div>""")
        val lead = if (cascade.isEmpty())
            """No region cascade is configured, so no TMDB rating is read for this title (<a href="#/settings?tab=metadata">Settings → Metadata →</a>). Set an age here and Ravilo uses it everywhere."""
        else "TMDB has no certification for this title, and neither has any country on your cascade. Set an age here and Ravilo uses it everywhere."
        out.append("""<div class="tiny" style="margin-top:9px;">$lead</div>""")
        out.append(alsoHasLine(certifications, cascade)).append(walkedHtml(cascade)).append(failed)
        val label = when (ui.phase) { AgeCardPhase.SAVING -> "Saving…"; AgeCardPhase.ERROR -> "Try again"; else -> "Set an age rating…" }
        out.append("""<div class="pill-row ar-wrap" style="margin-top:11px;">${button(label, "open", "btn sm primary fill", busy)}$pick</div>""")
        out.append(NFO_LINE)
    } else {
        // The shipped card: resolved from TMDB, nothing set here.
        if (cascade.isEmpty()) {
            out.append("""<div class="tiny muted" style="margin-top:8px;">No region cascade configured — <a href="#/settings?tab=metadata">Settings → Metadata →</a></div>""")
        } else {
            out.append("""<div class="tiny" style="margin-top:8px;">The certification shown in Ravilo is resolved by walking the global <b>region cascade</b> and using the first region TMDB has a rating for. <a href="#/settings?tab=metadata">Settings → Metadata →</a></div>""")
            out.append(traceBoxHtml(cascade, certifications))
        }
        out.append(alsoHasLine(certifications, cascade)).append(failed)
        out.append("""<div class="pill-row ar-wrap" style="margin-top:11px;">${button("Set an age rating…", "open", busy = busy)}$pick</div>""")
        out.append("""<div class="tiny muted" style="margin-top:9px;">Stored on the item &amp; filterable in the <a href="#/library">Library workbench</a>.</div>""")
    }

    val toast = if (ui.cleared) """<div class="toast">${if (state.tmdbAge != null) "Age rating cleared · this title follows TMDB again" else "Age rating cleared · this title is treated as 18 again"}</div>""" else ""
    return """<div class="ar-rail"><div class="override$variant">$out</div>$toast</div>"""
}

// ── FR-8, FR-9: Metadata → Age ratings ────────────────────────────────────────────────────────────────────────────────

/** Which view of the section is showing, and what is ticked, filtered and open (interface state only). */
data class AgeTabUi(
    val view: String = "none",              // "none" | "set"
    val reason: String = "all",             // "all" | "none" | "outside_cascade"
    val ticked: Set<String> = emptySet(),
    val bulkAge: Int? = null,               // the bulk panel's draft age; null = closed
    val applied: Pair<Int, Int>? = null,    // (n, age) — the confirmation after an apply
    val phase: AgeCardPhase = AgeCardPhase.IDLE,
)

private fun posterSlot(row: dev.jellystructure.model.AgeTitleRow): String {
    val img = row.posterPath?.let { """<img src="${posterSrc(it, TMDB_IMG).esc()}" alt="" loading="lazy" style="width:100%;height:100%;object-fit:cover;border-radius:5px;">""" }
        ?: """<img src="/api/tv/image/${row.id.esc()}/poster?w=120" alt="" loading="lazy" style="width:100%;height:100%;object-fit:cover;border-radius:5px;">"""
    return """<span class="ar-po">$img</span>"""
}

private fun titleCell(row: dev.jellystructure.model.AgeTitleRow) =
    """<span class="ar-tnm">${row.title.esc()} <i>${row.year ?: "—"}</i></span><span class="ar-kind"><span class="badge flat">${row.kind}</span></span>"""

private fun reasonHtml(row: NoRatingRow): String =
    if (row.reason == "outside_cascade" && row.outside.isNotEmpty())
        """TMDB has <span class="mono-cert">${row.outside.first().esc()}</span>, outside your cascade"""
    else "TMDB has no rating"

private fun noRatingRowHtml(row: NoRatingRow, on: Boolean) =
    """<div class="ar-row${if (on) " on" else ""}" data-ar-row="${row.title.id.esc()}"><span class="ar-chk${if (on) " on" else ""}" data-ar="tick" data-id="${row.title.id.esc()}">✓</span>""" +
        posterSlot(row.title) + titleCell(row.title) + """<span class="ar-why">${reasonHtml(row)}</span>""" +
        """<a class="ar-go" href="#/media/${row.title.id.esc()}">Open →</a></div>"""

private fun setHereRowHtml(row: SetHereRow): String {
    val kind = if (row.kind == "replaces_tmdb") "replaces TMDB" else "until TMDB rates it"
    val tmdb = row.tmdbAge
    return """<div class="ar-row ar-srow${if (row.tookOver) " took" else ""}">""" + posterSlot(row.title) + titleCell(row.title) +
        """<span class="ar-agec"><b>${if (row.tookOver && tmdb != null) tmdb else row.age}</b><span class="badge ${if (row.tookOver) "info" else "ok"}">${if (row.tookOver) "TMDB" else "set here"}</span></span>""" +
        """<span class="ar-kindc">${if (row.tookOver) """<b class="ar-tookw">TMDB took over</b><span class="tiny">${row.age} set here, not used</span>"""
        else """<span class="tiny">$kind</span>${if (tmdb != null) """<span class="tiny muted">TMDB has ${tmdb}</span>""" else ""}"""}</span>""" +
        """<span class="ar-who"><span class="tiny">${(row.setBy ?: "admin").esc()}</span><span class="tiny muted">${ageDay(row.setAt)}</span></span>""" +
        """<span class="ar-go" data-ar="clear-row" data-id="${row.title.id.esc()}" style="cursor:pointer;">Clear</span></div>"""
}

/** FR-8's amber chip beside *n unmapped*; gone at 0. */
fun ageNoRatingChipHtml(n: Int): String =
    if (n > 0) """<span class="age-chip warn ar-nochip"><b>$n</b><span class="tiny">no rating</span></span>""" else ""

/**
 * The section under the *Normalized scale* ladder (FR-8, FR-9): the *No rating* list with its ticks and bulk bar, or the
 * *Set here* list. [totalTitles] is every movie and series the library holds, for the sub-heading.
 */
fun ageTitlesSectionHtml(noRating: List<NoRatingRow>, setHere: List<SetHereRow>, ui: AgeTabUi, totalTitles: Int): String {
    val out = StringBuilder("""<div class="ar-sec" id="age-titles">""")
    if (noRating.isEmpty() && setHere.isEmpty() && ui.applied == null) {
        out.append("""<div class="row center" style="margin:0 0 4px;"><h3 style="margin:0;font-size:1.05rem;">Titles with no age rating</h3></div>""")
        out.append("""<div class="ar-empty">Every movie and series has an age rating. Nothing is being treated as 18 for want of one.</div></div>""")
        return out.toString()
    }
    val seg = """<span class="seg"><span data-ar="view" data-view="none"${if (ui.view == "none") """ class="on"""" else ""}>No rating (${noRating.size})</span>""" +
        """<span data-ar="view" data-view="set"${if (ui.view == "set") """ class="on"""" else ""}>Set here (${setHere.size})</span></span>"""
    if (ui.view == "set") {
        out.append("""<div class="row center" style="margin:0 0 4px;flex-wrap:wrap;"><h3 style="margin:0;font-size:1.05rem;">Age ratings set in jellystructure</h3><span class="tiny muted" style="margin-left:10px;">${setHere.size} title${if (setHere.size == 1) "" else "s"} · newest first</span></div>""")
        out.append("""<div class="ar-filters">$seg</div>""")
        out.append("""<div class="tiny muted" style="margin:0 0 11px;">Every age set in jellystructure. Clearing one puts the title back above.</div>""")
        val took = setHere.filter { it.tookOver }
        val inUse = setHere.filterNot { it.tookOver }
        if (took.isNotEmpty()) {
            out.append("""<div class="ar-grp warn"><b>TMDB took over (${took.size})</b><span class="tiny">TMDB has since rated these, so its rating is used and the age set here is not. Check each one.</span></div>""")
            out.append("""<div class="ar-list">${took.joinToString("") { setHereRowHtml(it) }}</div>""")
        }
        out.append("""<div class="ar-grp"><b>In use (${inUse.size})</b></div><div class="ar-list">${inUse.joinToString("") { setHereRowHtml(it) }}</div></div>""")
        return out.toString()
    }
    val nothing = noRating.count { it.reason == "none" }
    val outside = noRating.size - nothing
    fun chip(key: String, label: String) = """<span class="chip ${if (ui.reason == key) "active-chip" else "ghost"}" data-ar="reason" data-reason="$key">$label</span>"""
    val shown = noRating.filter { ui.reason == "all" || it.reason == ui.reason }
    out.append("""<div class="row center" style="margin:0 0 4px;flex-wrap:wrap;"><h3 style="margin:0;font-size:1.05rem;">Titles with no age rating</h3><span class="tiny muted" style="margin-left:10px;">${noRating.size} of $totalTitles · treated as 18 and hidden from kids profiles in Ravilo</span></div>""")
    out.append("""<div class="ar-filters">$seg${chip("all", "All reasons")}${chip("none", "TMDB has nothing ($nothing)")}${chip("outside_cascade", "Outside your cascade ($outside)")}</div>""")
    ui.applied?.let { (n, age) ->
        out.append("""<div class="ar-note ok" style="margin-bottom:11px;"><span class="ar-ic">✓</span><span>$n title${if (n == 1) "" else "s"} set to age $age — ${ageLabel(age)} in Ravilo. They are now under <b>Set here</b>.</span></div>""")
    }
    if (ui.phase == AgeCardPhase.ERROR) out.append("""<div class="ar-note bad" style="margin-bottom:11px;"><span class="ar-ic">●</span><span>Couldn&rsquo;t save — <b>nothing changed</b>.</span></div>""")
    out.append("""<div class="ar-list">${shown.joinToString("") { noRatingRowHtml(it, it.title.id in ui.ticked) }}</div>""")
    val n = ui.ticked.size
    if (n > 0) {
        val panel = ui.bulkAge?.let { ageStepperHtml(it, null, bulk = n, panel = true, phase = ui.phase) } ?: ""
        out.append("""<div class="ar-bulk"><span class="ar-chk some">–</span><span class="ar-n">$n selected</span>""" +
            """<span class="btn sm ghost" data-ar="clear-selection">Clear selection</span>""" +
            """<span class="ar-wrap" style="margin-left:auto;"><span class="btn sm primary" data-ar="bulk-open">Set age rating for $n titles</span>$panel</span></div>""")
    }
    out.append("</div>")
    return out.toString()
}
