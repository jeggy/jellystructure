package dev.jellystructure.ravilo.ui.seams

import dev.jellystructure.shared.tv.CAST_INTENT_TO_JOIN_URI
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * DEB-11727 (FR-1, acceptance 3) — the phone activity's Intent to Join filter, read from the manifest the APK is built from and compared with the
 * constant `:shared` gives the admin card. Own filter, phone activity only, and the sign-in / invite filter keeps its shape.
 */
class CastIntentToJoinManifestTest {
    private val manifest = File("../ravilo-android/src/main/AndroidManifest.xml")

    private fun children(e: Element, tag: String): List<Element> =
        (0 until e.childNodes.length).mapNotNull { e.childNodes.item(it) as? Element }.filter { it.tagName == tag }

    private fun activities(): List<Element> {
        assertTrue(manifest.exists(), "the manifest was not found from ${File(".").absolutePath}")
        val app = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(manifest).getElementsByTagName("application").item(0) as Element
        return children(app, "activity")
    }

    private fun Element.name() = getAttribute("android:name")
    private fun Element.uris(): List<String> = children(this, "intent-filter").flatMap { f ->
        children(f, "data").map { d -> "${d.getAttribute("android:scheme")}://${d.getAttribute("android:host")}${d.getAttribute("android:path")}" }
    }

    @Test fun thePhoneActivityDeclaresTheConstantInItsOwnFilter() {
        val phone = activities().single { it.name() == ".phone.MainActivity" }
        val filters = children(phone, "intent-filter").filter { f -> children(f, "data").any { it.getAttribute("android:host") == "cast" } }
        assertEquals(1, filters.size, "exactly one filter carries the Intent to Join data")
        val f = filters.single()
        val data = children(f, "data")
        assertEquals(1, data.size, "its own filter: nothing else rides in it")
        assertEquals(CAST_INTENT_TO_JOIN_URI, "${data[0].getAttribute("android:scheme")}://${data[0].getAttribute("android:host")}${data[0].getAttribute("android:path")}")
        assertEquals(setOf("android.intent.action.VIEW"), children(f, "action").map { it.name() }.toSet())
        assertEquals(setOf("android.intent.category.DEFAULT", "android.intent.category.BROWSABLE"), children(f, "category").map { it.name() }.toSet())
    }

    @Test fun noOtherActivityAndNotTheTvActivityDeclaresIt() {
        for (a in activities().filter { it.name() != ".phone.MainActivity" }) {
            assertTrue(CAST_INTENT_TO_JOIN_URI !in a.uris(), "${a.name()} declares the Intent to Join URI")
            assertTrue(a.uris().none { it.contains("://cast/") }, "${a.name()} declares a cast-host filter")
        }
    }

    @Test fun theSignInAndInviteFilterIsNotMergedWithIt() {
        val phone = activities().single { it.name() == ".phone.MainActivity" }
        val signIn = children(phone, "intent-filter").single { f -> children(f, "data").any { it.getAttribute("android:path") == "/signin" } }
        assertEquals(listOf("/signin", "/join"), children(signIn, "data").map { it.getAttribute("android:path") })
        assertTrue(children(signIn, "data").none { it.getAttribute("android:host").isNotEmpty() }, "a host in this filter would change what /signin and /join match")
    }
}
