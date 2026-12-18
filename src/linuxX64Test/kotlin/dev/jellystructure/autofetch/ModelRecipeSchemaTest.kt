package dev.jellystructure.autofetch

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DEB-3388 (DEB-2478, FR-5.1) — the answer schema against the limits the real API enforces on a request's schemas: at most 24 optional
 * parameters and 16 union-typed ones (`type` arrays or `anyOf`). The scripted model of the other tests cannot see either; DEB-3373 found
 * the first at 74 against the live API.
 */
class ModelRecipeSchemaTest {
    private var optional = 0
    private var unions = 0
    private var arrays = 0

    private fun walk(node: JsonElement) {
        if (node !is JsonObject) return
        if (node["anyOf"] != null || node["type"] is JsonArray) unions++
        val props = node["properties"] as? JsonObject
        if (props != null) {
            val required = node["required"]?.jsonArray?.map { it.jsonPrimitive.content }?.toSet().orEmpty()
            optional += props.keys.count { it !in required }
            props.values.forEach { walk(it) }
        }
        if ((node["type"] as? JsonPrimitive)?.content == "array") arrays++
        node["items"]?.let { walk(it) }
    }

    @Test
    fun `the answer schema stays inside the APIs limits on optional and union parameters`() {
        walk(ModelRecipe.SCHEMA)
        assertTrue(optional <= 24, "optional parameters: $optional")
        assertTrue(unions <= 16, "union-typed parameters: $unions")
    }

    /**
     * DEB-9126 — the API also refuses a schema whose compiled grammar is too large, and answered 400 to every investigation once the script
     * part's three string arrays joined the five arrays the answer already held. DEB-9205: the API compiles the tools' grammar together with the
     * answer's, so alone the answer was accepted at six and the real first call, tools beside it, was refused at five. Probed with `max_tokens` 16
     * and the six tools: accepted at four arrays, refused at five. This holds the count, so a new array is a new probe WITH the tools.
     */
    @Test
    fun `the answer schema holds no more arrays than the API compiled into a grammar`() {
        walk(ModelRecipe.SCHEMA)
        assertTrue(arrays <= 4, "arrays: $arrays")
    }

    @Test
    fun `the month names are read from one string a name=month to a line or from an array`() {
        fun answer(months: String) = """{"verdict":"series","reason":"x","recipe":{"list":{"kind":"html"},"media":{"kind":"hls"},"numbering":"date","date_pattern":{"on":"published","regex":"(?<day>\\d+)\\. (?<month>\\p{L}+) (?<year>\\d{4})","months":$months}}}"""
        for (text in listOf(
            answer("\"nov=11\\nDes.: 12\\nnonsense\\n\""),
            answer("""[{"name":"nov","month":11},{"name":"Des.","month":12}]"""),
        )) {
            val m = assertNotNull(ModelRecipe.parse(text)?.recipe)
            assertEquals(listOf(MMonth("nov", 11), MMonth("Des.", 12)), m.datePattern.months)
            val w = assertNotNull(ModelRecipe.toRecipe(m, "https://x.example/s", "", "2026-12-18", emptyMap()).numbering.whenPattern)
            assertEquals(mapOf("nov" to 11, "des" to 12), w.months)
        }
        assertEquals(emptyList(), assertNotNull(ModelRecipe.parse(answer("\"\""))?.recipe).datePattern.months)
    }

    @Test
    fun `a script part is read from one string an entry to a line or from an array`() {
        fun answer(script: String) = """{"verdict":"series","reason":"x","recipe":{"list":{"kind":"script","command":"python3 list.py"},"media":{"kind":"script","command":"python3 media.py"},"script":$script}}"""
        for (text in listOf(
            answer("""{"files":"list.py\nmedia.py\n","install":"pip install requests","tools":"python3\nrequests"}"""),
            answer("""{"files":["list.py","media.py"],"install":["pip install requests"],"tools":["python3","requests"]}"""),
        )) {
            val m = assertNotNull(ModelRecipe.parse(text)?.recipe)
            val spec = assertNotNull(ModelRecipe.scriptOf(m, mapOf("list.py" to "a", "media.py" to "b")))
            assertEquals(listOf("list.py", "media.py"), spec.files.map { it.path })
            assertEquals(listOf("pip install requests"), spec.install)
            assertEquals(listOf("python3", "requests"), spec.tools)
        }
        val blank = assertNotNull(ModelRecipe.parse(answer("""{"files":"","install":"","tools":""}"""))?.recipe)
        assertEquals(emptyList(), ModelRecipe.unwritten(blank, emptyMap()))
        assertEquals(emptyList(), assertNotNull(ModelRecipe.scriptOf(blank, emptyMap())).install)
    }

    @Test
    fun `an answer that fills every required property and leaves the unused ones blank reads as a recipe without them`() {
        val blank = "\"\""
        val text = """{"verdict":"series","reason":"x","recipe":{"list":{"kind":"html","item_selector":"li.ep","url":"","items_path":"",
            "fields":{"title":"a","link":"a@href","published":$blank,"description":$blank,
            "id":$blank,"season":$blank,"episode":$blank,"duration":$blank,"image":$blank}},
            "media":{"kind":"hls","manifest":"https://media.example.fo/{value}/master.m3u8","item_page":{"selector":"","attr":"","pattern":"id=(?<value>[a-z0-9]+)"}},
            "numbering":"source","pattern":[],"series":{"name":"h1","description":$blank,"image":$blank},
            "hosts":["media.example.fo"],"audio_language":"fao","subtitle_language":""}}"""
        val answer = assertNotNull(ModelRecipe.parse(text))
        val recipe = ModelRecipe.toRecipe(assertNotNull(answer.recipe), "https://site.example.fo/x", "m", "2026-11-02")
        assertEquals(setOf("title", "link"), recipe.list.fields.keys)
        assertNull(recipe.list.next)
        assertNull(recipe.media.manifestField)
        assertEquals("text", recipe.media.itemPage?.attr)
        assertEquals("h1", recipe.series?.name?.selector)
        assertNull(recipe.series?.description); assertNull(recipe.series?.image)
    }

    @Test
    fun `a listing field is one string and the schema holds no three-key field object`() {
        val fields = ModelRecipe.SCHEMA["properties"]!!.jsonObject["recipe"]!!.jsonObject["properties"]!!.jsonObject["list"]!!.jsonObject["properties"]!!.jsonObject["fields"]!!.jsonObject["properties"]!!.jsonObject
        assertTrue(fields.values.all { it.jsonObject["type"]!!.jsonPrimitive.content == "string" })
        assertTrue(!ModelRecipe.SCHEMA.toString().contains("\"path\":{"), "a field is not an object with a path key")
    }

    @Test
    fun `a field string reads as selector at attribute or json path and blank is none`() {
        assertEquals(Field(selector = "a", attr = "text"), ModelRecipe.field("a"))
        assertEquals(Field(selector = "a", attr = "href"), ModelRecipe.field("a@href"))
        assertEquals(Field(selector = "", attr = "data-id"), ModelRecipe.field("@data-id"))
        assertEquals(Field(selector = "li > time", attr = "datetime"), ModelRecipe.field(" li > time@datetime "))
        assertEquals(Field(selector = "a[href*=\"@\"]", attr = "text"), ModelRecipe.field("a[href*=\"@\"]"))
        assertEquals(Field(path = "a.b[0].c"), ModelRecipe.field("json:a.b[0].c"))
        assertNull(ModelRecipe.field(""))
        assertNull(ModelRecipe.field("  "))
        assertNull(ModelRecipe.field("json:"))
        assertNull(ModelRecipe.field(null))
    }

    @Test
    fun `Pythons group syntax in a regex is stored as the engines own - DEB-3459`() {
        val text = """{"verdict":"series","reason":"x","recipe":{"list":{"kind":"html","item_selector":"li.ep","url":"","items_path":"",
            "fields":{"title":"a","link":"a@href","published":"","description":"","id":"","season":"","episode":"","duration":"","image":""}},
            "media":{"kind":"hls","manifest":"https://media.example.fo/{value}/master.m3u8","item_page":{"selector":"","attr":"","pattern":"var media = '(?P<value>[A-Z0-9]+)'"}},
            "numbering":"source","pattern":[{"on":"title","regex":"(?P<season>\\d{4})"},{"on":"title","regex":"(?P=season)"}],"series":{"name":"","description":"","image":""},
            "hosts":["media.example.fo"],"audio_language":"fao","subtitle_language":""}}"""
        val recipe = ModelRecipe.toRecipe(assertNotNull(ModelRecipe.parse(text)?.recipe), "https://site.example.fo/x", "m", "2026-11-03")
        assertEquals("var media = '(?<value>[A-Z0-9]+)'", recipe.media.itemPage?.pattern)
        assertEquals("(?<season>\\d{4})", recipe.pattern[0].regex)
        assertEquals("(?P=season)", recipe.pattern[1].regex, "a back-reference is not rewritten")
        assertNull(PatternSafety.check(recipe.media.itemPage!!.pattern, setOf("value")))
        assertNotNull(PatternSafety.check(recipe.pattern[1].regex, emptySet(), setOf("season", "episode")))
    }

    @Test
    fun `both schema descriptions name the engines group syntax and not Pythons - DEB-3459`() {
        val recipe = ModelRecipe.SCHEMA["properties"]!!.jsonObject["recipe"]!!.jsonObject["properties"]!!.jsonObject
        val itemPage = recipe["media"]!!.jsonObject["properties"]!!.jsonObject["item_page"]!!.jsonObject["properties"]!!.jsonObject["pattern"]!!.jsonObject["description"]!!.jsonPrimitive.content
        val rule = recipe["pattern"]!!.jsonObject["items"]!!.jsonObject["properties"]!!.jsonObject["regex"]!!.jsonObject["description"]!!.jsonPrimitive.content
        assertTrue("(?<value>" in itemPage && "(?<season>" in rule, "$itemPage | $rule")
        assertTrue(itemPage.contains("not Python's `(?P<value>") && rule.contains("not Python's `(?P<season>"), "$itemPage | $rule")
    }
}
