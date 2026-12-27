package dev.jellystructure.media

import dev.jellystructure.db.JellystructureDb
import kotlin.time.Clock

/**
 * DEB-10843 (DEB-10826 FR-11) — the artwork studio's saved styles: the look of one text layer under a name. Global (FR-11.4): any item can use any style.
 * [spec] is the studio's own JSON and is stored exactly as given; the only thing the server reads in it is the text template (FR-11.2).
 */
class ArtworkStyleStore(
    private val db: JellystructureDb,
    private val clock: () -> Long = { Clock.System.now().epochSeconds },
) {
    private val queries get() = db.artworkStyleQueries

    data class Style(val id: Long, val name: String, val spec: String, val createdAt: Long)

    fun all(): List<Style> = queries.all().executeAsList().map { Style(it.id, it.name, it.spec, it.created_at) }

    /** Creates [name], or replaces the spec of the style that already has it (the id and the creation time stay). Never two rows under one name. */
    fun save(name: String, spec: String): Style = db.transactionWithResult {
        val existing = queries.byName(name).executeAsOneOrNull()
        if (existing != null) {
            queries.replaceSpec(spec, name)
            Style(existing.id, existing.name, spec, existing.created_at)
        } else {
            val at = clock()
            queries.insertStyle(name, spec, at)
            Style(queries.lastId().executeAsOne(), name, spec, at)
        }
    }

    /** True when a style had that id. */
    fun delete(id: Long): Boolean = db.transactionWithResult {
        val had = queries.all().executeAsList().any { it.id == id }
        if (had) queries.deleteById(id)
        had
    }
}

/** FR-11.2 — a template takes only stored data. Any `{…}` that is not one of these four is refused. */
object ArtworkStyleTemplate {
    val TOKENS = setOf("title", "year", "season", "season_name")

    private val braces = Regex("\\{([^{}]*)\\}")

    /** The first `{token}` of [template] that is not allowed, as typed, or null when every one is. */
    fun unknownToken(template: String): String? =
        braces.findAll(template).map { it.groupValues[1] }.firstOrNull { it !in TOKENS }
}
