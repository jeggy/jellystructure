package dev.jellystructure.ravilo.ui

import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * DEB-11330 (FR-9, one-focus-look-on-the-tv-white-face-no-ring.md) — counted, not guessed. On the TV layout, `focusScaleGlow` and an `outset =` focus ring
 * are not reached outside the old player. A source scan: every call site is on the list below, and each file on it that is not the old player must route the TV
 * layout to the face before it gets there.
 */
class FocusLookSourceScanTest {
    private val root: File = listOf("src/commonMain/kotlin", "ravilo-ui/src/commonMain/kotlin").map(::File).first { it.isDirectory }

    private fun code(f: File) = f.readLines().filterNot { it.trimStart().startsWith("//") || it.trimStart().startsWith("*") || it.trimStart().startsWith("/*") }

    /** Files that call `focusScaleGlow(` or a `.focusRing(… outset = …)`, with whether the call is the old player's. */
    private val allowed = mapOf(
        "ui/screens/PlayerScreen.kt" to true,                  // the old player, behind its switch
        "ui/components/RaviloButton.kt" to false,              // the phone / desktop branch, after the TV return
        "ui/components/AppBar.kt" to false,                    // the round Search's other layouts
        "ui/components/AppsPill.kt" to false,                  // the Apps pill's other layouts
        "ui/components/DetailSynopsis.kt" to false,            // the synopsis ring's other layouts
        "ui/focus/FocusRing.kt" to true,                       // the definitions
    )

    @Test fun `focusScaleGlow and an outset ring are reached by the TV layout only in the old player`() {
        val hits = root.walkTopDown().filter { it.extension == "kt" }.flatMap { f ->
            val c = code(f)
            val uses = c.count { (it.contains("focusScaleGlow(") && !it.contains("fun Modifier.focusScaleGlow")) || (it.contains("focusRing(") && it.contains("outset =")) }
            if (uses > 0) sequenceOf(f to uses) else emptySequence()
        }.toList()
        for ((f, _) in hits) {
            val rel = f.invariantSeparatorsPath.substringAfter("dev/jellystructure/ravilo/")
            assertTrue(rel in allowed, "$rel draws focusScaleGlow or an outset ring: on the TV layout it must be the face (FR-9)")
            if (allowed.getValue(rel).not()) {
                val text = f.readText()
                assertTrue(text.contains("LayoutFamily.TV") || text.contains("rememberRowLook") || text.contains("rememberFocusFace"),
                    "$rel keeps an outset ring for the other layouts, so it must route the TV layout to the face")
            }
        }
    }

    /**
     * FR-13 (DEB-11467) — the face is the theme's `focusRing`, never `text` (but for a button, FR-15), and a second line or a placeholder on it is `faceInk` at full strength: 72 % and
     * 60 % measured under 4.5 : 1 on aurora's and graphite's fill.
     */
    @Test fun `a face is never filled with text, and no ink on it is faded to 60 or 72 percent`() {
        val files = root.walkTopDown().filter { it.extension == "kt" }.toList()
        for (f in files) {
            val rel = f.invariantSeparatorsPath.substringAfter("dev/jellystructure/ravilo/")
            for (line in code(f)) {
                if (line.contains("rememberFocusFace(") && !line.contains("fun rememberFocusFace")) {
                    // FR-15 (DEB-12066) — a button's face is `text`; the remote's play circle is the one button drawn straight through rememberFocusFace.
                    assertTrue(line.contains("focusRing") || line.contains("faceColor") || (rel.endsWith("screens/OneRemoteScreen.kt") && line.contains("colors.text")), "$rel fills a face with something other than focusRing: ${line.trim()}")
                }
                assertTrue(!(line.contains("faceInk") && (line.contains("alpha = 0.6f") || line.contains("alpha = 0.72f"))), "$rel fades faceInk to 60 or 72 %: ${line.trim()}")
            }
        }
    }

    /** FR-15 (DEB-12066) — the buttons drawn outside `RaviloButton` take `text` as their face. The update toast and the install card mount only on the web, so the scan pins them. */
    @Test fun `every button drawn outside RaviloButton fills its face with text`() {
        val sites = listOf(
            "components/UpdateToast.kt", "components/InstallCard.kt", "components/TrailerOverlay.kt", "components/AppsPill.kt",
            "screens/PersonProfile.kt", "components/RaviloButton.kt", "screens/OneRemoteScreen.kt",
        )
        for (rel in sites) {
            val f = root.walkTopDown().first { it.invariantSeparatorsPath.endsWith("ravilo/ui/$rel") }
            val text = code(f).joinToString("\n")
            val looks = Regex("""rememberRowLook\(""").findAll(text).count() - text.lines().count { it.contains("fun rememberRowLook") }
            val texted = Regex("""faceColor = colors\.text""").findAll(text).count()
            assertTrue(looks == texted, "$rel: $looks row looks but $texted of them take faceColor = colors.text")
            for (line in text.lines().filter { it.contains("rememberFocusFace(") && !it.contains("fun rememberFocusFace") }) {
                assertTrue(line.contains("colors.text, GROW_CONTROL") || line.contains("faceColor, "), "$rel: a button face that is not `text`: ${line.trim()}")
            }
        }
    }
}
