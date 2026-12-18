package dev.jellystructure.autofetch

import kotlinx.serialization.SerialName
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * DEB-2478 (DEB-2474, FR-5.1, FR-4.1) — what the model answers an investigation with, and how it becomes the engine's [Recipe].
 *
 * The model's answer is a proposal in a fixed schema, constrained by `output_config.format`. A structured-output schema cannot hold
 * the recipe's free-keyed `fields` map, so the answer names each listing field as a property and [toRecipe] folds them back. Nothing
 * the model writes is executed or trusted: the result goes through [RecipeValidator] and the proof ([RecipeProof]) before it is shown,
 * and the model's own [Example]s are compared with what the engine reads.
 */
/**
 * One listing field as the model writes it: a single string, [ModelRecipe.field] reads it (`selector@attr` for html, `json:path` for json,
 * blank for none). One string and not a three-key object because the API compiles every schema to a grammar and refuses one that is too
 * large: the 13 three-key objects this answer once held were over it (DEB-3399).
 */
@Serializable
data class MFields(
    val title: String = "", val link: String = "", val published: String = "", val description: String = "", val id: String = "",
    val season: String = "", val episode: String = "", val duration: String = "", val image: String = "",
)

@Serializable
data class MList(
    val kind: String = "html",
    @SerialName("item_selector") val itemSelector: String = "",
    val url: String = "",
    @SerialName("items_path") val itemsPath: String = "",
    val fields: MFields = MFields(),
    val next: String = "",
    /** DEB-8875 (FR-17.4) — `script`: the shell command that prints one JSON object per item. */
    val command: String = "",
)

@Serializable
data class MMedia(
    val kind: String = "hls",
    val manifest: String = "",
    @SerialName("manifest_field") val manifestField: String = "",
    @SerialName("item_page") val itemPage: ItemPageSpec? = null,
    /** DEB-8875 (FR-17.4) — `script`: the shell command, called with the item's JSON file and a staging path. */
    val command: String = "",
)

/**
 * DEB-8875 (FR-17.4) — a script recipe's parts: the paths of the files the model wrote with `write_file` (their text is the server's own record of
 * what was written), the install steps, and the tools it names. Each is ONE string in the answer, one entry to a line, and [Lines] reads it:
 * three arrays here took the answer's compiled grammar over the API's limit (DEB-9126). An array is read too, as the model's `prove` call may pass one.
 */
@Serializable
data class MScript(
    @Serializable(with = Lines::class) val files: List<String> = emptyList(),
    @Serializable(with = Lines::class) val install: List<String> = emptyList(),
    @Serializable(with = Lines::class) val tools: List<String> = emptyList(),
)

/** A list of entries written as one string, an entry to a line; a JSON array of strings reads the same (DEB-9126). */
object Lines : KSerializer<List<String>> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("dev.jellystructure.autofetch.Lines", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: List<String>) = encoder.encodeString(value.joinToString("\n"))
    override fun deserialize(decoder: Decoder): List<String> {
        val e = (decoder as JsonDecoder).decodeJsonElement()
        return if (e is JsonArray) e.map { it.jsonPrimitive.content } else e.jsonPrimitive.content.lines()
    }
}

@Serializable
data class MSeries(val name: String = "", val description: String = "", val image: String = "")

@Serializable
data class MMonth(val name: String = "", val month: Int = 0)

@Serializable
data class MDatePattern(
    val on: String = "published",
    val regex: String = "",
    @Serializable(with = MonthLines::class) val months: List<MMonth> = emptyList(),
)

/**
 * The page's month names in the answer: ONE string, a `name=month` to a line (`nov=11`). An array of `{name, month}` objects is read too, as the
 * model's `prove` call may pass one. The answer's schema was refused with a 400 on every first model call once the tools rode along (DEB-9205): the
 * API compiles the tool-call and the answer grammars together, and this array of objects was the one that took it over.
 */
object MonthLines : KSerializer<List<MMonth>> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("dev.jellystructure.autofetch.MonthLines", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: List<MMonth>) = encoder.encodeString(value.joinToString("\n") { "${it.name}=${it.month}" })
    override fun deserialize(decoder: Decoder): List<MMonth> {
        val e = (decoder as JsonDecoder).decodeJsonElement()
        if (e is JsonArray) return e.map { Json.decodeFromJsonElement(MMonth.serializer(), it) }
        return e.jsonPrimitive.content.lines().mapNotNull { line ->
            val at = line.lastIndexOfAny(charArrayOf('=', ':'))
            if (at < 0) return@mapNotNull null
            val month = line.substring(at + 1).trim().toIntOrNull() ?: return@mapNotNull null
            MMonth(line.substring(0, at).trim(), month)
        }
    }
}

@Serializable
data class MRecipe(
    val list: MList = MList(),
    val media: MMedia = MMedia(),
    val numbering: String = "source",
    /** DEB-3567 (FR-4.5) — how the page prints its dates; a blank [MDatePattern.regex] is none. */
    @SerialName("date_pattern") val datePattern: MDatePattern = MDatePattern(),
    val pattern: List<PatternRule> = emptyList(),
    val script: MScript = MScript(),
    val series: MSeries? = null,
    val hosts: List<String> = emptyList(),
    @SerialName("audio_language") val audioLanguage: String = "",
    @SerialName("subtitle_language") val subtitleLanguage: String = "",
)

/** One item the model read on the listing and the number it says the recipe gives it; the engine checks it (FR-4.2, *the same answer the model gave*). */
@Serializable
data class Example(val title: String = "", val season: Int? = null, val episode: Int? = null, val date: String? = null)

/**
 * FR-4.3 — one row of the model's proposed table for `mapped` numbering: the item (its link as the page gives it, and its title as listed), the
 * TMDB episode the model gives it, and why. The engine resolves the row to a listing item; nothing in it is stored until the admin accepts it.
 */
@Serializable
data class MapRow(val link: String = "", val title: String = "", val season: Int = 0, val episode: Int = 0, val why: String = "")

@Serializable
data class MAnswer(
    /** `series` · `not_a_series` · `videos_not_found` (DEB-3643, FR-5.8: a series whose videos you could not find) · `needs_sign_in` (DEB-3613, FR-3.6: a series whose videos play only to a signed-in viewer; the recipe still reads the listing). */
    val verdict: String = "",
    val reason: String = "",
    val recipe: MRecipe? = null,
    val examples: List<Example> = emptyList(),
    /** `mapped` numbering only (FR-4.3). */
    val mapping: List<MapRow> = emptyList(),
)

object ModelRecipe {
    private val json = Json { ignoreUnknownKeys = true }

    fun parse(text: String): MAnswer? = runCatching { json.decodeFromString(MAnswer.serializer(), text.trim()) }.getOrNull()

    private val ATTR = Regex("""[A-Za-z_:][A-Za-z0-9_:.-]*""")

    /**
     * One field string, read. `json:a.b[0].c` is a JSON path; anything else is html, `selector@attr`, the attribute being what follows the
     * last `@` when that looks like an attribute name (so `a[href*="@"]` stays a selector) and `text` when there is none. `@href` is the
     * item's own attribute. Blank is absent: the schema makes every property required, so an unused field arrives as an empty string.
     */
    fun field(text: String?): Field? {
        val t = text?.trim().orEmpty()
        if (t.isEmpty()) return null
        if (t.startsWith("json:")) return t.removePrefix("json:").trim().takeIf { it.isNotEmpty() }?.let { Field(path = it) }
        val at = t.lastIndexOf('@')
        val attr = if (at >= 0) t.substring(at + 1).trim() else ""
        return if (at >= 0 && ATTR.matches(attr)) Field(selector = t.substring(0, at).trim(), attr = attr) else Field(selector = t, attr = "text")
    }

    private fun itemPage(m: ItemPageSpec?): ItemPageSpec? = m?.takeUnless { it.selector.isBlank() && it.pattern.isBlank() }?.let { it.copy(attr = it.attr.ifBlank { "text" }, pattern = groupSyntax(it.pattern)) }

    /** FR-4.1 (DEB-3459): Python's `(?P<name>…)` names the same group as `(?<name>…)`; `(?P=name)` is not rewritten, so it fails to compile. */
    fun groupSyntax(regex: String): String = regex.replace("(?P<", "(?<")

    /**
     * The engine's recipe for [m]. The page URL is the admin's own, and the hosts are the model's plus the page's: [RecipeValidator]
     * then refuses a non-public name. Retention is left at its default for the saver to set (FR-16.1).
     */
    fun toRecipe(m: MRecipe, pageUrl: String, model: String, today: String, written: Map<String, String> = emptyMap()): Recipe {
        val fields = LinkedHashMap<String, Field>()
        fun add(k: String, v: String) { field(v)?.let { fields[k] = it } }
        with(m.list.fields) {
            add("title", title); add("link", link); add("published", published); add("description", description); add("id", id)
            add("season", season); add("episode", episode); add("duration", duration); add("image", image)
        }
        val host = Urls.host(pageUrl)
        return Recipe(
            source = RecipeSource(url = pageUrl, hosts = (listOfNotNull(host) + m.hosts.map { it.trim().lowercase() }.filter { it.isNotEmpty() }).distinct()),
            list = ListSpec(kind = m.list.kind, command = m.list.command.trim(), itemSelector = m.list.itemSelector, url = m.list.url, itemsPath = m.list.itemsPath, fields = fields, next = field(m.list.next)),
            media = MediaSpec(kind = m.media.kind, command = m.media.command.trim(), manifest = m.media.manifest, manifestField = field(m.media.manifestField), itemPage = itemPage(m.media.itemPage)),
            numbering = NumberingSpec(m.numbering, m.datePattern.takeIf { it.regex.isNotBlank() && m.numbering in setOf("date", "datetime") }?.let { d ->
                WhenSpec(d.on.trim().ifEmpty { "published" }, groupSyntax(d.regex.trim()),
                    d.months.filter { it.name.isNotBlank() }.associate { it.name.trim().trimEnd('.').lowercase() to it.month })
            }),
            series = m.series?.let { SeriesSpec(name = field(it.name) ?: Field(), description = field(it.description), image = field(it.image)) },
            pattern = m.pattern.map { it.copy(regex = groupSyntax(it.regex)) },
            script = scriptOf(m, written),
            language = LanguageSpec(audio = m.audioLanguage.trim().lowercase(), subtitle = m.subtitleLanguage.trim().lowercase()),
            writtenBy = model, writtenAt = today,
        )
    }

    /** FR-17.4 — the script of a recipe with a `script` part: the files named (all that were written, when none is named), as written. Null for any other recipe. */
    fun scriptOf(m: MRecipe, written: Map<String, String>): ScriptSpec? {
        if (m.list.kind != "script" && m.media.kind != "script") return null
        val named = m.script.files.map { it.trim().removePrefix("./") }.filter { it.isNotEmpty() }.ifEmpty { written.keys.toList() }
        return ScriptSpec(
            files = named.distinct().mapNotNull { p -> written[p]?.let { ScriptFile(p, it) } },
            install = m.script.install.map { it.trim() }.filter { it.isNotEmpty() },
            tools = m.script.tools.map { it.trim() }.filter { it.isNotEmpty() }.distinct(),
        )
    }

    /** The files an answer's `script` names that `write_file` never wrote in this investigation; empty when every one was. */
    fun unwritten(m: MRecipe, written: Map<String, String>): List<String> =
        m.script.files.map { it.trim().removePrefix("./") }.filter { it.isNotEmpty() && it !in written }

    // ---- the schema ----------------------------------------------------------------------------------------------------------

    private fun str(desc: String? = null) = buildJsonObject { put("type", "string"); if (desc != null) put("description", desc) }
    private fun int() = buildJsonObject { put("type", "integer") }
    private fun obj(props: Map<String, JsonObject>, required: List<String> = emptyList()) = buildJsonObject {
        put("type", "object")
        put("properties", JsonObject(props))
        put("required", JsonArray(required.map { JsonPrimitive(it) }))
        put("additionalProperties", false)
    }
    private fun enumOf(vararg v: String) = buildJsonObject { put("type", "string"); put("enum", buildJsonArray { v.forEach { add(JsonPrimitive(it)) } }) }

    /**
     * The API refuses a request whose schemas hold more than 24 optional parameters, or more than 16 union-typed ones (found on DEB-3373: this
     * schema had 74). `anyOf [T, null]` counts as a union, so neither optional nor nullable is the way out: a property is required, and a blank
     * string is how the model says "none". [parse] and [toRecipe] already read blank as absent. It also refuses a schema whose compiled grammar
     * is too large, which 13 three-key objects were (DEB-3399): a field is one string. [SchemaBudgetTest] holds the first two limits; only the
     * API can say the third, so the build's request body is sent to it with `max_tokens` 16 when this schema changes. Every array of the answer
     * costs grammar, and the API compiles it together with the tools' (DEB-9205): the answer alone was accepted at six arrays (DEB-9126), yet the
     * first model call, with the tools beside it, was refused at five. Four fit, with room for one more; the months are a string. Probe the
     * schema WITH the tools in the request, not alone. [ModelRecipeSchemaTest] holds the arrays to that count.
     */
    private val FIELD = str("`selector@attr`: html, a CSS selector relative to the item and `text` or an attribute such as `href`; blank selector = the item itself (`@data-id`). `json:path`: a json list, such as `json:title` or `json:a.b[0].c`. Blank = none")

    /** The `output_config.format.schema` of an investigation's final answer. */
    val SCHEMA: JsonObject = obj(mapOf(
        "verdict" to enumOf("series", "not_a_series", "needs_sign_in", "videos_not_found"),
        "reason" to str("one plain sentence: why this is, or is not, a series Auto-fetch can fetch"),
        "recipe" to obj(mapOf(
            "list" to obj(mapOf(
                "kind" to enumOf("html", "json", "ytdlp", "script"),
                "item_selector" to str("html: CSS selector matching each episode on the page"),
                "url" to str("json: the listing's URL on the page's own site"),
                "items_path" to str("json: path to the array of episodes"),
                "fields" to obj(mapOf(
                    "title" to FIELD, "link" to FIELD, "published" to FIELD, "description" to FIELD, "id" to FIELD,
                    "season" to FIELD, "episode" to FIELD, "duration" to FIELD, "image" to FIELD,
                ), listOf("title", "link", "published", "description", "id", "season", "episode", "duration", "image")),
                "next" to FIELD,
                "command" to str("script: the shell command, run in your sandbox's workspace, that prints one JSON object per episode (id, title, link, published, season, episode, duration)"),
            ), listOf("kind", "item_selector", "url", "items_path", "fields", "command")),
            "media" to obj(mapOf(
                "kind" to enumOf("hls", "dash", "ytdlp", "script"),
                "manifest" to str("manifest URL template with {id} (the listing's id field) and/or {value} (item_page's value), on a recorded host"),
                "manifest_field" to FIELD,
                "item_page" to obj(mapOf("selector" to str(), "attr" to str(), "pattern" to str("one regex with the single named group `(?<value>…)`, not Python's `(?P<value>…)`")), listOf("selector", "attr", "pattern")),
                "command" to str("script: one shell line the engine calls with the episode's JSON file and a staging path added to its end; it writes one media file at the staging path, or prints a last line `MANIFEST <url>`"),
            ), listOf("kind", "manifest", "command")),
            "numbering" to enumOf("source", "date", "datetime", "mapped"),
            "date_pattern" to obj(mapOf(
                "on" to enumOf("published", "title", "description"),
                "regex" to str("named groups `(?<year>…)`, `(?<month>…)`, `(?<day>…)` and for datetime `(?<hour>…)`, `(?<minute>…)`, not Python's `(?P<year>…)`. Blank = none"),
                "months" to str("the page's month names and abbreviations as `name=month` (1-12), one to a line, such as `nov=11`; blank = none"),
            ), listOf("on", "regex", "months")),
            "pattern" to buildJsonObject {
                put("type", "array")
                put("items", obj(mapOf("on" to enumOf("title", "link", "description", "published"), "regex" to str("named groups `(?<season>…)` and/or `(?<episode>…)`, not Python's `(?P<season>…)`")), listOf("on", "regex")))
            },
            "script" to obj(mapOf(
                "files" to str("the paths you wrote with write_file, one to a line"),
                "install" to str("the shell steps that set the script's tools up in a fresh workspace, such as `pip install requests`, one to a line; blank = none"),
                "tools" to str("the tools the script uses, for the admin's review, one to a line: `python3`, `ffmpeg`, `playwright`; blank = none"),
            ), listOf("files", "install", "tools")),
            "series" to obj(mapOf("name" to FIELD, "description" to FIELD, "image" to FIELD), listOf("name", "description", "image")),
            "hosts" to buildJsonObject { put("type", "array"); put("items", str()) },
            "audio_language" to str("ISO 639-2 of the spoken language, such as `fao`"),
            "subtitle_language" to str("ISO 639-2 of the subtitle track to look for, or blank"),
        ), listOf("list", "media", "numbering", "date_pattern", "pattern", "script", "hosts", "audio_language", "subtitle_language")),
        "examples" to buildJsonObject {
            put("type", "array")
            put("items", obj(mapOf("title" to str(), "season" to int(), "episode" to int(), "date" to str("yyyy-MM-dd, for date and datetime numbering")), listOf("title")))
        },
        "mapping" to buildJsonObject {
            put("type", "array")
            put("items", obj(mapOf(
                "link" to str("the item's link exactly as the page gives it"), "title" to str("the item's title as listed"),
                "season" to int(), "episode" to int(), "why" to str("one short phrase: what in the title or description matches TMDB's episode"),
            ), listOf("link", "title", "season", "episode", "why")))
        },
    ), listOf("verdict", "reason"))
}
